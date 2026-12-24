/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import androidx.compose.animation.core.animateFloat

import kotlinx.coroutines.launch

import androidx.compose.foundation.layout.Box

import androidx.compose.animation.togetherWith

import androidx.compose.ui.draw.clip

import androidx.compose.foundation.background

import androidx.compose.foundation.border

import androidx.compose.foundation.layout.aspectRatio

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.foundation.interaction.collectIsPressedAsState

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.platform.ComposeView
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tk.glucodata.glucoluma.ui.Analysis
import tk.glucodata.glucoluma.ui.Caption
import tk.glucodata.glucoluma.ui.GlucoseChart
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaCard
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.OrbitRing
import tk.glucodata.glucoluma.ui.Pill
import tk.glucodata.glucoluma.ui.PrimaryButton
import tk.glucodata.glucoluma.ui.Reading
import tk.glucodata.glucoluma.ui.RingModel
import tk.glucodata.glucoluma.ui.Segments
import tk.glucodata.glucoluma.ui.TextLink
import tk.glucodata.glucoluma.ui.Thresholds
import tk.glucodata.glucoluma.ui.Zone

/**
 * The GlucoLuma home screen. It lives inside the engine's own window, as its top
 * layer, so the sensor engine keeps working underneath: holding a Libre to the
 * phone reads it straight from this screen and the camera opens from here too.
 */
internal class HomeUi(private val activity: tk.glucodata.MainActivity) {
    /** Text for "share current reading", refreshed with every screen update. */
    private var shareText: String? = null
    /** Shown for a few seconds after a sensor was touched to the phone. */
    var scanAt by mutableLongStateOf(0L)
    /** The "connect a sensor" panel. */
    var connectOpen by mutableStateOf(false)

    fun share() {
        val text = shareText ?: Texts.get(GlucoLuma.language(), "waiting")
        runCatching {
            activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
        }
    }

    fun view(): ComposeView = ComposeView(activity.also { tk.glucodata.glucoluma.ui.ThemePref.load(it) }).apply {
        setContent {
            LumaTheme(dark = tk.glucodata.glucoluma.ui.ThemePref.dark()) {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                    Home()
                    if (connectOpen) ConnectPanel(activity) { connectOpen = false }
                }
            }
        }
    }

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Composable
    private fun Home() {
        val c = LocalLuma.current
        val lang = GlucoLuma.language()
        fun t(k: String) = Texts.get(lang, k)
        val unit = remember { SensorData.unit() }
        val thresholds = SensorData.thresholds()

        var history by remember { mutableStateOf<List<Reading>>(emptyList()) }
        var latest by remember { mutableStateOf<Reading?>(null) }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var mode by remember { mutableIntStateOf(0) }
        var hours by remember { mutableIntStateOf(6) }

        var chain by remember { mutableStateOf<Chain.State?>(null) }
        var acking by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            while (true) {
                chain = withContext(Dispatchers.IO) { Chain.state(activity) }
                delay(30_000)
            }
        }
        LaunchedEffect(Unit) {
            // New value on screen within ~2 s of arriving; the clock below ticks every second.
            var n = 0
            while (true) {
                if (n++ % 2 == 0) latest = SensorData.latest()
                now = System.currentTimeMillis()
                delay(1_000)
            }
        }
        var cloudLast by remember { mutableStateOf<Reading?>(null) }
        var hasSensor by remember { mutableStateOf(true) }
        // GS1 double check: our open formula as a thin dashed line (experiment, nothing else depends on it).
        var openLine by remember { mutableStateOf<List<Reading>>(emptyList()) }
        LaunchedEffect(Unit) {
            while (true) {
                hasSensor = SensorData.hasSensor()
                val h = withContext(Dispatchers.IO) { SensorData.localHistory() }
                if (h.isNotEmpty()) history = h
                openLine = if (tk.glucodata.glucoluma.gs1.Gs1Accuracy.isOn(activity) && tk.glucodata.glucoluma.gs1.Gs1Accuracy.latestOpen != null)
                    withContext(Dispatchers.IO) {
                        tk.glucodata.glucoluma.gs1.Gs1Accuracy.openHistory(activity, 24 * 3_600_000L)
                            .map { (t, mmol) -> Reading("gs1open$t", t, mmol * 18.0182, "") }
                    }
                else emptyList()
                if (GlucoLuma.isConfigured(activity))
                    cloudLast = withContext(Dispatchers.IO) { SensorData.cloudLatest(activity) }
                delay(60_000)
            }
        }

        val readings = SensorData.merge(history, latest)
        var recheck by remember { mutableIntStateOf(0) }
        val issues = remember(now, latest, history, recheck) {
            runCatching { Health.check(activity, latest, cloudLast, now) }.getOrDefault(emptyList())
        }
        val last = readings.lastOrNull()
        val stale = Analysis.isStale(last, now)
        val zone = last?.let { thresholds.zone(it.mgdl) } ?: Zone.IN_RANGE
        val zoneColor = if (last == null || stale) c.secondary else c.zone(zone)
        val day = readings.filter { now - it.time <= 24 * 3_600_000L }
        val stats = Analysis.stats(day, thresholds)
        val delta = Analysis.delta15(readings)
        val forecast = Analysis.forecast20(readings)
        val minutes = last?.let { ((now - it.time) / 60_000L).toInt() }
        val ageSec = last?.let { ((now - it.time) / 1000L).toInt().coerceAtLeast(0) }
        val fraction = { v: Double -> ((v - 40) / 260).toFloat().coerceIn(0.03f, 1f) }
        val zoneKey = when (zone) {
            Zone.VERY_LOW -> "zoneVeryLow"; Zone.LOW -> "zoneLow"; Zone.IN_RANGE -> "zoneIn"
            Zone.HIGH -> "zoneHigh"; Zone.VERY_HIGH -> "zoneVeryHigh"
        }

        shareText = last?.let {
            "GlucoLuma: " + unit.format(it.mgdl) + " " + t(if (unit.key == "mmol") "mmol" else "mgdl") + " " + it.arrow +
                " · " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(it.time)) +
                (if (delta != null) " · " + unit.formatDelta(delta) else "")
        }

        val model = RingModel(
            value = last?.let { unit.format(it.mgdl) } ?: "—",
            unit = t(if (unit.key == "mmol") "mmol" else "mgdl"),
            zoneLabel = when { last == null && hasSensor -> t("searching"); last == null -> t("waiting"); stale -> t("stale"); else -> t(zoneKey) },
            zoneColor = zoneColor,
            arcEnd = if (zone == Zone.IN_RANGE) c.blue else zoneColor,
            fraction = last?.let { fraction(it.mgdl) } ?: 0f,
            arrow = if (stale) "" else last?.arrow ?: "",
            arrowDegrees = last?.arrowDegrees ?: 0f,
            subtitle = when {
                minutes == null && hasSensor -> t("searchingHint")
                minutes == null -> t("waitingHint")
                ageSec != null && ageSec < 60 -> t("secAgo").replace("{n}", ageSec.toString()) +
                    " · " + t("nextIn").replace("{n}", (60 - ageSec).coerceAtLeast(1).toString())
                ageSec != null && ageSec < 120 -> t("minAgo").replace("{n}", "1") + " · " + t("nextSoon")
                else -> "⚠ " + t("minAgo").replace("{n}", minutes.toString())
            } + (if (delta != null && !stale) " · " + unit.formatDelta(delta) else ""),
            tirIn = stats?.inRange?.toFloat() ?: 0f,
            tirLow = stats?.low?.toFloat() ?: 0f,
            tirHigh = stats?.high?.toFloat() ?: 0f,
            tirTitle = t("tir"), tirPeriod = t("for24"),
            forecastTitle = t("forecast"),
            forecastValue = forecast?.let { unit.format(it) } ?: "—",
            forecastFraction = forecast?.let { fraction(it) } ?: 0f,
            forecastHint = t("in20"),
        )

        val urgent = last != null && !stale && (zone == Zone.LOW || zone == Zone.VERY_LOW)
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var refreshing by remember { mutableStateOf(false) }
        OrbitBackground {
            if (urgent) AlarmGlow(zoneColor, zone == Zone.VERY_LOW)
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    refreshing = true
                    scope.launch {
                        latest = SensorData.latest()
                        now = System.currentTimeMillis()
                        val h = withContext(Dispatchers.IO) { SensorData.localHistory() }
                        if (h.isNotEmpty()) history = h
                        hasSensor = SensorData.hasSensor()
                        delay(400)
                        refreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.foundation.Image(
                                androidx.compose.ui.res.painterResource(tk.glucodata.R.drawable.glucoluma_logo), contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp).size(34.dp),
                            )
                            Text("GlucoLuma", fontSize = 22.sp, fontWeight = FontWeight.Black, color = c.text)
                        }
                        Text(SensorData.sensorName()?.let { t("sensor") + " " + it } ?: t("noSensor"), fontSize = 13.sp, color = c.secondary)
                    }
                    val email = GlucoLuma.email(activity)
                    if (email != null) Pill("☁ " + t("cloudOn"), c.target) else Pill(t("cloudOff"), c.secondary)
                    Text(
                        "☰", fontSize = 26.sp, color = c.text,
                        modifier = Modifier.padding(start = 8.dp).clickable {
                            activity.startActivity(Intent(activity, GlucoLumaMenuActivity::class.java))
                        }.padding(8.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                val problems = issues.count { it.level == Health.Level.PROBLEM }
                when {
                    last == null && hasSensor -> Pill("📡 " + t("searching"), c.high, Modifier.clickable {
                        activity.startActivity(Intent(activity, GlucoLumaSensorsActivity::class.java))
                    })
                    issues.isEmpty() -> Pill("✓ " + t("allGood"), c.target)
                    problems > 0 -> Pill("⚠ " + t("needsAttention").replace("{n}", issues.size.toString()), c.low)
                    else -> Pill(t("tips").replace("{n}", issues.size.toString()), c.high)
                }
                LaunchedEffect(scanAt) {
                    if (scanAt > 0) { delay(25_000); scanAt = 0L }
                }
                if (scanAt > 0) {
                    Spacer(Modifier.height(12.dp))
                    LumaCard {
                        Text("📡 " + t("scanTitle"), fontSize = 18.sp, fontWeight = FontWeight.Black, color = c.accent)
                        Text(t("scanBody"), fontSize = 14.sp, color = c.text, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (!hasSensor && latest == null) {
                    Spacer(Modifier.height(12.dp))
                    LumaCard {
                        Text("📱 " + t("noSensorTitle"), fontSize = 18.sp, fontWeight = FontWeight.Black, color = c.text)
                        Text(t("noSensorBody"), fontSize = 14.sp, color = c.secondary, modifier = Modifier.padding(vertical = 6.dp))
                        PrimaryButton("📡 " + t("connectSensor")) { connectOpen = true }
                        TextLink("👨‍👩‍👧 " + t("followTitle"), color = c.accent) {
                            runCatching {
                                activity.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://glucoluma.megakomp.com.ua/guide/")))
                            }
                        }
                    }
                }
                val ch = chain
                if (ch != null && ch.active) {
                    Spacer(Modifier.height(12.dp))
                    LumaCard {
                        Text("🚨 " + t("chainTitle"), fontSize = 18.sp, fontWeight = FontWeight.Black, color = c.low)
                        Text(t("chainBody").replace("{v}", last?.let { unit.format(it.mgdl) } ?: "—"), fontSize = 14.sp, color = c.text, modifier = Modifier.padding(vertical = 6.dp))
                        PrimaryButton(t("chainAck"), busy = acking) {
                            acking = true
                            Thread {
                                val ok = Chain.acknowledge(activity)
                                activity.runOnUiThread { acking = false; if (ok) chain = null }
                            }.start()
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                Appear(1) {
                    OrbitRing(model, mode, onTap = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        mode = (mode + 1) % 3
                    })
                }

                // GS1: our open formula next to the official value, small and marked as an experiment.
                val gs1Open = tk.glucodata.glucoluma.gs1.Gs1Accuracy.latestOpen
                if (last != null && !stale && gs1Open != null && now - gs1Open.second < 2 * 60_000L &&
                    tk.glucodata.glucoluma.gs1.Gs1Accuracy.isOn(activity)) {
                    val openMg = gs1Open.third * 18.0182
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                            .background(c.violet.copy(alpha = 0.10f))
                            .border(1.dp, c.violet.copy(alpha = 0.5f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                            .clickable { activity.startActivity(Intent(activity, GlucoLumaGs1Activity::class.java)) }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("🧪 " + t("g1_ours") + " ", fontSize = 14.sp, color = c.violet)
                        Text(unit.format(openMg), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
                        Text(" · " + unit.formatDelta(openMg - last.mgdl) + "  ›", fontSize = 13.sp, color = c.secondary)
                    }
                }

                Spacer(Modifier.height(14.dp))
                LumaCard {
                    Segments(listOf(1, 3, 6, 12, 24).map { it.toString() to "$it ${t("h")}" }, hours.toString()) { hours = it.toInt() }
                    Spacer(Modifier.height(12.dp))
                    GlucoseChart(
                        readings, hours, thresholds, unit, now, height = 330,
                        forecast = if (stale) null else forecast,
                        zoneLabel = { z ->
                            t(when (z) {
                                Zone.VERY_LOW -> "zoneVeryLow"; Zone.LOW -> "zoneLow"; Zone.IN_RANGE -> "zoneIn"
                                Zone.HIGH -> "zoneHigh"; Zone.VERY_HIGH -> "zoneVeryHigh"
                            })
                        },
                        emptyText = t("chartEmpty"),
                        overlay = openLine,
                    )
                    if (openLine.isNotEmpty()) {
                        Text("- - " + t("g1_oursLegend"), fontSize = 11.sp, color = c.violet, modifier = Modifier.padding(top = 6.dp))
                    }
                    val win = readings.filter { now - it.time <= hours * 3_600_000L }.map { it.mgdl }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Mini(t("cMin"), win.minOrNull()?.let { unit.format(it) } ?: "—", Modifier.weight(1f), c.low)
                        Mini(t("cAvg"), if (win.isEmpty()) "—" else unit.format(win.average()), Modifier.weight(1f), c.violet)
                        Mini(t("cMax"), win.maxOrNull()?.let { unit.format(it) } ?: "—", Modifier.weight(1f), c.high)
                    }

                }

                if (issues.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    LumaCard {
                        Caption(t("checkTitle"), if (issues.any { it.level == Health.Level.PROBLEM }) c.low else c.high)
                        issues.forEach { issue ->
                            val color = if (issue.level == Health.Level.PROBLEM) c.low else c.high
                            Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                                Text(t("h_${issue.key}_title").replace("{n}", issue.minutes.toString()), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color)
                                Text(t("h_${issue.key}_body"), fontSize = 13.sp, color = c.secondary)
                                TextLink(t("fix")) { issue.fix(activity); recheck++ }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Appear(5) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val tiles = listOf(
                            Triple("📡", t("connectSensor"), c.accent) to { connectOpen = true },
                            Triple("📊", t("st_title"), c.blue) to { activity.startActivity(Intent(activity, GlucoLumaStatsActivity::class.java)) },
                            Triple("👨‍👩‍👧", t("family"), c.violet) to { GlucoLuma.open(activity) },
                            Triple("⚙", t("settings"), c.secondary) to { activity.startActivity(Intent(activity, GlucoLumaSettingsActivity::class.java)) },
                        )
                        tiles.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { (info, action) -> Tile(info.first, info.second, info.third, Modifier.weight(1f), action) }
                            }
                        }
                        TextLink("🔋 " + t("battery"), modifier = Modifier.align(Alignment.CenterHorizontally), color = c.secondary) {
                            runCatching { activity.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(t("disclaimer"), fontSize = 11.sp, color = c.secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 14.dp))
            }
            }
        }
    }

    /** Low glucose: the whole screen breathes red so nobody can miss it. */
    @Composable
    private fun AlarmGlow(color: androidx.compose.ui.graphics.Color, urgent: Boolean) {
        val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "alarm").animateFloat(
            0.15f, if (urgent) 0.55f else 0.38f,
            androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(if (urgent) 650 else 1300), androidx.compose.animation.core.RepeatMode.Reverse,
            ), label = "a",
        )
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(color.copy(alpha = pulse), color.copy(alpha = pulse * 0.35f), androidx.compose.ui.graphics.Color.Transparent),
                endY = size.height * 0.75f,
            ))
            drawRect(color.copy(alpha = pulse * 0.9f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 6.dp.toPx()))
        }
    }


    @Composable
    private fun Mini(title: String, value: String, modifier: Modifier, titleColor: androidx.compose.ui.graphics.Color? = null) {
        val c = LocalLuma.current
        LumaCard(modifier, padding = 12) {
            Text(title.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = titleColor ?: c.secondary, maxLines = 1,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Spacer(Modifier.height(2.dp))
            androidx.compose.animation.AnimatedContent(value, transitionSpec = {
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(300)) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200))
            }, label = "mini") { v ->
                Text(v, fontSize = 19.sp, fontWeight = FontWeight.Black, color = c.text, maxLines = 1,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
        }
    }

    /** A big square shortcut that springs when pressed. */
    @Composable
    private fun Tile(icon: String, title: String, tint: androidx.compose.ui.graphics.Color, modifier: Modifier, onClick: () -> Unit) {
        val c = LocalLuma.current
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.92f else 1f,
            androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 500f), label = "tile")
        Column(
            modifier.aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(tint.copy(alpha = 0.22f), c.card)))
                .border(1.dp, tint.copy(alpha = 0.25f), androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                .clickable(interactionSource = source, indication = null) {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onClick()
                }
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(46.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Text(icon, fontSize = 24.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c.text, textAlign = TextAlign.Center, maxLines = 2)
        }
    }

    /** Slides and fades a section in, one after another. */
    @Composable
    private fun Appear(order: Int, content: @Composable () -> Unit) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { delay(80L * order); shown = true }
        val a by androidx.compose.animation.core.animateFloatAsState(if (shown) 1f else 0f, androidx.compose.animation.core.tween(450), label = "appear")
        Box(Modifier.graphicsLayer { alpha = a; translationY = (1f - a) * 40f }) { content() }
    }

    @Composable
    private fun ActionRow(title: String, hint: String, onClick: () -> Unit) {
        val c = LocalLuma.current
        Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text)
            Text(hint, fontSize = 13.sp, color = c.secondary)
        }
    }
}
