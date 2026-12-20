/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma.companion

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import tk.glucodata.Applic
import tk.glucodata.GlucoLumaExternal
import tk.glucodata.Log
import tk.glucodata.glucoluma.SensorData
import tk.glucodata.glucoluma.ui.Reading
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Companion mode, like xDrip+: glucose is read from the notification of the sensor maker's own app
 * (Medtronic, Eversense, Dexcom, Ottai, Syai, Sinocare, CareSens, AiDEX, Medtrum, Yuwell, …).
 */
object Companion {
    private const val TAG = "Companion"
    private const val PREFS = "glucoluma"

    /** Known makers by package prefix. Any other app can be added by the user. */
    val KNOWN = linkedMapOf(
        "com.medtronic" to "Medtronic (Simplera, Guardian, MiniMed)",
        "com.senseonics" to "Eversense",
        "com.dexcom" to "Dexcom (G6, G7, ONE, Stelo)",
        "com.ottai" to "Ottai",
        "com.syai" to "Syai",
        "com.sinocare" to "Sinocare / iCan",
        "com.isens" to "CareSens Air",
        "com.microtech" to "AiDEX / LinX",
        "com.medtrum" to "Medtrum Nano",
        "com.yuwell" to "Yuwell Anytime",
        "com.sisensing" to "SIBIONICS",
        "com.freestylelibre" to "FreeStyle Libre",
        "com.abbott" to "Abbott",
        "com.roche" to "Accu-Chek SmartGuide",
        "com.camdiab" to "CamAPS FX",
        "com.insulet" to "Omnipod",
        "com.tandemdiabetes" to "Tandem",
        "com.ypsomed" to "mylife",
    )

    private fun prefs(c: Context = Applic.app) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    @JvmStatic fun isOn(c: Context = Applic.app) = prefs(c).getBoolean("companionOn", true)
    @JvmStatic fun setOn(c: Context, on: Boolean) = prefs(c).edit().putBoolean("companionOn", on).apply()

    fun extraApps(c: Context = Applic.app): Set<String> = prefs(c).getStringSet("companionApps", emptySet()) ?: emptySet()
    fun setExtra(c: Context, pkg: String, on: Boolean) {
        val s = extraApps(c).toMutableSet(); if (on) s.add(pkg) else s.remove(pkg)
        prefs(c).edit().putStringSet("companionApps", s).apply()
    }

    fun knownName(pkg: String): String? = KNOWN.entries.firstOrNull { pkg.startsWith(it.key) }?.value
    fun accepts(c: Context, pkg: String) = knownName(pkg) != null || pkg in extraApps(c)

    fun hasAccess(c: Context): Boolean {
        val flat = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(c, CompanionListener::class.java).flattenToString()
        return flat.split(':').any { it.equals(me, true) || it.startsWith(c.packageName + "/") }
    }

    /** Packages that posted notifications recently (for "add another app"). */
    val recentPackages = LinkedHashMap<String, Long>()

    @Volatile var lastValue: Double = 0.0; private set
    @Volatile var lastTime: Long = 0L; private set
    @Volatile var lastSource: String = ""; private set

    // ---------- storage ----------
    private class Db(c: Context) : SQLiteOpenHelper(c, "glucoluma_companion.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE readings(time INTEGER PRIMARY KEY, mgdl REAL NOT NULL, source TEXT, sent INTEGER NOT NULL DEFAULT 0)")
        }
        override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}
    }
    private val db by lazy { Db(Applic.app) }

    /** A glucose value found in another app's notification. */
    fun onValue(pkg: String, mgdl: Double, now: Long) {
        try {
            if (!isOn()) return
            if (now - lastTime < 50_000 && kotlin.math.abs(mgdl - lastValue) < 0.5) return
            val w = db.writableDatabase
            // rate from the value about 5 minutes earlier, mg/dL per minute
            var rate = Float.NaN
            w.rawQuery("SELECT time,mgdl FROM readings WHERE time BETWEEN ? AND ? ORDER BY time DESC LIMIT 1",
                arrayOf((now - 16 * 60_000L).toString(), (now - 3 * 60_000L).toString())).use { cur ->
                if (cur.moveToFirst()) rate = ((mgdl - cur.getDouble(1)) / ((now - cur.getLong(0)) / 60_000.0)).toFloat()
            }
            w.insertWithOnConflict("readings", null, ContentValues().apply {
                put("time", now); put("mgdl", mgdl); put("source", pkg); put("sent", 0)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            w.delete("readings", "time < ?", arrayOf((now - 90L * 86_400_000L).toString()))
            lastValue = mgdl; lastTime = now; lastSource = pkg
            // The engine's own sensor wins: only raise alarms here when it has nothing fresh.
            val engine = SensorData.latest()
            if (engine == null || now - engine.time > 10 * 60_000L)
                GlucoLumaExternal.glucose(knownName(pkg) ?: pkg, mgdl.toFloat(), rate, now)
            upload()
        } catch (e: Throwable) { Log.stack(TAG, e) }
    }

    /** A value from a sensor GlucoLuma reads itself outside the engine (Dexcom G6 direct). */
    @JvmStatic
    fun onDirect(source: String, mgdl: Double, time: Long, rate: Float) {
        try {
            val w = db.writableDatabase
            w.insertWithOnConflict("readings", null, ContentValues().apply {
                put("time", time); put("mgdl", mgdl); put("source", source); put("sent", 0)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            lastValue = mgdl; lastTime = time; lastSource = source
            val engine = SensorData.latest()
            if (engine == null || time - engine.time > 10 * 60_000L)
                GlucoLumaExternal.glucose(source, mgdl.toFloat(), rate, time)
            upload()
        } catch (e: Throwable) { Log.stack(TAG, e) }
    }

    fun history(sinceMs: Long): List<Reading> = runCatching {
        val out = ArrayList<Reading>()
        db.readableDatabase.rawQuery("SELECT time,mgdl FROM readings WHERE time >= ? ORDER BY time", arrayOf(sinceMs.toString())).use { c ->
            while (c.moveToNext()) out.add(Reading("comp-${c.getLong(0)}", c.getLong(0), c.getDouble(1), ""))
        }
        out
    }.getOrDefault(emptyList())

    // ---------- upload to the GlucoLuma cloud (same address the engine uses) ----------
    @Volatile private var uploading = false
    private fun upload() {
        val url = prefs().getString("uploadUrl", null) ?: return
        if (uploading) return
        uploading = true
        Thread {
            try {
                val rows = ArrayList<Pair<Long, Double>>()
                db.readableDatabase.rawQuery("SELECT time,mgdl FROM readings WHERE sent=0 ORDER BY time LIMIT 200", null).use { c ->
                    while (c.moveToNext()) rows.add(c.getLong(0) to c.getDouble(1))
                }
                if (rows.isEmpty()) return@Thread
                val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                val arr = JSONArray()
                rows.forEach { (t, v) ->
                    arr.put(JSONObject().put("type", "sgv").put("sgv", Math.round(v)).put("date", t)
                        .put("dateString", iso.format(Date(t))).put("device", "GlucoLuma companion").put("glOwner", tk.glucodata.glucoluma.GlucoLumaLink.ownerTag()))
                }
                val conn = URL(url.trimEnd('/') + "/api/v1/entries").openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"; conn.doOutput = true
                    conn.connectTimeout = 15_000; conn.readTimeout = 15_000
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(arr.toString().toByteArray()) }
                    if (conn.responseCode in 200..299) {
                        val w = db.writableDatabase
                        rows.forEach { (t, _) -> w.execSQL("UPDATE readings SET sent=1 WHERE time=?", arrayOf(t)) }
                    }
                } finally { conn.disconnect() }
            } catch (e: Throwable) {
                Log.stack(TAG, e)
            } finally { uploading = false }
        }.start()
    }
}
