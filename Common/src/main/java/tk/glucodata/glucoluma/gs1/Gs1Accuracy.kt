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
     * Self-tuning: for each sensor a straight line official ≈ a + b·tc is learned from the pairs
     * seen so far (only earlier pairs, so the CSV shows honest, forward-looking accuracy).
     * Below 120 pairs, or with an implausible line, the rough estimate is used. Records only —
     * nothing the user sees depends on it yet.
     */
    private const val MIN_PAIRS = 120
    private const val KEEP = 0.99984   // older pairs fade: half weight after about 3 days of minutes

    /** Learned line for one sensor: (a, b, pairs) or null while too few / implausible. */
    private fun line(p: android.content.SharedPreferences, s: String): Triple<Double, Double, Long>? {
        val n = p.getLong("gs1fit_n_$s", 0L)
        if (n < MIN_PAIRS) return null
        val sx = p.getFloat("gs1fit_sx_$s", 0f).toDouble(); val sy = p.getFloat("gs1fit_sy_$s", 0f).toDouble()
        val sxx = p.getFloat("gs1fit_sxx_$s", 0f).toDouble(); val sxy = p.getFloat("gs1fit_sxy_$s", 0f).toDouble()
        val w = (1 - Math.pow(KEEP, n.toDouble())) / (1 - KEEP)   // total weight of the faded pairs
        val den = w * sxx - sx * sx
        if (abs(den) < 1e-6) return null
        val b = (w * sxy - sx * sy) / den
        val a = (sy - b * sx) / w
        if (b !in 0.4..1.6 || a !in -6.0..6.0) return null
        return Triple(a, b, n)
    }

    /** The open figure: learned per-sensor line once there is enough data, else the rough estimate. */
    fun learnedEstimate(c: Context, sensor: String, r: Gs1Reading): Double {
        val l = line(prefs(c), sensor) ?: return openEstimate(r)
        return l.first + l.second * temperatureCorrectedMmol(r.rawMmol, r.temperatureC)
    }

    private fun learn(c: Context, sensor: String, tc: Double, official: Double) {
        val p = prefs(c)
        val e = p.edit()
        e.putLong("gs1fit_n_$sensor", p.getLong("gs1fit_n_$sensor", 0L) + 1)
        fun upd(k: String, v: Double) { e.putFloat(k, (p.getFloat(k, 0f) * KEEP + v).toFloat()) }
        upd("gs1fit_sx_$sensor", tc); upd("gs1fit_sy_$sensor", official)
        upd("gs1fit_sxx_$sensor", tc * tc); upd("gs1fit_sxy_$sensor", tc * official)
        e.apply()
    }

    private val lastTc = HashMap<String, Pair<Long, Double>>()

    /** The newest open figure: sensor, time (ms), mmol/L. Shown next to the official value on the home screen. */
    @Volatile @JvmStatic var latestOpen: Triple<String, Long, Double>? = null
        private set

    /**
     * The open figure over the last [sinceMs] from the double-check file, for the dashed line on the
     * home chart: (time ms, mmol/L), only for the sensor of the newest line. Reads just the file's tail.
     */
    @JvmStatic
    fun openHistory(c: Context, sinceMs: Long): List<Pair<Long, Double>> = runCatching {
        val f = file(c)
        if (!f.exists()) return emptyList()
        val tail = java.io.RandomAccessFile(f, "r").use { r ->
            val n = minOf(r.length(), 400_000L)
            r.seek(r.length() - n)
            ByteArray(n.toInt()).also { r.readFully(it) }
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val from = System.currentTimeMillis() - sinceMs
        val rows = String(tail).split('\n').drop(1).mapNotNull { l ->
            val x = l.split(',')
            if (x.size < 12) return@mapNotNull null
            val t = runCatching { fmt.parse(x[0])?.time }.getOrNull() ?: return@mapNotNull null
            val open = x[7].toDoubleOrNull() ?: return@mapNotNull null
            if (t < from || open < 1.0 || open > 30.0) null else Triple(x[1], t, open)
        }
        val sensor = rows.lastOrNull()?.first ?: return emptyList()
        rows.filter { it.first == sensor }.map { it.second to it.third }
    }.getOrDefault(emptyList())

    /**
     * Finger-prick calibration: a meter value taken within 5 minutes of a GS1 reading is the best
     * truth there is, so it counts like 10 library pairs in the per-sensor line. It only tunes
     * the open formula; the values shown are not changed.
     */
    @JvmStatic
    fun onFinger(c: Context, mgdl: Double, at: Long): Boolean {
        if (mgdl < 40 || mgdl > 450) return false
        val hit = synchronized(lastTc) { lastTc.entries.minByOrNull { abs(it.value.first - at) } } ?: return false
        if (abs(hit.value.first - at) > 5 * 60_000L) return false
        val finger = mgdl / MGDL
        repeat(10) { learn(c, hit.key, hit.value.second, finger) }
        tk.glucodata.glucoluma.Reporter.event("gs1_finger", String.format(Locale.US, "tc=%.2f finger=%.2f", hit.value.second, finger))
        return true
    }

    /** First run with self-tuning: learn from the pairs already in the file. */
    private fun seedOnce(c: Context) {
        val p = prefs(c)
        if (p.getBoolean("gs1fitSeeded", false)) return
        p.edit().putBoolean("gs1fitSeeded", true).apply()
        val f = file(c)
        if (!f.exists()) return
        f.bufferedReader().useLines { lines ->
            lines.drop(1).forEach { l ->
                val x = l.split(',')
                if (x.size >= 12) {
                    val tc = x[6].toDoubleOrNull(); val off = x[8].toDoubleOrNull()
                    if (tc != null && off != null && off > 1.0) learn(c, x[1], tc, off)
                }
            }
        }
    }

    /** Current learned lines for reports: "sensor a=… b=… n=…". */
    @JvmStatic fun fitText(c: Context = Applic.app): String = runCatching {
        val p = prefs(c)
        p.all.keys.filter { it.startsWith("gs1fit_n_") }.joinToString(";") { k ->
            val s = k.removePrefix("gs1fit_n_")
            val l = line(p, s)
            if (l == null) "$s learning n=${p.getLong(k, 0L)}"
            else String.format(Locale.US, "%s a=%.3f b=%.3f n=%d", s, l.first, l.second, l.third)
        }
    }.getOrDefault("")

    /** Every frame from a SIBIONICS sensor, before the vendor library sees it. */
    @JvmStatic
    fun onFrame(sensor: String?, frame: ByteArray?, now: Long) {
        if (frame == null || sensor == null) return
        try {
            if (!isOn()) return
            val list = parseGlucoseFrame(frame)
            if (list == null) {
                if (frame.size > 6) encryptedFrames++
                return
            }
            if (!isChecksumValid(frame)) return
            plainFrames++
            val newest = list.maxByOrNull { it.index } ?: return
            synchronized(pending) { pending[sensor] = Pending(newest, now) }
        } catch (e: Throwable) { Log.stack(TAG, e) }
    }

    /** The official value the vendor library produced (mg/dL × 10), right after the frame above. */
    @JvmStatic
    fun onOfficial(sensor: String?, mgdlTenths: Int, now: Long) {
        if (sensor == null || mgdlTenths <= 0) return
        try {
            if (!isOn()) return
            val p = synchronized(pending) { pending.remove(sensor) } ?: return
            if (now - p.at > 2 * 60_000L) return
            val official = mgdlTenths / 10.0 / MGDL
            val r = p.r
            val tc = temperatureCorrectedMmol(r.rawMmol, r.temperatureC)
            val open = runCatching { learnedEstimate(Applic.app, sensor, r) }.getOrDefault(openEstimate(r))
            synchronized(lastTc) { lastTc[sensor] = now to tc }
            latestOpen = Triple(sensor, now, open)
            runCatching { seedOnce(Applic.app) }
            runCatching { learn(Applic.app, sensor, tc, official) }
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
