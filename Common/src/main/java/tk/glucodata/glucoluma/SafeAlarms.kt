/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import tk.glucodata.Natives

/**
 * The phone with the sensor must never stay silent at a low. The engine's alarm kinds:
 * 0 low, 1 high, 4 signal lost, 5 very low, 7 low soon (predicted).
 * Values passed to the engine are in the unit the user chose (mmol/L or mg/dL).
 */
object SafeAlarms {
    const val LOW = 0
    const val LOSS = 4
    const val VERY_LOW = 5
    const val SOON_LOW = 7
    private val lowKinds = intArrayOf(LOW, VERY_LOW, SOON_LOW, LOSS)

    private fun mmol() = runCatching { Natives.getunit() }.getOrDefault(1) != 2
    private fun v(mgdl: Float) = if (mmol()) mgdl / 18.0182f else mgdl

    /**
     * Once per install: low (3.9), very low (3.0) and "low soon" alarms on, loud, vibrating
     * and allowed to sound in silent / Do-Not-Disturb mode. The user can change all of it later.
     */
    fun applyDefaults(c: Context) {
        val p = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE)
        if (p.getBoolean("safeAlarmsV1", false)) {
            // Installs from earlier test builds: make sure the alarm stream is used.
            if (!p.getBoolean("safeAlarmsV2", false)) runCatching {
                if (Natives.getalarmdisturb(LOW)) { Natives.setalarmSoundType(0); Natives.setUSEALARM(true) }
                p.edit().putBoolean("safeAlarmsV2", true).apply()
            }
            return
        }
        runCatching {
            val low = Natives.alarmlow().takeIf { Natives.hasalarmlow() && it > 0f } ?: v(70f)
            val high = Natives.alarmhigh().takeIf { it > 0f } ?: v(250f)
            Natives.setalarms(low, high, true, Natives.hasalarmhigh(), Natives.hasvaluealarm(), true)
            Natives.setAdvancedAlarms(
                Natives.alarmverylow().takeIf { Natives.hasalarmverylow() && it > 0f } ?: v(54f),
                Natives.alarmveryhigh().takeIf { it > 0f } ?: v(300f),
                true, Natives.hasalarmveryhigh(), true, Natives.hasalarmprehigh(),
                Natives.alarmprelow().takeIf { Natives.hasalarmprelow() && it > 0f } ?: v(76f),
                Natives.alarmprehigh().takeIf { it > 0f } ?: v(234f),
            )
            setLoud(true)
            p.edit().putBoolean("safeAlarmsV1", true).apply()
        }
    }

    /** Sound + vibration on, and allowed through silent mode, for every low-side alarm. */
    fun setLoud(on: Boolean) {
        if (on) runCatching {
            Natives.setalarmSoundType(0)   // play on the ALARM stream, not as a notification
            Natives.setUSEALARM(true)
        }
        for (k in lowKinds) runCatching {
            if (on) Natives.writering(k, Natives.readring(k) ?: "", true, Natives.alarmhasflash(k), true)
            Natives.setalarmdisturb(k, on)
        }
    }

    fun isLoud(): Boolean = runCatching { Natives.getalarmdisturb(LOW) && Natives.getalarmSoundType() == 0 }.getOrDefault(false)

    /** "Through Do Not Disturb" needs this permission from the user. */
    fun dndAllowed(c: Context): Boolean {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return true
        return nm.isNotificationPolicyAccessGranted
    }

    /** Full-screen alarm over the lock screen (Android 14+ asks the user). */
    fun fullScreenAllowed(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        val nm = c.getSystemService(NotificationManager::class.java) ?: return true
        return nm.canUseFullScreenIntent()
    }

    private var playing: Ringtone? = null

    /** Plays the low-glucose alarm sound for 5 seconds on the alarm volume. */
    fun test(c: Context, kind: Int = LOW) {
        stopTest()
        val uri = runCatching { Natives.readring(kind) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            ?: Uri.parse("android.resource://" + c.packageName + "/" + tk.glucodata.R.raw.siren)
        val r = RingtoneManager.getRingtone(c, uri) ?: return
        r.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        r.play()
        playing = r
        Handler(Looper.getMainLooper()).postDelayed({ stopTest() }, 5_000)
    }

    fun stopTest() { runCatching { playing?.stop() }; playing = null }
}
