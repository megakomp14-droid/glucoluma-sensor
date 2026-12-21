/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Icon
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import tk.glucodata.Applic
import tk.glucodata.Log
import tk.glucodata.Natives
import tk.glucodata.Notify
import tk.glucodata.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * The glucose notification in GlucoLuma style, like the iPhone Live Activity:
 * big coloured value, trend arrow, change, time and a 3-hour mini chart.
 * On Android 16+ it becomes a "Live Update": a chip in the status bar and a card on the lock screen.
 */
object LiveCard {
    private const val TAG = "LiveCard"
    private const val PREFS = "glucoluma"
    private const val KEY_LIVE = "liveUpdates"
    private const val KEY_CARD = "liveCard"
    private const val WINDOW = 3 * 3_600_000L

    private val times = ArrayDeque<Long>()
    private val values = ArrayDeque<Double>()
    @Volatile private var seeded = false

    private fun prefs(c: Context = Applic.app) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Android 16 status-bar chip / lock-screen Live Update. */
    @JvmStatic fun liveOn(c: Context): Boolean = prefs(c).getBoolean(KEY_LIVE, true)
    @JvmStatic fun setLive(c: Context, on: Boolean) { prefs(c).edit().putBoolean(KEY_LIVE, on).apply(); refresh() }
    /** Our card instead of the engine's picture. */
    @JvmStatic fun cardOn(c: Context): Boolean = prefs(c).getBoolean(KEY_CARD, true)
    @JvmStatic fun setCard(c: Context, on: Boolean) { prefs(c).edit().putBoolean(KEY_CARD, on).apply(); refresh() }
    @JvmStatic fun liveSupported(): Boolean = Build.VERSION.SDK_INT >= 36

    private fun refresh() { runCatching { Notify.glucosestatus(Natives.getshowalways()) } }

    private fun mmol() = runCatching { Natives.getunit() == 1 }.getOrDefault(true)
    private fun toMgdl(v: Float) = if (mmol()) v * 18.0182 else v.toDouble()
    private fun fmt(mgdl: Double) = if (mmol()) String.format(Locale.US, "%.1f", mgdl / 18.0182) else Math.round(mgdl).toString()
    private fun t(k: String) = Texts.get(GlucoLuma.language(), k)

    @Synchronized
    private fun record(time: Long, mgdl: Double) {
        if (mgdl <= 0) return
        if (times.isNotEmpty() && abs(times.last() - time) < 30_000) { times.removeLast(); values.removeLast() }
        if (times.isEmpty() || time > times.last()) { times.addLast(time); values.addLast(mgdl) }
        val cut = time - WINDOW
        while (times.isNotEmpty() && times.first() < cut) { times.removeFirst(); values.removeFirst() }
    }

    private fun seed() {
        if (seeded) return
        seeded = true
        Thread {
            runCatching {
                val h = SensorData.localHistory(40)
                synchronized(this) {
                    val t0 = times.toList(); val v0 = values.toList()
                    times.clear(); values.clear()
                    h.sortedBy { it.time }.forEach { record(it.time, it.mgdl) }
                    t0.indices.forEach { record(t0[it], v0[it]) }
                }
            }
        }.start()
    }

    @Synchronized
    private fun snapshot(): Pair<List<Long>, List<Double>> = times.toList() to values.toList()

    private fun thresholds(): Pair<Double, Double> {
        val k = if (mmol()) 18.0182 else 1.0
        val lo = runCatching { Natives.targetlow() * k }.getOrDefault(70.0)
        val hi = runCatching { Natives.targethigh() * k }.getOrDefault(180.0)
        return if (lo in 40.0..150.0 && hi in 100.0..400.0 && lo < hi) lo to hi else 70.0 to 180.0
    }

    private fun zoneColor(mgdl: Double, lo: Double, hi: Double) = when {
        mgdl < 54 -> Color.rgb(201, 30, 98)
        mgdl < lo -> Color.rgb(224, 64, 64)
        mgdl > 250 -> Color.rgb(230, 106, 30)
        mgdl > hi -> Color.rgb(214, 150, 20)
        else -> Color.rgb(24, 160, 110)
    }

    private fun zoneText(mgdl: Double, lo: Double, hi: Double) = when {
        mgdl < 54 -> t("st_veryLow")
        mgdl < lo -> t("st_low")
        mgdl > 250 -> t("st_veryHigh")
        mgdl > hi -> t("st_high")
        else -> t("st_inRange")
    }

    private fun arrow(rate: Float): String = when {
        rate.isNaN() -> ""
        rate >= 2f -> "⇈"
        rate >= 1f -> "↑"
        rate >= 0.5f -> "↗"
        rate > -0.5f -> "→"
        rate > -1f -> "↘"
        rate > -2f -> "↓"
        else -> "⇊"
    }

    /** Fills the builder. Returns false to let the engine draw its own notification. */
    @JvmStatic
    fun apply(b: Notification.Builder, kind: Int, glvalue: Float, time: Long, rate: Float, alarm: Boolean): Boolean {
        return try {
            val c = Applic.app
            if (!cardOn(c) || glvalue <= 0f || glvalue.isNaN()) return false
            seed()
            val mgdl = toMgdl(glvalue)
            record(time, mgdl)
            // The wearer's phone shows this one card (GlucoLuma shows none there); a tap opens GlucoLuma.
            runCatching {
                c.packageManager.getLaunchIntentForPackage(ModuleActivity.GLUCOLUMA)?.let { open ->
                    if (GlucoLumaLink.trusted(c)) {
                        val pi = android.app.PendingIntent.getActivity(c, 7712,
                            open.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
                        b.setContentIntent(pi)
                        // A sugar alarm wakes a locked screen and shows GlucoLuma over it.
                        if (alarm) b.setFullScreenIntent(pi, true)
                    }
                }
            }
            val (lo, hi) = thresholds()
            val color = zoneColor(mgdl, lo, hi)
            val value = fmt(mgdl)
            val arr = arrow(rate)
            val glucoseAlarm = kind < 2 || kind > 4
            val status = if (glucoseAlarm) Notify.alarmtext(kind) else zoneText(mgdl, lo, hi)
            val (ts, vs) = snapshot()
            var delta: Double? = null
            for (i in ts.indices.reversed()) {
                val age = time - ts[i]
                if (age in 3 * 60_000L..16 * 60_000L) { delta = mgdl - vs[i]; break }
            }
            val unit = t(if (mmol()) "mmol" else "mgdl")
            val clock = SimpleDateFormat(if (android.text.format.DateFormat.is24HourFormat(c)) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date(time))
            val deltaText = delta?.let {
                val sign = if (it > 0.5) "+" else if (it < -0.5) "−" else "±"
                sign + (if (mmol()) String.format(Locale.US, "%.1f", abs(it) / 18.0182) else Math.round(abs(it)).toString())
            }
            val sub = listOfNotNull(deltaText?.let { "$it $unit" } ?: unit, clock).joinToString(" · ")

            b.setColor(Color.rgb(11, 138, 114))
            b.setContentTitle("$value $arr  $status")
            b.setContentText(sub)

            if (liveSupported() && liveOn(c) && !alarm && kind == 2 && promote(b, mgdl, lo, hi, value, arr, color)) return true

            val small = views(R.layout.gl_live_small, value, arr, status, sub, color, glucoseAlarm)
            small.setImageViewBitmap(R.id.gl_spark, chart(ts, vs, lo, hi, 252, 108, false))
            val big = views(R.layout.gl_live_big, value, arr, status, sub, color, glucoseAlarm)
            big.setImageViewBitmap(R.id.gl_chart, chart(ts, vs, lo, hi, 900, 276, true))
            big.setTextViewText(R.id.gl_target, t("st_inRange") + ": " + fmt(lo) + "–" + fmt(hi) + " " + unit + " · 3 h")
            if (alarm) {
                big.setViewVisibility(R.id.gl_stop, View.VISIBLE)
                big.setTextViewText(R.id.gl_stop, "✋ " + t("liveStop"))
                big.setOnClickPendingIntent(R.id.gl_stop, Notify.glStopAlarmIntent())
                small.setOnClickPendingIntent(R.id.gl_value, Notify.glStopAlarmIntent())
            }
            if (Build.VERSION.SDK_INT >= 24) b.setStyle(Notification.DecoratedCustomViewStyle())
            if (Build.VERSION.SDK_INT >= 24) {
                b.setCustomContentView(small)
                b.setCustomBigContentView(big)
                b.setCustomHeadsUpContentView(if (alarm) big else small)
            } else {
                @Suppress("DEPRECATION") b.setContent(small)
            }
            true
        } catch (e: Throwable) {
            Log.stack(TAG, e)
            false
        }
    }

    private fun views(layout: Int, value: String, arr: String, status: String, sub: String, color: Int, glucoseAlarm: Boolean): RemoteViews {
        val r = RemoteViews(Applic.app.packageName, layout)
        r.setTextViewText(R.id.gl_value, value)
        r.setTextColor(R.id.gl_value, color)
        r.setTextViewText(R.id.gl_arrow, arr)
        r.setTextColor(R.id.gl_arrow, color)
        r.setTextViewText(R.id.gl_status, if (glucoseAlarm) "⚠ $status" else status)
        if (glucoseAlarm) r.setTextColor(R.id.gl_status, color)
        r.setTextViewText(R.id.gl_sub, sub)
        return r
    }

    /** Android 16 Live Update: status-bar chip with the value, and a range bar with the current value marked. */
    private fun promote(b: Notification.Builder, mgdl: Double, lo: Double, hi: Double, value: String, arr: String, color: Int): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return runCatching {
            val min = 40.0; val max = 300.0
            fun len(a: Double, z: Double) = (z - a).coerceAtLeast(1.0).toInt()
            val segs = listOf(
                Notification.ProgressStyle.Segment(len(min, 54.0)).setColor(Color.rgb(201, 30, 98)),
                Notification.ProgressStyle.Segment(len(54.0, lo)).setColor(Color.rgb(224, 64, 64)),
                Notification.ProgressStyle.Segment(len(lo, hi)).setColor(Color.rgb(24, 160, 110)),
                Notification.ProgressStyle.Segment(len(hi, 250.0)).setColor(Color.rgb(214, 150, 20)),
                Notification.ProgressStyle.Segment(len(250.0, max)).setColor(Color.rgb(230, 106, 30)),
            )
            val dot = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
            Canvas(dot).apply {
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.color = Color.WHITE; drawCircle(24f, 24f, 22f, p)
                p.color = color; drawCircle(24f, 24f, 16f, p)
            }
            val style = Notification.ProgressStyle()
                .setStyledByProgress(false)
                .setProgressSegments(segs)
                .setProgress((mgdl.coerceIn(min, max) - min).toInt())
                .setProgressTrackerIcon(Icon.createWithBitmap(dot))
            b.setStyle(style)
            b.setOngoing(true)
            b.setColorized(false)
            runCatching {
                Notification.Builder::class.java.getMethod("setShortCriticalText", String::class.java).invoke(b, "$value$arr")
            }
            b.extras.putBoolean("android.requestPromotedOngoing", true)
            true
        }.getOrElse { Log.stack(TAG, it); false }
    }

    /** Mini chart of the last 3 hours with the target band and zone-coloured line. */
    private fun chart(ts: List<Long>, vs: List<Double>, lo: Double, hi: Double, w: Int, h: Int, big: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val now = System.currentTimeMillis()
        val t0 = now - WINDOW
        val vmin = minOf(50.0, (vs.minOrNull() ?: 70.0) - 10)
        val vmax = maxOf(hi + 40, (vs.maxOrNull() ?: 180.0) + 10)
        val pad = if (big) 10f else 6f
        fun x(t: Long) = pad + (w - 2 * pad) * ((t - t0).toFloat() / WINDOW).coerceIn(0f, 1f)
        fun y(v: Double) = pad + (h - 2 * pad) * (1f - ((v - vmin) / (vmax - vmin)).toFloat().coerceIn(0f, 1f))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.argb(46, 24, 160, 110)
        cv.drawRoundRect(0f, y(hi), w.toFloat(), y(lo), 12f, 12f, p)
        if (big) {
            p.color = Color.argb(70, 128, 128, 128); p.strokeWidth = 2f
            for (k in 1..2) { val xx = x(t0 + k * 3_600_000L); cv.drawLine(xx, 0f, xx, h.toFloat(), p) }
        }
        if (ts.isEmpty()) return bmp
        p.style = Paint.Style.STROKE; p.strokeWidth = if (big) 6f else 5f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        for (i in 1 until ts.size) {
            if (ts[i] - ts[i - 1] > 20 * 60_000L) continue
            p.color = zoneColor((vs[i] + vs[i - 1]) / 2, lo, hi)
            val path = Path(); path.moveTo(x(ts[i - 1]), y(vs[i - 1])); path.lineTo(x(ts[i]), y(vs[i]))
            cv.drawPath(path, p)
        }
        p.style = Paint.Style.FILL
        val lx = x(ts.last()); val ly = y(vs.last())
        p.color = Color.WHITE; cv.drawCircle(lx, ly, if (big) 11f else 9f, p)
        p.color = zoneColor(vs.last(), lo, hi); cv.drawCircle(lx, ly, if (big) 8f else 6f, p)
        return bmp
    }
}
