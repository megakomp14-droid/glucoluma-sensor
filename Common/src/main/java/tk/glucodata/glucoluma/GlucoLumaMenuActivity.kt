/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tk.glucodata.glucoluma.ui.Caption
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.OrbitBackground

/**
 * Everything the program offers, in one list. Actions that must reveal the engine
 * screen or stop the app are handed back to the home screen as a result.
 */
class GlucoLumaMenuActivity : ComponentActivity() {
    companion object {
        const val ACTION = "action"
        const val SITE = "https://glucoluma.megakomp.com.ua"
        const val SOURCE = "https://github.com/megakomp14-droid/glucoluma-sensor"
        const val SUPPORT = "mega_komp@yahoo.com"
    }

    private val lang = GlucoLuma.language()
    private fun t(k: String) = Texts.get(lang, k)

    private fun back(action: String) {
        HomeOverlay.pendingAction = action; finish()
    }

    private fun open(url: String) = runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    private fun version(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName
    }.getOrNull() ?: "?"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tk.glucodata.glucoluma.ui.ThemePref.load(this)
        setContent { LumaTheme(dark = tk.glucodata.glucoluma.ui.ThemePref.dark()) { Menu() } }
    }

    @Composable
    private fun Menu() {
        val c = LocalLuma.current
        val email = GlucoLuma.email(this)
        OrbitBackground {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 18.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✕", fontSize = 22.sp, color = c.secondary, modifier = Modifier.clickable { finish() }.padding(end = 14.dp))
                    Text(t("menu"), fontSize = 22.sp, fontWeight = FontWeight.Black, color = c.text)
                }

                // The main things — big and visible at once.
                val big: List<Pair<Triple<String, String, Color>, () -> Unit>> = listOf(
                    Triple("📡", t("connectSensor"), c.accent) to { back("sensor") },
                    Triple("🗂", t("s_title"), c.blue) to { go(GlucoLumaSensorsActivity::class.java) },
                    Triple("🔔", t("snd_title"), c.low) to { go(GlucoLumaSoundsActivity::class.java) },
                    Triple("👨‍👩‍👧", t("family"), c.violet) to { GlucoLuma.open(this@GlucoLumaMenuActivity); Unit },
                    Triple("📊", t("st_title"), c.blue) to { go(GlucoLumaStatsActivity::class.java) },
                    Triple("⌚", t("w_title"), c.accent) to {
                        runCatching { startActivity(Intent().setClassName(packageName, "tk.glucodata.glucoluma.GlucoLumaWatchActivity")) }; Unit
                    },
                )
                big.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                        row.forEach { (m, action) -> BigTile(m.first, m.second, m.third, Modifier.weight(1f)) { action() } }
                    }
                }

                Section("") {
                    Item("👤", email ?: t("m_noAccount"), if (email != null) t("cloudOn") else t("m_signInHint")) { GlucoLuma.open(this@GlucoLumaMenuActivity) }
                    Item("⚙", t("settings"), t("settingsHint")) { go(GlucoLumaSettingsActivity::class.java) }
                    Item("🔋", t("battery"), t("batteryHint")) {
                        runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                    }
                    Item("❓", t("m_help"), t("m_guideHint")) { open("$SITE/guide/") }
                    Item("✉", t("m_support"), SUPPORT) {
                        val body = "\n\n—\nGlucoLuma Sensor ${version()}\n${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n${SensorData.sensorName() ?: "-"}"
                        runCatching {
                            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT"))
                                .putExtra(Intent.EXTRA_SUBJECT, "GlucoLuma Sensor").putExtra(Intent.EXTRA_TEXT, body))
                        }
                    }
                }

                // Rarely needed — small, at the bottom.
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly) {
                    Small(t("allSettings")) { go(GlucoLumaExpertActivity::class.java) }
                    Small(t("m_about")) {
                        AlertDialog.Builder(this@GlucoLumaMenuActivity)
                            .setTitle("GlucoLuma Sensor ${version()}")
                            .setMessage(t("m_aboutBody"))
                            .setPositiveButton("OK", null)
                            .setNeutralButton(t("m_privacy")) { _, _ -> open("$SITE/privacy") }
                            .setNegativeButton(t("m_source")) { _, _ -> open(SOURCE) }
                            .show()
                    }
                    if (email != null) Small(t("m_signOut")) {
                        AlertDialog.Builder(this@GlucoLumaMenuActivity)
                            .setTitle(t("m_signOut")).setMessage(t("m_signOutConfirm"))
                            .setPositiveButton(t("m_signOut")) { _, _ ->
                                GlucoLuma.disconnect(this@GlucoLumaMenuActivity)
                                GlucoLuma.open(this@GlucoLumaMenuActivity); finish()
                            }
                            .setNegativeButton(t("engCancel"), null).show()
                    }
                    Small(t("m_exit")) {
                        AlertDialog.Builder(this@GlucoLumaMenuActivity)
                            .setTitle(t("m_exit")).setMessage(t("m_exitConfirm"))
                            .setPositiveButton(t("m_exit")) { _, _ -> back("exit") }
                            .setNegativeButton(t("engCancel"), null).show()
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    private fun go(cls: Class<*>) = startActivity(Intent(this, cls))

    @Composable
    private fun BigTile(icon: String, title: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
        val c = LocalLuma.current
        LumaCard(modifier.clickable(onClick = onClick), padding = 16) {
            Column(Modifier.fillMaxWidth().height(86.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
                Text(icon, fontSize = 30.sp)
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = c.text, maxLines = 2, lineHeight = 18.sp)
            }
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(3.dp).padding(top = 0.dp)
                .then(Modifier.background(tint.copy(alpha = 0.6f), androidx.compose.foundation.shape.RoundedCornerShape(2.dp))))
        }
    }

    @Composable
    private fun Small(text: String, onClick: () -> Unit) {
        val c = LocalLuma.current
        Text(text, fontSize = 13.sp, color = c.secondary, modifier = Modifier.clickable(onClick = onClick).padding(8.dp))
    }

    @Composable
    private fun Section(title: String, content: @Composable () -> Unit) {
        val c = LocalLuma.current
        LumaCard(Modifier.padding(bottom = 12.dp), padding = 14) {
            if (title.isNotEmpty()) Caption(title, c.accent)
            content()
        }
    }

    @Composable
    private fun Item(icon: String, title: String, hint: String, color: Color? = null, onClick: () -> Unit) {
        val c = LocalLuma.current
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 20.sp, modifier = Modifier.width(36.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color ?: c.text)
                Text(hint, fontSize = 13.sp, color = c.secondary)
            }
            Text("›", fontSize = 22.sp, color = c.secondary)
        }
    }
}
