/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP».
 *
 * This file is part of GlucoLuma Sensor, free software under the
 * GNU General Public License version 3 or (at your option) any later version.
 * See LICENSE.txt in the project root.
 */
package tk.glucodata.glucoluma

import android.app.Activity
import android.content.Context
import android.content.Intent
import org.json.JSONObject
import tk.glucodata.Natives
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Connects the sensor app to the user's GlucoLuma cloud account in one step. */
object GlucoLuma {
    const val SERVICE = "https://glucoluma.megakomp.com.ua"
    private const val PREFS = "glucoluma"

    data class Account(val email: String, val uploadUrl: String, val readerUrl: String, val readerToken: String, val session: String = "")

    class Failure(val code: String) : Exception(code)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun email(c: Context): String? = prefs(c).getString("email", null)
    fun isConfigured(c: Context) = email(c) != null
    private fun isSkipped(c: Context) = prefs(c).getBoolean("skipped", false)

    fun done(c: Context) = isConfigured(c) || isSkipped(c)

    fun skip(c: Context) { prefs(c).edit().putBoolean("skipped", true).apply() }

    /** Called from MainActivity.onCreate: shows the GlucoLuma first-run screen once. */
    @JvmStatic
    fun maybeStartSetup(activity: Activity) {
        // Without GlucoLuma on the phone: a friendly welcome once, no sign-in (that is in GlucoLuma).
        if (LiteMode.active(activity)) {
            if (!LiteMode.welcomed(activity)) activity.startActivity(Intent(activity, LiteWelcomeActivity::class.java))
            return
        }
        if (isConfigured(activity) || isSkipped(activity)) return
        activity.startActivity(Intent(activity, GlucoLumaSetupActivity::class.java))
    }

    @JvmStatic
    fun open(activity: Activity) {
        activity.startActivity(Intent(activity, GlucoLumaSetupActivity::class.java).putExtra("manual", true))
    }

    /** Language chosen on the first screen, or the phone's language. */
    fun language(): String {
        val chosen = runCatching {
            tk.glucodata.Applic.app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lang", null)
        }.getOrNull()
        if (chosen in setOf("ru", "uk", "en", "hi")) return chosen!!
        return when (Locale.getDefault().language) { "ru" -> "ru"; "uk" -> "uk"; "hi" -> "hi"; else -> "en" }
    }

    fun setLanguage(c: Context, lang: String) =
        prefs(c).edit().putString("lang", lang).apply()

    /** POST /v1/password/forgot — the server e-mails a reset link. Blocking. */
    fun forgotPassword(email: String): Boolean {
        val body = JSONObject().put("email", email.trim().lowercase())
            .put("language", language().let { if (it == "hi") "en" else it })
        val c = URL("$SERVICE/v1/password/forgot").openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "POST"; c.doOutput = true
            c.connectTimeout = 20_000; c.readTimeout = 20_000
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            c.responseCode in 200..299
        } catch (e: IOException) { false } finally { c.disconnect() }
    }

    /** POST /v1/auth. Blocking: call off the main thread. action is "login" or "register". */
    fun authenticate(action: String, email: String, password: String): Account {
        val body = JSONObject()
            .put("action", action)
            .put("email", email.trim().lowercase())
            .put("password", password)
            .put("plan", "monthly")
            .put("language", language().let { if (it == "hi") "en" else it })
        val c = URL("$SERVICE/v1/auth").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 20_000
            c.readTimeout = 20_000
            c.doOutput = true
            c.instanceFollowRedirects = false
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", "GlucoLuma-Sensor/1.0")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            val v = runCatching { JSONObject(text) }.getOrNull() ?: JSONObject()
            if (code !in 200..299) throw Failure(v.optString("error").ifBlank { if (code == 401) "invalid_credentials" else "server" })
            val upload = v.optJSONObject("juggluco")?.optString("url").orEmpty()
            if (!upload.startsWith("https://")) throw Failure("server")
            return Account(email.trim().lowercase(), upload, v.optString("nightscoutURL"), v.optString("readerToken"), v.optString("sessionToken"))
        } catch (e: IOException) {
            throw Failure("network")
        } finally {
            c.disconnect()
        }
    }

    /** Turns on Juggluco's Nightscout uploader with the personal GlucoLuma address. */
    fun apply(c: Context, account: Account) {
        Natives.setNightUploader(account.uploadUrl, "", true, false)
        Natives.wakeuploader()
        prefs(c).edit()
            .putString("email", account.email)
            .putString("uploadUrl", account.uploadUrl)
            .putString("readerUrl", account.readerUrl)
            .putString("readerToken", account.readerToken)
            .putString("session", account.session)
            .remove("skipped")
            .apply()
    }

    fun disconnect(c: Context) {
        Natives.setNightUploader("", "", false, false)
        val lang = prefs(c).getString("lang", null)
        prefs(c).edit().clear().apply { if (lang != null) putString("lang", lang) }.apply()
    }
}
