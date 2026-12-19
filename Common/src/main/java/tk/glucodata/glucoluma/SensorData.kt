/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Context
import tk.glucodata.Natives
import tk.glucodata.glucoluma.ui.GlucoseUnit
import tk.glucodata.glucoluma.ui.Reading
import java.net.HttpURLConnection
import java.net.URL

/**
 * Glucose for the GlucoLuma home screen.
 * The newest value comes straight from the Juggluco engine (works offline);
 * the 24-hour history comes from the user's GlucoLuma cloud when signed in.
 */
object SensorData {
    /** Unit chosen in the engine: 1 is mmol/L, 2 is mg/dL. */
    fun unit(): GlucoseUnit = runCatching { if (Natives.getunit() == 2) GlucoseUnit.MGDL else GlucoseUnit.MMOL }
        .getOrDefault(GlucoseUnit.MMOL)

    /** Latest reading from the sensor engine, converted to mg/dL. */
    fun latest(): Reading? {
        val g = runCatching { Natives.lastglucose() }.getOrNull() ?: return null
        val shown = g.value?.trim()?.replace(',', '.')?.toDoubleOrNull() ?: return null
        val mgdl = if (unit() == GlucoseUnit.MMOL || shown < 35) shown * 18.0182 else shown
        if (mgdl < 20 || mgdl > 600) return null
        val rate = g.rate
        val direction = when {
            rate.isNaN() -> ""
            rate >= 3 -> "DoubleUp"
            rate >= 2 -> "SingleUp"
            rate >= 1 -> "FortyFiveUp"
            rate <= -3 -> "DoubleDown"
            rate <= -2 -> "SingleDown"
            rate <= -1 -> "FortyFiveDown"
            else -> "Flat"
        }
        return Reading("local-${g.time}", g.time * 1000L, mgdl, direction)
    }

    /** Target range of the engine (in its unit) converted to mg/dL for the charts. */
    fun thresholds(): tk.glucodata.glucoluma.ui.Thresholds {
        val k = if (unit() == GlucoseUnit.MMOL) 18.0182 else 1.0
        val lo = runCatching { Natives.targetlow().toDouble() }.getOrDefault(0.0) * k
        val hi = runCatching { Natives.targethigh().toDouble() }.getOrDefault(0.0) * k
        return if (lo in 40.0..150.0 && hi in 100.0..400.0 && lo < hi) tk.glucodata.glucoluma.ui.Thresholds(lo, hi)
        else tk.glucodata.glucoluma.ui.Thresholds()
    }

    fun sensorName(): String? = runCatching { Natives.activeSensors()?.firstOrNull() }.getOrNull()

    /** True when a sensor is connected to the engine on this phone. */
    fun hasSensor(): Boolean = runCatching { !Natives.activeSensors().isNullOrEmpty() }.getOrDefault(false) ||
        tk.glucodata.glucoluma.companion.Companion.history(System.currentTimeMillis() - 30 * 60_000L).isNotEmpty()

    /**
     * Blocking: the last ~24 hours stored by the engine on this phone, read from its own
     * xDrip-compatible server on 127.0.0.1 (switched on, phone-only, when it is off).
     * The free sensor app shows only this phone's own data — never the cloud's.
     */
    fun localHistory(count: Int = 300): List<Reading> {
        runCatching {
            if (!Natives.getusexdripwebserver()) {
                Natives.setXdripServerLocal(true)
                Natives.setusexdripwebserver(true)
            }
        }
        val conn = URL("http://127.0.0.1:17580/sgv.json?count=$count").openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 3_000
            conn.readTimeout = 5_000
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode !in 200..299) return withCompanion(emptyList(), count)
            withCompanion(Reading.decodeArray(conn.inputStream.bufferedReader().use { it.readText() }).sortedBy { it.time }, count)
        } catch (e: Exception) {
            withCompanion(emptyList(), count)
        } finally {
            conn.disconnect()
        }
    }

    /** Adds companion-mode readings (from the sensor maker's app) where the engine has none. */
    private fun withCompanion(engine: List<Reading>, count: Int): List<Reading> {
        val since = System.currentTimeMillis() - count * 5L * 60_000L
        val comp = tk.glucodata.glucoluma.companion.Companion.history(since)
        if (comp.isEmpty()) return engine
        val times = engine.map { it.time }.sorted()
        fun near(t: Long): Boolean {
            var lo = 0; var hi = times.size - 1
            while (lo <= hi) { val m = (lo + hi) / 2; val d = times[m] - t; if (kotlin.math.abs(d) < 150_000) return true; if (d < 0) lo = m + 1 else hi = m - 1 }
            return false
        }
        return (engine + comp.filter { !near(it.time) }).sortedBy { it.time }
    }

    /** Blocking: the newest value that reached the cloud (only to check that uploads arrive). */
    fun cloudLatest(c: Context): Reading? = history(c, 1).lastOrNull()

    /** Blocking download of the latest readings from the GlucoLuma cloud. */
    fun history(c: Context, count: Int = 300): List<Reading> {
        val p = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE)
        val base = p.getString("readerUrl", null) ?: return emptyList()
        val token = p.getString("readerToken", null) ?: return emptyList()
        if (!base.startsWith("https://")) return emptyList()
        val conn = URL("$base/api/v1/entries/sgv.json?count=$count").openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode !in 200..299) return emptyList()
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            Reading.decodeArray(text)
        } catch (e: Exception) {
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    /** History plus the engine's newest value, sorted and without duplicates. */
    fun merge(history: List<Reading>, latest: Reading?): List<Reading> {
        if (latest == null) return history
        val last = history.lastOrNull()
        if (last != null && kotlin.math.abs(last.time - latest.time) < 90_000L) return history
        return (history + latest).sortedBy { it.time }
    }

}
