/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import tk.glucodata.Applic
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Connection diary for finding out why readings stop: Bluetooth connect/disconnect, scans, what the
 * sensor answers, the watchdog's steps, battery and power-saving state, and why Android ended this
 * process last time. Kept in a small file on the phone (it survives the process being stopped) and
 * sent to GlucoLuma Cloud as a problem report after a gap or after the process was stopped.
 * No account, e-mail or glucose values are written here.
 */
object ConnLog {
    private const val MAX_LINES = 600
    private const val KEEP_LINES = 400
    private val lock = Any()
    private var lines = -1
    @Volatile private var lastKey: String? = null
    @Volatile private var repeats = 0

    private fun file(c: Context = Applic.app) = File(File(c.filesDir, "glucoluma").apply { mkdirs() }, "conn_log.txt")
    private fun stamp(t: Long) = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(t))

    /** One line. The same line repeated in a row is counted instead of written again. */
    @JvmStatic
    fun add(tag: String, msg: String) {
        runCatching {
            val key = "$tag|$msg"
            synchronized(lock) {
                if (key == lastKey) { repeats++; return }
                val f = file()
                val sb = StringBuilder()
                if (repeats > 0) sb.append(stamp(System.currentTimeMillis())).append(" ").append(" (last line ×").append(repeats + 1).append(")\n")
                repeats = 0; lastKey = key
                sb.append(stamp(System.currentTimeMillis())).append(' ').append(tag).append(' ').append(msg).append('\n')
                f.appendText(sb.toString())
                if (lines < 0) lines = runCatching { f.readLines().size }.getOrDefault(0)
                lines += if (sb.count { it == '\n' } > 1) 2 else 1
                if (lines > MAX_LINES) {
                    val keep = f.readLines().takeLast(KEEP_LINES)
                    f.writeText(keep.joinToString("\n", postfix = "\n"))
                    lines = keep.size
                }
            }
        }
    }

    /** The newest part of the diary, at most [maxChars] characters (for the 8000-character report field). */
    @JvmStatic
    fun tail(maxChars: Int = 7800): String = runCatching {
        synchronized(lock) {
            val all = file().readLines()
            val out = ArrayList<String>()
            var n = 0
            for (l in all.asReversed()) {
                if (n + l.length + 1 > maxChars) break
                out.add(l); n += l.length + 1
            }
            out.reverse()
            out.joinToString("\n")
        }
    }.getOrDefault("")

    /** Battery, power saving, Doze, standby bucket and battery-optimisation exemption, in one short text. */
    @JvmStatic
    fun power(c: Context = Applic.app): String = runCatching {
        val b = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = b?.let { val l = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val s = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100); if (l >= 0 && s > 0) l * 100 / s else -1 } ?: -1
        val plugged = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val pm = c.getSystemService(PowerManager::class.java)
        val saver = pm?.isPowerSaveMode == true
        val doze = Build.VERSION.SDK_INT >= 23 && pm?.isDeviceIdleMode == true
        val exempt = Build.VERSION.SDK_INT >= 23 && pm?.isIgnoringBatteryOptimizations(c.packageName) == true
        val bucket = if (Build.VERSION.SDK_INT >= 28) runCatching {
            (c.getSystemService(Context.USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager).appStandbyBucket
        }.getOrDefault(-1) else -1
        "bat=$level%${if (plugged) "+" else ""} saver=${if (saver) 1 else 0} doze=${if (doze) 1 else 0} exempt=${if (exempt) 1 else 0} bucket=$bucket"
    }.getOrDefault("power=?")

    private const val PREFS = "connlog"

    private fun reasonName(r: Int) = when (r) {
        1 -> "EXIT_SELF"; 2 -> "SIGNALED"; 3 -> "LOW_MEMORY"; 4 -> "CRASH"; 5 -> "CRASH_NATIVE"; 6 -> "ANR"
        7 -> "INITIALIZATION_FAILURE"; 8 -> "PERMISSION_CHANGE"; 9 -> "EXCESSIVE_RESOURCE_USAGE"; 10 -> "USER_REQUESTED"
        11 -> "USER_STOPPED"; 12 -> "DEPENDENCY_DIED"; 13 -> "OTHER"; 14 -> "FREEZER"; 15 -> "PACKAGE_STATE_CHANGE"; 16 -> "PACKAGE_UPDATED"
        else -> "UNKNOWN($r)"
    }

    /**
     * At process start: why did Android end this app the previous times (Android 11+)? Each new
     * ending is written to the diary and sent as an "exit" report, with the diary's last lines from
     * before it and, for a native crash, the start of the crash trace.
     */
    @JvmStatic
    fun onProcessStart(c: Context) {
        add("proc", "start " + power(c))
        if (Build.VERSION.SDK_INT < 30) return
        Thread {
            runCatching {
                val am = c.getSystemService(ActivityManager::class.java) ?: return@Thread
                val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val seen = p.getLong("exit_seen", 0L)
                val list = am.getHistoricalProcessExitReasons(c.packageName, 0, 8)
                    .filter { it.timestamp > seen && it.processName == c.packageName }
                    .sortedBy { it.timestamp }
                if (list.isEmpty()) return@Thread
                p.edit().putLong("exit_seen", list.maxOf { it.timestamp }).apply()
                // The diary as it was before this start (the line for this start is the last one).
                val before = tail(5200)
                for (e in list.takeLast(3)) {
                    val msg = String.format(Locale.US, "%s at %s status=%d importance=%d pss=%dkB rss=%dkB %s",
                        reasonName(e.reason), stamp(e.timestamp), e.status, e.importance, e.pss, e.rss, (e.description ?: "").take(300))
                    add("exit", msg)
                    var trace = ""
                    if (e.reason == ApplicationExitInfo.REASON_CRASH_NATIVE || e.reason == ApplicationExitInfo.REASON_ANR) {
                        trace = runCatching { e.traceInputStream?.use { s -> String(s.readBytes(), Charsets.ISO_8859_1).take(2400) } ?: "" }.getOrDefault("")
                    }
                    Reporter.send("exit", msg, (if (trace.isNotEmpty()) "TRACE:\n$trace\n\n" else "") + "LOG:\n" + before)
                }
            }
        }.start()
    }

    /** After a gap in the readings has healed: the diary of that time goes to the cloud. */
    @JvmStatic
    fun sendGap(minutes: Long, level: Int) {
        add("gap", "healed after ${minutes}min level=$level " + power())
        Reporter.send("conn_log", "gap ${minutes}min healed level=$level", tail())
    }

    /** No values at all (for example a new sensor that won't start): the diary goes to the cloud at most every 20 min. */
    @JvmStatic
    fun sendNoData(why: String) {
        val p = Applic.app.getSharedPreferences("glucoluma_connlog", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - p.getLong("noDataSent", 0L) < 20 * 60_000L) return
        p.edit().putLong("noDataSent", now).apply()
        add("nodata", why + " " + power())
        Reporter.send("conn_log", "no data: $why", tail())
    }
}
