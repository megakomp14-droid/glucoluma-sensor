/* GlucoLuma Sensor UI. Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later. */
package tk.glucodata.glucoluma.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import tk.glucodata.glucoluma.ui.Zone

/** The iPhone palette (Palette / OrbitColors in LumaApp.swift and Orbit.swift). */
@Immutable
data class LumaColors(
    val dark: Boolean,
    val background: Color,
    val card: Color,
    val card2: Color,
    val text: Color,
    val secondary: Color,
    val accent: Color,
    val accentInk: Color,
    val target: Color,
    val low: Color,
    val high: Color,
    val veryLow: Color,
    val veryHigh: Color,
    val violet: Color,
    val blue: Color,
) {
    fun zone(z: Zone): Color = when (z) {
        Zone.VERY_LOW -> veryLow
        Zone.LOW -> low
        Zone.IN_RANGE -> target
        Zone.HIGH -> high
        Zone.VERY_HIGH -> veryHigh
    }
}

private fun rgb(r: Double, g: Double, b: Double) = Color(r.toFloat(), g.toFloat(), b.toFloat())

val LightLuma = LumaColors(
    dark = false,
    background = rgb(0.949, 0.961, 0.961),
    card = Color.White,
    card2 = rgb(0.91, 0.94, 0.935),
    text = Color(0xFF0B1A17),
    secondary = Color(0xFF5F6F6B),
    accent = rgb(0.043, 0.541, 0.447),
    accentInk = Color.White,
    target = rgb(0.11, 0.56, 0.35),
    low = rgb(0.82, 0.23, 0.23),
    high = rgb(0.66, 0.42, 0.05),
    veryLow = rgb(0.70, 0.10, 0.36),
    veryHigh = rgb(0.78, 0.33, 0.05),
    violet = Color(0xFF6B5CF6),
    blue = Color(0xFF1C7ED6),
)

val DarkLuma = LumaColors(
    dark = true,
    background = rgb(0.043, 0.067, 0.075),
    card = rgb(0.078, 0.114, 0.125),
    card2 = rgb(0.12, 0.16, 0.175),
    text = Color(0xFFF2F7F6),
    secondary = Color(0xFF9AABA7),
    accent = rgb(0.235, 0.812, 0.682),
    accentInk = rgb(0.02, 0.15, 0.12),
    target = rgb(0.24, 0.84, 0.55),
    low = rgb(1.0, 0.42, 0.42),
    high = rgb(1.0, 0.76, 0.29),
    veryLow = rgb(0.93, 0.36, 0.60),
    veryHigh = rgb(1.0, 0.54, 0.24),
    violet = Color(0xFF9A8CFF),
    blue = Color(0xFF38BDF8),
)

val LocalLuma = staticCompositionLocalOf { LightLuma }

@Composable
fun LumaTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkLuma else LightLuma
    val scheme = if (dark) darkColorScheme(
        primary = c.accent, onPrimary = c.accentInk, background = c.background, surface = c.card,
        onBackground = c.text, onSurface = c.text, surfaceVariant = c.card2, onSurfaceVariant = c.secondary,
    ) else lightColorScheme(
        primary = c.accent, onPrimary = c.accentInk, background = c.background, surface = c.card,
        onBackground = c.text, onSurface = c.text, surfaceVariant = c.card2, onSurfaceVariant = c.secondary,
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalLuma provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
