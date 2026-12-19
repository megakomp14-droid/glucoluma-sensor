/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tk.glucodata.Applic
import tk.glucodata.GlucoLumaEngine
import tk.glucodata.Natives
import tk.glucodata.Notify
import tk.glucodata.glucoluma.ui.Caption
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.ThemePref

/** Expert settings in the GlucoLuma design. Each rare tool opens alone; the old page stays only for support. */
class GlucoLumaExpertActivity : ComponentActivity() {
    private val lang = GlucoLuma.language()
    private fun t(k: String) = Texts.get(lang, k)
    private var version by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemePref.load(this)
        setContent { LumaTheme(dark = ThemePref.dark()) { Screen() } }
    }

    override fun onResume() { super.onResume(); version++ }

    /** Opens one engine tool in the main window; it comes back here when closed. */
    private fun panel(id: String) { HomeOverlay.pendingAction = "panel:$id"; finish() }

    /** Actions that need the main window but show nothing. */
    private fun direct(id: String) {
        val m = GlucoLumaEngine.main()
        if (m != null) GlucoLumaEngine.panel(m, id) else panel(id)
        version++
    }

    private fun <T> eng(f: () -> T, d: T): T = runCatching(f).getOrDefault(d)

    @Composable
    private fun Screen() {
        val c = LocalLuma.current
        @Suppress("UNUSED_VARIABLE") val v = version
        OrbitBackground {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 18.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✕", fontSize = 22.sp, color = c.secondary, modifier = Modifier.clickable { finish() }.padding(end = 14.dp))
                    Text("🛠 " + t("allSettings"), fontSize = 24.sp, fontWeight = FontWeight.Black, color = c.text)
                }
                Text(t("ex_intro"), fontSize = 14.sp, color = c.secondary, modifier = Modifier.padding(bottom = 12.dp))

                Section("🔔 " + t("ex_notif")) {
                    Toggle(t("ex_always"), t("ex_alwaysHint"), eng({ Natives.getshowalways() }, true)) {
                        runCatching { Notify.glucosestatus(it) }; version++
                    }
                    Toggle(t("ex_card"), t("ex_cardHint"), LiveCard.cardOn(this@GlucoLumaExpertActivity)) {
                        LiveCard.setCard(this@GlucoLumaExpertActivity, it); version++
                    }
                    if (LiveCard.liveSupported()) {
                        Toggle(t("ex_live"), t("ex_liveHint"), LiveCard.liveOn(this@GlucoLumaExpertActivity)) {
                            LiveCard.setLive(this@GlucoLumaExpertActivity, it); version++
                        }
                        Item("✅", t("ex_liveAllow"), t("ex_liveAllowHint")) {
                            runCatching {
                                startActivity(Intent("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS").putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                            }.onFailure {
                                runCatching { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }
                            }
                        }
                    } else {
                        Text(t("ex_liveOld"), fontSize = 13.sp, color = c.secondary, modifier = Modifier.padding(vertical = 6.dp))
                    }
                    Toggle(t("ex_float"), t("ex_floatHint"), eng({ Natives.getfloatglucose() }, false)) {
                        direct(if (it) "float1" else "float0")
                    }
                    Item("🎨", t("ex_floatCfg"), t("ex_floatCfgHint")) { panel("floatcfg") }
                    Item("⏰", t("ex_reminders"), t("ex_remindersHint")) { panel("reminders") }
                    Item("🗣", t("ex_talk"), t("ex_talkHint")) { panel("talk") }
                }

                Section("☁ " + t("ex_upload")) {
                    Item("🌙", "Nightscout", t("ex_nsHint")) { panel("nightscoutUpload") }
                    Item("📘", "LibreView", t("ex_lvHint")) { panel("libreview") }
                    Item("📗", "Dexcom Clarity", t("ex_clarityHint")) { panel("clarity") }
                    if (Build.VERSION.SDK_INT >= 28) {
                        Toggle("❤ Health Connect", t("ex_healthHint"), eng({ Natives.gethealthConnect() }, false)) {
                            direct(if (it) "health1" else "health0")
                        }
                    }
                }

                Section("🔗 " + t("ex_apps")) {
                    Item("🧩", "xDrip+ / AAPS", t("ex_xdripHint")) { panel("xdrip") }
                    Item("🧩", "Glucodata", t("ex_gdHint")) { panel("glucodata") }
                    Item("🧩", "LibreLink", t("ex_llHint")) { panel("librelink") }
                    Item("🧩", "Eversense", t("ex_esHint")) { panel("eversense") }
                    Item("🌐", t("ex_web"), t("ex_webHint")) { panel("webserver") }
                }

                Section("📱 " + t("ex_phones")) {
                    Item("🔁", t("ex_mirror"), t("ex_mirrorHint")) { panel("mirror") }
                }

                Section("🎯 " + t("ex_accuracy")) {
                    Item("📏", t("ex_cal"), t("ex_calHint")) { panel("calibration") }
                    Item("🩸", t("ex_meters"), t("ex_metersHint")) { panel("meters") }
                    Item("🎯", t("g1_title"), t("g1_hint")) { startActivity(Intent(this@GlucoLumaExpertActivity, GlucoLumaGs1Activity::class.java)) }
                }

                Section("💾 " + t("ex_data")) {
                    Item("📦", t("ex_export"), t("ex_exportHint")) { panel("export") }
                }

                Section("⚙ " + t("ex_general")) {
                    Toggle(t("ex_24h"), "13:45", eng({ Natives.gethour24() }, true)) {
                        runCatching { Applic.sethour24(it) }; version++
                    }
                    Toggle(t("ex_gscan"), t("ex_gscanHint"), eng({ Natives.getGoogleScan() }, false)) {
                        runCatching { Natives.setGoogleScan(it) }; version++
                    }
                    Toggle(t("ex_nfcSound"), t("ex_nfcSoundHint"), eng({ Natives.nfcsound() }, true)) {
                        runCatching { Natives.setnfcsound(it) }; version++
                    }
                }

                Section("🧰 " + t("ex_support")) {
                    Item("🗄", t("ex_old"), t("ex_oldHint")) { HomeOverlay.pendingAction = "expertOld"; finish() }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    @Composable
    private fun Section(title: String, content: @Composable () -> Unit) {
        val c = LocalLuma.current
        LumaCard(Modifier.padding(bottom = 12.dp), padding = 14) {
            Caption(title, c.accent)
            content()
        }
    }

    @Composable
    private fun Item(icon: String, title: String, hint: String, onClick: () -> Unit) {
        val c = LocalLuma.current
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 20.sp, modifier = Modifier.width(36.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                Text(hint, fontSize = 13.sp, color = c.secondary)
            }
            Text("›", fontSize = 22.sp, color = c.secondary)
        }
    }

    @Composable
    private fun Toggle(title: String, hint: String, on: Boolean, onChange: (Boolean) -> Unit) {
        val c = LocalLuma.current
        Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                Text(hint, fontSize = 13.sp, color = c.secondary)
            }
            Spacer(Modifier.width(8.dp))
            Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
        }
    }
}
