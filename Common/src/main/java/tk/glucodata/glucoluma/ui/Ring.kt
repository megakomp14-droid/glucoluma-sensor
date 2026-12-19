/* GlucoLuma Sensor UI. Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later. */
package tk.glucodata.glucoluma.ui

import androidx.compose.foundation.layout.offset

import androidx.compose.animation.core.FastOutSlowInEasing

import androidx.compose.animation.slideOutVertically

import androidx.compose.animation.slideInVertically

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Everything the ring shows. Fractions are 0..1. */
data class RingModel(
    val value: String,
    val unit: String,
    val zoneLabel: String,
    val zoneColor: Color,
    val arcEnd: Color,
    val fraction: Float,
    val arrow: String,
    val arrowDegrees: Float,
    val subtitle: String,
    val tirIn: Float,
    val tirLow: Float,
    val tirHigh: Float,
    val tirTitle: String,
    val tirPeriod: String,
    val forecastTitle: String,
    val forecastValue: String,
    val forecastFraction: Float,
    val forecastHint: String,
)

/**
 * The "Orbit" ring from the iPhone home screen: a breathing glow, rotating petals,
 * three orbiting dots and an arc. Tap switches glucose → time in range → forecast.
 */
@Composable
fun OrbitRing(model: RingModel, mode: Int, onTap: () -> Unit, ringSize: Int = 236) {
    val c = LocalLuma.current
    val inf = rememberInfiniteTransition(label = "ring")
    val t by inf.animateFloat(0f, 3600f, infiniteRepeatable(tween(3_600_000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val fraction by animateFloatAsState(model.fraction, spring(dampingRatio = 0.7f, stiffness = 120f), label = "f")

    Box(
        Modifier.size(ringSize.dp).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension / 236f
            val center = Offset(size.width / 2, size.height / 2)
            val breathe = (0.5 + 0.5 * sin(t * 2 * PI / 3.2)).toFloat()

            // Breathing glow
            val glowR = size.minDimension * 0.46f * (0.9f + 0.18f * breathe)
            drawCircle(
                Brush.radialGradient(listOf(model.zoneColor.copy(alpha = 0.34f * (0.75f + 0.25f * breathe)), Color.Transparent), center, glowR),
                glowR, center,
            )

            // Petals and dotted orbit, slowly rotating
            rotate(t / 90f * 360f, center) {
                val petals = Path()
                for (k in 0 until 24) {
                    val a0 = k * PI / 12
                    fun p(r: Double, a: Double) = Offset(center.x + (r * s * cos(a)).toFloat(), center.y + (r * s * sin(a)).toFloat())
                    val start = p(98.0, a0); val end = p(112.0, a0)
                    val c1 = p(105.0, a0 + 0.11); val c2 = p(105.0, a0 - 0.11)
                    petals.moveTo(start.x, start.y)
                    petals.quadraticTo(c1.x, c1.y, end.x, end.y)
                    petals.quadraticTo(c2.x, c2.y, start.x, start.y)
                }
                drawPath(petals, model.zoneColor.copy(alpha = 0.4f), style = Stroke(1.1f * density))
                drawCircle(
                    model.zoneColor.copy(alpha = 0.35f), 116 * s, center,
                    style = Stroke(1.4f * density, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 6f * density))),
                )
            }

            orbiter(center, t, 9f, size.minDimension / 2 - 2 * density, 3.5f * density, model.zoneColor, false)
            orbiter(center, t, 14f, size.minDimension / 2 - 5 * density, 2.5f * density, c.violet, true)
            orbiter(center, t, 22f, size.minDimension / 2 - 10 * density, 2f * density, model.arcEnd, false)

            // Plate and track
            val ringR = size.minDimension * 176f / 236f / 2f
            drawCircle(c.card, ringR, center)
            val w = 11 * density
            drawCircle(c.card2, ringR, center, style = Stroke(w))
            val arcSize = Size(ringR * 2, ringR * 2)
            val tl = Offset(center.x - ringR, center.y - ringR)

            when (mode) {
                1 -> {
                    val gap = 0.012f
                    drawArc(c.target, -90f, 360f * (model.tirIn - gap).coerceAtLeast(0f), false, tl, arcSize, style = Stroke(w))
                    drawArc(c.high, -90f + 360f * model.tirIn, 360f * (model.tirHigh - gap).coerceAtLeast(0f), false, tl, arcSize, style = Stroke(w))
                    drawArc(c.low, -90f + 360f * (model.tirIn + model.tirHigh), 360f * (model.tirLow - gap).coerceAtLeast(0f), false, tl, arcSize, style = Stroke(w))
                }
                2 -> {
                    drawArc(model.zoneColor.copy(alpha = 0.3f), -90f, 360f * fraction, false, tl, arcSize, style = Stroke(w, cap = StrokeCap.Round))
                    drawArc(c.violet, -90f, 360f * model.forecastFraction, false, tl, arcSize, style = Stroke(5 * density, cap = StrokeCap.Round))
                    endDot(center, ringR, model.forecastFraction, c.violet, c.card)
                }
                else -> {
                    rotate(-90f, center) {
                        drawArc(
                            Brush.sweepGradient(
                                0f to model.zoneColor,
                                fraction.coerceAtLeast(0.05f) to model.arcEnd,
                                1f to model.arcEnd,
                                center = center,
                            ),
                            0f, 360f * fraction, false, tl, arcSize, style = Stroke(w, cap = StrokeCap.Round),
                        )
                    }
                    endDot(center, ringR, fraction, model.zoneColor, c.card)
                }
            }
        }

        AnimatedContent(mode, transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.85f)) togetherWith fadeOut() }, label = "center") { m ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 30.dp)) {
                when (m) {
                    1 -> {
                        Caption(model.tirTitle, c.target)
                        Text("${(model.tirIn * 100).toInt()}%", fontSize = 44.sp, fontWeight = FontWeight.Black, color = c.text)
                        Text(model.tirPeriod, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.secondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("▼ ${(model.tirLow * 100).toInt()}%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = c.low)
                            Text("▲ ${(model.tirHigh * 100).toInt()}%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = c.high)
                        }
                    }
                    2 -> {
                        Caption(model.forecastTitle, c.violet)
                        Text(model.forecastValue, fontSize = 46.sp, fontWeight = FontWeight.Black, color = c.violet, maxLines = 1)
                        Text(model.unit, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.secondary)
                        Text(model.forecastHint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c.secondary, textAlign = TextAlign.Center)
                    }
                    else -> {
                        Caption(model.zoneLabel, model.zoneColor)
                        AnimatedContent(model.value, transitionSpec = {
                            val up = (targetState.replace(',', '.').toDoubleOrNull() ?: 0.0) >= (initialState.replace(',', '.').toDoubleOrNull() ?: 0.0)
                            (slideInVertically { if (up) it / 2 else -it / 2 } + fadeIn()) togetherWith (slideOutVertically { if (up) -it / 2 else it / 2 } + fadeOut())
                        }, label = "value") { v ->
                            Text(v, fontSize = 52.sp, fontWeight = FontWeight.Black, color = c.text, maxLines = 1)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(model.unit, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.secondary)
                            if (model.arrow.isNotEmpty()) {
                                val deg by animateFloatAsState(model.arrowDegrees, spring(dampingRatio = 0.5f, stiffness = 90f), label = "arrow")
                                val nudge by rememberInfiniteTransition(label = "nudge").animateFloat(0f, 1f,
                                    infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "n")
                                val dx = (kotlin.math.cos(Math.toRadians(deg.toDouble())) * 3 * nudge).toFloat()
                                val dy = (kotlin.math.sin(Math.toRadians(deg.toDouble())) * 3 * nudge).toFloat()
                                Text("→", fontSize = 19.sp, fontWeight = FontWeight.Black, color = model.zoneColor, modifier = Modifier.offset(dx.dp, dy.dp).rotate(deg))
                                if (model.arrow.length > 1) Text("→", fontSize = 19.sp, fontWeight = FontWeight.Black, color = model.zoneColor, modifier = Modifier.offset(dx.dp, dy.dp).rotate(deg))
                            }
                        }
                        Text(model.subtitle, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c.secondary, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

private fun DrawScope.orbiter(center: Offset, t: Float, period: Float, radius: Float, dot: Float, color: Color, reverse: Boolean) {
    val turn = (t / period) % 1f
    val a = (turn * 2 * PI * (if (reverse) -1 else 1)) - PI / 2
    val p = Offset(center.x + (radius * cos(a)).toFloat(), center.y + (radius * sin(a)).toFloat())
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.6f), Color.Transparent), p, dot * 3), dot * 3, p)
    drawCircle(color, dot, p)
}

private fun DrawScope.endDot(center: Offset, r: Float, fraction: Float, color: Color, fill: Color) {
    val a = fraction * 2 * PI - PI / 2
    val p = Offset(center.x + (r * cos(a)).toFloat(), center.y + (r * sin(a)).toFloat())
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.5f), Color.Transparent), p, 14 * density), 14 * density, p)
    drawCircle(fill, 7 * density, p)
    drawCircle(color, 7 * density, p, style = Stroke(3.5f * density))
}
