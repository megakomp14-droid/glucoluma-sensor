/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView

/**
 * The full sensor-engine screen (Juggluco's original interface) is only shown on purpose:
 * after an explanation, with a "← GlucoLuma" button on top, and never after the app was
 * away for a while. Everything else lives on the GlucoLuma screens.
 */
object EngineMode {
    private const val PREFS = "glucoluma"
    private const val TAG = "glucolumaReturn"
    private const val AWAY_MS = 3 * 60_000L

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun isOpen(c: Context) = prefs(c).getBoolean("engineOpen", false)
    private fun setOpen(c: Context, on: Boolean) = prefs(c).edit().putBoolean("engineOpen", on).apply()

    /** Explains what comes next, then reveals the engine screen. `purpose`: "sensor" or "settings". */
    fun open(activity: Activity, purpose: String) {
        val lang = GlucoLuma.language()
        fun t(k: String) = Texts.get(lang, k)
        AlertDialog.Builder(activity)
            .setTitle(t(if (purpose == "sensor") "engSensorTitle" else "engSettingsTitle"))
            .setMessage(t(if (purpose == "sensor") "engSensorBody" else "engSettingsBody") + "\n\n" + t("engReturn"))
            .setPositiveButton(t("engGo")) { _, _ ->
                setOpen(activity, true)
                prefs(activity).edit().putLong("stoppedAt", 0L).apply()
                activity.finish()
            }
            .setNegativeButton(t("engCancel"), null)
            .show()
    }

    /** Back to the GlucoLuma home screen. */
    fun close(activity: Activity) {
        setOpen(activity, false)
        activity.startActivity(Intent(activity, GlucoLumaHomeActivity::class.java))
    }

    @JvmStatic
    fun onStop(activity: Activity) {
        prefs(activity).edit().putLong("stoppedAt", System.currentTimeMillis()).apply()
    }

    /** Called from the engine's MainActivity.onResume. */
    @JvmStatic
    fun onResume(activity: Activity) {
        if (!GlucoLumaHomeActivity.isEnabled(activity) || !GlucoLuma.done(activity)) { removeButton(activity); return }
        val stopped = prefs(activity).getLong("stoppedAt", 0L)
        val away = stopped > 0 && System.currentTimeMillis() - stopped > AWAY_MS
        if (!isOpen(activity) || away) {
            removeButton(activity)
            close(activity)
            return
        }
        addButton(activity)
    }

    private fun addButton(activity: Activity) {
        val root = activity.window?.decorView as? ViewGroup ?: return
        if (root.findViewWithTag<View>(TAG) != null) return
        val d = activity.resources.displayMetrics.density
        val button = TextView(activity).apply {
            tag = TAG
            text = "←  GlucoLuma"
            textSize = 16f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding((20 * d).toInt(), (12 * d).toInt(), (22 * d).toInt(), (12 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 28 * d; setColor(Color.parseColor("#E61E8C78")) }
            elevation = 8 * d
            setOnClickListener { close(activity) }
        }
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = (56 * d).toInt() }
        root.addView(button, lp)
    }

    private fun removeButton(activity: Activity) {
        val root = activity.window?.decorView as? ViewGroup ?: return
        root.findViewWithTag<View>(TAG)?.let { root.removeView(it) }
    }
}
