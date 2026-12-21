/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import tk.glucodata.Natives
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.LumaTheme
import tk.glucodata.glucoluma.ui.Zone

/**
 * The module on its own, without the GlucoLuma app installed: the current value with its arrow,
 * the alarms (always on, never cut down) and a friendly invitation to GlucoLuma and its website.
 * Everything else lives in GlucoLuma. When GlucoLuma is installed nothing here is used.
 */
object LiteMode {
    const val SITE = "https://glucoluma.megakomp.com.ua"
    /** Where "Install GlucoLuma" leads. The site until GlucoLuma is on Google Play. */
    private const val INSTALL_URL = "https://glucoluma.megakomp.com.ua/android"
    private const val ON_PLAY = false

    /**
     * True only when we are sure GlucoLuma is not on this phone. Any doubt (an error while
     * asking) counts as installed, so people with GlucoLuma never see the cut-down screen.
     */
    @JvmStatic
    fun active(c: Context): Boolean = try {
        c.packageManager.getPackageInfo(GlucoLumaLink.APP, 0); false
    } catch (e: android.content.pm.PackageManager.NameNotFoundException) { true
    } catch (e: Throwable) { false }

    fun install(a: Activity) {
        val play = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + GlucoLumaLink.APP))
        runCatching {
            if (ON_PLAY) a.startActivity(play) else a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(INSTALL_URL)))
        }.onFailure { runCatching { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SITE))) } }
        tk.glucodata.glucoluma.Reporter.event("lite_install", "from=" + a.javaClass.simpleName)
    }

    fun site(a: Activity) { runCatching { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SITE))) } }

    private fun prefs(c: Context) = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE)
    fun welcomed(c: Context) = prefs(c).getBoolean("liteWelcomed", false)
    fun setWelcomed(c: Context) = prefs(c).edit().putBoolean("liteWelcomed", true).apply()

    fun lang(): String = GlucoLuma.language().let { if (it == "hi") "en" else it }

    fun t(lang: String, k: String): String = (T[lang] ?: T["en"]!!)[k] ?: T["en"]!![k] ?: k

    private val T = mapOf(
        "ru" to mapOf(
            "svc" to "Служба датчика GlucoLuma", "now" to "Сахар сейчас", "agoS" to "{n} с назад", "agoM" to "{n} мин назад",
            "wait" to "Ждём первое значение", "noSensor" to "Датчик не подключён", "connect" to "Подключить датчик",
            "in" to "в норме", "low" to "низкий", "vlow" to "очень низкий", "high" to "высокий", "vhigh" to "очень высокий",
            "alarms" to "Тревоги", "on" to "Включены", "below" to "ниже", "above" to "выше", "sensor" to "Датчик",
            "free" to "бесплатно для владельца датчика", "head" to "Спокойствие для всей семьи",
            "f1" to "Семья рядом", "d1" to "родные видят сахар и получают тревоги",
            "f2" to "Прогноз", "d2" to "сахар через 30 минут, учится на вас",
            "f3" to "Еда по фото", "d3" to "углеводы и прогноз после еды",
            "f4" to "Отчёт врачу", "d4" to "TIR, GMI, неделя за минуту",
            "f5" to "Ссылка для няни", "d5" to "на несколько часов, без установки",
            "f6" to "Часы и машина", "d6" to "Mi Band, Amazfit, Android Auto",
            "btn" to "Установить GlucoLuma", "site" to "Сайт и инструкции",
            "tips" to "Что умеет GlucoLuma",
            "c1" to "Ночью сахар упал — мама проснулась от тревоги на своём телефоне",
            "c2" to "Прогноз заранее предупредит, что сахар пойдёт вниз",
            "c3" to "Сфотографируйте тарелку — GlucoLuma посчитает углеводы",
            "c4" to "Отчёт для врача за 1, 7, 30 и 90 дней одной кнопкой",
            "c5" to "Правило 15: GlucoLuma напомнит перепроверить через 15 минут",
            "full" to "Полная версия — в GlucoLuma",
            "l1" to "История и график", "l2" to "Облако и передача родным", "l3" to "Настройки тревог и экспорт",
            "lock" to "Это есть в GlucoLuma — она бесплатна для владельца датчика",
            "wh" to "Почти готово!", "wsub" to "Это служба, которая читает ваш датчик. Сахар, тревоги и семья — в бесплатном приложении GlucoLuma.",
            "s1" to "Установите GlucoLuma", "t1" to "бесплатно для владельца датчика",
            "s2" to "Откройте её", "t2" to "она сама найдёт эту службу",
            "s3" to "Подключите датчик", "t3" to "за минуту, по подсказкам",
            "safe" to "Тревоги о сахаре работают с первой минуты", "skip" to "Продолжить без неё",
        ),
        "uk" to mapOf(
            "svc" to "Служба датчика GlucoLuma", "now" to "Цукор зараз", "agoS" to "{n} с тому", "agoM" to "{n} хв тому",
            "wait" to "Чекаємо перше значення", "noSensor" to "Датчик не підключено", "connect" to "Підключити датчик",
            "in" to "у нормі", "low" to "низький", "vlow" to "дуже низький", "high" to "високий", "vhigh" to "дуже високий",
            "alarms" to "Тривоги", "on" to "Увімкнено", "below" to "нижче", "above" to "вище", "sensor" to "Датчик",
            "free" to "безкоштовно для власника датчика", "head" to "Спокій для всієї родини",
            "f1" to "Родина поруч", "d1" to "рідні бачать цукор і отримують тривоги",
            "f2" to "Прогноз", "d2" to "цукор через 30 хвилин, вчиться на вас",
            "f3" to "Їжа за фото", "d3" to "вуглеводи та прогноз після їжі",
            "f4" to "Звіт лікарю", "d4" to "TIR, GMI, тиждень за хвилину",
            "f5" to "Посилання для няні", "d5" to "на кілька годин, без встановлення",
            "f6" to "Годинник і авто", "d6" to "Mi Band, Amazfit, Android Auto",
            "btn" to "Встановити GlucoLuma", "site" to "Сайт та інструкції",
            "tips" to "Що вміє GlucoLuma",
            "c1" to "Вночі цукор упав — мама прокинулася від тривоги на своєму телефоні",
            "c2" to "Прогноз заздалегідь попередить, що цукор піде вниз",
            "c3" to "Сфотографуйте тарілку — GlucoLuma порахує вуглеводи",
            "c4" to "Звіт для лікаря за 1, 7, 30 і 90 днів однією кнопкою",
            "c5" to "Правило 15: GlucoLuma нагадає перевірити через 15 хвилин",
            "full" to "Повна версія — у GlucoLuma",
            "l1" to "Історія та графік", "l2" to "Хмара та передача рідним", "l3" to "Налаштування тривог і експорт",
            "lock" to "Це є в GlucoLuma — вона безкоштовна для власника датчика",
            "wh" to "Майже готово!", "wsub" to "Це служба, яка читає ваш датчик. Цукор, тривоги й родина — у безкоштовному застосунку GlucoLuma.",
            "s1" to "Встановіть GlucoLuma", "t1" to "безкоштовно для власника датчика",
            "s2" to "Відкрийте її", "t2" to "вона сама знайде цю службу",
            "s3" to "Підключіть датчик", "t3" to "за хвилину, за підказками",
            "safe" to "Тривоги про цукор працюють з першої хвилини", "skip" to "Продовжити без неї",
        ),
        "en" to mapOf(
            "svc" to "GlucoLuma sensor service", "now" to "Glucose now", "agoS" to "{n} s ago", "agoM" to "{n} min ago",
            "wait" to "Waiting for the first value", "noSensor" to "No sensor connected", "connect" to "Connect a sensor",
            "in" to "in range", "low" to "low", "vlow" to "very low", "high" to "high", "vhigh" to "very high",
            "alarms" to "Alarms", "on" to "On", "below" to "below", "above" to "above", "sensor" to "Sensor",
            "free" to "free for the sensor owner", "head" to "Peace of mind for the whole family",
            "f1" to "Family alerts", "d1" to "loved ones see glucose and get alarms",
            "f2" to "Forecast", "d2" to "glucose in 30 min, learns from you",
            "f3" to "Food by photo", "d3" to "carbs and after-meal forecast",
            "f4" to "Doctor report", "d4" to "TIR, GMI, a week in a minute",
            "f5" to "Nanny link", "d5" to "for a few hours, no install",
            "f6" to "Watch and car", "d6" to "Mi Band, Amazfit, Android Auto",
            "btn" to "Install GlucoLuma", "site" to "Website and guides",
            "tips" to "What GlucoLuma can do",
            "c1" to "Glucose dropped at night — mum woke up to the alarm on her own phone",
            "c2" to "The forecast warns you early that glucose is heading down",
            "c3" to "Take a photo of your plate — GlucoLuma counts the carbs",
            "c4" to "A doctor report for 1, 7, 30 or 90 days with one tap",
            "c5" to "Rule of 15: GlucoLuma reminds you to recheck in 15 minutes",
            "full" to "Full version is in GlucoLuma",
            "l1" to "History and chart", "l2" to "Cloud and family sharing", "l3" to "Alarm settings and export",
            "lock" to "This is in GlucoLuma — free for the sensor owner",
            "wh" to "Almost there!", "wsub" to "This service reads your sensor. Glucose, alarms and family sharing live in the free GlucoLuma app.",
            "s1" to "Install GlucoLuma", "t1" to "free for the sensor owner",
            "s2" to "Open it", "t2" to "it finds this service by itself",
            "s3" to "Connect your sensor", "t3" to "in a minute, step by step",
            "safe" to "Glucose alarms work from the first minute", "skip" to "Continue without it",
        ),
    )
}

private val Violet = Color(0xFF534AB7)
private val VioletInk = Color(0xFF26215C)
private val VioletSoft = Color(0xFFEEEDFE)
private val VioletMid = Color(0xFF3C3489)

/** Language switch RU / UK / EN, clearly visible on any background. */
@Composable
internal fun LangSwitch(lang: String, onPick: (String) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(Violet).padding(3.dp)) {
        for (l in listOf("ru", "uk", "en")) {
            val sel = l == lang
            Text(
                l.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = if (sel) VioletInk else Color(0xFFEEEDFE),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) Color.White else Color.Transparent)
                    .clickable { onPick(l) }.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun BigButton(text: String, onClick: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "cta")
    val s by pulse.animateFloat(1f, 1.03f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    Box(
        Modifier.fillMaxWidth().scale(s).clip(RoundedCornerShape(16.dp)).background(Violet).clickable(onClick = onClick).padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) { Text("⬇  $text", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}

/** The main screen of the module on its own. */
@Composable
internal fun LiteHome(activity: Activity, onConnect: () -> Unit) {
    val c = LocalLuma.current
    var lang by remember { mutableStateOf(LiteMode.lang()) }
    fun t(k: String) = LiteMode.t(lang, k)
    val unit = remember { SensorData.unit() }
    val th = SensorData.thresholds()
    var latest by remember { mutableStateOf(SensorData.latest()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var hasSensor by remember { mutableStateOf(SensorData.hasSensor()) }
    var lockedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        var n = 0
        while (true) {
            if (n++ % 2 == 0) { latest = SensorData.latest(); hasSensor = SensorData.hasSensor() }
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val last = latest
    val stale = last == null || now - last.time > 15 * 60_000L
    val zone = last?.let { th.zone(it.mgdl) } ?: Zone.IN_RANGE
    val (bg, ink, sub) = when {
        last == null || stale -> Triple(c.card2, c.text, c.secondary)
        zone == Zone.VERY_LOW || zone == Zone.LOW -> Triple(Color(0xFFFCEBEB), Color(0xFF791F1F), Color(0xFFA32D2D))
        zone == Zone.HIGH || zone == Zone.VERY_HIGH -> Triple(Color(0xFFFAEEDA), Color(0xFF633806), Color(0xFF854F0B))
        else -> Triple(Color(0xFFE1F5EE), Color(0xFF085041), Color(0xFF0F6E56))
    }
    val breathe = rememberInfiniteTransition(label = "b")
    val sc by breathe.animateFloat(1f, 1.025f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sc")

    Box(Modifier.fillMaxSize().background(c.background)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(tk.glucodata.R.drawable.glucoluma_logo), contentDescription = null,
                    modifier = Modifier.padding(end = 8.dp).size(28.dp),
                )
                Text(t("svc"), fontSize = 13.sp, color = c.secondary, modifier = Modifier.weight(1f))
                LangSwitch(lang) { lang = it; GlucoLuma.setLanguage(activity, it) }
            }

            // The value and its arrow: always first, never covered.
            Column(
                Modifier.fillMaxWidth().scale(if (stale) 1f else sc).clip(RoundedCornerShape(24.dp)).background(bg).padding(vertical = 22.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(t("now"), fontSize = 13.sp, color = sub)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(last?.let { unit.format(it.mgdl) } ?: "—", fontSize = 68.sp, fontWeight = FontWeight.Bold, color = ink)
                    if (!stale && last != null) Text(" " + last.arrow, fontSize = 48.sp, color = sub)
                }
                val zk = when (zone) { Zone.VERY_LOW -> "vlow"; Zone.LOW -> "low"; Zone.IN_RANGE -> "in"; Zone.HIGH -> "high"; Zone.VERY_HIGH -> "vhigh" }
                val age = last?.let { ((now - it.time) / 1000L).coerceAtLeast(0) }
                Text(
                    when {
                        last == null && hasSensor -> t("wait")
                        last == null -> t("noSensor")
                        age!! < 60 -> t("agoS").replace("{n}", age.toString()) + " · " + t(zk)
                        else -> t("agoM").replace("{n}", (age / 60).toString()) + (if (stale) "" else " · " + t(zk))
                    },
                    fontSize = 14.sp, color = sub,
                )
                if (!hasSensor) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "＋ " + t("connect"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF0F6E56)).clickable(onClick = onConnect)
                            .padding(horizontal = 20.dp, vertical = 11.dp),
                    )
                }
            }

            // Alarms and sensor.
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val lo = runCatching { if (Natives.hasalarmlow()) Natives.alarmlow() else null }.getOrNull()
                val hi = runCatching { if (Natives.hasalarmhigh()) Natives.alarmhigh() else null }.getOrNull()
                fun f(v: Float) = if (unit.key == "mmol") String.format(java.util.Locale.US, "%.1f", v) else v.toInt().toString()
                Tile(Modifier.weight(1f), "🔔 " + t("alarms"), t("on"), listOfNotNull(lo?.let { t("below") + " " + f(it) }, hi?.let { t("above") + " " + f(it) }).joinToString(" · "), Color(0xFF0F6E56))
                Tile(Modifier.weight(1f), "📡 " + t("sensor"), SensorData.sensorName() ?: "—", "", c.text)
            }

            // GlucoLuma invitation.
            Column(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(22.dp)).background(VioletSoft).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Violet), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Image(
                            androidx.compose.ui.res.painterResource(tk.glucodata.R.drawable.glucoluma_logo), contentDescription = null, modifier = Modifier.size(30.dp),
                        )
                    }
                    Column(Modifier.padding(start = 10.dp)) {
                        Text("GlucoLuma", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = VioletInk)
                        Text(t("free"), fontSize = 12.sp, color = Violet)
                    }
                }
                Text(t("head"), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = VioletInk, modifier = Modifier.padding(top = 14.dp, bottom = 10.dp))
                val feats = listOf("👨‍👩‍👧" to 1, "🔮" to 2, "📸" to 3, "🩺" to 4, "🔗" to 5, "⌚" to 6)
                for (row in feats.chunked(2)) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((icon, i) in row) Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White).clickable { LiteMode.install(activity) }.padding(10.dp),
                        ) {
                            Text(icon, fontSize = 20.sp)
                            Text(t("f$i"), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = VioletInk, modifier = Modifier.padding(top = 4.dp))
                            Text(t("d$i"), fontSize = 11.sp, color = Violet, lineHeight = 15.sp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                BigButton(t("btn")) { LiteMode.install(activity) }
                Text(
                    "🌐 glucoluma.megakomp.com.ua", fontSize = 13.sp, color = Violet, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clickable { LiteMode.site(activity) }.padding(top = 12.dp),
                )
            }

            // Auto-advancing tips.
            var tip by remember { mutableIntStateOf(1) }
            LaunchedEffect(Unit) { while (true) { delay(4_500); tip = tip % 5 + 1 } }
            Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(18.dp)).background(c.card).clickable { LiteMode.install(activity) }.padding(16.dp)) {
                Text("✨ " + t("tips"), fontSize = 13.sp, color = Violet, fontWeight = FontWeight.Bold)
                AnimatedContent(
                    targetState = tip,
                    transitionSpec = { (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut()) },
                    label = "tip",
                ) { n -> Text(t("c$n"), fontSize = 15.sp, color = c.text, lineHeight = 21.sp, modifier = Modifier.padding(top = 6.dp).height(44.dp)) }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 1..5) Box(Modifier.size(if (i == tip) 18.dp else 6.dp, 6.dp).clip(CircleShape).background(if (i == tip) Violet else c.secondary.copy(alpha = 0.3f)))
                }
            }

            // What is only in GlucoLuma.
            Text(t("full"), fontSize = 12.sp, color = c.secondary, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp, start = 4.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card)) {
                for ((icon, k) in listOf("📈" to "l1", "☁" to "l2", "⚙" to "l3")) Row(
                    Modifier.fillMaxWidth().clickable { lockedAt = System.currentTimeMillis() }.padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("$icon  " + t(k), fontSize = 15.sp, color = c.secondary, modifier = Modifier.weight(1f))
                    Text("🔒", fontSize = 14.sp)
                }
            }
            AnimatedVisibility(visible = now - lockedAt < 8_000L) {
                Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(18.dp)).background(VioletSoft).padding(14.dp)) {
                    Text(t("lock"), fontSize = 14.sp, color = VioletMid, modifier = Modifier.padding(bottom = 10.dp))
                    BigButton(t("btn")) { LiteMode.install(activity) }
                }
            }
            Text(
                t("site"), fontSize = 13.sp, color = Violet, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { LiteMode.site(activity) }.padding(vertical = 18.dp),
            )
        }
    }
}

@Composable
private fun Tile(m: Modifier, title: String, value: String, hint: String, valueColor: Color) {
    val c = LocalLuma.current
    Column(m.clip(RoundedCornerShape(14.dp)).background(c.card).padding(12.dp)) {
        Text(title, fontSize = 12.sp, color = c.secondary)
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = valueColor, maxLines = 1)
        if (hint.isNotEmpty()) Text(hint, fontSize = 12.sp, color = c.secondary)
    }
}

/** Shown once, on the first start of the module when GlucoLuma is not installed. */
class LiteWelcomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tk.glucodata.glucoluma.ui.ThemePref.load(this)
        setContent {
            LumaTheme(dark = tk.glucodata.glucoluma.ui.ThemePref.dark()) { Welcome() }
        }
    }

    override fun onResume() {
        super.onResume()
        // GlucoLuma was installed meanwhile: it takes over from here.
        if (!LiteMode.active(this)) {
            LiteMode.setWelcomed(this)
            runCatching { packageManager.getLaunchIntentForPackage(GlucoLumaLink.APP)?.let { startActivity(it) } }
            finish()
        }
    }

    @Deprecated("Back means: continue without GlucoLuma")
    override fun onBackPressed() { continueWithout() }

    private fun continueWithout() {
        LiteMode.setWelcomed(this)
        GlucoLuma.skip(this)
        finish()
    }

    @Composable
    private fun Welcome() {
        val c = LocalLuma.current
        var lang by remember { mutableStateOf(LiteMode.lang()) }
        fun t(k: String) = LiteMode.t(lang, k)
        val orb = rememberInfiniteTransition(label = "o")
        val s by orb.animateFloat(1f, 1.07f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
        Column(
            Modifier.fillMaxSize().background(c.background).verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t("svc"), fontSize = 13.sp, color = c.secondary, modifier = Modifier.weight(1f))
                LangSwitch(lang) { lang = it; GlucoLuma.setLanguage(this@LiteWelcomeActivity, it) }
            }
            Box(Modifier.padding(top = 18.dp).size(120.dp).scale(s).clip(CircleShape).background(VioletSoft), contentAlignment = Alignment.Center) {
                Box(Modifier.size(80.dp).clip(RoundedCornerShape(24.dp)).background(Violet), contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Image(
                        androidx.compose.ui.res.painterResource(tk.glucodata.R.drawable.glucoluma_logo), contentDescription = null, modifier = Modifier.size(56.dp),
                    )
                }
            }
            Text(t("wh"), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.padding(top = 18.dp))
            Text(t("wsub"), fontSize = 15.sp, color = c.secondary, textAlign = TextAlign.Center, lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp))
            Column(Modifier.fillMaxWidth().padding(vertical = 18.dp).clip(RoundedCornerShape(18.dp)).background(c.card).padding(horizontal = 14.dp, vertical = 6.dp)) {
                for (i in 1..3) Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(VioletSoft), contentAlignment = Alignment.Center) {
                        Text("$i", color = VioletMid, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(t("s$i"), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text)
                        Text(t("t$i"), fontSize = 13.sp, color = c.secondary)
                    }
                }
            }
            Text("🛡 " + t("safe"), fontSize = 13.sp, color = Color(0xFF0F6E56), modifier = Modifier.padding(bottom = 16.dp))
            BigButton(t("btn")) { LiteMode.install(this@LiteWelcomeActivity) }
            Text(
                "🌐 glucoluma.megakomp.com.ua", fontSize = 13.sp, color = Violet,
                modifier = Modifier.clickable { LiteMode.site(this@LiteWelcomeActivity) }.padding(top = 14.dp),
            )
            Text(
                t("skip"), fontSize = 14.sp, color = c.secondary,
                modifier = Modifier.clickable { continueWithout() }.padding(vertical = 18.dp, horizontal = 24.dp),
            )
            Spacer(Modifier.width(1.dp).height(8.dp))
        }
    }
}
