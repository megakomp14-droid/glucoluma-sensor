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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import tk.glucodata.glucoluma.companion.Companion
import tk.glucodata.glucoluma.ui.Caption
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.PrimaryButton
import tk.glucodata.glucoluma.ui.ThemePref
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Companion mode: other sensors through their maker's app, like xDrip+. */
class GlucoLumaCompanionActivity : ComponentActivity() {
    private val lang = GlucoLuma.language()
    private fun t(k: String) = Texts.get(lang, k)
    private var version by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemePref.load(this)
        setContent { LumaTheme(dark = ThemePref.dark()) { Screen() } }
    }

    override fun onResume() { super.onResume(); version++ }

    private fun label(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private fun installed(pkg: String) = runCatching { packageManager.getApplicationInfo(pkg, 0); true }.getOrDefault(false)

    @Composable
    private fun Screen() {
        val c = LocalLuma.current
        @Suppress("UNUSED_VARIABLE") val v = version
        LaunchedEffect(Unit) { while (true) { delay(5_000); version++ } }
        val access = Companion.hasAccess(this)
        val unit = SensorData.unit()
        OrbitBackground {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✕", fontSize = 22.sp, color = c.secondary, modifier = Modifier.clickable { finish() }.padding(end = 14.dp))
                    Text("🔗 " + t("cp_title"), fontSize = 24.sp, fontWeight = FontWeight.Black, color = c.text)
                }
                Text(t("cp_intro"), fontSize = 14.sp, color = c.secondary)

                LumaCard {
                    if (access) {
                        Text("✅ " + t("cp_accessOk"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.target)
                    } else {
                        Text("① " + t("cp_accessNeed"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(t("cp_grant")) {
                            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("cp_on"), fontSize = 15.sp, color = c.text, modifier = Modifier.weight(1f))
                        Switch(Companion.isOn(this@GlucoLumaCompanionActivity), { Companion.setOn(this@GlucoLumaCompanionActivity, it); version++ },
                            colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
                    }
                }

                LumaCard {
                    Caption(t("cp_last"), c.accent)
                    if (Companion.lastTime > 0) {
                        Text(unit.format(Companion.lastValue) + " " + t(if (unit.key == "mmol") "mmol" else "mgdl"),
                            fontSize = 30.sp, fontWeight = FontWeight.Black, color = c.text)
                        Text(label(Companion.lastSource) + " · " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(Companion.lastTime)),
                            fontSize = 13.sp, color = c.secondary)
                    } else {
                        Text(t("cp_waiting"), fontSize = 14.sp, color = c.secondary)
                    }
                }

                LumaCard {
                    Caption(t("cp_supported"), c.accent)
                    Companion.KNOWN.values.distinct().forEach { name ->
                        Text("• $name", fontSize = 14.sp, color = c.text, modifier = Modifier.padding(vertical = 2.dp))
                    }
                    Text(t("cp_supportedHint"), fontSize = 12.sp, color = c.secondary, modifier = Modifier.padding(top = 6.dp))
                }

                val others = synchronized(Companion.recentPackages) { Companion.recentPackages.keys.toList() }
                    .filter { Companion.knownName(it) == null && it != packageName && installed(it) }
                val extra = Companion.extraApps(this@GlucoLumaCompanionActivity)
                if (others.isNotEmpty() || extra.isNotEmpty()) {
                    LumaCard {
                        Caption(t("cp_other"), c.accent)
                        Text(t("cp_otherHint"), fontSize = 12.sp, color = c.secondary)
                        (extra + others).distinct().forEach { pkg ->
                            val on = pkg in extra
                            Row(Modifier.fillMaxWidth().clickable { Companion.setExtra(this@GlucoLumaCompanionActivity, pkg, !on); version++ }
                                .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(label(pkg), fontSize = 15.sp, color = c.text, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                Switch(on, { Companion.setExtra(this@GlucoLumaCompanionActivity, pkg, it); version++ },
                                    colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
                            }
                        }
                    }
                }
                Text(t("cp_note"), fontSize = 12.sp, color = c.secondary)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
