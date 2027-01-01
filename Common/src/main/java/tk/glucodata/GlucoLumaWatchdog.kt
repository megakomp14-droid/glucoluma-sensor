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
 *  7 min and every 5 min after → rebuild again until the sensor is back;
 *  12 min (all of that failed), or Bluetooth off → only now tell the user (Bluetooth: one tap turns it on).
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

    /** When this process started (after an update, a reboot or Android stopping it). */
    @Volatile private var startedAt = 0L
    @Volatile private var gapSince = 0L
    @Volatile private var diaryAt = 0L
    @Volatile private var startupRebuilds = 0

    @JvmStatic
    fun start() {
        if (started) return
        started = true
        startedAt = System.currentTimeMillis()
        // First look after 30 s: right after an update or reboot the sensor is usually lost.
        Applic.scheduler.scheduleWithFixedDelay({ runCatching { tick() }.onFailure { Log.stack(TAG, it) } }, 30, 30, TimeUnit.SECONDS)
        keepAlive()
        scheduleStartupChecks()
    }

    private const val STARTUP_ACTION = "ua.megakomp.glucoluma.sensor.STARTUP_CHECK"

    /**
     * After an update or reboot the phone is often asleep (screen off), and the 30-second timer
     * above does not run while it sleeps: the first fix came at 1 minute and the next only at the
     * 5-minute keep-alive, so values were missing for 7-8 minutes. System alarms that wake the
     * phone even in Doze make the fresh-start checks run on time: 50 s, 2 min, 3.5 min, 5 min, 6.5 min.
     */
    private fun scheduleStartupChecks() {
        runCatching {
            val c = Applic.app
            val am = c.getSystemService(android.app.AlarmManager::class.java)
            val exact = android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
            val now = System.currentTimeMillis()
            longArrayOf(50_000L, 120_000L, 210_000L, 300_000L, 390_000L).forEachIndexed { i, d ->
                val pi = PendingIntent.getBroadcast(c, 77130 + i,
                    Intent(c, NumAlarm::class.java).setAction(STARTUP_ACTION),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                if (exact) am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, now + d, pi)
                else am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, now + d, pi)
            }
        }.onFailure { Log.stack(TAG, it) }
    }

    /**
     * Called from a system alarm (keep-alive or fresh-start check): runs one check at once while
     * holding the phone awake for a short time, so a sleeping phone still heals the connection.
     */
    @JvmStatic
    fun onAlarm(action: String?) {
        if (action != STARTUP_ACTION && action != "ua.megakomp.glucoluma.sensor.KEEP") return
        if (action == STARTUP_ACTION) tk.glucodata.glucoluma.ConnLog.add("wd", "startup alarm started=$started")
        val pm = Applic.app.getSystemService(android.os.PowerManager::class.java)
        val wl = runCatching { pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "GlucoLuma:watchdog").apply { acquire(40_000L) } }.getOrNull()
        Applic.scheduler.execute {
            try { if (started) tick() } catch (t: Throwable) { Log.stack(TAG, t) }
            finally { runCatching { if (wl?.isHeld == true) wl.release() } }
        }
    }

    /**
     * Fresh start (update, reboot): the first minutes after the process starts are when the
     * sensor is most often not found again. Instead of the usual 2/3/7 minute steps, rebuild the
     * Bluetooth side 45 s after start and then every 90 s, for up to 10 minutes.
     * Returns true when it acted, so the usual steps wait.
     */
    private fun startupHeal(age: Long): Boolean {
        val now = System.currentTimeMillis()
        if (now - startedAt > 10 * 60_000L || now - startedAt < 45_000L || age < 60_000L) return false
        if (now - lastRebuildAt < 90_000L) return true
        lastRebuildAt = now
        startupRebuilds++
        if (level < 2) level = 2
        runCatching { if (Natives.getusebluetooth()) SensorBluetooth.start(true) }
        tk.glucodata.glucoluma.ConnLog.add("wd", "startup rebuild try=$startupRebuilds")
        tk.glucodata.glucoluma.Reporter.event("watchdog_startup", "try=$startupRebuilds sinceStartS=${(now - startedAt) / 1000}")
        return true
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
        // One sensor, one phone: let a sensor go here when it was scanned on another phone.
        runCatching { tk.glucodata.glucoluma.Claim.check() }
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

        val last = tk.glucodata.glucoluma.SensorData.latest()?.time ?: run { newSensorHeal(); return }
        newSince = 0L
        val age = System.currentTimeMillis() - last
        // A sensor taken over from another phone first hands over its old history (values days old):
        // that is catching up, not a lost connection — no rebuilds and no notice, let it load.
        if (age > 6 * 60 * 60_000L) {
            if (System.currentTimeMillis() - diaryAt >= 60_000L) { diaryAt = System.currentTimeMillis(); tk.glucodata.glucoluma.ConnLog.add("wd", "catching up history, newest ${age / 60_000L}min old") }
            level = 0; return
        }
        if (age < 2 * 60_000L) {
            if (level > 0) {
                tk.glucodata.glucoluma.Reporter.event("healed", "level=$level")
                // Test build: the connection diary of the gap goes to the cloud.
                runCatching { tk.glucodata.glucoluma.ConnLog.sendGap((System.currentTimeMillis() - gapSince) / 60_000L, level) }
                // Learn which step brings this phone back, to start with it next time.
                runCatching { prefs().edit().putInt("wd_heal_$level", prefs().getInt("wd_heal_$level", 0) + 1).apply() }
                cancel()
            }
            level = 0; return
        }
        if (level == 0) gapSince = last
        if (age >= 2 * 60_000L && System.currentTimeMillis() - diaryAt >= 60_000L) {
            diaryAt = System.currentTimeMillis()
            tk.glucodata.glucoluma.ConnLog.add("wd", "no value ${age / 1000}s level=$level " + tk.glucodata.glucoluma.ConnLog.power())
            if (age >= 5 * 60_000L) runCatching { tk.glucodata.glucoluma.ConnLog.sendNoData("no value ${age / 60_000L}min") }
        }
        if (startupHeal(age)) return
        val min = age / 60_000L
        // Silent healing; the user hears about it only if all of it fails (12 min).
        // Still lost after the steps below: rebuild again every 5 minutes, without end, until it is back.
        if (level >= 3 && System.currentTimeMillis() - lastRebuildAt >= 5 * 60_000L) {
            lastRebuildAt = System.currentTimeMillis()
            runCatching { if (Natives.getusebluetooth()) SensorBluetooth.start(true) }
            tk.glucodata.glucoluma.Reporter.event("watchdog_restart", "minutes=$min again")
            tk.glucodata.glucoluma.ConnLog.add("wd", "restart " + "minutes=$min again")
        }
        // Told the user and still lost: a reminder at most every 30 minutes.
        if (level >= 4 && System.currentTimeMillis() - lostNotedAt >= 30 * 60_000L) {
            lostNotedAt = System.currentTimeMillis(); notify(text("lost").replace("{n}", min.toString()))
        }
        when {
            age >= 12 * 60_000L && level < 4 -> {
                // Three rebuilds did not help: only now the person is told.
                level = 4; lostNotedAt = System.currentTimeMillis(); notify(text("lost").replace("{n}", min.toString()))
                tk.glucodata.glucoluma.Reporter.event("watchdog_user", "minutes=$min")
                tk.glucodata.glucoluma.ConnLog.add("wd", "user " + "minutes=$min")
            }
            age >= 7 * 60_000L && level < 3 -> {
                level = 3; lastRebuildAt = System.currentTimeMillis()
                runCatching { if (Natives.getusebluetooth()) SensorBluetooth.start(true) }
                tk.glucodata.glucoluma.Reporter.event("watchdog_restart", "minutes=$min")
                tk.glucodata.glucoluma.ConnLog.add("wd", "restart " + "minutes=$min")
            }
            age >= 3 * 60_000L && level < 2 || age >= 2 * 60_000L && level < 1 && skipReconnect() -> {
                // A full rebuild of the Bluetooth side: what brought this sensor back every time so far.
                level = 2
                runCatching { if (Natives.getusebluetooth()) SensorBluetooth.start(true) }
                tk.glucodata.glucoluma.Reporter.event("watchdog_rescan", "minutes=$min")
                tk.glucodata.glucoluma.ConnLog.add("wd", "rescan " + "minutes=$min")
            }
            age >= 2 * 60_000L && level < 1 -> {
                level = 1
                runCatching { SensorBluetooth.reconnectall() }
                tk.glucodata.glucoluma.Reporter.event("watchdog_reconnect", "minutes=$min")
                tk.glucodata.glucoluma.ConnLog.add("wd", "reconnect " + "minutes=$min")
            }
        }
    }

    /** The sensor was scanned on another phone and let go here: say so once. */
    @JvmStatic fun released(serial: String, model: String) {
        level = 0; newSince = 0L
        val ru = Locale.getDefault().language in setOf("ru", "uk", "be", "kk")
        val where = if (model.isNotEmpty()) " ($model)" else ""
        notify(if (ru) "Датчик $serial перенесён на другой телефон$where. Этот телефон его отпустил." else "Sensor $serial was moved to another phone$where. This phone let it go.")
    }

    private var newSince = 0L
    private var newHealAt = 0L
    private var newTries = 0
    private var permNotedAt = 0L

    /**
     * A sensor that never gave a value (just scanned, or warming up): before, the watchdog did
     * nothing here, so a new sensor that was not found stayed silent for ever. Now: every 2
     * minutes write the Bluetooth state to the diary and rebuild the Bluetooth side, without end,
     * until the first value comes. If the Nearby devices permission is missing, tell the person
     * once (every 30 min) — that is the one thing the phone cannot fix by itself.
     */
    private fun newSensorHeal() {
        val now = System.currentTimeMillis()
        if (newSince == 0L) { newSince = now; newTries = 0; newHealAt = now - 60_000L } // first step after 1 min: don't break a connection that is just starting
        if (now - newHealAt < 2 * 60_000L) return
        newHealAt = now
        newTries++
        val st = runCatching { SensorBluetooth.state() }.getOrDefault("state?")
        tk.glucodata.glucoluma.ConnLog.add("wd", "new sensor no value ${(now - newSince) / 60_000L}min try=$newTries $st")
        val broken = runCatching { Natives.activeSensors()?.filterNotNull()?.filter { Natives.getdataptr(it) == 0L } }.getOrNull().orEmpty()
        if (broken.isNotEmpty()) {
            tk.glucodata.glucoluma.ConnLog.add("wd", "sensor without data: " + broken.joinToString())
            if (now - permNotedAt >= 30 * 60_000L) {
                permNotedAt = now
                tk.glucodata.glucoluma.Reporter.event("sensor_nodata", broken.joinToString())
                val ru = Locale.getDefault().language in setOf("ru", "uk", "be", "kk")
                notify(if (ru) "Датчик ${broken.first()} не записался на этом телефоне. Отсканируйте код датчика ещё раз." else "Sensor ${broken.first()} was not set up on this phone. Scan the sensor code again.")
            }
        }
        runCatching {
            val w = tk.glucodata.glucoluma.SiLibs.heal(Applic.app, broken) { m, i -> notify(m, intent = i) }
            tk.glucodata.glucoluma.ConnLog.add("wd", "silibs: $w")
        }
        if (st.contains("perm-missing")) {
            if (now - permNotedAt >= 30 * 60_000L) {
                permNotedAt = now
                tk.glucodata.glucoluma.Reporter.event("perm_missing", st)
                notify(text("perm"), settings = true)
            }
        } else {
            runCatching { if (Natives.getusebluetooth()) SensorBluetooth.start(true) }
            tk.glucodata.glucoluma.ConnLog.add("wd", "new sensor rebuild try=$newTries")
        }
        runCatching { tk.glucodata.glucoluma.ConnLog.sendNoData("sensor has no value yet") }
    }

    private fun text(k: String): String {
        val ru = Locale.getDefault().language in setOf("ru", "uk", "be", "kk")
        return when (k) {
            "perm" -> if (ru) "Датчик не может подключиться: нет разрешения «Устройства поблизости». Откройте GlucoLuma Sensor → Разрешения и включите его." else "The sensor cannot connect: the Nearby devices permission is off. Open GlucoLuma Sensor → Permissions and turn it on."
            "bt" -> if (ru) "Bluetooth выключен — показания сахара не приходят. Включите Bluetooth." else "Bluetooth is off — glucose readings are not coming. Turn Bluetooth on."
            else -> if (ru) "Нет показаний сахара {n} мин. Держите телефон ближе к датчику и проверьте, что Bluetooth включён." else "No glucose readings for {n} min. Keep the phone near the sensor and check Bluetooth is on."
        }
    }

    private fun notify(msg: String, enableBt: Boolean = false, settings: Boolean = false, intent: Intent? = null) {
        if (!noticeOn()) return
        val c = Applic.app
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "GlucoLuma", NotificationManager.IMPORTANCE_HIGH))
        val open = c.packageManager.getLaunchIntentForPackage("com.luma.nightscout")
            ?: Intent(c, MainActivity::class.java)
        val target = if (enableBt) Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)
            else if (intent != null) intent
            else if (settings) Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", c.packageName, null))
            else open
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
