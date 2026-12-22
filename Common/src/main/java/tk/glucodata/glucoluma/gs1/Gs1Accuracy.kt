/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma.gs1

import android.content.Context
import tk.glucodata.Applic
import tk.glucodata.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Double check for SIBIONICS GS1: every official value (vendor library) is paired with the
 * open figure computed from the same sensor record and written to a CSV file.
 * Nothing here changes what the user sees; it only records.
 */
object Gs1Accuracy {
    private const val TAG = "Gs1Accuracy"
    private const val PREFS = "glucoluma"
    private const val KEY_ON = "gs1Dual"
    private const val MGDL = 18.0182
    const val HEADER = "time,sensor,index,temperature_c,electric_raw,raw_mmol,temp_corrected_mmol,open_mmol,official_mmol,diff_mmol,diff_percent,status"

    private class Pending(val r: Gs1Reading, val at: Long)
    private val pending = HashMap<String, Pending>()
    @Volatile var encryptedFrames = 0; private set
    @Volatile var plainFrames = 0; private set

    private fun prefs(c: Context = Applic.app) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    @JvmStatic fun isOn(c: Context = Applic.app) = prefs(c).getBoolean(KEY_ON, true)
    @JvmStatic fun setOn(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_ON, on).apply()

    @JvmStatic fun file(c: Context = Applic.app): File = File(File(c.filesDir, "glucoluma").apply { mkdirs() }, "gs1_accuracy.csv")

    /** The open estimate without a finger-prick: temperature-corrected raw figure minus the rough gap. */
    fun openEstimate(r: Gs1Reading) = temperatureCorrectedMmol(r.rawMmol, r.temperatureC) - ROUGH_CALIBRATION_GAP_MMOL

    /**
     * The open figure: a + b × temperature-corrected raw, with a and b from GlucoLuma Cloud
     * (worked out there from all pairs). Before the cloud has answered, the rough estimate.
     * Since 2026-12-22 nothing is fitted on the phone any more.
     */
    fun learnedEstimate(c: Context, sensor: String, r: Gs1Reading): Double {
        val tc = temperatureCorrectedMmol(r.rawMmol, r.temperatureC)
        return Gs1Params.cloudEstimate(sensor, tc) ?: openEstimate(r)
    }

    /** Temperature-corrected figure of the frame that is waiting for its library value, if fresh. */
    @JvmStatic
    fun peekTc(sensor: String, now: Long): Double? {
        val p = synchronized(pending) { pending[sensor] } ?: return null
        if (now - p.at > 2 * 60_000L) return null
        return temperatureCorrectedMmol(p.r.rawMmol, p.r.temperatureC)
    }

    private class Last(val at: Long, val tc: Double, val official: Double, val open: Double)
    private val lastTc = HashMap<String, Last>()

    @JvmStatic fun fingerFile(c: Context = Applic.app): File = File(File(c.filesDir, "glucoluma").apply { mkdirs() }, "gs1_finger.csv")
    const val FINGER_HEADER = "time_ms,sensor,finger_mmol,temp_corrected_mmol,official_mmol,open_mmol,gap_s"

    /**
     * Finger-prick check: a meter value taken within 5 minutes of a GS1 reading is the best truth
     * there is. It is kept with that reading's figures and sent to GlucoLuma Cloud, which weighs it
     * when it works out the formula. The values shown are not changed.
     */
    @JvmStatic
    fun onFinger(c: Context, mgdl: Double, at: Long): Boolean {
        if (mgdl < 40 || mgdl > 450) return false
        val hit = synchronized(lastTc) { lastTc.entries.minByOrNull { abs(it.value.at - at) } } ?: return false
        val gap = abs(hit.value.at - at)
        if (gap > 5 * 60_000L) return false
        val finger = mgdl / MGDL
        val l = hit.value
        val f = fingerFile(c)
        synchronized(this) {
            if (!f.exists() || f.length() == 0L) f.writeText(FINGER_HEADER + "\n")
            f.appendText(String.format(Locale.US, "%d,%s,%.2f,%.2f,%.2f,%.2f,%d\n", at, hit.key, finger, l.tc, l.official, l.open, gap / 1000))
        }
        tk.glucodata.glucoluma.Reporter.event("gs1_finger", String.format(Locale.US, "finger=%.2f library=%.2f ours=%.2f", finger, l.official, l.open))
        Gs1Report.maybeSend(c, soon = true)
        return true
    }

    /** For reports: the numbers this phone got from the cloud. */
    @JvmStatic fun fitText(c: Context = Applic.app): String = runCatching {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.keys.filter { it.startsWith("gs1p_") }.joinToString(";") { k ->
            val s = k.removePrefix("gs1p_"); val g = Gs1Params.get(s, c)
            if (g?.a == null) "$s cloud-none" else String.format(Locale.US, "%s cloud a=%.3f b=%.3f n=%d", s, g.a, g.b, g.n)
        }
    }.getOrDefault("")

    /** Every frame from a SIBIONICS sensor, before the vendor library sees it. */
    @JvmStatic
    fun onFrame(sensor: String?, frame: ByteArray?, now: Long) {
        if (frame == null || sensor == null) return
        try {
            if (!isOn()) return
            if (Gs1Params.mode(sensor) == "library") return
            val list = parseGlucoseFrame(frame)
            if (list == null) {
                if (frame.size > 6) encryptedFrames++
                return
            }
            if (!isChecksumValid(frame)) return
            plainFrames++
            runCatching { Gs1History.onRecords(sensor, list, now) }
            val newest = list.maxByOrNull { it.index } ?: return
            synchronized(pending) { pending[sensor] = Pending(newest, now) }
        } catch (e: Throwable) { Log.stack(TAG, e) }
    }

    /** The official value the vendor library produced (mg/dL × 10), right after the frame above. */
    @JvmStatic
    fun onOfficial(sensor: String?, mgdlTenths: Int, now: Long) {
        if (sensor == null || mgdlTenths <= 0) return
        try {
            Gs1Params.maybeFetch(sensor)
            Gs1History.maybeSend()
            if (!isOn()) return
            val p = synchronized(pending) { pending.remove(sensor) } ?: return
            if (now - p.at > 2 * 60_000L) return
            val official = mgdlTenths / 10.0 / MGDL
            val r = p.r
            val tc = temperatureCorrectedMmol(r.rawMmol, r.temperatureC)
            val open = runCatching { learnedEstimate(Applic.app, sensor, r) }.getOrDefault(openEstimate(r))
            synchronized(lastTc) { lastTc[sensor] = Last(now, tc, official, open) }
            val diff = open - official
            val f = file()
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now))
            val line = String.format(Locale.US, "%s,%s,%d,%.1f,%d,%.1f,%.2f,%.2f,%.2f,%.2f,%.1f,%d\n",
                time, sensor, r.index, r.temperatureC, r.electricalRaw, r.rawMmol, tc, open, official, diff,
                if (official > 0) diff / official * 100 else 0.0, r.status)
            synchronized(this) {
                if (!f.exists() || f.length() == 0L) f.writeText(HEADER + "\n")
                f.appendText(line)
            }
            Gs1Report.maybeSend()
        } catch (e: Throwable) { Log.stack(TAG, e) }
    }

    class Row(val time: String, val official: Double, val open: Double, val raw: Double, val temp: Double)

    class Summary(
        val n: Int, val mard: Double, val meanDiff: Double, val within15: Double,
        val rawMeanGap: Double, val last: List<Row>, val first: String?, val lastTime: String?,
    )

    /** Reads the file and works out how close the open figure is. */
    @JvmStatic
    fun summary(c: Context = Applic.app): Summary? {
        val f = file(c)
        if (!f.exists()) return null
        val rows = f.readLines().drop(1).mapNotNull { l ->
            val p = l.split(',')
            if (p.size < 12) null else runCatching { Row(p[0], p[8].toDouble(), p[7].toDouble(), p[5].toDouble(), p[3].toDouble()) }.getOrNull()
        }.filter { it.official > 1.0 }
        if (rows.isEmpty()) return null
        val mard = rows.map { abs(it.open - it.official) / it.official * 100 }.average()
        val mean = rows.map { it.open - it.official }.average()
        // 15/15 rule: within ±0.83 mmol/L (15 mg/dL) below 5.55 mmol/L, otherwise within ±15 %.
        val ok = rows.count { if (it.official < 5.55) abs(it.open - it.official) <= 0.83 else abs(it.open - it.official) / it.official <= 0.15 }
        val gap = rows.map { it.raw - it.official }.average()
        return Summary(rows.size, mard, mean, ok * 100.0 / rows.size, gap, rows.takeLast(12).reversed(), rows.first().time, rows.last().time)
    }

    @JvmStatic fun clear(c: Context) { runCatching { file(c).delete() } }
}
