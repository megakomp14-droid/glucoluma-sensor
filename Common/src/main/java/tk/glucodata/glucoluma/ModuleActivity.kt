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
