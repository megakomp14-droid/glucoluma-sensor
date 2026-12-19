/* GlucoLuma Sensor UI. Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later. */
package tk.glucodata.glucoluma.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tk.glucodata.glucoluma.ui.GlucoseUnit
import tk.glucodata.glucoluma.ui.Reading
import tk.glucodata.glucoluma.ui.Thresholds
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Glucose chart: target band, readings coloured by zone, gaps over 15 minutes left open,
 * and a scrubber that shows the exact value under the finger.
 */
@Composable
fun GlucoseChart(
    readings: List<Reading>,
    hours: Int,
    thresholds: Thresholds,
    unit: GlucoseUnit,
    now: Long,
    modifier: Modifier = Modifier,
    height: Int = 220,
) {
    val c = LocalLuma.current
    val measurer = rememberTextMeasurer()
    var touchX by remember { mutableStateOf<Float?>(null) }
    val end = now
    val start = end - hours * 3_600_000L
    val visible = readings.filter { it.time in start..end }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    Box(modifier.fillMaxWidth().height(height.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(height.dp)
                .pointerInput(hours) {
                    detectTapGestures(onPress = { touchX = it.x; tryAwaitRelease(); touchX = null })
                }
                .pointerInput(hours) {
                    detectDragGestures(onDragEnd = { touchX = null }, onDragCancel = { touchX = null }) { change, _ -> touchX = change.position.x }
                }
        ) {
            val left = 34.dp.toPx()
            val right = size.width - 6.dp.toPx()
            val top = 10.dp.toPx()
            val bottom = size.height - 22.dp.toPx()
            val maxV = maxOf(250.0, (visible.maxOfOrNull { it.mgdl } ?: 0.0) + 20)
            val minV = 40.0
            fun x(t: Long) = left + (right - left) * ((t - start).toFloat() / (end - start).toFloat())
            fun y(v: Double) = bottom - (bottom - top) * ((v - minV) / (maxV - minV)).toFloat()
            val label = TextStyle(fontSize = 10.sp, color = c.secondary, fontWeight = FontWeight.Medium)

            // Target band
            drawRoundRect(
                c.target.copy(alpha = if (c.dark) 0.12f else 0.09f),
                Offset(left, y(thresholds.high)), Size(right - left, y(thresholds.low) - y(thresholds.high)), CornerRadius(8f, 8f),
            )
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            listOf(thresholds.low to c.low, thresholds.high to c.high).forEach { (v, col) ->
                drawLine(col.copy(alpha = 0.55f), Offset(left, y(v)), Offset(right, y(v)), 1.2f, pathEffect = dash)
                drawText(measurer, unit.format(v), Offset(0f, y(v) - 7.sp.toPx()), label.copy(color = col))
            }

            // Hour grid
            val step = when (hours) { 3 -> 1; 6 -> 1; 12 -> 3; else -> 6 } * 3_600_000L
            var g = (start / step + 1) * step
            while (g < end) {
                val gx = x(g)
                drawLine(c.card2, Offset(gx, top), Offset(gx, bottom), 1f)
                drawText(measurer, timeFmt.format(Date(g)), Offset(gx - 14.dp.toPx(), bottom + 5.dp.toPx()), label)
                g += step
            }

            // Line with gaps, then dots coloured by zone
            if (visible.isNotEmpty()) {
                val path = Path()
                var prev: Reading? = null
                visible.forEach { r ->
                    if (prev == null || r.time - prev!!.time > 15 * 60_000L) path.moveTo(x(r.time), y(r.mgdl))
                    else path.lineTo(x(r.time), y(r.mgdl))
                    prev = r
                }
                drawPath(
                    path, Brush.verticalGradient(listOf(c.high, c.target, c.target, c.low), startY = y(thresholds.high + 40), endY = y(thresholds.low - 20)),
                    style = Stroke(2.6f.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                if (hours <= 6) visible.forEach { r ->
                    drawCircle(c.zone(thresholds.zone(r.mgdl)), 2.6f.dp.toPx(), Offset(x(r.time), y(r.mgdl)))
                }
                val last = visible.last()
                drawCircle(c.zone(thresholds.zone(last.mgdl)).copy(alpha = 0.25f), 9.dp.toPx(), Offset(x(last.time), y(last.mgdl)))
                drawCircle(c.zone(thresholds.zone(last.mgdl)), 4.5f.dp.toPx(), Offset(x(last.time), y(last.mgdl)))
            }

            // Scrubber
            val tx = touchX
            if (tx != null && visible.isNotEmpty()) {
                val target = start + ((tx - left) / (right - left) * (end - start)).toLong()
                val r = visible.minBy { abs(it.time - target) }
                val px = x(r.time); val py = y(r.mgdl)
                drawLine(c.secondary.copy(alpha = 0.5f), Offset(px, top), Offset(px, bottom), 1.5f)
                drawCircle(c.card, 7.dp.toPx(), Offset(px, py))
                drawCircle(c.zone(thresholds.zone(r.mgdl)), 7.dp.toPx(), Offset(px, py), style = Stroke(3.dp.toPx()))
                val text = "${unit.format(r.mgdl)} ${r.arrow} · ${timeFmt.format(Date(r.time))}"
                val m = measurer.measure(text, TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c.text))
                val bx = (px - m.size.width / 2f).coerceIn(left, right - m.size.width - 16f)
                drawRoundRect(c.card, Offset(bx - 8f, top), Size(m.size.width + 16f, m.size.height + 10f), CornerRadius(14f, 14f))
                drawRoundRect(c.card2, Offset(bx - 8f, top), Size(m.size.width + 16f, m.size.height + 10f), CornerRadius(14f, 14f), style = Stroke(2f))
                drawText(m, topLeft = Offset(bx, top + 5f))
            }
        }
    }
}
