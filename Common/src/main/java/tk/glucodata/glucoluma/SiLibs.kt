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

    private val wanted = Regex("^(libnative-[A-Za-z0-9_.-]+|libCALCULATION|libdata-handle-lib)\\.so$")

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

    fun remove(c: Context) { dir(c).listFiles()?.forEach { it.delete() } }
}
