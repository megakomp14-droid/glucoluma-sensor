/*
 * GlucoLuma Sensor. Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Intent
import android.nfc.NfcAdapter
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tk.glucodata.GlucoLumaEngine
import tk.glucodata.MainActivity
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.PrimaryButton
import tk.glucodata.glucoluma.ui.TextLink

/** "Connect a sensor": two big, plain choices — touch the phone (Libre) or scan the code (others). */
@Composable
fun BoxScope.ConnectPanel(activity: MainActivity, onClose: () -> Unit) {
    val c = LocalLuma.current
    val lang = GlucoLuma.language()
    fun t(k: String) = Texts.get(lang, k)
    val nfc = remember { NfcAdapter.getDefaultAdapter(activity) }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() }
    )
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(c.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(c.secondary.copy(alpha = 0.4f)))
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("connTitle"), fontSize = 22.sp, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.weight(1f))
            Text("✕", fontSize = 22.sp, color = c.secondary, modifier = Modifier.clickable { onClose() }.padding(6.dp))
        }
        Spacer(Modifier.height(10.dp))

        // 1. Libre: just touch the phone — reading works right here.
        LumaCard(Modifier.padding(bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pulse(c.accent)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t("connNfcTitle"), fontSize = 17.sp, fontWeight = FontWeight.Black, color = c.text)
                    Text(t("connNfcBody"), fontSize = 14.sp, color = c.secondary)
                }
            }
            when {
                nfc == null -> Text(t("connNfcNone"), fontSize = 13.sp, color = c.low, modifier = Modifier.padding(top = 8.dp))
                !nfc.isEnabled -> TextLink(t("connNfcOff"), color = c.low) {
                    runCatching { activity.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
                }
            }
        }

        // 2. SIBIONICS: everything in one place.
        LumaCard(Modifier.padding(bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🟣", fontSize = 30.sp, modifier = Modifier.width(64.dp), textAlign = TextAlign.Center)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("SIBIONICS", fontSize = 19.sp, fontWeight = FontWeight.Black, color = c.text)
                    Text(t("si_pick"), fontSize = 14.sp, color = c.secondary)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("GS1 / " + t("si_new"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(t("si_gs1Body"), fontSize = 13.sp, color = c.secondary)
            val libsReady = remember { SiLibs.installed(activity).isNotEmpty() }
            if (!libsReady && tk.glucodata.BuildConfig.SiBionics == 1) {
                TextLink("⚠ " + t("si_libs"), color = c.high) {
                    onClose(); activity.startActivity(Intent(activity, GlucoLumaSettingsActivity::class.java))
                }
            }
            Spacer(Modifier.height(8.dp))
            PrimaryButton("📷 " + t("si_scan")) {
                onClose()
                if (!GlucoLumaEngine.scanCode(activity, true)) HomeOverlay.openEngine(activity, "sensor")
            }
            TextLink(t("si_scan2"), modifier = Modifier.align(Alignment.CenterHorizontally), color = c.secondary) {
                onClose()
                if (!GlucoLumaEngine.scanCode(activity, false)) HomeOverlay.openEngine(activity, "sensor")
            }
            Spacer(Modifier.height(12.dp))
            Text("GS3", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(t("si_gs3Body"), fontSize = 13.sp, color = c.secondary)
            Spacer(Modifier.height(8.dp))
            TextLink("🔗 " + t("si_app"), color = c.secondary) {
                onClose(); activity.startActivity(Intent(activity, GlucoLumaCompanionActivity::class.java))
            }
        }

        // 3. Dexcom and others: the code on the box.
        LumaCard(Modifier.padding(bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📷", fontSize = 34.sp, modifier = Modifier.width(64.dp), textAlign = TextAlign.Center)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t("connCamTitle"), fontSize = 17.sp, fontWeight = FontWeight.Black, color = c.text)
                    Text(t("connCamBody"), fontSize = 14.sp, color = c.secondary)
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(t("connCamButton")) {
                onClose()
                if (!GlucoLumaEngine.scanCode(activity, true)) HomeOverlay.openEngine(activity, "sensor")
            }
        }

        TextLink("🟢 Dexcom G6", modifier = Modifier.align(Alignment.CenterHorizontally)) {
            onClose(); activity.startActivity(Intent(activity, GlucoLumaG6Activity::class.java))
        }
        TextLink("🔗 " + t("cp_connect"), modifier = Modifier.align(Alignment.CenterHorizontally)) {
            onClose(); activity.startActivity(Intent(activity, GlucoLumaCompanionActivity::class.java))
        }
        Text(t("connWait"), fontSize = 13.sp, color = c.secondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp))
        TextLink(t("connOther"), modifier = Modifier.align(Alignment.CenterHorizontally), color = c.secondary) {
            onClose(); HomeOverlay.openEngine(activity, "sensor")
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** A phone sending waves: shows a child what to do without words. */
@Composable
private fun Pulse(color: Color) {
    val wave = rememberInfiniteTransition(label = "nfc")
    val p by wave.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(64.dp)) {
            val center = Offset(size.width / 2, size.height / 2)
            for (i in 0..1) {
                val f = (p + i * 0.5f) % 1f
                drawCircle(color.copy(alpha = (1f - f) * 0.6f), radius = size.minDimension / 2 * (0.35f + 0.65f * f), center = center, style = Stroke(3.dp.toPx()))
            }
        }
        Text("📱", fontSize = 26.sp)
    }
}
