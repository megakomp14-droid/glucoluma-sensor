/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import java.io.File
import java.util.zip.ZipFile

/**
 * GlucoLuma Sensor ships no SIBIONICS algorithm libraries. For SIBIONICS sensors the
 * person can copy them, on their own phone, from an app they already installed that
 * contains them. The engine then loads them from files/silibs (see sibionics/start.cpp).
 */
object SiLibs {
    /** Apps that may contain the libraries, in order of preference. */
    val sources = listOf("tk.glucodata", "com.sisensing.sijoy")

    private val wanted = Regex("^(libnative-[A-Za-z0-9_.-]+|libCALCULATION|libdata-handle-lib|libc\\+\\+_shared)\\.so$")

    /** After a reinstall the copied libraries are gone; copy them again in the background. */
    @JvmStatic fun autoImport(c: Context) {
        if (tk.glucodata.BuildConfig.PLAY_STORE) return
        Thread { runCatching { if (installed(c).isEmpty() && availableSources(c).isNotEmpty()) import(c) } }.start()
    }

    fun dir(c: Context) = File(c.filesDir, "silibs")

    // ---- Without the person doing anything: libraries missing on a new phone ----
    private fun sp(c: Context) = c.getSharedPreferences("glucoluma_silibs", Context.MODE_PRIVATE)

    /** The last SIBIONICS code scanned here, so the sensor can be set up again by itself. */
    @JvmStatic fun rememberCode(c: Context, code: String?) { if (!code.isNullOrEmpty()) sp(c).edit().putString("code", code).remove("subtype").apply() }
    @JvmStatic fun rememberSubtype(c: Context, subtype: Int) { sp(c).edit().putInt("subtype", subtype).apply() }

    private var readdDone = false
    private var missingNotedAt = 0L

    /**
     * Called by the watchdog while a sensor gives no value. Returns a short word for the diary.
     * - libraries missing and Juggluco / SIBIONICS app on the phone: copy them, restart the module;
     * - missing and no such app: one notice (every 30 min) with a button to install Juggluco;
     * - present but a sensor has no data (it was scanned before the libraries came): set it up
     *   again from the remembered code.
     */
    @JvmStatic fun heal(c: Context, broken: List<String>, notify: (String, android.content.Intent?) -> Unit): String {
        // The Google Play edition uses no SIBIONICS vendor libraries at all.
        if (tk.glucodata.BuildConfig.PLAY_STORE) return "play edition: no vendor libraries"
        if (installed(c).isEmpty()) {
            if (availableSources(c).isNotEmpty()) {
                val n = runCatching { import(c) }.getOrDefault(0)
                if (n > 0) { ConnLog.add("silibs", "copied $n, restarting"); Reporter.event("silibs_copied", "n=$n"); restartSoon(c) }
                return "libs copied=$n"
            }
            val now = System.currentTimeMillis()
            if (now - missingNotedAt >= 30 * 60_000L) {
                missingNotedAt = now
                Reporter.event("silibs_missing")
                val ru = java.util.Locale.getDefault().language in setOf("ru", "uk", "be", "kk")
                val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=tk.glucodata"))
                notify(if (ru) "Для датчика SIBIONICS на этом телефоне нужна бесплатная программа Juggluco. Нажмите, чтобы установить — открывать её не нужно, дальше всё подключится само."
                       else "A SIBIONICS sensor needs the free Juggluco app on this phone. Tap to install it — no need to open it, the rest connects by itself.", i)
            }
            return "libs missing"
        }
        // Libraries present but a SIBIONICS sensor still has no data: the engine tried to load them
        // before they were copied (it loads them once per process). Restart the module once for
        // this set of libraries; after that the sensor is set up again below.
        if (broken.isNotEmpty()) {
            val stamp = dir(c).listFiles()?.maxOfOrNull { it.lastModified() } ?: 0L
            val err = runCatching { tk.glucodata.Natives.siLibError() }.getOrNull().orEmpty().trim()
            if (sp(c).getLong("restartedFor", 0L) != stamp) {
                sp(c).edit().putLong("restartedFor", stamp).apply()
                ConnLog.add("silibs", "present but sensor has no data, restarting once" + (if (err.isNotEmpty()) " err=" + err.take(200) else ""))
                Reporter.event("silibs_restart", err.take(300))
                restartSoon(c)
                return "libs ok, restart"
            }
            if (err.isNotEmpty()) ConnLog.add("silibs", "load error: " + err.take(300))
        }
        if (broken.isEmpty() || readdDone) return "libs ok"
        readdDone = true
        val p = sp(c)
        val code = p.getString("code", null) ?: return "libs ok, no code to re-add"
        val r = runCatching { tk.glucodata.GlucoLumaEngine.addCode(code) }.getOrNull()
        var out = "re-add " + (r?.getOrNull(0) ?: "?")
        if (r != null && r[0] == "subtype" && p.contains("subtype"))
            out += " subtype=" + runCatching { tk.glucodata.GlucoLumaEngine.setSiSubtype(r[1], p.getInt("subtype", 0)) }.getOrDefault("?")
        ConnLog.add("silibs", out)
        Reporter.event("sensor_readd", out)
        return out
    }

    /** The engine loads the libraries once per process: start the module again in a few seconds. */
    private fun restartSoon(c: Context) {
        runCatching {
            val am = c.getSystemService(android.app.AlarmManager::class.java)
            val pi = android.app.PendingIntent.getBroadcast(c, 77125,
                android.content.Intent(c, tk.glucodata.NumAlarm::class.java).setAction("ua.megakomp.glucoluma.sensor.KEEP"),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
            am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 5_000L, pi)
        }
        Thread { Thread.sleep(1500); android.os.Process.killProcess(android.os.Process.myPid()) }.start()
    }

    fun installed(c: Context): List<String> =
        dir(c).listFiles()?.map { it.name }?.filter { wanted.matches(it) }?.sorted() ?: emptyList()

    /** Which of the source apps is on this phone. */
    fun availableSources(c: Context): List<String> = sources.filter {
        runCatching { c.packageManager.getApplicationInfo(it, 0) }.isSuccess
    }

    /** Copies the libraries; returns the number copied. Blocking: call off the main thread. */
    fun import(c: Context): Int {
        val out = dir(c).apply { mkdirs() }
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        var copied = 0
        for (pkg in availableSources(c)) {
            val info: ApplicationInfo = runCatching { c.packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
            // 1. Extracted native libraries.
            File(info.nativeLibraryDir ?: "").listFiles()?.filter { wanted.matches(it.name) }?.forEach { f ->
                runCatching { f.copyTo(File(out, f.name), overwrite = true); copied++ }
            }
            // 2. Libraries kept inside the APK and its splits.
            val apks = listOfNotNull(info.sourceDir) + (info.splitSourceDirs?.toList() ?: emptyList())
            for (apk in apks) runCatching {
                ZipFile(apk).use { zip ->
                    zip.entries().asSequence()
                        .filter { it.name.startsWith("lib/$abi/") && wanted.matches(it.name.substringAfterLast('/')) }
                        .forEach { e ->
                            val target = File(out, e.name.substringAfterLast('/'))
                            zip.getInputStream(e).use { input -> target.outputStream().use { input.copyTo(it) } }
                            copied++
                        }
                }
            }
            if (copied > 0) break
        }
        out.listFiles()?.forEach { it.setReadable(true, true) }
        return copied
    }

    /**
     * The exact library versions the engine loads (see cpp/sibionics/start.cpp), per sensor
     * generation. Juggluco ships these versions; the official app may ship others.
     */
    val generations: List<Pair<String, List<String>>> = listOf(
        "GS1" to listOf("libnative-algorithm-v1_1_3_B.so", "libnative-algorithm-jni-v113B.so"),
        "GS1 (1.1.5G)" to listOf("libnative-algorithm-v1_1_5G.so", "libnative-algorithm-jni-v115G.so"),
        "SIBIONICS 2 / GS1 new" to listOf("libnative-algorithm-jni-v116A.so", "libdata-handle-lib.so"),
    )

    /** Which generations are ready with the libraries copied to this phone. */
    fun coverage(c: Context): List<Pair<String, Boolean>> {
        val have = installed(c).toSet()
        return generations.map { (name, libs) -> name to libs.all { it in have } }
    }

    fun remove(c: Context) { dir(c).listFiles()?.forEach { it.delete() } }
}
