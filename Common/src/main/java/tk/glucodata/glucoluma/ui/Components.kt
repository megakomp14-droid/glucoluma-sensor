/* GlucoLuma Sensor UI. Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later. */
package tk.glucodata.glucoluma.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/** The animated mint (light) or night-violet (dark) backdrop of the iPhone "Orbit" screen. */
@Composable
fun OrbitBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = LocalLuma.current
    val time by rememberInfiniteTransition(label = "bg").animateFloat(
        initialValue = 0f, targetValue = 1000f,
        animationSpec = infiniteRepeatable(tween(1_000_000, easing = LinearEasing), RepeatMode.Restart), label = "t",
    )
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val t = time.toDouble()
            if (c.dark) {
                drawRect(Color(0xFF05070F))
                blob(Offset(w / 2, 40f), w * 0.95f, Color(0xFF6B5CF6).copy(alpha = 0.22f))
                blob(Offset(w * 0.9f + 20 * cos(t / 7).toFloat(), 520f), w * 0.6f, Color(0xFF3CE6B0).copy(alpha = 0.10f))
            } else {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFDBF5EB), Color(0xFFE8F7F0), Color(0xFFF2FAF6))))
                blob(Offset(w * 0.05f + 18 * sin(t / 5).toFloat() * 3, 260f + 14 * cos(t / 6).toFloat() * 3), w * 0.55f, Color(0xFF12B887).copy(alpha = 0.22f))
                blob(Offset(w * 0.95f + 16 * cos(t / 7).toFloat() * 3, 560f + 18 * sin(t / 5.5).toFloat() * 3), w * 0.6f, Color(0xFF0FBA82).copy(alpha = 0.18f))
                blob(Offset(w * 0.5f + 22 * sin(t / 8).toFloat() * 3, 1250f + 12 * cos(t / 6.5).toFloat() * 3), w * 0.55f, Color(0xFF33D499).copy(alpha = 0.14f))
            }
        }
        content()
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.blob(center: Offset, radius: Float, color: Color) {
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center = center, radius = radius), radius, center)
}

@Composable
fun LumaCard(modifier: Modifier = Modifier, padding: Int = 18, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalLuma.current
    Column(
        modifier
            .fillMaxWidth()
            .shadow(if (c.dark) 0.dp else 14.dp, RoundedCornerShape(26.dp), ambientColor = Color(0x1A055E45), spotColor = Color(0x1A055E45))
            .clip(RoundedCornerShape(26.dp))
            .background(c.card)
            .padding(padding.dp),
        content = content,
    )
}

@Composable
fun Caption(text: String, color: Color = LocalLuma.current.secondary) {
    Text(text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, color = color)
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    val c = LocalLuma.current
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (enabled) Brush.horizontalGradient(listOf(c.accent, if (c.dark) Color(0xFF38BDF8) else Color(0xFF0E7C9E)))
                else Brush.horizontalGradient(listOf(c.card2, c.card2))
            )
            .clickable(enabled = enabled && !busy, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = c.accentInk, strokeWidth = 2.5.dp)
        else Text(text, color = if (enabled) c.accentInk else c.secondary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }
}

@Composable
fun TextLink(text: String, modifier: Modifier = Modifier, color: Color = LocalLuma.current.accent, onClick: () -> Unit) {
    Text(
        text, color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
        modifier = modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
    )
}

/** Pill selector used for units, periods and themes. */
@Composable
fun Segments(options: List<Pair<String, String>>, selected: String, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    val c = LocalLuma.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card2).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (key, label) ->
            val on = key == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                    .background(if (on) c.card else Color.Transparent)
                    .clickable { onSelect(key) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = if (on) c.text else c.secondary)
            }
        }
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, password: Boolean = false, email: Boolean = false) {
    val c = LocalLuma.current
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else if (email) KeyboardType.Email else KeyboardType.Text),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.accent, unfocusedBorderColor = c.card2,
            focusedContainerColor = c.card, unfocusedContainerColor = c.card,
            focusedLabelColor = c.accent, cursorColor = c.accent,
        ),
    )
}

@Composable
fun Logo(size: Int = 30) {
    val c = LocalLuma.current
    val px = size
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.padding(end = 8.dp).height((px * 0.85).dp).aspectRatio(1f)) {
            val stroke = this.size.minDimension * 0.09f
            drawCircle(
                Brush.sweepGradient(listOf(Color(0xFF3DE6B0), Color(0xFF38BDF8), Color(0xFF9A8CFF), Color(0xFF3DE6B0))),
                radius = this.size.minDimension / 2 - stroke,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke * 1.4f),
            )
        }
        Text("GlucoLuma", fontSize = size.sp, fontWeight = FontWeight.Black, color = c.text, letterSpacing = (-0.5).sp)
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.13f))
            .border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
