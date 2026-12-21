/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.Intent
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Keeps values coming every minute without the user. Checked every minute inside the module:
 *  2 min without a value  → reconnect the sensor;
 *  3 min                  → rebuild the Bluetooth side completely;
 *  6 min, or Bluetooth off → tell the user plainly what to do (Bluetooth: one tap turns it on);
 *  8 min and every 5 min after → rebuild again until the sensor is back.
 * Every step is reported to GlucoLuma Cloud so problems are seen and fixed.
 */
object GlucoLumaWatchdog {
    private const val TAG = "GlWatchdog"
    private const val CHANNEL = "glucoluma_watchdog"
    private const val NOTE_ID = 77123
    @Volatile private var level = 0
    @Volatile private var started = false
    @Volatile private var btNoted = false
    @Volatile private var btNotedAt = 0L

    private fun prefs() = Applic.app.getSharedPreferences("glucoluma", android.content.Context.MODE_PRIVATE)
    /** "Signal loss notice" switch, set from GlucoLuma's alarm screen. Healing itself always runs. */
    @JvmStatic fun noticeOn(): Boolean = prefs().getBoolean("lossNotice", true)
    @JvmStatic fun setNoticeOn(on: Boolean) { prefs().edit().putBoolean("lossNotice", on).apply(); if (!on) cancel() }
    @Volatile private var lostNotedAt = 0L
    @Volatile private var lastRebuildAt = 0L
    /** Learned: reconnects alone have healed this phone much less often than a new search. */
    private fun skipReconnect(): Boolean {
        val p = prefs()
        val byReconnect = p.getInt("wd_heal_1", 0)
        val bySearch = p.getInt("wd_heal_2", 0) + p.getInt("wd_heal_3", 0) + p.getInt("wd_heal_4", 0)
        return bySearch >= 3 && byReconnect * 3 < bySearch
    }

    @JvmStatic
    fun start() {
        if (started) return
        started = true
        Applic.scheduler.scheduleWithFixedDelay({ runCatching { tick() }.onFailure { Log.stack(TAG, it) } }, 90, 60, TimeUnit.SECONDS)
        keepAlive()
    }

    /**
     * A system alarm every 5 minutes, also in deep sleep (Doze): if Android ever stops this
     * service, the alarm starts it again; while it runs, the alarm is simply moved on.
     */
    private fun keepAlive() {
        runCatching {
            val c = Applic.app
            val am = c.getSystemService(android.app.AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(c, 77124,
                Intent(c, NumAlarm::class.java).setAction("ua.megakomp.glucoluma.sensor.KEEP"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val at = System.currentTimeMillis() + 5 * 60_000L
            val exact = android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            if (exact) am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi)
        }.onFailure { Log.stack(TAG, it) }
    }

    private fun tick() {
        val c = Applic.app
        keepAlive()
        // GS1 double-check data also goes out from here (and says if there is none).
        runCatching { tk.glucodata.glucoluma.gs1.Gs1Report.maybeSend(c) }
        if (!tk.glucodata.glucoluma.SensorData.hasSensor()) { level = 0; return }
        // Bluetooth switched off: nothing can be fixed silently — say so at once.
        val bt = c.getSystemService(BluetoothManager::class.java)?.adapter
        if (bt != null && !bt.isEnabled) {
            // One notice, reminded at most every 30 minutes while it stays off; one tap switches it on.
            val now = System.currentTimeMillis()
            if (!btNoted || now - btNotedAt >= 30 * 60_000L) {
                if (!btNoted) tk.glucodata.glucoluma.Reporter.event("bt_off")
                btNoted = true; btNotedAt = now
                notify(text("bt"), enableBt = true)
            }
            return
        } else if (btNoted) { btNoted = false; cancel() }

        val last = tk.glucodata.glucoluma.SensorData.latest()?.time ?: return
        val age = System.currentTimeMillis() - last
        if (age < 2 * 60_000L) {
            if (level > 0) {
                tk.glucodata.glucoluma.Reporter.event("healed", "level=$level")
                // Learn which step brings this phone back, to start with it next time.
                runCatching { prefs().edit().putInt("wd_heal_$level", prefs().getInt("wd_heal_$level", 0) + 1).apply() }
                cancel()
            }
            level = 0; return
        }
        val min = age / 60_000L
        // Still lost after every step: rebuild again every 5 minutes, without end, until it is back.
        if (level >= 4 && System.currentTimeMillis() - lastRebuildAt >= 5 * 60_000L) {
            lastRebuildAt = System.currentTimeMillis()
            runCatching { if (Natives.getusebluetooth()) SensorBluetooth.start(true) }
            tk.glucodata.glucoluma.Reporter.event("watchdog_restart", "minutes=$min again")
        }
        // Still lost: a reminder at most every 30 minutes.
        if (level >= 3 && System.currentTimeMillis() - lostNotedAt >= 30 * 60_000L) {
            lostNotedAt = System.currentTimeMillis(); notify(text("lost").replace("{n}", min.toString()))
        }
        when {
            age >= 8 * 60_000L && level < 4 -> {
                // Still nothing after telling the user: rebuild the Bluetooth side once more.
                level = 4; lastRebuildAt = System.currentTimeMillis()
                runCatching { if (Natives.getusebluetooth()) SensorBluetooth.start(true) }
                tk.glucodata.glucoluma.Reporter.event("watchdog_restart", "minutes=$min")
            }
            age >= 6 * 60_000L && level < 3 -> {
                level = 3; lostNotedAt = System.currentTimeMillis(); notify(text("lost").replace("{n}", min.toString()))
                tk.glucodata.glucoluma.Reporter.event("watchdog_user", "minutes=$min")
            }
            age >= 3 * 60_000L && level < 2 -> {
                // Reports show a fresh search alone rarely brings the sensor back: rebuild the
                // Bluetooth side completely (what healed every long break so far).
                level = 2
                runCatching {
                    if (!Natives.getusebluetooth()) return@runCatching
                    SensorBluetooth.start(true)
                }
                tk.glucodata.glucoluma.Reporter.event("watchdog_rescan", "minutes=$min")
            }
            age >= 2 * 60_000L && level < 1 && skipReconnect() -> {
                // On this phone a plain reconnect rarely helps: search again at once.
                level = 2
                runCatching {
                    if (!Natives.getusebluetooth()) return@runCatching
                    if (SensorBluetooth.blueone == null) SensorBluetooth.start(true) else { SensorBluetooth.updateDevices(); SensorBluetooth.goscan() }
                }
                tk.glucodata.glucoluma.Reporter.event("watchdog_rescan", "minutes=$min learned")
            }
            age >= 2 * 60_000L && level < 1 -> {
                level = 1
                runCatching { SensorBluetooth.reconnectall() }
                tk.glucodata.glucoluma.Reporter.event("watchdog_reconnect", "minutes=$min")
            }
        }
    }

    private fun text(k: String): String {
        val ru = Locale.getDefault().language in setOf("ru", "uk", "be", "kk")
        return when (k) {
            "bt" -> if (ru) "Bluetooth выключен — показания сахара не приходят. Включите Bluetooth." else "Bluetooth is off — glucose readings are not coming. Turn Bluetooth on."
            else -> if (ru) "Нет показаний сахара {n} мин. Держите телефон ближе к датчику и проверьте, что Bluetooth включён." else "No glucose readings for {n} min. Keep the phone near the sensor and check Bluetooth is on."
        }
    }

    private fun notify(msg: String, enableBt: Boolean = false) {
        if (!noticeOn()) return
        val c = Applic.app
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "GlucoLuma", NotificationManager.IMPORTANCE_HIGH))
        val open = c.packageManager.getLaunchIntentForPackage("com.luma.nightscout")
            ?: Intent(c, MainActivity::class.java)
        val target = if (enableBt) Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE) else open
        val pi = PendingIntent.getActivity(c, NOTE_ID, target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val ru = Locale.getDefault().language in setOf("ru", "uk", "be", "kk")
        val n = android.app.Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.novalue).setContentTitle("GlucoLuma").setContentText(msg)
            .setStyle(android.app.Notification.BigTextStyle().bigText(msg))
            .setContentIntent(pi).setAutoCancel(true)
            .setCategory(android.app.Notification.CATEGORY_ALARM)
            .apply { if (enableBt) addAction(android.app.Notification.Action.Builder(null, if (ru) "Включить Bluetooth" else "Turn on Bluetooth", pi).build()) }
            .build()
        runCatching { nm.notify(NOTE_ID, n) }
    }

    @JvmStatic fun cancel() { runCatching { Applic.app.getSystemService(NotificationManager::class.java).cancel(NOTE_ID) } }
}
