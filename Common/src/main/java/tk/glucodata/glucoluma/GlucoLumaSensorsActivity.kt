/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.AlertDialog
import android.os.Bundle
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tk.glucodata.GlucoLumaEngine
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.Pill
import tk.glucodata.glucoluma.ui.PrimaryButton
import tk.glucodata.glucoluma.ui.TextLink
import tk.glucodata.glucoluma.ui.ThemePref

/** "My sensors": every sensor the engine knows, its details, and a plain "Stop sensor". */
class GlucoLumaSensorsActivity : ComponentActivity() {
    private val lang = GlucoLuma.language()
    private fun t(k: String) = Texts.get(lang, k)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemePref.load(this)
        setContent { LumaTheme(dark = ThemePref.dark()) { Screen() } }
    }

    @Composable
    private fun Screen() {
        val c = LocalLuma.current
        var list by remember { mutableStateOf(GlucoLumaEngine.sensors().toList()) }
        OrbitBackground {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✕", fontSize = 22.sp, color = c.secondary, modifier = Modifier.clickable { finish() }.padding(end = 14.dp))
                    Text("📡 " + t("s_title"), fontSize = 24.sp, fontWeight = FontWeight.Black, color = c.text)
                }
                if (list.isEmpty()) {
                    LumaCard {
                        Text(t("s_none"), fontSize = 16.sp, color = c.text)
                    }
                }
                list.forEach { s ->
                    val name = s[0]; val text = s[1]; val active = s[2] == "1"
                    LumaCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, fontSize = 18.sp, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.weight(1f))
                            if (active) Pill("● " + t("s_active"), c.target) else Pill(t("s_ended"), c.secondary)
                        }
                        if (text.isNotBlank()) Text(text.trim(), fontSize = 13.sp, color = c.secondary, modifier = Modifier.padding(top = 8.dp))
                        if (active) {
                            Spacer(Modifier.height(8.dp))
                            TextLink("⏹ " + t("s_stop"), color = c.low) {
                                AlertDialog.Builder(this@GlucoLumaSensorsActivity)
                                    .setTitle(name).setMessage(t("s_stopConfirm"))
                                    .setPositiveButton(t("s_stop")) { _, _ ->
                                        if (!GlucoLumaEngine.finishSensor(name)) {
                                            HomeOverlay.pendingAction = "sensor"; finish()
                                        }
                                        list = GlucoLumaEngine.sensors().toList()
                                    }
                                    .setNegativeButton(t("engCancel"), null).show()
                            }
                        }
                    }
                }
                PrimaryButton("➕ " + t("s_new")) { HomeOverlay.pendingAction = "sensor"; finish() }
                var report by remember { mutableStateOf(GlucoLumaEngine.bluetoothReport()) }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    while (true) { kotlinx.coroutines.delay(3000); report = GlucoLumaEngine.bluetoothReport(); list = GlucoLumaEngine.sensors().toList() }
                }
                LumaCard {
                    Text("🔧 " + t("s_diag"), fontSize = 16.sp, fontWeight = FontWeight.Black, color = c.text)
                    Text(report, fontSize = 12.sp, color = c.secondary, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        modifier = Modifier.padding(top = 6.dp))
                    TextLink("🔄 " + t("s_btRestart")) {
                        HomeOverlay.pendingAction = "btRestart"; finish()
                    }
                    TextLink("📤 " + t("s_diagShare")) {
                        startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                            .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "GlucoLuma Sensor\n" + report), t("s_diagShare")))
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
