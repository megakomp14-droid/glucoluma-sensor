/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tk.glucodata.glucoluma.ui.GlucoseUnit
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.PrimaryButton
import tk.glucodata.glucoluma.ui.Reading
import tk.glucodata.glucoluma.ui.Segments
import tk.glucodata.glucoluma.ui.ThemePref
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/** Simple statistics (time in range, average, GMI, variability, lows, daily pattern) and a PDF report for the doctor. */
class GlucoLumaStatsActivity : ComponentActivity() {
    private val lang = GlucoLuma.language()
    private fun t(k: String) = Texts.get(lang, k)

    class Stats(
        val days: Int, val n: Int, val avg: Double, val gmi: Double, val cv: Double,
        val veryLow: Double, val low: Double, val inRange: Double, val high: Double, val veryHigh: Double,
        val lowEpisodes: Int, val coverage: Double, val hourly: DoubleArray, val lowLimit: Double, val highLimit: Double,
        val from: Long, val to: Long,
    )

    companion object {
        fun compute(all: List<Reading>, days: Int, lowLimit: Double, highLimit: Double): Stats? {
            val to = System.currentTimeMillis()
            val from = to - days * 86_400_000L
            val r = all.filter { it.time in from..to && it.mgdl > 0 }.sortedBy { it.time }
            if (r.size < 3) return null
            val v = r.map { it.mgdl }
            val avg = v.average()
            val sd = sqrt(v.sumOf { (it - avg) * (it - avg) } / v.size)
            fun pct(p: (Double) -> Boolean) = v.count(p) * 100.0 / v.size
            var episodes = 0; var inLow = false
            r.forEach { if (it.mgdl < lowLimit) { if (!inLow) episodes++; inLow = true } else if (it.mgdl >= lowLimit + 5) inLow = false }
            val cal = Calendar.getInstance()
            val sums = DoubleArray(24); val cnt = IntArray(24)
            r.forEach { cal.timeInMillis = it.time; val h = cal.get(Calendar.HOUR_OF_DAY); sums[h] += it.mgdl; cnt[h]++ }
            val hourly = DoubleArray(24) { if (cnt[it] > 0) sums[it] / cnt[it] else Double.NaN }
            val span = (to - maxOf(from, r.first().time)).coerceAtLeast(1)
            return Stats(
                days, r.size, avg, 3.31 + 0.02392 * avg, sd * 100 / avg,
                pct { it < 54 }, pct { it >= 54 && it < lowLimit }, pct { it >= lowLimit && it <= highLimit },
                pct { it > highLimit && it <= 250 }, pct { it > 250 }, episodes,
                (r.size * 5 * 60_000.0 / span * 100).coerceAtMost(100.0), hourly, lowLimit, highLimit, r.first().time, to,
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemePref.load(this)
        setContent { LumaTheme(dark = ThemePref.dark()) { Screen() } }
    }

    @Composable
    private fun Screen() {
        val c = LocalLuma.current
        val unit = remember { SensorData.unit() }
        val th = remember { SensorData.thresholds() }
        var days by remember { mutableStateOf("14") }
        var all by remember { mutableStateOf<List<Reading>?>(null) }
        LaunchedEffect(Unit) { all = withContext(Dispatchers.IO) { SensorData.localHistory(90 * 288) } }
        val s = remember(all, days) { all?.let { compute(it, days.toInt(), th.low, th.high) } }
        OrbitBackground {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✕", fontSize = 22.sp, color = c.secondary, modifier = Modifier.clickable { finish() }.padding(end = 14.dp))
                    Text("📊 " + t("st_title"), fontSize = 24.sp, fontWeight = FontWeight.Black, color = c.text)
                }
                Segments(listOf("1" to t("st_day"), "7" to t("st_week"), "14" to t("st_2weeks"), "30" to t("st_month")), days) { days = it }
                when {
                    all == null -> LumaCard { Text(t("st_loading"), color = c.secondary) }
                    s == null -> LumaCard { Text(t("st_empty"), color = c.text, fontSize = 16.sp) }
                    else -> Content(s, unit)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    @Composable
    private fun Content(s: Stats, unit: GlucoseUnit) {
        val c = LocalLuma.current
        val tir by animateFloatAsState(s.inRange.toFloat(), tween(900), label = "tir")
        LumaCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 12.dp.toPx()
                        val inset = stroke / 2
                        val arc = Size(size.width - stroke, size.height - stroke)
                        drawArc(c.card2, -90f, 360f, false, Offset(inset, inset), arc, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                        drawArc(c.target, -90f, 360f * tir / 100f, false, Offset(inset, inset), arc,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }
                    Text("${tir.toInt()}%", fontSize = 24.sp, fontWeight = FontWeight.Black, color = c.text)
                }
                Column(Modifier.padding(start = 16.dp)) {
                    Text(t("st_tir"), fontSize = 17.sp, fontWeight = FontWeight.Black, color = c.text)
                    Text(unit.format(s.lowLimit) + "–" + unit.format(s.highLimit) + " " + t(if (unit == GlucoseUnit.MMOL) "mmol" else "mgdl"), fontSize = 13.sp, color = c.secondary)
                    Text(if (s.inRange >= 70) "👍 " + t("st_good") else "💪 " + t("st_goal"), fontSize = 13.sp, color = if (s.inRange >= 70) c.target else c.high, modifier = Modifier.padding(top = 4.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            val parts = listOf(s.veryHigh to c.veryHigh, s.high to c.high, s.inRange to c.target, s.low to c.low, s.veryLow to c.veryLow)
            Row(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp))) {
                parts.filter { it.first > 0.2 }.forEach { (p, col) -> Box(Modifier.weight(p.toFloat()).fillMaxHeight().background(col)) }
            }
            Spacer(Modifier.height(8.dp))
            Legend(t("st_veryHigh"), s.veryHigh, c.veryHigh)
            Legend(t("st_high"), s.high, c.high)
            Legend(t("st_inRange"), s.inRange, c.target)
            Legend(t("st_low"), s.low, c.low)
            Legend(t("st_veryLow"), s.veryLow, c.veryLow)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(t("st_avg"), unit.format(s.avg), Modifier.weight(1f))
            Tile("GMI", String.format(Locale.US, "%.1f%%", s.gmi), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(t("st_cv"), String.format(Locale.US, "%.0f%%", s.cv), Modifier.weight(1f), if (s.cv <= 36) c.target else c.high)
            Tile(t("st_lows"), s.lowEpisodes.toString(), Modifier.weight(1f), if (s.lowEpisodes == 0) c.target else c.low)
        }
        LumaCard {
            Text(t("st_pattern"), fontSize = 16.sp, fontWeight = FontWeight.Black, color = c.text)
            Spacer(Modifier.height(10.dp))
            val maxV = maxOf(s.highLimit + 40, s.hourly.filter { !it.isNaN() }.maxOrNull() ?: 0.0)
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                val w = size.width / 24f
                val yOf = { v: Double -> size.height * (1f - (v / maxV).toFloat()) }
                drawRect(c.target.copy(alpha = 0.10f), Offset(0f, yOf(s.highLimit)), Size(size.width, yOf(s.lowLimit) - yOf(s.highLimit)))
                s.hourly.forEachIndexed { h, v ->
                    if (v.isNaN()) return@forEachIndexed
                    val col = when { v < s.lowLimit -> c.low; v > s.highLimit -> c.high; else -> c.target }
                    val top = yOf(v)
                    drawRoundRect(col, Offset(h * w + w * 0.18f, top), Size(w * 0.64f, size.height - top), CornerRadius(w * 0.3f))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("0", "6", "12", "18", "24").forEach { Text(it, fontSize = 11.sp, color = c.secondary) }
            }
        }
        Text(t("st_readings") + ": " + s.n + " · " + t("st_coverage") + " " + String.format(Locale.US, "%.0f%%", s.coverage), fontSize = 12.sp, color = c.secondary)
        PrimaryButton("📄 " + t("st_report")) { report(s, unit) }
        Text(t("st_note"), fontSize = 12.sp, color = c.secondary)
    }

    @Composable
    private fun Legend(name: String, p: Double, col: Color) {
        val c = LocalLuma.current
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(col))
            Text(name, fontSize = 14.sp, color = c.text, modifier = Modifier.padding(start = 8.dp).weight(1f))
            Text(String.format(Locale.US, "%.0f%%", p), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.text)
        }
    }

    @Composable
    private fun Tile(name: String, value: String, modifier: Modifier, color: Color = LocalLuma.current.text) {
        val c = LocalLuma.current
        LumaCard(modifier) {
            Text(name, fontSize = 13.sp, color = c.secondary)
            Text(value, fontSize = 26.sp, fontWeight = FontWeight.Black, color = color)
        }
    }

    /** One A4 page, plain and printable, shared through the normal Android share sheet. */
    private fun report(s: Stats, unit: GlucoseUnit) {
        runCatching {
            val doc = PdfDocument()
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
            val cv = page.canvas
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val teal = android.graphics.Color.rgb(11, 138, 114)
            val df = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
            val u = t(if (unit == GlucoseUnit.MMOL) "mmol" else "mgdl")
            var y = 60f
            p.color = teal; p.textSize = 22f; p.isFakeBoldText = true
            cv.drawText("GlucoLuma — " + t("st_reportTitle"), 40f, y, p); y += 26f
            p.color = android.graphics.Color.DKGRAY; p.textSize = 12f; p.isFakeBoldText = false
            cv.drawText(df.format(Date(s.from)) + " — " + df.format(Date(s.to)) + "  ·  " + (SensorData.sensorName() ?: ""), 40f, y, p); y += 34f
            val bars = listOf(
                Triple(t("st_veryHigh") + " (>" + unit.format(250.0) + ")", s.veryHigh, android.graphics.Color.rgb(199, 84, 13)),
                Triple(t("st_high") + " (" + unit.format(s.highLimit) + "–" + unit.format(250.0) + ")", s.high, android.graphics.Color.rgb(168, 107, 13)),
                Triple(t("st_inRange") + " (" + unit.format(s.lowLimit) + "–" + unit.format(s.highLimit) + ")", s.inRange, android.graphics.Color.rgb(28, 143, 89)),
                Triple(t("st_low") + " (" + unit.format(54.0) + "–" + unit.format(s.lowLimit) + ")", s.low, android.graphics.Color.rgb(209, 59, 59)),
                Triple(t("st_veryLow") + " (<" + unit.format(54.0) + ")", s.veryLow, android.graphics.Color.rgb(178, 26, 92)),
            )
            p.color = android.graphics.Color.BLACK; p.textSize = 15f; p.isFakeBoldText = true
            cv.drawText(t("st_tir") + ", " + u, 40f, y, p); y += 18f
            var x = 40f
            bars.reversed().forEach { (_, v, col) -> p.color = col; val w = (515 * v / 100).toFloat(); cv.drawRect(x, y, x + w, y + 22f, p); x += w }
            y += 40f; p.textSize = 13f; p.isFakeBoldText = false
            bars.forEach { (name, v, col) ->
                p.color = col; cv.drawRect(40f, y - 10f, 52f, y + 2f, p)
                p.color = android.graphics.Color.BLACK; cv.drawText(name, 60f, y, p)
                cv.drawText(String.format(Locale.US, "%.1f%%", v), 480f, y, p); y += 20f
            }
            y += 16f
            listOf(
                t("st_avg") to unit.format(s.avg) + " " + u,
                "GMI" to String.format(Locale.US, "%.1f%%", s.gmi),
                t("st_cv") to String.format(Locale.US, "%.1f%%", s.cv),
                t("st_lows") to s.lowEpisodes.toString(),
                t("st_readings") to s.n.toString(),
                t("st_coverage") to String.format(Locale.US, "%.0f%%", s.coverage),
            ).forEach { (k, v) -> cv.drawText(k, 40f, y, p); p.isFakeBoldText = true; cv.drawText(v, 330f, y, p); p.isFakeBoldText = false; y += 20f }
            y += 20f; p.isFakeBoldText = true; cv.drawText(t("st_pattern"), 40f, y, p); p.isFakeBoldText = false; y += 10f
            val top = y; val h = 150f; val maxV = maxOf(s.highLimit + 40, s.hourly.filter { !it.isNaN() }.maxOrNull() ?: 0.0)
            fun yy(v: Double) = top + h * (1f - (v / maxV).toFloat())
            p.color = android.graphics.Color.argb(30, 28, 143, 89); cv.drawRect(40f, yy(s.highLimit), 555f, yy(s.lowLimit), p)
            s.hourly.forEachIndexed { i, v ->
                if (v.isNaN()) return@forEachIndexed
                p.color = when { v < s.lowLimit -> android.graphics.Color.rgb(209, 59, 59); v > s.highLimit -> android.graphics.Color.rgb(168, 107, 13); else -> teal }
                val bx = 40f + i * 515f / 24f
                cv.drawRect(bx + 3f, yy(v), bx + 515f / 24f - 3f, top + h, p)
            }
            p.color = android.graphics.Color.GRAY; p.textSize = 10f
            for (hh in 0..24 step 6) cv.drawText(hh.toString(), 40f + hh * 515f / 24f - 4f, top + h + 14f, p)
            p.textSize = 9f
            cv.drawText(t("st_pdfNote"), 40f, 810f, p)
            doc.finishPage(page)
            val dir = File(cacheDir, "juggluco-chat-exports").apply { mkdirs() }
            val f = File(dir, "GlucoLuma-report-" + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) + ".pdf")
            f.outputStream().use { doc.writeTo(it) }
            doc.close()
            val uri = FileProvider.getUriForFile(this, "$packageName.chat.exports", f)
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), t("st_report")))
        }.onFailure { android.widget.Toast.makeText(this, it.message ?: "error", android.widget.Toast.LENGTH_LONG).show() }
    }
}
