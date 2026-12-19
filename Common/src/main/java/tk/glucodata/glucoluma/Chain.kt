/*
 * GlucoLuma Sensor. Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Alarms to close ones (the cloud's /v1/emergency module: Telegram/SMS to family).
 * While a low episode is unconfirmed the family keep getting messages; "I see it"
 * here, or the button in Telegram, stops the repeats and tells everyone who saw it.
 */
object Chain {
    data class State(val active: Boolean, val enabled: Boolean)

    private fun session(c: Context) = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE).getString("session", null)

    /** Blocking. Null when signed out, offline or the server has no chain yet. */
    fun state(c: Context): State? {
        val token = session(c) ?: return null
        return runCatching {
            val conn = URL(GlucoLuma.SERVICE + "/v1/emergency").openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 10_000; conn.readTimeout = 10_000
                conn.setRequestProperty("Authorization", "Bearer $token")
                if (conn.responseCode != 200) return null
                val v = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                State(v.optBoolean("episodeActive"), v.optBoolean("enabled"))
            } finally { conn.disconnect() }
        }.getOrNull()
    }

    /** Blocking. Confirms the alarm for everyone; the other phones are told who saw it. */
    fun acknowledge(c: Context): Boolean {
        val token = session(c) ?: return false
        return runCatching {
            val conn = URL(GlucoLuma.SERVICE + "/v1/emergency/ack").openConnection() as HttpURLConnection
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
