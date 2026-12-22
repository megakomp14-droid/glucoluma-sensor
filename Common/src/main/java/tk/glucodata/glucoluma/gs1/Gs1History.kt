/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma.gs1

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import tk.glucodata.Applic
import tk.glucodata.Log
import tk.glucodata.glucoluma.GlucoLumaLink
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/**
 * Mode "ours" only: the values the sensor hands over after a lost connection (several records in
 * one frame) are put into the cloud history with the open formula too, so the graph in GlucoLuma
 * is the same formula throughout. The live value is handled by [Gs1Params.choose]; here only the
 * older records of a frame. Values are queued and sent a few minutes later, when the uploader has
 * stored them; the server answers which minutes it could not find yet and those are tried again.
 * In any other mode nothing is queued or sent.
 */
object Gs1History {
    private const val TAG = "Gs1History"
    private const val URL_OURS = "https://glucoluma.megakomp.com.ua/v1/calib/ours"
    private const val MGDL = 18.0182
    private const val SETTLE_MS = 5 * 60_000L
    private const val KEEP_MS = 12 * 3_600_000L
    private const val TRIES = 4
    @Volatile private var busy = false
    private var sentAt = 0L

    private fun file(c: Context) = File(File(c.filesDir, "glucoluma").apply { mkdirs() }, "gs1_ours_queue.json")
    private fun prefs(c: Context) = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE)

    /** From Gs1Accuracy.onFrame with every record of a plain frame. */
    @JvmStatic
    fun onRecords(sensor: String, list: List<Gs1Reading>, now: Long) {
        try {
            if (list.size < 2 || Gs1Params.mode(sensor) != "ours") return
            val c = Applic.app
            val newest = list.maxOf { it.index }
            val lastIdx = prefs(c).getInt("gs1ours_idx_$sensor", -1)
            val add = ArrayList<Pair<Long, Double>>()
            var prev: Double? = null
            for (r in list.sortedBy { it.index }) {
                val tc = temperatureCorrectedMmol(r.rawMmol, r.temperatureC)
                val v = Gs1Params.cloudEstimate(sensor, tc) ?: return
                val jump = prev != null && abs(v - prev!!) > 1.5
                prev = v
                if (r.index == newest || r.index <= lastIdx) continue
                if (v < 2.2 || v > 27.8 || jump) continue
                val t = now - (newest - r.index) * 60_000L
                add += t to v * MGDL
            }
            prefs(c).edit().putInt("gs1ours_idx_$sensor", newest).apply()
            if (add.isEmpty()) return
            synchronized(this) {
                val q = load(c)
                for ((t, mg) in add) q.put(JSONObject().put("s", sensor).put("t", t).put("v", Math.round(mg)).put("n", 0))
                save(c, q)
            }
        } catch (e: Throwable) { Log.stack(TAG, e) }
    }

    private fun load(c: Context): JSONArray = runCatching { JSONArray(file(c).readText()) }.getOrDefault(JSONArray())
    private fun save(c: Context, a: JSONArray) { runCatching { file(c).writeText(a.toString()) } }

    /** Called with every reading; sends at most every 10 minutes. */
    @JvmStatic
    fun maybeSend(c: Context = Applic.app) {
        val now = System.currentTimeMillis()
        if (busy || now - sentAt < 10 * 60_000L || !file(c).exists()) return
        sentAt = now
        busy = true
        Thread {
            try { send(c) } catch (e: Throwable) { Log.stack(TAG, e) } finally { busy = false }
        }.start()
    }

    private fun send(c: Context) {
        val now = System.currentTimeMillis()
        val all = synchronized(this) { load(c) }
        val ready = HashMap<String, MutableList<JSONObject>>()
        val later = JSONArray()
        for (i in 0 until all.length()) {
            val o = all.getJSONObject(i)
            val t = o.optLong("t")
            when {
                now - t > KEEP_MS || o.optInt("n") >= TRIES -> {}
                now - t < SETTLE_MS -> later.put(o)
                else -> ready.getOrPut(o.optString("s")) { mutableListOf() } += o
            }
        }
        var matched = 0
        for ((sensor, items) in ready) {
            for (chunk in items.chunked(1000)) {
                val body = JSONObject().put("sensor", sensor).put("items", JSONArray().apply { chunk.forEach { put(JSONArray().put(it.getLong("t")).put(it.getLong("v"))) } })
                val conn = (URL(URL_OURS).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; doOutput = true; connectTimeout = 15_000; readTimeout = 30_000
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("X-GL-Owner", GlucoLumaLink.ownerSecret(c))
                }
                val ok = runCatching {
                    conn.outputStream.use { it.write(body.toString().toByteArray()) }
                    if (conn.responseCode != 200) null else JSONObject(conn.inputStream.bufferedReader().readText())
                }.getOrNull()
                conn.disconnect()
                if (ok == null) { chunk.forEach { later.put(it.put("n", it.optInt("n") + 1)) }; continue }
                if (ok.optString("mode") != "ours") continue      // mode switched off on the server: drop them
                matched += ok.optInt("matched")
                val miss = ok.optJSONArray("missing") ?: JSONArray()
                val missing = HashSet<Long>().apply { for (k in 0 until miss.length()) add(miss.optLong(k)) }
                chunk.filter { it.getLong("t") in missing }.forEach { later.put(it.put("n", it.optInt("n") + 1)) }
            }
        }
        synchronized(this) {
            // Records queued while we were sending stay too.
            val now2 = load(c)
            val seen = HashSet<String>().apply { for (i in 0 until all.length()) add(all.getJSONObject(i).let { it.optString("s") + it.optLong("t") }) }
            for (i in 0 until now2.length()) now2.getJSONObject(i).let { if ((it.optString("s") + it.optLong("t")) !in seen) later.put(it) }
            if (later.length() == 0) file(c).delete() else save(c, later)
        }
        if (matched > 0) tk.glucodata.glucoluma.Reporter.event("gs1_history", "matched=$matched left=${later.length()}")
    }
}
