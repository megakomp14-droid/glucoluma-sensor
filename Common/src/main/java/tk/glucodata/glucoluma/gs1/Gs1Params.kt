/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma.gs1

import android.content.Context
import org.json.JSONObject
import tk.glucodata.Applic
import tk.glucodata.Log
import tk.glucodata.glucoluma.GlucoLumaLink
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

/**
 * The open GS1 formula is generic: value = a + b × temperature-corrected raw figure.
 * The numbers a and b, and which value is shown (mode), come from GlucoLuma Cloud.
 *
 *  library – the vendor library's value only, nothing else computed;
 *  compare – the library's value is shown, the open figure is only recorded (default);
 *  ours    – the open figure is shown, but only when it passes the checks in [choose];
 *            otherwise the library's value is kept and a report is sent.
 *
 * Without the cloud (no internet, server down, odd answer) the last good answer is kept, and with
 * none at all the module behaves exactly as before: compare, with the numbers learned on the phone.
 */
object Gs1Params {
    private const val TAG = "Gs1Params"
    private const val URL_PARAMS = "https://glucoluma.megakomp.com.ua/v1/calib/params"
    private const val EVERY_MS = 3_600_000L
    private const val RETRY_MS = 30 * 60_000L
    private const val MGDL = 18.0182
    @Volatile private var busy = false

    class P(val mode: String, val a: Double?, val b: Double?, val n: Long, val at: Long)

    private fun prefs(c: Context = Applic.app) = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE)

    /** Last good answer for this sensor, or null. */
    @JvmStatic
    fun get(sensor: String, c: Context = Applic.app): P? = runCatching {
        val p = prefs(c)
        val s = p.getString("gs1p_$sensor", null) ?: return null
        val j = JSONObject(s)
        val a = if (j.has("a")) j.getDouble("a") else null
        val b = if (j.has("b")) j.getDouble("b") else null
        val ok = a != null && b != null && b in 0.4..1.6 && a in -6.0..6.0
        P(j.optString("mode", "compare"), if (ok) a else null, if (ok) b else null, j.optLong("n", 0L), j.optLong("at", 0L))
    }.getOrNull()

    @JvmStatic fun mode(sensor: String): String = get(sensor)?.mode ?: "compare"

    /** Asks the cloud every few hours; never blocks the caller. */
    @JvmStatic
    fun maybeFetch(sensor: String?, c: Context = Applic.app) {
        if (sensor.isNullOrBlank() || busy) return
        val p = prefs(c)
        val now = System.currentTimeMillis()
        if (now < p.getLong("gs1pNext_$sensor", 0L)) return
        busy = true
        p.edit().putLong("gs1pNext_$sensor", now + RETRY_MS).apply()
        Thread {
            try {
                val conn = (URL(URL_PARAMS + "?sensor=" + URLEncoder.encode(sensor, "UTF-8")).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000; readTimeout = 20_000
                    setRequestProperty("X-GL-Owner", GlucoLumaLink.ownerSecret(c))
                }
                val code = conn.responseCode
                val body = if (code == 200) conn.inputStream.bufferedReader().readText() else ""
                conn.disconnect()
                if (code == 200) {
                    val j = JSONObject(body)
                    val mode = j.optString("mode", "compare").let { if (it in listOf("library", "compare", "ours")) it else "compare" }
                    val old = get(sensor, c)
                    j.put("mode", mode).put("at", System.currentTimeMillis())
                    p.edit().putString("gs1p_$sensor", j.toString()).putLong("gs1pNext_$sensor", System.currentTimeMillis() + EVERY_MS).apply()
                    if (old?.mode != mode || old?.b == null && j.has("b"))
                        tk.glucodata.glucoluma.Reporter.event("gs1_params", "mode=$mode a=${j.opt("a")} b=${j.opt("b")} n=${j.opt("n")} src=${j.opt("source")}")
                }
            } catch (e: Throwable) { Log.stack(TAG, e) } finally { busy = false }
        }.start()
    }

    /** The open figure with the cloud's numbers, or null when there are none. */
    fun cloudEstimate(sensor: String, tc: Double): Double? {
        val p = get(sensor) ?: return null
        val a = p.a ?: return null; val b = p.b ?: return null
        return a + b * tc
    }

    private var lastOursAt = 0L
    private var lastOurs = 0.0

    /**
     * Which value goes on: the vendor library's [libMgdlTenths], or, in mode "ours", the open figure.
     * The open figure is used only when it is plausible (2.2–27.8 mmol/L), close to the library
     * (within 1.5 mmol/L or 25 %) and does not jump more than 1.5 mmol/L in a minute; else the
     * library's value is kept and the reason is reported once an hour.
     */
    @JvmStatic
    fun choose(sensor: String?, libMgdlTenths: Int, now: Long): Int {
        if (sensor == null || libMgdlTenths <= 0) return libMgdlTenths
        return try {
            if (mode(sensor) != "ours") return libMgdlTenths
            val tc = Gs1Accuracy.peekTc(sensor, now) ?: return libMgdlTenths.also { fallback("noframe") }
            val ours = cloudEstimate(sensor, tc) ?: return libMgdlTenths.also { fallback("noparams") }
            val lib = libMgdlTenths / 10.0 / MGDL
            val jump = lastOursAt != 0L && now - lastOursAt < 3 * 60_000L && abs(ours - lastOurs) > 1.5
            when {
                ours < 2.2 || ours > 27.8 -> libMgdlTenths.also { fallback("range ours=%.2f".format(Locale.US, ours)) }
                abs(ours - lib) > maxOf(1.5, lib * 0.25) -> libMgdlTenths.also { fallback("far ours=%.2f lib=%.2f".format(Locale.US, ours, lib)) }
                jump -> libMgdlTenths.also { fallback("jump ours=%.2f last=%.2f".format(Locale.US, ours, lastOurs)) }
                // Low sugar is where a wrong value is dangerous: never show a higher value than the
                // library near a low, so a real low is never hidden (the lower of the two is shown).
                (lib < 4.5 || ours < 4.5) && lib < ours -> libMgdlTenths.also { lastOurs = ours; lastOursAt = now; fallback("low guard ours=%.2f lib=%.2f".format(Locale.US, ours, lib)) }
                else -> {
                    lastOurs = ours; lastOursAt = now
                    Math.round(ours * MGDL * 10).toInt()
                }
            }
        } catch (e: Throwable) { Log.stack(TAG, e); libMgdlTenths }
    }

    private var fallbackAt = 0L
    private fun fallback(why: String) {
        val now = System.currentTimeMillis()
        if (now - fallbackAt < 3_600_000L) return
        fallbackAt = now
        tk.glucodata.glucoluma.Reporter.event("gs1_fallback", why)
    }
}
