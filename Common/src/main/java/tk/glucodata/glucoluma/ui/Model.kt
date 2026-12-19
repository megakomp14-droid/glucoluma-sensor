/* GlucoLuma Sensor UI. Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later. */
package tk.glucodata.glucoluma.ui

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One glucose reading in mg/dL, as stored in the Nightscout-compatible cloud. */
data class Reading(
    val id: String,
    val time: Long,
    val mgdl: Double,
    val direction: String,
) {
    val arrow: String
        get() = when (direction) {
            "DoubleUp" -> "↑↑"
            "SingleUp" -> "↑"
            "FortyFiveUp" -> "↗"
            "Flat" -> "→"
            "FortyFiveDown" -> "↘"
            "SingleDown" -> "↓"
            "DoubleDown" -> "↓↓"
            else -> ""
        }

    /** Rotation of a right-pointing arrow, matching the iPhone ring. */
    val arrowDegrees: Float
        get() = when (direction) {
            "DoubleUp", "SingleUp" -> -90f
            "FortyFiveUp" -> -45f
            "FortyFiveDown" -> 45f
            "SingleDown", "DoubleDown" -> 90f
            else -> 0f
        }

    companion object {
        fun decode(raw: JSONObject, now: Long = System.currentTimeMillis()): Reading? {
            val type = raw.optString("type", "sgv")
            if (type.isNotEmpty() && type != "sgv") return null
            val sgv = raw.optDouble("sgv", Double.NaN)
            if (sgv.isNaN() || sgv < 20 || sgv > 600) return null
            val date = raw.optDouble("date", Double.NaN).takeIf { !it.isNaN() }?.toLong() ?: return null
            if (date > now + 120_000) return null
            return Reading(
                id = raw.optString("_id", date.toString()),
                time = date,
                mgdl = sgv,
                direction = raw.optString("direction", ""),
            )
        }

        fun decodeArray(text: String): List<Reading> {
            val array = JSONArray(text)
            val now = System.currentTimeMillis()
            return (0 until array.length())
                .mapNotNull { array.optJSONObject(it)?.let { o -> decode(o, now) } }
                .distinctBy { it.time }
                .sortedBy { it.time }
        }
    }
}

enum class GlucoseUnit(val key: String) {
    MMOL("mmol"), MGDL("mgdl");

    fun value(mgdl: Double): Double = if (this == MMOL) mgdl / 18.0182 else mgdl

    fun format(mgdl: Double): String = if (this == MMOL) {
        val v = (value(mgdl) * 10).roundToInt() / 10.0
        String.format(java.util.Locale.US, "%.1f", v)
    } else {
        mgdl.roundToInt().toString()
    }

    fun formatDelta(deltaMgdl: Double): String {
        val sign = if (deltaMgdl > 0) "+" else if (deltaMgdl < 0) "−" else "±"
        val a = abs(deltaMgdl)
        val body = if (this == MMOL) String.format(java.util.Locale.US, "%.1f", a / 18.0182) else a.roundToInt().toString()
        return sign + body
    }

    fun toMgdl(value: Double): Double = if (this == MMOL) value * 18.0182 else value

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: MMOL
    }
}

enum class Zone { VERY_LOW, LOW, IN_RANGE, HIGH, VERY_HIGH }

data class Thresholds(val low: Double = 70.0, val high: Double = 180.0) {
    fun zone(mgdl: Double): Zone = when {
        mgdl < 54 -> Zone.VERY_LOW
        mgdl < low -> Zone.LOW
        mgdl > 250 && mgdl > high -> Zone.VERY_HIGH
        mgdl > high -> Zone.HIGH
        else -> Zone.IN_RANGE
    }
}

data class Stats(
    val count: Int,
    val average: Double,
    val min: Double,
    val max: Double,
    val inRange: Double,
    val low: Double,
    val high: Double,
    val cv: Double,
    val gmi: Double,
)

object Analysis {
    fun stats(readings: List<Reading>, t: Thresholds): Stats? {
        if (readings.isEmpty()) return null
        val values = readings.map { it.mgdl }
        val n = values.size.toDouble()
        val avg = values.average()
        val sd = sqrt(values.sumOf { (it - avg) * (it - avg) } / n)
        return Stats(
            count = values.size,
            average = avg,
            min = values.min(),
            max = values.max(),
            inRange = values.count { it >= t.low && it <= t.high } / n,
            low = values.count { it < t.low } / n,
            high = values.count { it > t.high } / n,
            cv = if (avg > 0) sd / avg else 0.0,
            // Glucose Management Indicator (Bergenstal 2018), shown as an estimate only.
            gmi = 3.31 + 0.02392 * avg,
        )
    }

    /** Change over the last ~15 minutes, or null when there is no comparable reading. */
    fun delta15(readings: List<Reading>): Double? {
        val last = readings.lastOrNull() ?: return null
        val earlier = readings.lastOrNull { last.time - it.time in 12 * 60_000L..20 * 60_000L } ?: return null
        return last.mgdl - earlier.mgdl
    }

    /** Linear trend of the last 30 minutes projected 20 minutes ahead. Not a medical forecast. */
    fun forecast20(readings: List<Reading>): Double? {
        val last = readings.lastOrNull() ?: return null
        val window = readings.filter { last.time - it.time <= 30 * 60_000L }
        if (window.size < 3) return null
        val t0 = window.first().time
        val xs = window.map { (it.time - t0) / 60_000.0 }
        val ys = window.map { it.mgdl }
        val mx = xs.average(); val my = ys.average()
        val den = xs.sumOf { (it - mx) * (it - mx) }
        if (den == 0.0) return null
        val slope = xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / den
        val minutesAhead = (last.time - t0) / 60_000.0 + 20
        return (my + slope * (minutesAhead - mx)).coerceIn(40.0, 400.0)
    }

    fun isStale(reading: Reading?, now: Long = System.currentTimeMillis()): Boolean =
        reading == null || now - reading.time > 15 * 60_000L
}
