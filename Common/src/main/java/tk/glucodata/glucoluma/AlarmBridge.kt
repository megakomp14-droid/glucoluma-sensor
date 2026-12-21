/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Intent
import tk.glucodata.Applic
import tk.glucodata.Natives
import tk.glucodata.Notify
import tk.glucodata.SuperGattCallback

/**
 * GlucoLuma's alarm screen reads and changes the alarms of this module's engine, so on the
 * wearer's phone there is one set of alarms — the engine's — configured only in GlucoLuma.
 * Thresholds travel in mg/dL; the engine keeps them in the user's unit.
 * Kinds: 0 low, 1 high, 2 every new value, 4 signal loss (its "suspension" = minutes without signal),
 * 5 very low, 6 very high, 7 going low soon, 8 going high soon.
 */
object AlarmBridge {
    val KINDS = intArrayOf(0, 1, 5, 6, 7, 8, 4, 2)
    private const val MMOL = 18.0182f

    private fun toMgdl(v: Float) = if (Applic.unit == 1) v * MMOL else v
    private fun fromMgdl(v: Float) = if (Applic.unit == 1) v / MMOL else v

    fun get(): Intent {
        val i = Intent()
            .putExtra("low", toMgdl(Natives.alarmlow())).putExtra("lowOn", Natives.hasalarmlow())
            .putExtra("high", toMgdl(Natives.alarmhigh())).putExtra("highOn", Natives.hasalarmhigh())
            .putExtra("verylow", toMgdl(Natives.alarmverylow())).putExtra("verylowOn", Natives.hasalarmverylow())
            .putExtra("veryhigh", toMgdl(Natives.alarmveryhigh())).putExtra("veryhighOn", Natives.hasalarmveryhigh())
            .putExtra("prelow", toMgdl(Natives.alarmprelow())).putExtra("prelowOn", Natives.hasalarmprelow())
            .putExtra("prehigh", toMgdl(Natives.alarmprehigh())).putExtra("prehighOn", Natives.hasalarmprehigh())
            .putExtra("lossOn", Natives.hasalarmloss())
            .putExtra("valueOn", Natives.hasvaluealarm())
            .putExtra("soundType", Natives.getalarmSoundType())   // 0 alarm, 1 notification, 2 media
            .putExtra("speak", Natives.speakalarms())
            .putExtra("lossNotice", tk.glucodata.GlucoLumaWatchdog.noticeOn())
        for (k in KINDS) {
            val uri = Natives.readring(k)
            i.putExtra("uri_$k", uri)
                .putExtra("sound_$k", Natives.alarmhassound(k))
                .putExtra("vib_$k", Natives.alarmhasvibration(k))
                .putExtra("flash_$k", Natives.alarmhasflash(k))
                .putExtra("dnd_$k", Natives.getalarmdisturb(k))
                .putExtra("dur_$k", Natives.readalarmduration(k))
                .putExtra("susp_$k", Natives.readalarmsuspension(k).toInt())
                .putExtra("title_$k", runCatching { Notify.mkrings(uri, k)?.getTitle(Applic.app) }.getOrNull() ?: "")
        }
        return i
    }

    fun set(x: Intent) {
        if (x.hasExtra("low")) {
            Natives.setalarms(fromMgdl(x.getFloatExtra("low", 70f)), fromMgdl(x.getFloatExtra("high", 180f)),
                x.getBooleanExtra("lowOn", true), x.getBooleanExtra("highOn", true),
                x.getBooleanExtra("valueOn", Natives.hasvaluealarm()), x.getBooleanExtra("lossOn", Natives.hasalarmloss()))
        }
        if (x.hasExtra("soundType")) Natives.setalarmSoundType(x.getIntExtra("soundType", 0).coerceIn(0, 2))
        if (x.hasExtra("speak")) Natives.setspeakalarms(x.getBooleanExtra("speak", false))
        if (x.hasExtra("lossNotice")) tk.glucodata.GlucoLumaWatchdog.setNoticeOn(x.getBooleanExtra("lossNotice", true))
        if (x.hasExtra("verylow")) {
            Natives.setAdvancedAlarms(fromMgdl(x.getFloatExtra("verylow", 54f)), fromMgdl(x.getFloatExtra("veryhigh", 250f)),
                x.getBooleanExtra("verylowOn", false), x.getBooleanExtra("veryhighOn", false),
                x.getBooleanExtra("prelowOn", false), x.getBooleanExtra("prehighOn", false),
                fromMgdl(x.getFloatExtra("prelow", 80f)), fromMgdl(x.getFloatExtra("prehigh", 200f)))
        }
        for (k in KINDS) {
            if (!x.hasExtra("sound_$k")) continue
            Natives.writering(k, x.getStringExtra("uri_$k") ?: Natives.readring(k),
                x.getBooleanExtra("sound_$k", true), x.getBooleanExtra("flash_$k", false), x.getBooleanExtra("vib_$k", true))
            Natives.setalarmdisturb(k, x.getBooleanExtra("dnd_$k", true))
            if (x.hasExtra("dur_$k")) Natives.writealarmduration(k, x.getIntExtra("dur_$k", 30).coerceIn(3, 600))
            if (x.hasExtra("susp_$k")) SuperGattCallback.writealarmsuspension(k, x.getIntExtra("susp_$k", 15).coerceIn(0, 999).toShort())
        }
    }

    /** "Test": first press plays the alarm as it will sound, the next press stops it. */
    fun test(k: Int, on: Boolean) {
        if (!on) { Notify.stopalarm(); return }
        val ring = Notify.mkrings(Natives.readring(k), k) ?: return
        Notify.playring(ring, Natives.readalarmduration(k), Natives.alarmhassound(k), Natives.alarmhasflash(k),
            Natives.alarmhasvibration(k), Natives.getalarmdisturb(k), k)
    }
}
