/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.AlertDialog
import android.content.Intent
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import tk.glucodata.glucoluma.gs1.Gs1Accuracy
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.PrimaryButton
import tk.glucodata.glucoluma.ui.TextLink
import tk.glucodata.glucoluma.ui.ThemePref
import java.io.File
import java.util.Locale

/** SIBIONICS GS1 accuracy: official vendor value vs the open figure, from the double-check file. */
class GlucoLumaGs1Activity : ComponentActivity() {
    private val lang = GlucoLuma.language()
    private fun t(k: String) = Texts.get(lang, k)
    private var version by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemePref.load(this)
        setContent { LumaTheme(dark = ThemePref.dark()) { Screen() } }
    }

    override fun onResume() { super.onResume(); version++ }

    private fun f1(v: Double) = String.format(Locale.US, "%.1f", v)

    @Composable
    private fun Screen() {
        val c = LocalLuma.current
        @Suppress("UNUSED_VARIABLE") val v = version
        val s = Gs1Accuracy.summary(this)
        OrbitBackground {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✕", fontSize = 22.sp, color = c.secondary, modifier = Modifier.clickable { finish() }.padding(end = 14.dp))
                    Text("🎯 " + t("g1_title"), fontSize = 24.sp, fontWeight = FontWeight.Black, color = c.text)
                }
                Text(t("g1_intro"), fontSize = 14.sp, color = c.secondary)
                LumaCard {
                    Text("📶 " + t("g1_frames"), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text)
                    Text(t("g1_plain") + ": " + Gs1Accuracy.plainFrames + "   ·   " + t("g1_enc") + ": " + Gs1Accuracy.encryptedFrames,
                        fontSize = 14.sp, color = c.secondary, modifier = Modifier.padding(top = 4.dp))
                    Text(
                        when {
                            Gs1Accuracy.plainFrames == 0 && Gs1Accuracy.encryptedFrames == 0 -> "⚠ " + t("g1_none")
                            Gs1Accuracy.plainFrames > 0 && s == null -> "⚠ " + t("g1_noOfficial")
                            else -> "✅ " + t("g1_flow")
                        }, fontSize = 13.sp, color = c.text, modifier = Modifier.padding(top = 6.dp),
                    )
                }
                LumaCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t("g1_dual"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                            Text(t("g1_dualHint"), fontSize = 13.sp, color = c.secondary)
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(Gs1Accuracy.isOn(this@GlucoLumaGs1Activity), { Gs1Accuracy.setOn(this@GlucoLumaGs1Activity, it); version++ },
                            colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
                    }
                }
                if (s == null) {
                    LumaCard {
                        Text(t("g1_empty"), fontSize = 15.sp, color = c.text)
                        if (Gs1Accuracy.encryptedFrames > 0 && Gs1Accuracy.plainFrames == 0)
                            Text("⚠ " + t("g1_newsi"), fontSize = 14.sp, color = c.high, modifier = Modifier.padding(top = 8.dp))
                    }
                } else {
                    LumaCard {
                        Text(t("g1_pairs") + ": " + s.n, fontSize = 17.sp, fontWeight = FontWeight.Black, color = c.text)
                        Text((s.first ?: "") + " — " + (s.lastTime ?: ""), fontSize = 12.sp, color = c.secondary)
                        Spacer(Modifier.height(10.dp))
                        Metric("MARD", f1(s.mard) + " %", if (s.mard <= 12) c.target else if (s.mard <= 18) c.high else c.low)
                        Metric(t("g1_within"), f1(s.within15) + " %", if (s.within15 >= 85) c.target else if (s.within15 >= 70) c.high else c.low)
                        Metric(t("g1_bias"), (if (s.meanDiff >= 0) "+" else "") + f1(s.meanDiff) + " " + t("mmol"), c.text)
                        Metric(t("g1_rawGap"), (if (s.rawMeanGap >= 0) "+" else "") + f1(s.rawMeanGap) + " " + t("mmol"), c.secondary)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            when {
                                s.n < 300 -> "⏳ " + t("g1_more")
                                s.mard <= 12 && s.within15 >= 85 -> "✅ " + t("g1_good")
                                else -> "⚠ " + t("g1_bad")
                            }, fontSize = 14.sp, color = c.text,
                        )
                    }
                    LumaCard {
                        Text(t("g1_last"), fontSize = 16.sp, fontWeight = FontWeight.Black, color = c.text)
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            Text(t("g1_time"), Modifier.weight(1.4f), fontSize = 12.sp, color = c.secondary)
                            Text(t("g1_official"), Modifier.weight(1f), fontSize = 12.sp, color = c.secondary)
                            Text(t("g1_open"), Modifier.weight(1f), fontSize = 12.sp, color = c.secondary)
                            Text("°C", Modifier.weight(0.6f), fontSize = 12.sp, color = c.secondary)
                        }
                        s.last.forEach { r ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text(r.time.takeLast(8).take(5), Modifier.weight(1.4f), fontSize = 14.sp, color = c.text)
                                Text(f1(r.official), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.text)
                                Text(f1(r.open), Modifier.weight(1f), fontSize = 14.sp, color = c.text)
                                Text(f1(r.temp), Modifier.weight(0.6f), fontSize = 14.sp, color = c.secondary)
                            }
                        }
                    }
                    PrimaryButton("📤 " + t("g1_share")) { share() }
                    TextLink("🗑 " + t("g1_clear"), color = c.low) {
                        AlertDialog.Builder(this@GlucoLumaGs1Activity).setMessage(t("g1_clearConfirm"))
                            .setPositiveButton(t("g1_clear")) { _, _ -> Gs1Accuracy.clear(this@GlucoLumaGs1Activity); version++ }
                            .setNegativeButton(t("engCancel"), null).show()
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    @Composable
    private fun Metric(name: String, value: String, color: androidx.compose.ui.graphics.Color) {
        val c = LocalLuma.current
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontSize = 15.sp, color = c.text, modifier = Modifier.weight(1f))
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Black, color = color)
        }
    }

    private fun share() {
        runCatching {
            val dir = File(cacheDir, "juggluco-chat-exports").apply { mkdirs() }
            val out = File(dir, "GlucoLuma-GS1-accuracy.csv")
            Gs1Accuracy.file(this).copyTo(out, overwrite = true)
            val uri = FileProvider.getUriForFile(this, "$packageName.chat.exports", out)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv")
                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), t("g1_share")))
        }.onFailure { android.widget.Toast.makeText(this, it.message ?: "error", android.widget.Toast.LENGTH_LONG).show() }
    }
}
