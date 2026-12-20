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
        Thread { runCatching { if (installed(c).isEmpty() && availableSources(c).isNotEmpty()) import(c) } }.start()
    }

    fun dir(c: Context) = File(c.filesDir, "silibs")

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
