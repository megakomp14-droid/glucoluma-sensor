/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Problem reports to GlucoLuma Cloud: crashes (sent at the next start) and problems such as a
 * failed link or an unreadable code. No account, e-mail or glucose values — only the app, version,
 * phone model, Android version, a random install id, the kind of problem and a short text.
 */
object Reporter {
    private const val URL_REPORT = "https://glucoluma.megakomp.com.ua/v1/report"
    private const val PREFS = "reporter"
    private const val SAME_KIND_GAP_MS = 60 * 60_000L
    private lateinit var app: Context
    private var appName = "app"

    private fun crashFile() = File(app.filesDir, "crash_report.json")

    @JvmStatic
    fun install(c: Context, name: String) {
        app = c.applicationContext; appName = name
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { crashFile().writeText(body("crash", "${e.javaClass.name}: ${e.message}", stack(e)).toString()) }
            previous?.uncaughtException(t, e)
        }
        // A crash from the last run.
        Thread {
            runCatching {
                val f = crashFile()
                if (f.exists()) { if (post(f.readText())) f.delete() }
            }
        }.start()
    }

    /** A problem worth knowing about; the same kind at most once an hour per phone. */
    @JvmStatic
    fun event(kind: String, message: String = "") {
        if (!::app.isInitialized) return
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - p.getLong("k_$kind", 0L) < SAME_KIND_GAP_MS) {
            // Not sent now, but counted: the next report of this kind says how many were skipped.
            p.edit().putInt("c_$kind", p.getInt("c_$kind", 0) + 1).apply()
            return
        }
        val skipped = p.getInt("c_$kind", 0)
        p.edit().putLong("k_$kind", now).putInt("c_$kind", 0).apply()
        val text = if (skipped > 0) "$message (+$skipped more in the last hour)" else message
        Thread { runCatching { post(body(kind, text, "").toString()) } }.start()
    }

    private fun stack(e: Throwable) = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString().take(8000)

    private fun installId(): String {
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getString("install", null) ?: UUID.randomUUID().toString().also { p.edit().putString("install", it).apply() }
    }

    @Suppress("DEPRECATION")
    private fun body(kind: String, message: String, stack: String) = JSONObject()
        .put("app", appName)
        .put("version", runCatching { app.packageManager.getPackageInfo(app.packageName, 0).let { "${it.versionName} (${it.versionCode}) " + java.text.SimpleDateFormat("MMdd-HHmm", java.util.Locale.US).format(java.util.Date(it.lastUpdateTime)) } }.getOrDefault("?"))
        .put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
        .put("android", Build.VERSION.RELEASE)
        .put("install", installId())
        .put("kind", kind).put("message", message.take(1000)).put("stack", stack)

    private fun post(json: String): Boolean {
        val conn = (URL(URL_REPORT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 15_000; readTimeout = 15_000
            setRequestProperty("Content-Type", "application/json")
        }
        return try { conn.outputStream.use { it.write(json.toByteArray()) }; conn.responseCode in 200..299 } finally { conn.disconnect() }
    }
}
