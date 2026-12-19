/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma.companion

import android.app.Notification
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import tk.glucodata.Log

/** Reads the glucose notification of the sensor maker's app (companion mode). */
class CompanionListener : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())

    override fun onListenerConnected() {
        runCatching { activeNotifications?.forEach { handle(it) } }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) handle(sbn)
    }

    private fun handle(sbn: StatusBarNotification) {
        try {
            val pkg = sbn.packageName ?: return
            if (pkg == packageName) return
            synchronized(Companion.recentPackages) {
                Companion.recentPackages[pkg] = System.currentTimeMillis()
                if (Companion.recentPackages.size > 60) Companion.recentPackages.remove(Companion.recentPackages.keys.first())
            }
            if (!Companion.isOn(this) || !Companion.accepts(this, pkg)) return
            val n = sbn.notification ?: return
            val e = n.extras
            val texts = mutableListOf<CharSequence?>(
                e?.getCharSequence(Notification.EXTRA_TITLE), e?.getCharSequence(Notification.EXTRA_TEXT),
                e?.getCharSequence(Notification.EXTRA_BIG_TEXT), e?.getCharSequence(Notification.EXTRA_SUB_TEXT),
                e?.getCharSequence(Notification.EXTRA_INFO_TEXT), n.tickerText,
            )
            val direct = CompanionParser.parse(texts)
            if (direct != null) { Companion.onValue(pkg, direct, System.currentTimeMillis()); return }
            // Custom notification layouts: inflate them and read their text views, like xDrip+ does.
            @Suppress("DEPRECATION")
            val views = listOfNotNull(n.contentView, n.bigContentView)
            if (views.isEmpty()) return
            main.post {
                try {
                    val found = mutableListOf<CharSequence?>()
                    views.forEach { rv -> collect(inflate(rv) ?: return@forEach, found) }
                    CompanionParser.parse(found)?.let { Companion.onValue(pkg, it, System.currentTimeMillis()) }
                } catch (t: Throwable) { Log.stack("CompanionListener", t) }
            }
        } catch (t: Throwable) {
            Log.stack("CompanionListener", t)
        }
    }

    private fun inflate(rv: RemoteViews): View? = runCatching {
        val ctx = createPackageContext(rv.`package`, 0)
        rv.apply(ctx, FrameLayout(ctx))
    }.getOrNull()

    private fun collect(v: View, out: MutableList<CharSequence?>) {
        if (v is TextView) out.add(v.text)
        if (v is ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i), out)
    }
}
