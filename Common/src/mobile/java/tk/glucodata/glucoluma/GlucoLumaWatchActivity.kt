/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import tk.glucodata.GlucoLumaWatch
import tk.glucodata.glucoluma.ui.Caption
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.TextLink
import tk.glucodata.glucoluma.ui.ThemePref

/** "Watches": one card per kind of watch, each a single switch with a plain hint. */
class GlucoLumaWatchActivity : ComponentActivity() {
    private val lang = GlucoLuma.language()
    private fun t(k: String) = Texts.get(lang, k)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemePref.load(this)
        setContent { LumaTheme(dark = ThemePref.dark()) { Screen() } }
    }

    private fun open(url: String) = runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    @Composable
    private fun Screen() {
        val c = LocalLuma.current
        var notify by remember { mutableStateOf(runCatching { GlucoLumaWatch.notifyOn() }.getOrDefault(false)) }
        var wear by remember { mutableStateOf(runCatching { GlucoLumaWatch.wearOs() }.getOrDefault(false)) }
        var garmin by remember { mutableStateOf(runCatching { GlucoLumaWatch.garmin() }.getOrDefault(false)) }
        var server by remember { mutableStateOf(runCatching { GlucoLumaWatch.webServer() }.getOrDefault(false)) }
        var drip by remember { mutableStateOf(runCatching { GlucoLumaWatch.watchdrip() }.getOrDefault(false)) }
        var gadget by remember { mutableStateOf(runCatching { GlucoLumaWatch.gadgetbridge() }.getOrDefault(false)) }

        OrbitBackground {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✕", fontSize = 22.sp, color = c.secondary, modifier = Modifier.clickable { finish() }.padding(end = 14.dp))
                    Text("⌚ " + t("w_title"), fontSize = 24.sp, fontWeight = FontWeight.Black, color = c.text)
                }
                Text(t("w_intro"), fontSize = 14.sp, color = c.secondary)

                WatchCard("📳", t("w_any"), t("w_anyHint"), notify) {
                    notify = it; runCatching { GlucoLumaWatch.setNotify(it) }
                }
                WatchCard("⌚", "Wear OS", t("w_wearHint"), wear) {
                    wear = it; runCatching { GlucoLumaWatch.setWearOs(it) }
                }
                WatchCard("🧭", "Garmin", t("w_garminHint"), garmin) {
                    garmin = it
                    runCatching { GlucoLumaWatch.setGarmin(this@GlucoLumaWatchActivity, it) }
                    if (it && !server) { server = true; runCatching { GlucoLumaWatch.setWebServer(true) } }
                }
                if (garmin) TextLink(t("w_garminGet"), modifier = Modifier.padding(start = 4.dp)) {
                    open("https://apps.garmin.com/search?keyword=kerfstok")
                }
                WatchCard("🟠", "Xiaomi · Amazfit · Mi Band", t("w_dripHint"), drip) {
                    drip = it; runCatching { GlucoLumaWatch.setWatchdrip(it) }
                }
                if (drip) TextLink(t("w_dripGet"), modifier = Modifier.padding(start = 4.dp)) {
                    open("https://play.google.com/store/search?q=watchdrip&c=apps")
                }
                WatchCard("🔗", "Gadgetbridge", t("w_gadgetHint"), gadget) {
                    gadget = it; runCatching { GlucoLumaWatch.setGadgetbridge(it) }
                }
                WatchCard("🌐", t("w_server"), t("w_serverHint"), server) {
                    server = it; runCatching { GlucoLumaWatch.setWebServer(it) }
                }
                Text(t("w_note"), fontSize = 12.sp, color = c.secondary, modifier = Modifier.padding(bottom = 24.dp))
            }
        }
    }

    @Composable
    private fun WatchCard(icon: String, title: String, hint: String, on: Boolean, onChange: (Boolean) -> Unit) {
        val c = LocalLuma.current
        LumaCard {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onChange(!on) }) {
                Text(icon, fontSize = 30.sp, modifier = Modifier.width(48.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.Black, color = c.text)
                    Spacer(Modifier.height(2.dp))
                    Text(hint, fontSize = 13.sp, color = c.secondary)
                }
                Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
            }
        }
    }
}
