/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tk.glucodata.Natives
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.TextLink
import tk.glucodata.glucoluma.ui.ThemePref

/** "Alarm sounds": per alarm a melody, vibration, flash, "until I tap" and a test button. */
class GlucoLumaSoundsActivity : ComponentActivity() {
    private val lang = GlucoLuma.language()
    private fun t(k: String) = Texts.get(lang, k)
    private var picking = -1
    private var version by mutableIntStateOf(0)

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val kind = picking
        if (kind < 0 || r.resultCode != RESULT_OK) return@registerForActivityResult
        val uri: Uri? = if (Build.VERSION.SDK_INT >= 33)
            r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        else @Suppress("DEPRECATION") r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        runCatching { Natives.writering(kind, uri?.toString() ?: "", true, Natives.alarmhasflash(kind), Natives.alarmhasvibration(kind)) }
        version++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemePref.load(this)
        setContent { LumaTheme(dark = ThemePref.dark()) { Screen() } }
    }

    override fun onPause() { super.onPause(); SafeAlarms.stopTest() }

    private fun toneName(kind: Int): String {
        val raw = runCatching { Natives.readring(kind) }.getOrNull()
        if (raw.isNullOrBlank()) return t("snd_default")
        return runCatching { RingtoneManager.getRingtone(this, Uri.parse(raw)).getTitle(this) }.getOrNull() ?: t("snd_default")
    }

    @Composable
    private fun Screen() {
        val c = LocalLuma.current
        val kinds = listOf(
            SafeAlarms.LOW to ("🔴 " + t("alarmLow")),
            SafeAlarms.VERY_LOW to ("🆘 " + t("alarmVeryLow")),
            SafeAlarms.SOON_LOW to ("⏳ " + t("alarmSoon")),
            1 to ("🟠 " + t("alarmHigh")),
            SafeAlarms.LOSS to ("📶 " + t("alarmLoss")),
        )
        OrbitBackground {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✕", fontSize = 22.sp, color = c.secondary, modifier = Modifier.clickable { finish() }.padding(end = 14.dp))
                    Text("🔔 " + t("snd_title"), fontSize = 24.sp, fontWeight = FontWeight.Black, color = c.text)
                }
                Text(t("snd_intro"), fontSize = 14.sp, color = c.secondary)
                kinds.forEach { (kind, title) ->
                    @Suppress("UNUSED_VARIABLE") val v = version
                    val vibrate = runCatching { Natives.alarmhasvibration(kind) }.getOrDefault(true)
                    val flash = runCatching { Natives.alarmhasflash(kind) }.getOrDefault(false)
                    val untilTap = runCatching { Natives.readalarmduration(kind) >= 0xFFFF }.getOrDefault(true)
                    LumaCard {
                        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Black, color = c.text)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                            Text("🎵 " + toneName(kind), fontSize = 14.sp, color = c.secondary, modifier = Modifier.weight(1f))
                            TextLink(t("snd_change")) {
                                picking = kind
                                val existing = runCatching { Natives.readring(kind) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                                picker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE)
                                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing))
                            }
                        }
                        Switchy("📳 " + t("snd_vibrate"), vibrate) { on ->
                            runCatching { Natives.writering(kind, Natives.readring(kind) ?: "", true, Natives.alarmhasflash(kind), on) }; version++
                        }
                        Switchy("🔦 " + t("snd_flash"), flash) { on ->
                            runCatching { Natives.writering(kind, Natives.readring(kind) ?: "", true, on, Natives.alarmhasvibration(kind)) }; version++
                        }
                        Switchy("✋ " + t("snd_untilTap"), untilTap) { on ->
                            runCatching { Natives.writealarmduration(kind, if (on) 0xFFFF else 60) }; version++
                        }
                        TextLink("▶ " + t("alarmTest")) { SafeAlarms.test(this@GlucoLumaSoundsActivity, kind) }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    @Composable
    private fun Switchy(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
        val c = LocalLuma.current
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 4.dp)) {
            Text(title, fontSize = 15.sp, color = c.text, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
        }
    }
}
