/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import tk.glucodata.glucoluma.dexcom.G6Collector
import tk.glucodata.glucoluma.dexcom.G6Protocol
import tk.glucodata.glucoluma.ui.Caption
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.PrimaryButton
import tk.glucodata.glucoluma.ui.TextLink
import tk.glucodata.glucoluma.ui.ThemePref
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Direct Dexcom G6: transmitter ID, sensor start with code, live status. */
class GlucoLumaG6Activity : ComponentActivity() {
    private val lang = GlucoLuma.language()
    private fun t(k: String) = Texts.get(lang, k)
    private var version by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemePref.load(this)
        askBluetooth()
        setContent { LumaTheme(dark = ThemePref.dark()) { Screen() } }
    }

    private fun askBluetooth() {
        if (Build.VERSION.SDK_INT >= 31) {
            val need = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 61)
        } else if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 61)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        G6Collector.ensure(this); version++
    }

    @Composable
    private fun Screen() {
        val c = LocalLuma.current
        @Suppress("UNUSED_VARIABLE") val v = version
        LaunchedEffect(Unit) { while (true) { delay(3_000); version++ } }
        var id by remember { mutableStateOf(G6Collector.transmitterId(this) ?: "") }
        var code by remember { mutableStateOf("") }
        val unit = SensorData.unit()
        OrbitBackground {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✕", fontSize = 22.sp, color = c.secondary, modifier = Modifier.clickable { finish() }.padding(end = 14.dp))
                    Text("🟢 Dexcom G6", fontSize = 24.sp, fontWeight = FontWeight.Black, color = c.text)
                }
                Text(t("g6_intro"), fontSize = 14.sp, color = c.secondary)

                LumaCard {
                    Caption(t("g6_status"), c.accent)
                    Text(t("g6_s_" + G6Collector.status), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.text)
                    if (G6Collector.sensorState.isNotEmpty())
                        Text(t("g6_sensor") + ": " + t("g6_st_" + G6Collector.sensorState), fontSize = 14.sp, color = c.secondary)
                    if (G6Collector.lastTime > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(unit.format(G6Collector.lastMgdl.toDouble()) + " " + t(if (unit.key == "mmol") "mmol" else "mgdl"),
                            fontSize = 30.sp, fontWeight = FontWeight.Black, color = c.text)
                        Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(G6Collector.lastTime)), fontSize = 13.sp, color = c.secondary)
                    }
                }

                LumaCard {
                    Caption("① " + t("g6_idTitle"), c.accent)
                    Text(t("g6_idHint"), fontSize = 13.sp, color = c.secondary)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(id, { id = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(6) }, singleLine = true,
                        label = { Text("Transmitter ID") }, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton(t("g6_connect"), enabled = id.length == 6) {
                        G6Collector.configure(this@GlucoLumaG6Activity, id); version++
                    }
                    if (G6Collector.transmitterId(this@GlucoLumaG6Activity) != null) {
                        TextLink(t("g6_forget"), color = c.low) {
                            G6Collector.configure(this@GlucoLumaG6Activity, null); id = ""; version++
                        }
                    }
                }

                LumaCard {
                    Caption("② " + t("g6_startTitle"), c.accent)
                    Text(t("g6_startHint"), fontSize = 13.sp, color = c.secondary)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(code, { code = it.filter { ch -> ch.isDigit() }.take(4) }, singleLine = true,
                        label = { Text(t("g6_code")) }, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    if (code.length == 4 && !G6Protocol.validCode(code))
                        Text(t("g6_badCode"), fontSize = 13.sp, color = c.low)
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton(t("g6_start"), enabled = G6Protocol.validCode(code) && G6Collector.transmitterId(this@GlucoLumaG6Activity) != null) {
                        AlertDialog.Builder(this@GlucoLumaG6Activity).setMessage(t("g6_startConfirm"))
                            .setPositiveButton(t("g6_start")) { _, _ -> G6Collector.startSensor(this@GlucoLumaG6Activity, code); version++ }
                            .setNegativeButton(t("engCancel"), null).show()
                    }
                }
                Text(t("g6_note"), fontSize = 12.sp, color = c.secondary)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
