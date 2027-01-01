/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Context
import org.json.JSONObject
import tk.glucodata.Applic
import tk.glucodata.Log
import tk.glucodata.Natives
import tk.glucodata.SensorBluetooth
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * One sensor, one phone. A sensor keeps talking to the phone it is connected to, so when it is
 * scanned on another phone of the same account, the new phone says so to the cloud
 * (/v1/sensor/claim) and the module on the old phone, at its next check, lets the sensor go.
 * The person only scans; nothing has to be done on the old phone.
 */
object Claim {
    private const val TAG = "Claim"
    private fun p(c: Context = Applic.app) = c.getSharedPreferences("glucoluma_claim", Context.MODE_PRIVATE)

    @JvmStatic fun device(): String {
        val p = p()
        return p.getString("device", null) ?: UUID.randomUUID().toString().also { p.edit().putString("device", it).apply() }
    }

    private fun auth(): Pair<String, String>? {
        val g = Applic.app.getSharedPreferences("glucoluma", Context.MODE_PRIVATE)
        val token = g.getString("readerToken", null) ?: return null
        return GlucoLuma.SERVICE to token
    }

    private fun call(method: String, path: String, body: JSONObject? = null): JSONObject? {
        val (base, token) = auth() ?: return null
        val c = URL(base + path).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = method
            c.connectTimeout = 15_000; c.readTimeout = 15_000
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Accept", "application/json")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            if (c.responseCode !in 200..299) { ConnLog.add("claim", "$method $path http=${c.responseCode}"); null }
            else JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } catch (t: Throwable) {
            null
        } finally { c.disconnect() }
    }

    private fun active(): List<String> = runCatching { Natives.activeSensors()?.filterNotNull()?.filter { it.isNotEmpty() } }.getOrNull() ?: emptyList()

    /** A sensor was just scanned or added on this phone: it is ours now. Off the main thread. */
    @JvmStatic fun claimNow(serial: String?) {
        if (serial.isNullOrEmpty()) return
        Applic.scheduler.execute { runCatching { post(serial) }.onFailure { Log.stack(TAG, it) } }
    }

    @JvmStatic fun claimAllNow() {
        Applic.scheduler.execute { runCatching { active().forEach { post(it) } }.onFailure { Log.stack(TAG, it) } }
    }

    private fun post(serial: String) {
        val r = call("POST", "/v1/sensor/claim", JSONObject().put("serial", serial).put("device", device())
            .put("model", android.os.Build.MODEL ?: "")) ?: return
        val at = r.optLong("at", System.currentTimeMillis())
        p().edit().putLong("mine_$serial", at).apply()
        ConnLog.add("claim", "$serial is ours at=$at")
        Reporter.event("sensor_claim", serial)
    }

    /**
     * From the watchdog, at most every 3 minutes: for each sensor on this phone ask who holds it.
     * Held by another phone that claimed it after us → let it go here. Nobody claimed it yet →
     * claim it, so a later scan on another phone can take it over.
     */
    @JvmStatic fun check() {
        val now = System.currentTimeMillis()
        val p = p()
        if (now - p.getLong("checkedAt", 0L) < 3 * 60_000L) return
        p.edit().putLong("checkedAt", now).apply()
        for (serial in active()) {
            val r = call("GET", "/v1/sensor/claim?serial=" + java.net.URLEncoder.encode(serial, "UTF-8")) ?: continue
            val holder = if (r.isNull("device")) null else r.optString("device")
            if (holder == null) {
                // Claim only a sensor that really works here (has data and a fresh value).
                val works = runCatching { Natives.getdataptr(serial) != 0L }.getOrDefault(false) &&
                    (SensorData.latest()?.time ?: 0L) > now - 15 * 60_000L
                if (works) post(serial)
                continue
            }
            if (holder == device()) continue
            val theirs = r.optLong("at", 0L)
            val mine = p.getLong("mine_$serial", 0L)
            if (theirs > mine) release(serial, r.optString("model"))
        }
    }

    private fun release(serial: String, model: String) {
        ConnLog.add("claim", "$serial taken by another phone ($model): let go")
        Reporter.event("sensor_released", "$serial to $model")
        runCatching {
            val ptr = Natives.str2sensorptr(serial)
            if (ptr != 0L) Natives.finishfromSensorptr(ptr)
        }
        runCatching { SensorBluetooth.sensorEnded(serial) }
        p().edit().remove("mine_$serial").apply()
        runCatching { tk.glucodata.GlucoLumaWatchdog.released(serial, model) }
    }
}
