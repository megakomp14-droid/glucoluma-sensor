/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import tk.glucodata.GlucoLumaEngine
import tk.glucodata.MainActivity

/**
 * Puts the GlucoLuma screen on top of the engine inside the engine's own window and
 * decides what Back does. The old engine screen is only revealed on purpose, from
 * "Expert settings" / "Other ways to connect", with a "← GlucoLuma" button to return.
 */
object HomeOverlay {
    private const val TAG = "glucolumaHome"
    private const val BUTTON = "glucolumaReturn"
    private const val AWAY_MS = 3 * 60_000L

    /** Set by the menu and settings screens; handled when the main window comes back. */
    @JvmStatic var pendingAction: String? = null

    private var ui: HomeUi? = null
    private var layer: View? = null
    private var owner: MainActivity? = null
    private var engineOpen = false
    /** A single engine panel opened from the new Expert screen: back to that screen when it closes. */
    private var panelMode = false
    private var stoppedAt = 0L
    private var askedBt = 0L

    private fun attach(a: MainActivity) {
        val root = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (owner === a && layer != null && layer!!.parent != null) return
        val home = HomeUi(a)
        // A clickable frame swallows touches the screen doesn't use, so nothing reaches the engine below.
        val frame = FrameLayout(a).apply {
            tag = TAG
            isClickable = true
            isFocusable = true
            setBackgroundColor(Color.TRANSPARENT)
            addView(home.view(), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        a.addContentView(frame, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        ui = home; layer = frame; owner = a
        // After a rotation the window is new: keep showing what was shown before.
        render(a)
        a.onBackPressedDispatcher.addCallback(a, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = back(a)
        })
    }

    private fun back(a: MainActivity) {
        val home = ui
        when {
            home != null && home.connectOpen -> home.connectOpen = false
            // An engine panel stacked above us closes first.
            GlucoLumaEngine.openPanels() > 0 -> GlucoLumaEngine.back(a)
            engineOpen -> if (!GlucoLumaEngine.back(a)) closeEngine(a)
            else -> a.moveTaskToBack(true)
        }
    }

    /** From MainActivity.onResume. */
    @JvmStatic
    fun onResume(a: MainActivity) {
        if (!GlucoLuma.done(a)) return
        SafeAlarms.applyDefaults(a)
        // Values every minute, as with Juggluco: reconnect to the sensor immediately after each drop.
        run {
            val p = a.getSharedPreferences("glucoluma", android.content.Context.MODE_PRIVATE)
            if (!p.getBoolean("autoconnectV1", false)) {
                GlucoLumaEngine.keepConnected()
                p.edit().putBoolean("autoconnectV1", true).apply()
            }
        }
        // Without "Nearby devices" the sensor is never reached (0 Bluetooth packets).
        if (System.currentTimeMillis() - askedBt > 60_000L) {
            askedBt = System.currentTimeMillis()
            if (GlucoLumaEngine.ensureBluetooth(a)) {
                // A sensor that is not on the Bluetooth list is never searched for.
                runCatching {
                    if (SensorData.hasSensor() && (!tk.glucodata.Natives.getusebluetooth() || tk.glucodata.SensorBluetooth.blueone == null))
                        GlucoLumaEngine.restartBluetooth(a)
                }
            }
        }
        if (syncSkin(a)) { a.recreate(); return }
        attach(a)
        if (engineOpen && stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > AWAY_MS) engineOpen = false
        stoppedAt = 0L
        render(a)
        pendingAction?.let { pendingAction = null; handle(a, it) }
        openGlucoLumaInstead(a)
    }

    /**
     * When the module is linked to GlucoLuma, tapping the module's icon opens GlucoLuma:
     * the user does everything there. (Only for the launcher icon; NFC and GlucoLuma's own
     * requests still reach the module.)
     */
    private fun openGlucoLumaInstead(a: MainActivity) {
        val i = a.intent ?: return
        // A Libre scanned with NFC while GlucoLuma was open: let the engine read it, then go back.
        if (i.action == android.nfc.NfcAdapter.ACTION_TECH_DISCOVERED || i.action == android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED ||
            i.action == android.nfc.NfcAdapter.ACTION_TAG_DISCOVERED) {
            val linked = a.getSharedPreferences("glucoluma", android.content.Context.MODE_PRIVATE).getBoolean("linkedApp", false)
            if (linked && GlucoLumaLink.trusted(a) && !i.getBooleanExtra("glReturned", false)) {
                i.putExtra("glReturned", true)
                a.window.decorView.postDelayed({
                    if (GlucoLumaEngine.openPanels() == 0) runCatching {
                        a.packageManager.getLaunchIntentForPackage(GlucoLumaLink.APP)?.let { a.startActivity(it) }
                        a.moveTaskToBack(true)
                    }
                }, 3000)
            }
            return
        }
        if (i.action != android.content.Intent.ACTION_MAIN || i.categories?.contains(android.content.Intent.CATEGORY_LAUNCHER) != true) return
        i.removeCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val linked = a.getSharedPreferences("glucoluma", android.content.Context.MODE_PRIVATE).getBoolean("linkedApp", false)
        if (!linked || !GlucoLumaLink.trusted(a)) return
        val launch = a.packageManager.getLaunchIntentForPackage(GlucoLumaLink.APP) ?: return
        runCatching { a.startActivity(launch); a.moveTaskToBack(true) }
    }

    /** The engine's own windows follow the GlucoLuma light / dark choice. */
    private fun syncSkin(a: MainActivity): Boolean {
        tk.glucodata.glucoluma.ui.ThemePref.load(a)
        val dark = when (tk.glucodata.glucoluma.ui.ThemePref.mode) {
            "light" -> false
            "dark" -> true
            else -> (a.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        return runCatching {
            Class.forName("tk.glucodata.GlucoLumaSkin").getMethod("sync", Boolean::class.javaPrimitiveType).invoke(null, dark) as Boolean
        }.getOrDefault(false)
    }

    /** From MainActivity.onStop. */
    @JvmStatic
    fun onStop(a: MainActivity) { stoppedAt = System.currentTimeMillis() }

    /** From MainActivity when a sensor touches the phone (NFC). */
    @JvmStatic
    fun onScan(a: MainActivity) {
        a.runOnUiThread { ui?.scanAt = System.currentTimeMillis() }
    }

    /** Set while a request from the GlucoLuma app is handled here; we go back to it afterwards. */
    @JvmStatic var fromApp = false

    fun handle(a: MainActivity, action: String) {
        if (action.startsWith("gs3:")) {
            GlucoLumaEngine.gs3Number(a, action.removePrefix("gs3:"))
            fromApp = false
            return
        }
        if (action.startsWith("code:")) {
            val ok = GlucoLumaEngine.connectCode(a, action.removePrefix("code:"))
            // Return to GlucoLuma unless the engine asks something (sensor type, transmitter id).
            if (fromApp) a.window.decorView.postDelayed({
                fromApp = false
                if (ok && GlucoLumaEngine.openPanels() == 0) a.moveTaskToBack(true)
            }, 1500)
            return
        }
        when (action) {
            "sensor" -> ui?.connectOpen = true
            "backToApp" -> a.moveTaskToBack(true)
            "expert" -> runCatching { a.startActivity(android.content.Intent(a, GlucoLumaExpertActivity::class.java)) }
            "expertOld" -> openPanel(a, "settings")
            "btRestart" -> {
                runCatching { GlucoLumaEngine.restartBluetooth(a) }
                if (fromApp) { fromApp = false; a.moveTaskToBack(true) }
                runCatching { android.widget.Toast.makeText(a, "Bluetooth ↻", android.widget.Toast.LENGTH_SHORT).show() }
            }
            "share" -> ui?.share()
            "exit" -> tk.glucodata.GlucoLumaExit.exit(a)
            else -> if (action.startsWith("panel:")) openPanel(a, action.removePrefix("panel:"))
        }
    }

    private fun openPanel(a: MainActivity, id: String) {
        panelMode = true
        engineOpen = true
        render(a)
        if (!GlucoLumaEngine.panel(a, id)) { panelMode = false; closeEngine(a); return }
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        var seen = false
        val started = System.currentTimeMillis()
        val tick = object : Runnable {
            override fun run() {
                if (!panelMode || !engineOpen) { panelMode = false; return }
                val n = GlucoLumaEngine.openPanels()
                if (n > 0) seen = true
                if (seen && n == 0) {
                    panelMode = false
                    closeEngine(a)
                    runCatching { a.startActivity(android.content.Intent(a, GlucoLumaExpertActivity::class.java)) }
                    return
                }
                if (!seen && System.currentTimeMillis() - started > 2_000) { panelMode = false; return }
                h.postDelayed(this, 400)
            }
        }
        h.postDelayed(tick, 400)
    }

    /** Explains what comes next, then reveals the engine screen. */
    fun openEngine(a: MainActivity, purpose: String) {
        val lang = GlucoLuma.language()
        fun t(k: String) = Texts.get(lang, k)
        AlertDialog.Builder(a)
            .setTitle(t(if (purpose == "sensor") "engSensorTitle" else "engSettingsTitle"))
            .setMessage(t(if (purpose == "sensor") "engSensorBody" else "engSettingsBody") + "\n\n" + t("engReturn"))
            .setPositiveButton(t("engGo")) { _, _ -> engineOpen = true; render(a) }
            .setNegativeButton(t("engCancel"), null)
            .show()
    }

    fun closeEngine(a: MainActivity) { engineOpen = false; panelMode = false; render(a) }

    /** True while the GlucoLuma screen (not the engine) is what the user sees. */
    @JvmStatic fun homeShown(): Boolean = layer != null && (!engineOpen || panelMode)

    private fun render(a: MainActivity) {
        layer?.visibility = if (engineOpen) View.GONE else View.VISIBLE
        runCatching { a.applyScreenOrientation(a.resources.configuration) }
        val root = a.window?.decorView as? ViewGroup ?: return
        val existing = root.findViewWithTag<View>(BUTTON)
        if (!engineOpen) { existing?.let { root.removeView(it) }; return }
        if (existing != null) return
        val d = a.resources.displayMetrics.density
        val button = TextView(a).apply {
            tag = BUTTON
            text = "←  GlucoLuma"
            textSize = 16f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding((20 * d).toInt(), (12 * d).toInt(), (22 * d).toInt(), (12 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 28 * d; setColor(Color.parseColor("#E61E8C78")) }
            elevation = 8 * d
            setOnClickListener { closeEngine(a) }
        }
        root.addView(button, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = (56 * d).toInt() })
    }
}
