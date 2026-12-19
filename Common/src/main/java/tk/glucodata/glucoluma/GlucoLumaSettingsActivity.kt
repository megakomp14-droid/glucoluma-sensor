/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tk.glucodata.Applic
import tk.glucodata.Natives
import tk.glucodata.glucoluma.ui.Caption
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.PrimaryButton
import tk.glucodata.glucoluma.ui.Segments
import tk.glucodata.glucoluma.ui.TextLink
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The few settings most people need, on one screen. Every value is written straight
 * into the Juggluco engine, so its alarms and graphs follow the same settings.
 * All other options stay in advanced mode.
 */
class GlucoLumaSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tk.glucodata.glucoluma.ui.ThemePref.load(this)
        setContent { LumaTheme(dark = tk.glucodata.glucoluma.ui.ThemePref.dark()) { Screen() } }
    }

    @Composable
    private fun Screen() {
        val c = LocalLuma.current
        val lang = GlucoLuma.language()
        fun t(k: String) = Texts.get(lang, k)

        // 1 is mmol/L, 2 is mg/dL. Engine values are in the chosen unit.
        var unit by remember { mutableIntStateOf(runCatching { Natives.getunit() }.getOrDefault(1).let { if (it == 2) 2 else 1 }) }
        val mmol = unit == 1
        fun eng(read: () -> Float, fallbackMgdl: Float): Float =
            runCatching { read() }.getOrNull()?.takeIf { it > 0f } ?: if (mmol) fallbackMgdl / 18.0182f else fallbackMgdl

        var targetLow by remember(unit) { mutableFloatStateOf(eng({ Natives.targetlow() }, 70f)) }
        var targetHigh by remember(unit) { mutableFloatStateOf(eng({ Natives.targethigh() }, 180f)) }
        var lowOn by remember { mutableStateOf(runCatching { Natives.hasalarmlow() }.getOrDefault(true)) }
        var highOn by remember { mutableStateOf(runCatching { Natives.hasalarmhigh() }.getOrDefault(true)) }
        var lossOn by remember { mutableStateOf(runCatching { Natives.hasalarmloss() }.getOrDefault(true)) }
        var alarmLow by remember(unit) { mutableFloatStateOf(eng({ Natives.alarmlow() }, 70f)) }
        var alarmHigh by remember(unit) { mutableFloatStateOf(eng({ Natives.alarmhigh() }, 250f)) }
        var veryLowOn by remember { mutableStateOf(runCatching { Natives.hasalarmverylow() }.getOrDefault(true)) }
        var veryLow by remember(unit) { mutableFloatStateOf(eng({ Natives.alarmverylow() }, 54f)) }
        var soonOn by remember { mutableStateOf(runCatching { Natives.hasalarmprelow() }.getOrDefault(true)) }
        var loud by remember { mutableStateOf(SafeAlarms.isLoud()) }
        var siLibs by remember { mutableStateOf(SiLibs.installed(this)) }
        var siMessage by remember { mutableStateOf<String?>(null) }
        var siBusy by remember { mutableStateOf(false) }

        fun saveAlarms() = runCatching {
            Natives.setalarms(alarmLow, alarmHigh, lowOn, highOn, Natives.hasvaluealarm(), lossOn)
        }
        fun saveAdvanced() = runCatching {
            Natives.setAdvancedAlarms(veryLow, eng({ Natives.alarmveryhigh() }, 300f), veryLowOn, Natives.hasalarmveryhigh(),
                soonOn, Natives.hasalarmprehigh(), eng({ Natives.alarmprelow() }, 76f), eng({ Natives.alarmprehigh() }, 234f))
        }
        fun saveTarget() = runCatching { Natives.setTargetRange(targetLow, targetHigh) }

        Column(
            Modifier.fillMaxSize().background(c.background).verticalScroll(rememberScrollState())
                .statusBarsPadding().navigationBarsPadding().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(t("settings"), fontSize = 30.sp, fontWeight = FontWeight.Black, color = c.text)

            LumaCard {
                Caption(t("units"), c.accent)
                Spacer(Modifier.height(8.dp))
                Segments(listOf("1" to t("mmol"), "2" to t("mgdl")), unit.toString()) { k ->
                    val u = k.toInt()
                    if (u != unit) {
                        runCatching { (application as Applic).setunit(u) }
                        unit = u
                    }
                }
            }

            LumaCard {
                Caption(t("target"), c.accent)
                Text(t("targetHint"), fontSize = 13.sp, color = c.secondary)
                Limit(t("lowLimit"), targetLow, if (mmol) 3.5f..6.5f else 63f..117f, mmol, c.low) { targetLow = it; saveTarget() }
                Limit(t("highLimit"), targetHigh, if (mmol) 7.0f..13.0f else 126f..234f, mmol, c.high) { targetHigh = it; saveTarget() }
            }

            LumaCard {
                Caption(t("alarms"), c.accent)
                Toggle("🔴 " + t("alarmLow"), lowOn) { lowOn = it; saveAlarms() }
                if (lowOn) Limit(t("below"), alarmLow, if (mmol) 3.0f..6.0f else 54f..108f, mmol, c.low) { alarmLow = it; saveAlarms() }
                Toggle("🆘 " + t("alarmVeryLow"), veryLowOn) { veryLowOn = it; saveAdvanced() }
                if (veryLowOn) Limit(t("below"), veryLow, if (mmol) 2.2f..3.9f else 40f..70f, mmol, c.veryLow) { veryLow = it; saveAdvanced() }
                Toggle("⏳ " + t("alarmSoon"), soonOn) { soonOn = it; saveAdvanced() }
                Toggle("🔊 " + t("alarmLoud"), loud) { loud = it; SafeAlarms.setLoud(it) }
                if (loud && !SafeAlarms.dndAllowed(this@GlucoLumaSettingsActivity)) TextLink(t("alarmDnd"), color = c.low) {
                    runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                }
                Spacer(Modifier.height(6.dp))
                PrimaryButton("▶ " + t("alarmTest")) { SafeAlarms.test(this@GlucoLumaSettingsActivity) }
                TextLink("🚨 " + t("alarmTrial")) {
                    if (!tk.glucodata.GlucoLumaExternal.testAlarm())
                        android.widget.Toast.makeText(this@GlucoLumaSettingsActivity, t("err_server"), android.widget.Toast.LENGTH_SHORT).show()
                }
                Text(t("alarmTrialHint"), fontSize = 12.sp, color = c.secondary)
                TextLink("🎵 " + t("snd_title") + " →") { startActivity(android.content.Intent(this@GlucoLumaSettingsActivity, GlucoLumaSoundsActivity::class.java)) }
                Toggle(t("alarmHigh"), highOn) { highOn = it; saveAlarms() }
                if (highOn) Limit(t("above"), alarmHigh, if (mmol) 8.0f..20.0f else 144f..360f, mmol, c.high) { alarmHigh = it; saveAlarms() }
                Toggle(t("alarmLoss"), lossOn) { lossOn = it; saveAlarms() }
                Text(t("alarmNote"), fontSize = 12.sp, color = c.secondary, modifier = Modifier.padding(top = 6.dp))
            }

            LumaCard {
                Caption("SIBIONICS", c.accent)
                Text(t("siBody"), fontSize = 13.sp, color = c.secondary)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (siLibs.isEmpty()) t("siNone") else t("siReady").replace("{n}", siLibs.size.toString()),
                    fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (siLibs.isEmpty()) c.secondary else c.target,
                )
                if (siLibs.isNotEmpty()) SiLibs.coverage(this@GlucoLumaSettingsActivity).forEach { (name, ok) ->
                    Text((if (ok) "✓ " else "✕ ") + name, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = if (ok) c.target else c.secondary, modifier = Modifier.padding(top = 2.dp))
                }
                siMessage?.let { Text(it, fontSize = 13.sp, color = c.secondary, modifier = Modifier.padding(top = 4.dp)) }
                Spacer(Modifier.height(8.dp))
                PrimaryButton(t("siImport"), busy = siBusy) {
                    siBusy = true
                    Thread {
                        val sources = SiLibs.availableSources(this@GlucoLumaSettingsActivity)
                        val n = if (sources.isEmpty()) -1 else runCatching { SiLibs.import(this@GlucoLumaSettingsActivity) }.getOrDefault(0)
                        runOnUiThread {
                            siBusy = false
                            siLibs = SiLibs.installed(this@GlucoLumaSettingsActivity)
                            siMessage = when {
                                n < 0 -> t("siNoSource")
                                n == 0 -> t("siNotFound")
                                else -> t("siDone")
                            }
                        }
                    }.start()
                }
                if (siLibs.isNotEmpty()) TextLink(t("siRemove"), color = c.low) {
                    SiLibs.remove(this@GlucoLumaSettingsActivity); siLibs = emptyList(); siMessage = null
                }
            }

            LumaCard {
                Caption(t("theme"), c.accent)
                Spacer(Modifier.height(8.dp))
                tk.glucodata.glucoluma.ui.Segments(
                    listOf("auto" to t("themeAuto"), "light" to "☀ " + t("themeLight"), "dark" to "🌙 " + t("themeDark")),
                    tk.glucodata.glucoluma.ui.ThemePref.mode,
                ) { tk.glucodata.glucoluma.ui.ThemePref.set(this@GlucoLumaSettingsActivity, it) }
            }

            LumaCard {
                Caption(t("reliability"), c.accent)
                Row(Modifier.fillMaxWidth().clickable {
                    runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }.padding(vertical = 10.dp)) {
                    Column {
                        Text(t("battery"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                        Text(t("batteryHint"), fontSize = 13.sp, color = c.secondary)
                    }
                }
            }

            PrimaryButton(t("done")) { finish() }
            TextLink(t("allSettings"), color = c.secondary) {
                HomeOverlay.pendingAction = "expert"; finish()
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    @Composable
    private fun Toggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val c = LocalLuma.current
        Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 15.sp, color = c.text, modifier = Modifier.weight(1f))
            Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.accentInk))
        }
    }

    /** Slider in the engine's unit: steps of 0.1 mmol/L or 1 mg/dL; saved when the finger is lifted. */
    @Composable
    private fun Limit(title: String, value: Float, range: ClosedFloatingPointRange<Float>, mmol: Boolean, color: Color, onSave: (Float) -> Unit) {
        val c = LocalLuma.current
        var local by remember(value) { mutableFloatStateOf(value.coerceIn(range)) }
        fun round(v: Float) = if (mmol) (v * 10).roundToInt() / 10f else v.roundToInt().toFloat()
        Column(Modifier.padding(top = 6.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(title, color = c.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(if (mmol) String.format(Locale.US, "%.1f", local) else local.roundToInt().toString(), color = color, fontWeight = FontWeight.Black)
            }
            Slider(
                value = local, onValueChange = { local = round(it) }, valueRange = range,
                onValueChangeFinished = { onSave(local) },
                colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = c.card2),
            )
        }
    }
}
