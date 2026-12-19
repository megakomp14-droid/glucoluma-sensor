/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.PrimaryButton

class DoneStep(val icon: String, val title: String, val body: String, val action: String?, val onAction: (() -> Unit)?)

/** "All set": animated check, the account, three next steps. */
@Composable
fun DoneScreen(
    email: String, title: String, body: String, steps: List<DoneStep>,
    startLabel: String, onStart: () -> Unit, disconnectLabel: String, onDisconnect: () -> Unit,
    sourceLabel: String, onSource: () -> Unit,
) {
    val c = LocalLuma.current
    val draw = remember { Animatable(0f) }
    LaunchedEffect(Unit) { draw.animateTo(1f, tween(900)) }
    val pop by animateFloatAsState(if (draw.value > 0.6f) 1f else 0.7f, spring(dampingRatio = 0.4f), label = "pop")
    OrbitBackground {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(36.dp))
            Box(Modifier.size(120.dp).graphicsLayer { scaleX = pop; scaleY = pop }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = 8.dp.toPx()
                    drawCircle(c.target.copy(alpha = 0.15f))
                    drawArc(c.target, -90f, 360f * draw.value, false, style = Stroke(w, cap = StrokeCap.Round),
                        topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                        size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w))
                    val p = (draw.value * 1.6f - 0.6f).coerceIn(0f, 1f)
                    if (p > 0f) {
                        val a = androidx.compose.ui.geometry.Offset(size.width * 0.3f, size.height * 0.52f)
                        val b = androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height * 0.66f)
                        val e = androidx.compose.ui.geometry.Offset(size.width * 0.72f, size.height * 0.38f)
                        val first = (p * 2).coerceAtMost(1f)
                        drawLine(c.target, a, androidx.compose.ui.geometry.Offset(a.x + (b.x - a.x) * first, a.y + (b.y - a.y) * first), w, StrokeCap.Round)
                        if (p > 0.5f) {
                            val s = (p - 0.5f) * 2
                            drawLine(c.target, b, androidx.compose.ui.geometry.Offset(b.x + (e.x - b.x) * s, b.y + (e.y - b.y) * s), w, StrokeCap.Round)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.Black, color = c.text, textAlign = TextAlign.Center)
            Text(email, fontSize = 15.sp, color = c.accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
            Text(body, fontSize = 14.sp, color = c.secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(18.dp))
            steps.forEachIndexed { i, s ->
                var shown by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { delay(500L + i * 160L); shown = true }
                val a by animateFloatAsState(if (shown) 1f else 0f, tween(450), label = "s$i")
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp).graphicsLayer { alpha = a; translationX = (1 - a) * 60f }
                        .clip(RoundedCornerShape(24.dp)).background(c.card).border(1.dp, c.accent.copy(alpha = 0.15f), RoundedCornerShape(24.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Text(s.icon, fontSize = 22.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${i + 1}. " + s.title, fontSize = 16.sp, fontWeight = FontWeight.Black, color = c.text)
                        Text(s.body, fontSize = 13.sp, color = c.secondary, modifier = Modifier.padding(top = 4.dp))
                        if (s.action != null && s.onAction != null)
                            Text(s.action + " →", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.accent,
                                modifier = Modifier.padding(top = 8.dp).clickable { s.onAction.invoke() })
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            PrimaryButton(startLabel) { onStart() }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(disconnectLabel, fontSize = 13.sp, color = c.low, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onDisconnect() }.padding(8.dp))
                Text(sourceLabel, fontSize = 13.sp, color = c.secondary, modifier = Modifier.clickable { onSource() }.padding(8.dp))
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
