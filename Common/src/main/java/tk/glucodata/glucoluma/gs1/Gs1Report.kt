/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma.gs1

import android.content.Context
import tk.glucodata.Applic
import tk.glucodata.Log
import tk.glucodata.glucoluma.GlucoLumaLink
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends new lines of the GS1 double-check file (gs1_accuracy.csv) to GlucoLuma Cloud every few
 * hours, so the open formula can be tuned against the vendor library. The server keeps the lines
 * only for accounts enrolled in the test; for everyone else it answers enrolled=false and this
 * phone asks again in an hour (the owner tag may not have reached the server yet).
 */
object Gs1Report {
    private const val TAG = "Gs1Report"
    private const val URL_CALIB = "https://glucoluma.megakomp.com.ua/v1/calib"
    private const val EVERY_MS = 3_600_000L
    private const val NOT_ENROLLED_MS = 3_600_000L
    private const val MAX_BYTES = 1_500_000
    @Volatile private var busy = false

    private fun prefs(c: Context) = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE)

    @JvmStatic @JvmOverloads
    fun maybeSend(c: Context = Applic.app, soon: Boolean = false) {
        val p = prefs(c)
        val now = System.currentTimeMillis()
        if (soon) p.edit().putLong("gs1ReportNext", 0L).apply()   // a finger check goes out at once
        // A new module build tries at once instead of waiting out an old timer.
        val ver = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        if (p.getLong("gs1ReportVer", 0L) != ver) p.edit().putLong("gs1ReportVer", ver).putLong("gs1ReportNext", 0L).apply()
        // Hourly state report, so we can see from the server why nothing arrives.
        if (now - p.getLong("gs1StateAt", 0L) > 3_600_000L) {
            p.edit().putLong("gs1StateAt", now).apply()
            runCatching {
                val f = Gs1Accuracy.file(c)
                val lines = if (f.exists()) runCatching { f.bufferedReader().useLines { it.count() } }.getOrDefault(-1) else 0
                tk.glucodata.glucoluma.Reporter.event("gs1_state",
                    "on=${Gs1Accuracy.isOn(c)} file=${f.exists()} bytes=${if (f.exists()) f.length() else 0} lines=$lines " +
                    "sent=${p.getLong("gs1ReportOffset", 0L)} nextMin=${(p.getLong("gs1ReportNext", 0L) - now) / 60_000L} " +
                    "plain=${Gs1Accuracy.plainFrames} enc=${Gs1Accuracy.encryptedFrames} fit=${Gs1Accuracy.fitText(c)} " +
                    "srv=" + p.all.keys.filter { it.startsWith("gs1p_") }.joinToString(";") { k ->
                        val s = k.removePrefix("gs1p_"); val g = Gs1Params.get(s, c)
                        if (g == null) "$s none" else "$s ${g.mode} a=${g.a} b=${g.b} n=${g.n} ageMin=${(now - g.at) / 60_000L}"
                    }.ifEmpty { "none" })
            }
        }
        if (busy || now < p.getLong("gs1ReportNext", 0L)) return
        busy = true
        Thread {
            try { send(c) } catch (e: Throwable) { Log.stack(TAG, e); p.edit().putLong("gs1ReportNext", now + 3_600_000L).apply() }
            finally { busy = false }
        }.start()
    }

    private fun send(c: Context) {
        runCatching { sendFingers(c) }.onFailure { Log.stack(TAG, it) }
        val p = prefs(c)
        val f = Gs1Accuracy.file(c)
        if (!f.exists()) { tk.glucodata.glucoluma.Reporter.event("gs1_nofile", "on=" + Gs1Accuracy.isOn(c)); tk.glucodata.glucoluma.ConnLog.sendNoData("gs1 no file"); return }
        var offset = p.getLong("gs1ReportOffset", 0L)
        if (offset > f.length()) offset = 0L   // file was cleared
        if (f.length() - offset < 10) { p.edit().putLong("gs1ReportNext", System.currentTimeMillis() + EVERY_MS).apply(); return }
        val bytes = RandomAccessFile(f, "r").use { r ->
            r.seek(offset)
            val n = minOf(MAX_BYTES.toLong(), r.length() - offset).toInt()
            ByteArray(n).also { r.readFully(it) }
        }
        // Only whole lines.
        val end = bytes.lastIndexOf('\n'.code.toByte()) + 1
        if (end <= 0) return
        val conn = (URL(URL_CALIB).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 20_000; readTimeout = 30_000
            setRequestProperty("Content-Type", "text/csv; charset=utf-8")
            setRequestProperty("X-GL-Owner", GlucoLumaLink.ownerSecret(c))
        }
        conn.outputStream.use { it.write(bytes, 0, end) }
        val code = conn.responseCode
        val body = runCatching { (if (code < 400) conn.inputStream else conn.errorStream).bufferedReader().readText() }.getOrDefault("")
        conn.disconnect()
        val now = System.currentTimeMillis()
        when {
            code == 200 && body.replace(" ", "").contains("\"enrolled\":false") ->
                p.edit().putLong("gs1ReportNext", now + NOT_ENROLLED_MS).apply()
            code == 200 -> p.edit().putLong("gs1ReportOffset", offset + end)
                .putLong("gs1ReportNext", if (end >= MAX_BYTES - 1000) now + 60_000L else now + EVERY_MS).apply()
            else -> p.edit().putLong("gs1ReportNext", now + 3_600_000L).apply()
        }
        Log.i(TAG, "sent ${end}B code=$code")
        tk.glucodata.glucoluma.Reporter.event("gs1_upload", "code=$code bytes=$end answer=" + body.take(80))
    }

    /** Finger checks (gs1_finger.csv) to /v1/calib/finger; only the lines not sent yet. */
    private fun sendFingers(c: Context) {
        val p = prefs(c)
        val f = Gs1Accuracy.fingerFile(c)
        if (!f.exists()) return
        var offset = p.getLong("gs1FingerOffset", 0L)
        if (offset > f.length()) offset = 0L
        if (f.length() - offset < 10) return
        val bytes = RandomAccessFile(f, "r").use { r -> r.seek(offset); ByteArray((r.length() - offset).toInt().coerceAtMost(200_000)).also { r.readFully(it) } }
        val end = bytes.lastIndexOf('\n'.code.toByte()) + 1
        if (end <= 0) return
        val conn = (URL("$URL_CALIB/finger").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 20_000; readTimeout = 30_000
            setRequestProperty("Content-Type", "text/csv; charset=utf-8")
            setRequestProperty("X-GL-Owner", GlucoLumaLink.ownerSecret(c))
        }
        conn.outputStream.use { it.write(bytes, 0, end) }
        val code = conn.responseCode
        conn.disconnect()
        if (code == 200) p.edit().putLong("gs1FingerOffset", offset + end).apply()
        tk.glucodata.glucoluma.Reporter.event("gs1_finger_upload", "code=$code bytes=$end")
    }
}
