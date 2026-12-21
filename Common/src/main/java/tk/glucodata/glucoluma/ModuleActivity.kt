/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import tk.glucodata.GlucoLumaEngine
import tk.glucodata.glucoluma.companion.Companion as CompanionMode
import tk.glucodata.glucoluma.dexcom.G6Collector
import tk.glucodata.glucoluma.dexcom.G6Protocol

/**
 * Entry point for the GlucoLuma app. GlucoLuma shows every screen; this invisible activity
 * carries out its requests here (link the account, add a sensor from a scanned code, list or
 * end sensors, Bluetooth, Dexcom G6, companion mode) and answers with a result.
 * Values themselves go out as the public "glucodata.Minute" broadcast.
 * Commands that change anything are accepted only from the GlucoLuma app.
 */
class ModuleActivity : Activity() {
    companion object {
        const val GLUCOLUMA = "com.luma.nightscout"
        private const val P = "ua.megakomp.glucoluma.sensor."
        const val LINK = P + "LINK"
        const val STATUS = P + "STATUS"
        const val CONNECT = P + "CONNECT"
        const val SENSORS = P + "SENSORS"
        const val CODE = P + "CODE"
        const val SI_TYPE = P + "SI_TYPE"
        const val SI_TX = P + "SI_TX"
        const val LIST = P + "LIST"
        const val FINISH = P + "FINISH"
        const val BT_RESTART = P + "BT_RESTART"
        const val FINGER = P + "FINGER"
        const val PERMS = P + "PERMS"
        const val DIAG = P + "DIAG"
        const val G6 = P + "G6"
        const val G6_SET = P + "G6_SET"
        const val G6_START = P + "G6_START"
        const val G6_STATUS = P + "G6_STATUS"
        const val COMPANION = P + "COMPANION"
        const val COMP_STATUS = P + "COMP_STATUS"
        const val COMP_SET = P + "COMP_SET"
        const val ALARMS_GET = P + "ALARMS_GET"
        const val BATTERY = P + "BATTERY"
        const val FIX = P + "FIX"
        const val HISTORY = P + "HISTORY"
        const val ALARMS_SET = P + "ALARMS_SET"
        const val ALARM_TEST = P + "ALARM_TEST"
        private const val PERM_REQUEST = 7311
    }

    private var waitingForPermission = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only the linked GlucoLuma (same signing certificate) may change anything.
        val fromGlucoLuma = callingActivity?.packageName == GLUCOLUMA && (intent?.action == LINK || GlucoLumaLink.trusted(this))
        val i = intent
        runCatching {
            when (i?.action) {
                STATUS -> ok(status())
                LIST -> ok(Intent().putExtra("sensors", list()))
                DIAG -> ok(Intent().putExtra("report", runCatching { GlucoLumaEngine.bluetoothReport() }.getOrDefault("")))
                G6_STATUS -> ok(g6())
                COMP_STATUS -> ok(companion())
                CONNECT -> { HomeOverlay.pendingAction = "sensor"; home() }
                SENSORS -> startActivity(Intent(this, GlucoLumaSensorsActivity::class.java))
                G6 -> startActivity(Intent(this, GlucoLumaG6Activity::class.java))
                COMPANION -> startActivity(Intent(this, GlucoLumaCompanionActivity::class.java))
                else -> if (!fromGlucoLuma) { setResult(RESULT_CANCELED); if (i?.action == null) home() } else when (i.action) {
                    LINK -> link()
                    CODE -> code(i.getStringExtra("code").orEmpty())
                    SI_TYPE -> ok(Intent().putExtra("status",
                        GlucoLumaEngine.setSiSubtype(i.getStringExtra("name").orEmpty(), i.getIntExtra("subtype", 0))).also { afterAdd(it) })
                    SI_TX -> ok(Intent().putExtra("status",
                        GlucoLumaEngine.siTransmitter(i.getStringExtra("name").orEmpty(), i.getStringExtra("code").orEmpty(), i.getBooleanExtra("reset", true))).also { afterAdd(it) })
                    FINISH -> {
                        val done = GlucoLumaEngine.finishSensor(i.getStringExtra("serial").orEmpty())
                        setResult(if (done) RESULT_OK else RESULT_CANCELED, Intent().putExtra("sensors", list()))
                    }
                    BT_RESTART -> { btRestart(); ok(Intent()) }
                    // A meter value for the GS1 open formula (tuning only).
                    FINGER -> ok(Intent().putExtra("used", tk.glucodata.glucoluma.gs1.Gs1Accuracy.onFinger(this,
                        i.getDoubleExtra("mgdl", 0.0), i.getLongExtra("time", System.currentTimeMillis()))))
                    ALARMS_GET -> ok(AlarmBridge.get())
                    // Opens the one system page that gives the module what it lacks (see status()).
                    FIX -> { fix(i.getStringExtra("what").orEmpty()); ok(Intent()) }
                    // Readings of the last hours, to fill gaps in GlucoLuma after a break.
                    HISTORY -> {
                        // Read off the main thread (the engine's local server), then answer.
                        waitingForPermission = true
                        Thread {
                            val h = runCatching { SensorData.localHistory(300) }.getOrDefault(emptyList())
                            runOnUiThread {
                                ok(Intent().putExtra("times", h.map { it.time }.toLongArray()).putExtra("mgdl", h.map { it.mgdl }.toDoubleArray()))
                                finish()
                            }
                        }.start()
                    }
                    BATTERY -> {
                        // Ask Android to let the module run without battery limits (values every minute, night alarms).
                        @android.annotation.SuppressLint("BatteryLife")
                        val ask = Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName"))
                        runCatching { startActivity(ask) }.onFailure {
                            runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))) }
                        }
                        ok(Intent())
                    }
                    ALARMS_SET -> { AlarmBridge.set(i); ok(AlarmBridge.get()) }
                    ALARM_TEST -> { AlarmBridge.test(i.getIntExtra("kind", 0), i.getBooleanExtra("on", true)); ok(Intent()) }
                    PERMS -> if (askPermissions()) return
                    G6_SET -> { G6Collector.configure(this, i.getStringExtra("id")); ok(g6()) }
                    G6_START -> {
                        val code = i.getStringExtra("code").orEmpty()
                        val valid = G6Protocol.validCode(code)
                        if (valid) G6Collector.startSensor(this, code)
                        ok(g6().putExtra("accepted", valid))
                    }
                    COMP_SET -> { CompanionMode.setOn(this, i.getBooleanExtra("on", true)); ok(companion()) }
                    else -> setResult(RESULT_CANCELED)
                }
            }
        }.onFailure { setResult(RESULT_CANCELED) }
        if (!waitingForPermission) finish()
    }

    private fun ok(data: Intent) = setResult(RESULT_OK, data)

    private fun home() = startActivity(Intent().setClassName(this, "tk.glucodata.MainActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))

    private fun btRestart() {
        val main = GlucoLumaEngine.main()
        if (main != null) GlucoLumaEngine.restartBluetooth(main)
        else { HomeOverlay.fromApp = true; HomeOverlay.pendingAction = "btRestart"; home() }
    }

    /** After a sensor is added, make sure the engine actually searches for it over Bluetooth. */
    private fun afterAdd(result: Intent) {
        if (result.getStringExtra("status") == "added" && !GlucoLumaEngine.usesBluetooth()) btRestart()
    }

    /** A code scanned in GlucoLuma. Rare kinds that need the engine's own window go there. */
    private fun code(code: String) {
        if (code.isBlank()) { setResult(RESULT_CANCELED); return }
        val r = GlucoLumaEngine.addCode(code)
        val out = Intent().putExtra("status", r[0]).putExtra("name", r[1]).putExtra("extra", r[2])
        when (r[0]) {
            "added" -> afterAdd(out)
            "gs3", "mirror", "meter" -> {
                // GS3 asks for the account id, mirrors and meters have their own setup windows.
                HomeOverlay.fromApp = true
                HomeOverlay.pendingAction = "code:$code"
                if (r[0] == "gs3") HomeOverlay.pendingAction = "gs3:" + r[1]
                home()
            }
        }
        ok(out)
    }

    private fun askPermissions(): Boolean {
        val need = if (Build.VERSION.SDK_INT >= 31)
            arrayOf(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = need.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty() || Build.VERSION.SDK_INT < 23) { ok(Intent().putExtra("granted", true)); return false }
        waitingForPermission = true
        requestPermissions(missing.toTypedArray(), PERM_REQUEST)
        return true
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() && grantResults.all { it == android.content.pm.PackageManager.PERMISSION_GRANTED }
        ok(Intent().putExtra("granted", granted))
        if (granted) runCatching { btRestart() }
        finish()
    }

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
        if (!GlucoLumaLink.trusted(this)) { setResult(RESULT_CANCELED, Intent().putExtra("error", "signature")); return }
        val token = GlucoLumaLink.link(this)
        getSharedPreferences("glucoluma", MODE_PRIVATE).edit().putBoolean("linkedApp", true).apply()
        GlucoLumaLink.updateLauncher(this)
        GlucoLumaLink.applyOwnerTag()
        ok(status().putExtra("token", token).putExtra("ownerSecret", GlucoLumaLink.ownerSecret(this)))
    }

    /** Sensors as lines "name\ttext\t1|0" (1 = active). */
    private fun list(): ArrayList<String> = ArrayList(
        runCatching { GlucoLumaEngine.sensors().map { it.joinToString("\t") { s -> s.replace('\t', ' ') } } }.getOrDefault(emptyList())
    )

    private fun g6(): Intent = Intent()
        .putExtra("id", G6Collector.transmitterId(this))
        .putExtra("status", G6Collector.status)
        .putExtra("sensorState", G6Collector.sensorState)
        .putExtra("lastTime", G6Collector.lastTime)
        .putExtra("lastMgdl", G6Collector.lastMgdl)
        .putExtra("battery", G6Collector.battery)

    private fun companion(): Intent = Intent()
        .putExtra("on", CompanionMode.isOn(this))
        .putExtra("access", CompanionMode.hasAccess(this))
        .putExtra("listener", "$packageName/" + tk.glucodata.glucoluma.companion.CompanionListener::class.java.name)

    private fun fix(what: String) {
        val pkg = android.net.Uri.parse("package:$packageName")
        val i = when (what) {
            "notif" -> Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
            "dnd" -> Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            "full" -> if (Build.VERSION.SDK_INT >= 34) Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg) else null
            "bt" -> Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)
            else -> null
        } ?: Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        runCatching { startActivity(i) }.onFailure { runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)) } }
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
            .putExtra("bluetooth", GlucoLumaEngine.usesBluetooth())
            .putExtra("batteryOk", runCatching { getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) }.getOrDefault(true))
            .putExtra("notifOk", runCatching { androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled() }.getOrDefault(true))
            .putExtra("dndOk", runCatching { getSystemService(android.app.NotificationManager::class.java).isNotificationPolicyAccessGranted }.getOrDefault(true))
            .putExtra("fullOk", runCatching { if (Build.VERSION.SDK_INT >= 34) getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent() else true }.getOrDefault(true))
            .putExtra("btOn", runCatching { getSystemService(android.bluetooth.BluetoothManager::class.java).adapter?.isEnabled ?: true }.getOrDefault(true))
    }
}
