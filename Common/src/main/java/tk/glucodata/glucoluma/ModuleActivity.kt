/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Entry point for the GlucoLuma app: it can link its account to this sensor module,
 * ask for the status and open the sensor screens. Values themselves go out as the
 * public "glucodata.Minute" broadcast. Only the GlucoLuma app may link an account.
 */
class ModuleActivity : Activity() {
    companion object {
        const val GLUCOLUMA = "com.luma.nightscout"
        const val LINK = "ua.megakomp.glucoluma.sensor.LINK"
        const val STATUS = "ua.megakomp.glucoluma.sensor.STATUS"
        const val CONNECT = "ua.megakomp.glucoluma.sensor.CONNECT"
        const val SENSORS = "ua.megakomp.glucoluma.sensor.SENSORS"
        const val CODE = "ua.megakomp.glucoluma.sensor.CODE"
        const val LIST = "ua.megakomp.glucoluma.sensor.LIST"
        const val FINISH = "ua.megakomp.glucoluma.sensor.FINISH"
        const val BT_RESTART = "ua.megakomp.glucoluma.sensor.BT_RESTART"
        const val DIAG = "ua.megakomp.glucoluma.sensor.DIAG"
        const val G6 = "ua.megakomp.glucoluma.sensor.G6"
        const val COMPANION = "ua.megakomp.glucoluma.sensor.COMPANION"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val caller = callingActivity?.packageName
        runCatching {
            when (intent?.action) {
                LINK -> if (caller == GLUCOLUMA) link() else setResult(RESULT_CANCELED)
                STATUS -> setResult(RESULT_OK, status())
                CONNECT -> { HomeOverlay.pendingAction = "sensor"; home() }
                SENSORS -> startActivity(Intent(this, GlucoLumaSensorsActivity::class.java))
                // Commands below come only from the GlucoLuma app; the user stays in GlucoLuma.
                CODE -> if (caller == GLUCOLUMA) {
                    val code = intent.getStringExtra("code").orEmpty()
                    if (code.isNotBlank()) {
                        HomeOverlay.fromApp = true
                        HomeOverlay.pendingAction = "code:$code"
                        home()
                        setResult(RESULT_OK)
                    }
                } else setResult(RESULT_CANCELED)
                LIST -> setResult(RESULT_OK, Intent().putExtra("sensors", list()))
                FINISH -> if (caller == GLUCOLUMA) {
                    val ok = tk.glucodata.GlucoLumaEngine.finishSensor(intent.getStringExtra("serial").orEmpty())
                    setResult(if (ok) RESULT_OK else RESULT_CANCELED, Intent().putExtra("sensors", list()))
                } else setResult(RESULT_CANCELED)
                BT_RESTART -> {
                    val main = tk.glucodata.GlucoLumaEngine.main()
                    if (main != null) tk.glucodata.GlucoLumaEngine.restartBluetooth(main)
                    else { HomeOverlay.fromApp = true; HomeOverlay.pendingAction = "btRestart"; home() }
                    setResult(RESULT_OK)
                }
                DIAG -> setResult(RESULT_OK, Intent().putExtra("report", runCatching { tk.glucodata.GlucoLumaEngine.bluetoothReport() }.getOrDefault("")))
                G6 -> startActivity(Intent(this, GlucoLumaG6Activity::class.java))
                COMPANION -> startActivity(Intent(this, GlucoLumaCompanionActivity::class.java))
                else -> home()
            }
        }.onFailure { setResult(RESULT_CANCELED) }
        finish()
    }

    private fun home() = startActivity(Intent().setClassName(this, "tk.glucodata.MainActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))

    private fun link() {
        val i = intent
        val upload = i.getStringExtra("uploadUrl").orEmpty()
        val email = i.getStringExtra("email").orEmpty()
        if (!upload.startsWith("https://") || email.isBlank()) { setResult(RESULT_CANCELED); return }
        val current = getSharedPreferences("glucoluma", MODE_PRIVATE).getString("uploadUrl", null)
        if (current != upload) {
            GlucoLuma.apply(this, GlucoLuma.Account(email, upload,
                i.getStringExtra("readerUrl").orEmpty(), i.getStringExtra("readerToken").orEmpty(), i.getStringExtra("session").orEmpty()))
        }
        i.getStringExtra("lang")?.takeIf { it.isNotBlank() }?.let { GlucoLuma.setLanguage(this, it) }
        getSharedPreferences("glucoluma", MODE_PRIVATE).edit().putBoolean("linkedApp", true).apply()
        setResult(RESULT_OK, status())
    }

    /** Sensors as lines "name\ttext\t1|0" (1 = active). */
    private fun list(): ArrayList<String> = ArrayList(
        runCatching { tk.glucodata.GlucoLumaEngine.sensors().map { it.joinToString("\t") { s -> s.replace('\t', ' ') } } }.getOrDefault(emptyList())
    )

    private fun status(): Intent {
        val last = runCatching { SensorData.latest() }.getOrNull()
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        return Intent()
            .putExtra("version", version)
            .putExtra("sensor", runCatching { SensorData.sensorName() }.getOrNull())
            .putExtra("hasSensor", runCatching { SensorData.hasSensor() }.getOrDefault(false))
            .putExtra("lastTime", last?.time ?: 0L)
            .putExtra("lastMgdl", last?.mgdl ?: 0.0)
            .putExtra("linked", GlucoLuma.email(this) != null)
    }
}
