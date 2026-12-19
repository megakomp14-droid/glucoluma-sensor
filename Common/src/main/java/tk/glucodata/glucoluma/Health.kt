/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlarmManager
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import tk.glucodata.glucoluma.ui.Reading

/**
 * Checks what most often stops a phone from receiving sensor values,
 * and opens the exact system screen that fixes each problem.
 */
object Health {
    enum class Level { PROBLEM, WARNING }

    /** key selects the texts "h_<key>_title" and "h_<key>_body". */
    class Issue(val key: String, val level: Level, val fix: (Activity) -> Unit, val minutes: Int = 0)

    fun check(a: Activity, latest: Reading?, cloud: Reading?, now: Long = System.currentTimeMillis()): List<Issue> {
        val out = mutableListOf<Issue>()
        val pkg = a.packageName
        fun granted(p: String) = a.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

        // Data freshness first: it is what the person actually notices.
        if (latest != null) {
            val age = ((now - latest.time) / 60_000L).toInt()
            if (age >= 15) out += Issue("stale", Level.PROBLEM, { act ->
                (act as? tk.glucodata.MainActivity)?.let { HomeOverlay.handle(it, "sensor") }
            }, age)
        }

        // Alarms come first: the person must never miss a low.
        val openSettings: (Activity) -> Unit = { it.startActivity(Intent(it, GlucoLumaSettingsActivity::class.java)) }
        if (!runCatching { tk.glucodata.Natives.hasalarmlow() }.getOrDefault(true))
            out += Issue("lowoff", Level.PROBLEM, openSettings)
        if (SafeAlarms.isLoud() && !SafeAlarms.dndAllowed(a))
            out += Issue("dnd", Level.PROBLEM, { open(it, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) })

        val bt = (a.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (bt != null && !bt.isEnabled) out += Issue("bluetooth", Level.PROBLEM, { open(it, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) })

        if (Build.VERSION.SDK_INT >= 31 &&
            (!granted(Manifest.permission.BLUETOOTH_CONNECT) || !granted(Manifest.permission.BLUETOOTH_SCAN))
        ) out += Issue("nearby", Level.PROBLEM, { appDetails(it) })

        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS))
            out += Issue("notifications", Level.PROBLEM, { act ->
                if (Build.VERSION.SDK_INT >= 33) act.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 41)
            })

        val pm = a.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isIgnoringBatteryOptimizations(pkg))
            out += Issue("battery", Level.PROBLEM, { act ->
                if (!open(act, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))))
                    open(act, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            })

        val am = a.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (Build.VERSION.SDK_INT >= 28 && am?.isBackgroundRestricted == true)
            out += Issue("restricted", Level.PROBLEM, { appDetails(it) })

        if (Build.VERSION.SDK_INT >= 31) {
            val alarm = a.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            if (alarm != null && !alarm.canScheduleExactAlarms())
                out += Issue("exact", Level.WARNING, { open(it, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$pkg"))) })
        }

        // Cloud: the sensor is fresh here but the family does not get it.
        if (GlucoLuma.isConfigured(a) && latest != null && now - latest.time < 10 * 60_000L) {
            val cloudAge = cloud?.let { ((now - it.time) / 60_000L).toInt() } ?: Int.MAX_VALUE
            if (cloudAge >= 20) out += Issue("cloud", Level.WARNING, { GlucoLuma.open(it) }, cloudAge.coerceAtMost(9999))
        }

        val prefs = a.getSharedPreferences("glucoluma", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("autostartDone", false) && autostartIntent(a) != null) out += Issue("autostart", Level.WARNING, { act ->
            // The system does not report autostart, so the hint is hidden once the person opened the page.
            prefs.edit().putBoolean("autostartDone", true).apply()
            autostartIntent(act)?.let { if (!open(act, it)) appDetails(act) } ?: appDetails(act)
        })
        return out
    }

    private fun open(a: Activity, i: Intent): Boolean = runCatching { a.startActivity(i); true }.getOrDefault(false)

    private fun appDetails(a: Activity) {
        open(a, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))
    }

    /** Autostart pages of phones that stop background apps on their own; null on other phones. */
    private fun autostartIntent(c: Context): Intent? {
        val candidates = when (Build.MANUFACTURER.lowercase()) {
            "xiaomi", "redmi", "poco" -> listOf("com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity")
            "huawei", "honor" -> listOf(
                "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
            )
            "oppo", "realme", "oneplus" -> listOf(
                "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
            )
            "vivo", "iqoo" -> listOf("com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")
            "samsung" -> listOf("com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity")
            else -> emptyList()
        }
        return candidates.map { (p, cls) -> Intent().setComponent(ComponentName(p, cls)) }
            .firstOrNull { it.resolveActivity(c.packageManager) != null }
    }
}
