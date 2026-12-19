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

    /** Recent Bluetooth events for the diagnostics screen: "HH:mm:ss text". */
    private val events = ArrayDeque<String>()
    @JvmStatic fun event(text: String) {
        val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        synchronized(events) { events.addLast("$t $text"); while (events.size > 30) events.removeFirst() }
    }
    @JvmStatic fun timeline(): String = synchronized(events) { events.joinToString("\n") }

    private fun prefs(c: Context = Applic.app) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    @JvmStatic fun isOn(c: Context = Applic.app) = prefs(c).getBoolean(KEY_ON, true)
    @JvmStatic fun setOn(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_ON, on).apply()

    @JvmStatic fun file(c: Context = Applic.app): File = File(File(c.filesDir, "glucoluma").apply { mkdirs() }, "gs1_accuracy.csv")

    /** The open estimate without a finger-prick: temperature-corrected raw figure minus the rough gap. */
    fun openEstimate(r: Gs1Reading) = temperatureCorrectedMmol(r.rawMmol, r.temperatureC) - ROUGH_CALIBRATION_GAP_MMOL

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
            event("data ${list.size} rec, idx ${newest.index}, waiting ${newest.unreceivedCount}")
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
            val open = openEstimate(r)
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
