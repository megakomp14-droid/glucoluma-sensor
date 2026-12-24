/* GlucoLuma Sensor UI. Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later. */
package tk.glucodata.glucoluma.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Glucose chart made to be read at a glance, even by a child:
 * - the line itself is coloured by zone (green = good, orange = high, red = low);
 * - a soft green band shows the target range;
 * - a dotted tail shows where glucose is heading in the next 20 minutes;
 * - the day's lowest and highest points are marked;
 * - touch and slide a finger to see any value, its time and a plain-words zone,
 *   with a light vibration on every reading; the line draws itself in on open.
 */
@Composable
fun GlucoseChart(
    readings: List<Reading>,
    hours: Int,
    thresholds: Thresholds,
    unit: GlucoseUnit,
    now: Long,
    modifier: Modifier = Modifier,
    height: Int = 240,
    forecast: Double? = null,
    zoneLabel: (Zone) -> String = { "" },
    emptyText: String = "",
    /** Optional second line (GS1 open formula, experimental): thin dashed violet, never coloured by zone. */
    overlay: List<Reading> = emptyList(),
) {
    val c = LocalLuma.current
    val measurer = rememberTextMeasurer()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var touchX by remember { mutableStateOf<Float?>(null) }
    var widthPx by remember { mutableIntStateOf(0) }
    val end = now + if (forecast != null) 20 * 60_000L else 0L
    val start = now - hours * 3_600_000L
    val visible = readings.filter { it.time in start..now }
    val overlayVisible = overlay.filter { it.time in start..now }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    // Draw-in animation whenever the period changes.
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(hours) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(750, easing = FastOutSlowInEasing))
    }

    val leftPx = with(density) { 36.dp.toPx() }
    val rightPx = widthPx - with(density) { 8.dp.toPx() }
    val touched: Reading? = touchX?.let { tx ->
        if (visible.isEmpty() || rightPx <= leftPx) null else {
            val target = start + ((tx - leftPx) / (rightPx - leftPx) * (end - start)).toLong()
            visible.minBy { abs(it.time - target) }
        }
    }
    LaunchedEffect(touched?.id) {
        if (touched != null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Box(modifier.fillMaxWidth().height(height.dp).onSizeChanged { widthPx = it.width }) {
        Canvas(
            Modifier.fillMaxWidth().height(height.dp)
                .pointerInput(hours) {
                    detectTapGestures(onPress = { touchX = it.x; tryAwaitRelease(); touchX = null })
                }
                .pointerInput(hours) {
                    // Horizontal only, so the page still scrolls up and down over the chart.
                    detectHorizontalDragGestures(
                        onDragStart = { touchX = it.x },
                        onDragEnd = { touchX = null },
                        onDragCancel = { touchX = null },
                    ) { change, _ -> touchX = change.position.x }
                }
        ) {
            val left = leftPx
            val right = size.width - 8.dp.toPx()
            val top = 12.dp.toPx()
            val bottom = size.height - 24.dp.toPx()
            val maxV = maxOf(thresholds.high + 60, (visible.maxOfOrNull { it.mgdl } ?: 0.0) + 25, (forecast ?: 0.0) + 15)
            val minV = minOf(40.0, (visible.minOfOrNull { it.mgdl } ?: 40.0) - 10)
            fun x(t: Long) = left + (right - left) * ((t - start).toFloat() / (end - start).toFloat())
            fun y(v: Double) = bottom - (bottom - top) * ((v - minV) / (maxV - minV)).toFloat()
            val label = TextStyle(fontSize = 11.sp, color = c.secondary, fontWeight = FontWeight.SemiBold)

            // Zones like the iPhone app: warm above the target, red below it.
            drawRect(c.high.copy(alpha = if (c.dark) 0.10f else 0.08f), Offset(left, top), Size(right - left, y(thresholds.high) - top))
            drawRect(c.low.copy(alpha = if (c.dark) 0.12f else 0.09f), Offset(left, y(thresholds.low)), Size(right - left, bottom - y(thresholds.low)))
            // Horizontal grid with round values.
            run {
                val stepMg = if (unit.key == "mmol") 2 * 18.0182 else 50.0
                var gv = kotlin.math.ceil(minV / stepMg) * stepMg
                while (gv < maxV) {
                    if (kotlin.math.abs(gv - thresholds.low) > stepMg / 3 && kotlin.math.abs(gv - thresholds.high) > stepMg / 3) {
                        drawLine(c.card2.copy(alpha = 0.9f), Offset(left, y(gv)), Offset(right, y(gv)), 1f)
                        drawText(measurer, unit.format(gv), Offset(0f, y(gv) - 8.sp.toPx()), label)
                    }
                    gv += stepMg
                }
            }
            // Target band: the "good" zone.
            drawRoundRect(
                c.target.copy(alpha = if (c.dark) 0.16f else 0.12f),
                Offset(left, y(thresholds.high)), Size(right - left, y(thresholds.low) - y(thresholds.high)), CornerRadius(12f, 12f),
            )
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            listOf(thresholds.low to c.low, thresholds.high to c.high).forEach { (v, col) ->
                drawLine(col.copy(alpha = 0.5f), Offset(left, y(v)), Offset(right, y(v)), 1.4f, pathEffect = dash)
                drawText(measurer, unit.format(v), Offset(0f, y(v) - 8.sp.toPx()), label.copy(color = col))
            }

            // Time grid and the "now" line.
            val step = when (hours) { 1 -> 15 * 60_000L; 3 -> 3_600_000L; 6 -> 2 * 3_600_000L; 12 -> 3 * 3_600_000L; else -> 6 * 3_600_000L }
            var g = (start / step + 1) * step
            while (g < now) {
                val gx = x(g)
                drawLine(c.card2, Offset(gx, top), Offset(gx, bottom), 1f)
                drawText(measurer, timeFmt.format(Date(g)), Offset(gx - 15.dp.toPx(), bottom + 6.dp.toPx()), label)
                g += step
            }
            if (forecast != null) drawLine(c.secondary.copy(alpha = 0.35f), Offset(x(now), top), Offset(x(now), bottom), 1.5f, pathEffect = dash)

            clipRect(left = 0f, top = 0f, right = left + (right - left) * reveal.value + 12f, bottom = size.height) {
                if (visible.isNotEmpty()) {
                    // Soft fill under the line, broken at gaps.
                    val gap = 15 * 60_000L
                    val runs = mutableListOf<MutableList<Reading>>()
                    visible.forEach { r ->
                        if (runs.isEmpty() || r.time - runs.last().last().time > gap) runs.add(mutableListOf(r)) else runs.last().add(r)
                    }
                    val fill = Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.22f), c.accent.copy(alpha = 0f)), startY = top, endY = bottom)
                    runs.filter { it.size > 1 }.forEach { run ->
                        val p = Path()
                        p.moveTo(x(run.first().time), bottom)
                        run.forEach { p.lineTo(x(it.time), y(it.mgdl)) }
                        p.lineTo(x(run.last().time), bottom)
                        p.close()
                        drawPath(p, fill)
                    }

                    // Line coloured by zone, segment by segment.
                    val stroke = 3.4f.dp.toPx()
                    runs.forEach { run ->
                        if (run.size == 1) drawCircle(c.zone(thresholds.zone(run[0].mgdl)), stroke, Offset(x(run[0].time), y(run[0].mgdl)))
                        for (i in 1 until run.size) {
                            val a = run[i - 1]; val b = run[i]
                            val col = c.zone(thresholds.zone((a.mgdl + b.mgdl) / 2))
                            drawLine(col, Offset(x(a.time), y(a.mgdl)), Offset(x(b.time), y(b.mgdl)), stroke, cap = StrokeCap.Round)
                        }
                    }

                    // Experimental second line (GS1 open formula): thin, dashed, broken at gaps.
                    if (overlayVisible.size > 1) {
                        val od = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                        var p: Path? = null
                        var prev: Reading? = null
                        overlayVisible.forEach { o ->
                            val ov = o.mgdl.coerceIn(minV, maxV)
                            if (prev == null || o.time - prev!!.time > 15 * 60_000L) {
                                p?.let { drawPath(it, c.violet.copy(alpha = 0.9f), style = Stroke(2f.dp.toPx(), pathEffect = od, cap = StrokeCap.Round)) }
                                p = Path().apply { moveTo(x(o.time), y(ov)) }
                            } else p!!.lineTo(x(o.time), y(ov))
                            prev = o
                        }
                        p?.let { drawPath(it, c.violet.copy(alpha = 0.9f), style = Stroke(2f.dp.toPx(), pathEffect = od, cap = StrokeCap.Round)) }
                    }

                    // Lowest and highest of the period.
                    if (visible.size > 3) {
                        val lo = visible.minBy { it.mgdl }; val hi = visible.maxBy { it.mgdl }
                        listOf(lo to true, hi to false).forEach { (r, below) ->
                            val px = x(r.time); val py = y(r.mgdl)
                            val col = c.zone(thresholds.zone(r.mgdl))
                            drawCircle(c.card, 5.dp.toPx(), Offset(px, py))
                            drawCircle(col, 5.dp.toPx(), Offset(px, py), style = Stroke(2.5f.dp.toPx()))
                            val m = measurer.measure((if (below) "▼ " else "▲ ") + unit.format(r.mgdl), label.copy(color = col, fontWeight = FontWeight.Bold))
                            val tx = (px - m.size.width / 2f).coerceIn(left, right - m.size.width)
                            val ty = if (below) (py + 8.dp.toPx()).coerceAtMost(bottom - m.size.height) else (py - 8.dp.toPx() - m.size.height).coerceAtLeast(0f)
                            drawText(m, topLeft = Offset(tx, ty))
                        }
                    }

                    // Where it is heading: dotted tail to the 20-minute forecast.
                    val last = visible.last()
                    if (forecast != null && now - last.time < 15 * 60_000L) {
                        val fx = x(now + 20 * 60_000L); val fy = y(forecast)
                        val col = c.zone(thresholds.zone(forecast))
                        drawLine(col.copy(alpha = 0.8f), Offset(x(last.time), y(last.mgdl)), Offset(fx, fy), 2.5f.dp.toPx(),
                            cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 14f)))
                        drawCircle(col.copy(alpha = 0.35f), 5.dp.toPx(), Offset(fx, fy))
                    }

                    // The current point, with a halo.
                    val lc = c.zone(thresholds.zone(last.mgdl))
                    drawCircle(lc.copy(alpha = 0.22f), 11.dp.toPx(), Offset(x(last.time), y(last.mgdl)))
                    drawCircle(Color.White, 6.dp.toPx(), Offset(x(last.time), y(last.mgdl)))
                    drawCircle(lc, 4.5f.dp.toPx(), Offset(x(last.time), y(last.mgdl)))
                }
            }

            // Finger: big bubble with value, arrow, time and the zone in words.
            val r = touched
            if (r != null) {
                val px = x(r.time); val py = y(r.mgdl)
                val col = c.zone(thresholds.zone(r.mgdl))
                drawLine(col.copy(alpha = 0.6f), Offset(px, top), Offset(px, bottom), 2f)
                drawCircle(col.copy(alpha = 0.25f), 14.dp.toPx(), Offset(px, py))
                drawCircle(c.card, 8.dp.toPx(), Offset(px, py))
                drawCircle(col, 8.dp.toPx(), Offset(px, py), style = Stroke(3.5f.dp.toPx()))
                val big = measurer.measure("${unit.format(r.mgdl)} ${r.arrow}", TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Black, color = col))
                val zl = zoneLabel(thresholds.zone(r.mgdl))
                val small = measurer.measure(timeFmt.format(Date(r.time)) + if (zl.isNotEmpty()) " · $zl" else "",
                    TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.secondary))
                val w = maxOf(big.size.width, small.size.width) + 28f
                val h = big.size.height + small.size.height + 16f
                val bx = (px - w / 2f).coerceIn(0f, size.width - w)
                val by = if (py - h - 20.dp.toPx() > 0f) py - h - 20.dp.toPx() else (py + 20.dp.toPx()).coerceAtMost(bottom - h)
                drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(bx + 2f, by + 4f), Size(w, h), CornerRadius(22f, 22f))
                drawRoundRect(c.card, Offset(bx, by), Size(w, h), CornerRadius(22f, 22f))
                drawRoundRect(col, Offset(bx, by), Size(w, h), CornerRadius(22f, 22f), style = Stroke(3f))
                drawText(big, topLeft = Offset(bx + (w - big.size.width) / 2f, by + 6f))
                drawText(small, topLeft = Offset(bx + (w - small.size.width) / 2f, by + 8f + big.size.height))
            }
        }
        if (visible.isEmpty() && emptyText.isNotEmpty()) {
            Text(emptyText, fontSize = 14.sp, color = c.secondary, modifier = Modifier.align(Alignment.Center))
        }
    }
}
