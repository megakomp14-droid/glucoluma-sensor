/*
 * GlucoLuma Sensor. Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** The family alarm chain on the GlucoLuma cloud: is a low alarm waiting for someone to confirm it? */
object Chain {
    data class State(val active: Boolean, val mgdl: Double, val urgent: Boolean, val step: Int)

    private fun session(c: Context) = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE).getString("session", null)

    /** Blocking. Null when signed out, offline or the server has no chain yet. */
    fun state(c: Context): State? {
        val token = session(c) ?: return null
        return runCatching {
            val conn = URL(GlucoLuma.SERVICE + "/v1/push/chain").openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 10_000; conn.readTimeout = 10_000
                conn.setRequestProperty("Authorization", "Bearer $token")
                if (conn.responseCode != 200) return null
                val v = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                State(v.optBoolean("active"), v.optDouble("mgdl", 0.0), v.optString("kind") == "urgent_low", v.optInt("step"))
            } finally { conn.disconnect() }
        }.getOrNull()
    }

    /** Blocking. Confirms the alarm for everyone; the other phones are told who saw it. */
    fun acknowledge(c: Context): Boolean {
        val token = session(c) ?: return false
        return runCatching {
            val conn = URL(GlucoLuma.SERVICE + "/v1/push/ack").openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "POST"; conn.doOutput = true
                conn.connectTimeout = 10_000; conn.readTimeout = 10_000
                conn.setRequestProperty("Authorization", "Bearer $token")
                conn.setRequestProperty("Content-Type", "application/json")
                val name = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE).getString("name", null) ?: Build.MODEL
                conn.outputStream.use { it.write(JSONObject().put("name", name).toString().toByteArray()) }
                conn.responseCode == 200
            } finally { conn.disconnect() }
        }.getOrDefault(false)
    }
}
