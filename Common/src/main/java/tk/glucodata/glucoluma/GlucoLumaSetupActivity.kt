/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP».
 *
 * This file is part of GlucoLuma Sensor, free software under the
 * GNU General Public License version 3 or (at your option) any later version.
 */
package tk.glucodata.glucoluma

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.compose.setContent

/**
 * First run of GlucoLuma Sensor: sign in or create a GlucoLuma account and the
 * cloud upload is configured automatically. Then three short steps: sensor, battery, family.
 * Built with plain views so it adds no new dependencies to the Juggluco build.
 */
class GlucoLumaSetupActivity : androidx.activity.ComponentActivity() {
    private val lang get() = GlucoLuma.language()
    private lateinit var scroll: ScrollView
    private fun t(key: String) = Texts.get(lang, key)

    private val mint = Color.rgb(11, 138, 114)
    private val ink = Color.rgb(11, 26, 23)
    private val grey = Color.rgb(95, 111, 107)
    private val red = Color.rgb(209, 59, 59)

    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.rgb(219, 245, 235), Color.rgb(232, 247, 240), Color.rgb(242, 250, 246)),
        )
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(48), dp(24), dp(32))
        }
        scroll.addView(root)
        setContentView(scroll)
        if (GlucoLuma.isConfigured(this)) showDone() else showSignIn(register = true)
    }

    // ---------- helpers ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String, size: Float, color: Int = ink, bold: Boolean = false, center: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        if (center) gravity = Gravity.CENTER_HORIZONTAL
        setLineSpacing(0f, 1.15f)
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(18), dp(18), dp(18))
        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(26).toFloat() }
        elevation = dp(3).toFloat()
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) }
    }

    private fun primary(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 17f; setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(mint, Color.rgb(14, 124, 158))).apply { cornerRadius = dp(18).toFloat() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)).apply { topMargin = dp(14) }
        setOnClickListener { onClick() }
    }

    private fun link(label: String, color: Int = mint, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 15f; setTextColor(color); typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(4), dp(12), dp(4), dp(12))
        setOnClickListener { onClick() }
    }

    private fun field(hint: String, password: Boolean) = EditText(this).apply {
        this.hint = hint; textSize = 16f; setSingleLine()
        inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        background = GradientDrawable().apply { setColor(Color.rgb(242, 245, 245)); cornerRadius = dp(14).toFloat() }
        setPadding(dp(14), dp(14), dp(14), dp(14))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) }
    }

    private fun header() {
        root.addView(text("GlucoLuma Sensor", 30f, bold = true, center = true))
        root.addView(text(t("tagline"), 15f, grey, center = true).apply { setPadding(0, dp(6), 0, 0) })
    }

    // ---------- step 1: account ----------
    private fun showSignIn(register: Boolean) {
        tk.glucodata.glucoluma.ui.ThemePref.load(this)
        setContent {
            tk.glucodata.glucoluma.ui.LumaTheme(dark = tk.glucodata.glucoluma.ui.ThemePref.dark()) {
                SignInScreen(this, register,
                    onSignedIn = { account ->
                        GlucoLuma.apply(this, account)
                        showDone()
                    },
                    onLater = { GlucoLuma.skip(this); finish() })
            }
        }
    }

    // ---------- step 2: what to do next ----------
    private fun showDone() {
        tk.glucodata.glucoluma.ui.ThemePref.load(this)
        setContent {
            tk.glucodata.glucoluma.ui.LumaTheme(dark = tk.glucodata.glucoluma.ui.ThemePref.dark()) {
                DoneScreen(
                    email = GlucoLuma.email(this) ?: "",
                    title = t("connected"), body = t("connectedBody"),
                    steps = listOf(
                        DoneStep("📡", t("sensorTitle"), t("sensorBody"), null, null),
                        DoneStep("🔋", t("batteryTitle"), t("batteryBody"), t("openSettings")) {
                            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                        },
                        DoneStep("👨‍👩‍👧", t("familyTitle"), t("familyBody"), t("share")) {
                            val msg = t("shareText").replace("{email}", GlucoLuma.email(this) ?: "")
                            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), t("share")))
                        },
                    ),
                    startLabel = t("start"), onStart = { finish() },
                    disconnectLabel = t("disconnect"), onDisconnect = { GlucoLuma.disconnect(this); showSignIn(register = false) },
                    sourceLabel = t("source"), onSource = {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/megakomp14-droid/glucoluma-sensor")))
                    },
                )
            }
        }
    }

    private fun step(n: String, title: String, body: String, action: String?, onClick: (() -> Unit)?): View {
        val c = card()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(text(n, 15f, Color.WHITE, bold = true, center = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(mint) }
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
        })
        row.addView(text(title, 17f, bold = true).apply { setPadding(dp(12), 0, 0, 0) })
        c.addView(row)
        c.addView(text(body, 14f, grey).apply { setPadding(0, dp(8), 0, 0) })
        if (action != null && onClick != null) c.addView(link(action, onClick = onClick))
        return c
    }
}

/** Texts of the first-run screen in Russian, Ukrainian, English and Hindi. */
internal object Texts {
    private val t: Map<String, Array<String>> = mapOf(
        "mmol" to arrayOf("ммоль/л", "ммоль/л", "mmol/L", "mmol/L"),
        "mgdl" to arrayOf("мг/дл", "мг/дл", "mg/dL", "mg/dL"),
        "waiting" to arrayOf("Ждём датчик", "Чекаємо датчик", "Waiting for sensor", "सेंसर की प्रतीक्षा"),
        "waitingHint" to arrayOf("Подключите датчик ниже", "Підключіть датчик нижче", "Connect a sensor below", "नीचे सेंसर जोड़ें"),
        "stale" to arrayOf("Нет новых данных", "Немає нових даних", "No new data", "नया डेटा नहीं"),
        "zoneIn" to arrayOf("В норме", "В нормі", "In range", "सामान्य"),
        "zoneLow" to arrayOf("Ниже нормы", "Нижче норми", "Low", "कम"),
        "zoneHigh" to arrayOf("Выше нормы", "Вище норми", "High", "अधिक"),
        "zoneVeryLow" to arrayOf("Очень низкий", "Дуже низький", "Very low", "बहुत कम"),
        "zoneVeryHigh" to arrayOf("Очень высокий", "Дуже високий", "Very high", "बहुत अधिक"),
        "justNow" to arrayOf("только что", "щойно", "just now", "अभी"),
        "minAgo" to arrayOf("{n} мин назад", "{n} хв тому", "{n} min ago", "{n} मिनट पहले"),
        "tir" to arrayOf("Время в норме", "Час у нормі", "Time in range", "सीमा में समय"),
        "for24" to arrayOf("за 24 часа", "за 24 години", "last 24 h", "पिछले 24 घंटे"),
        "forecast" to arrayOf("Прогноз", "Прогноз", "Forecast", "पूर्वानुमान"),
        "in20" to arrayOf("через 20 мин по тренду", "через 20 хв за трендом", "in 20 min by trend", "20 मिनट में"),
        "sensor" to arrayOf("Датчик", "Датчик", "Sensor", "सेंसर"),
        "noSensor" to arrayOf("Датчик не подключён", "Датчик не підключено", "No sensor connected", "सेंसर नहीं जुड़ा"),
        "cloudOn" to arrayOf("Облако", "Хмара", "Cloud", "क्लाउड"),
        "cloudOff" to arrayOf("Без облака", "Без хмари", "No cloud", "क्लाउड नहीं"),
        "tapRing" to arrayOf("Нажмите на кольцо: сахар · время в норме · прогноз", "Торкніться кільця: цукор · час у нормі · прогноз", "Tap the ring: glucose · time in range · forecast", "रिंग दबाएँ: ग्लूकोज़ · सीमा में समय · पूर्वानुमान"),
        "delta15" to arrayOf("За 15 мин", "За 15 хв", "15 min", "15 मिनट"),
        "average" to arrayOf("Средний", "Середній", "Average", "औसत"),
        "chart" to arrayOf("График", "Графік", "Chart", "चार्ट"),
        "h" to arrayOf("ч", "год", "h", "घं"),
        "historyNeedsCloud" to arrayOf("История за 24 часа появится после входа в GlucoLuma.", "Історія за 24 години з'явиться після входу в GlucoLuma.", "The 24-hour history appears after you sign in to GlucoLuma.", "GlucoLuma में साइन इन के बाद 24 घंटे का इतिहास दिखेगा।"),
        "actions" to arrayOf("Быстрые действия", "Швидкі дії", "Quick actions", "त्वरित कार्य"),
        "connectSensor" to arrayOf("Подключить или сменить датчик", "Підключити або змінити датчик", "Connect or change sensor", "सेंसर जोड़ें या बदलें"),
        "connectSensorHint" to arrayOf("Libre — приложите телефон; Dexcom и др. — Меню → Фото", "Libre — прикладіть телефон; Dexcom та ін. — Меню → Фото", "Libre: hold the phone to it; Dexcom and others: Menu → Photo", "Libre: फ़ोन लगाएँ; Dexcom: Menu → Photo"),
        "family" to arrayOf("Облако и семья", "Хмара і родина", "Cloud and family", "क्लाउड और परिवार"),
        "familyHint" to arrayOf("Вход в GlucoLuma и приглашение близких", "Вхід у GlucoLuma і запрошення близьких", "Sign in to GlucoLuma and invite family", "GlucoLuma में साइन इन और परिवार को आमंत्रण"),
        "battery" to arrayOf("Экономия батареи", "Економія батареї", "Battery optimisation", "बैटरी ऑप्टिमाइज़ेशन"),
        "batteryHint" to arrayOf("Отключите, чтобы связь с датчиком не пропадала", "Вимкніть, щоб зв'язок із датчиком не зникав", "Turn it off so the sensor connection does not drop", "बंद करें ताकि सेंसर कनेक्शन न टूटे"),
        "advanced" to arrayOf("Расширенный режим", "Розширений режим", "Advanced mode", "उन्नत मोड"),
        "alwaysAdvanced" to arrayOf("Всегда открывать расширенный режим", "Завжди відкривати розширений режим", "Always open advanced mode", "हमेशा उन्नत मोड खोलें"),
        "disclaimer" to arrayOf("Не медицинское изделие. Решения о лечении принимайте по официальному приложению датчика.", "Не медичний виріб. Рішення щодо лікування приймайте за офіційним застосунком датчика.", "Not a medical device. Make treatment decisions with the sensor's official app.", "चिकित्सा उपकरण नहीं। उपचार के निर्णय सेंसर के आधिकारिक ऐप से लें।"),
        "settings" to arrayOf("Настройки", "Налаштування", "Settings", "सेटिंग्स"),
        "settingsHint" to arrayOf("Единицы, целевой диапазон, тревоги", "Одиниці, цільовий діапазон, тривоги", "Units, target range, alarms", "इकाइयाँ, लक्ष्य सीमा, अलार्म"),
        "units" to arrayOf("Единицы", "Одиниці", "Units", "इकाइयाँ"),
        "target" to arrayOf("Целевой диапазон", "Цільовий діапазон", "Target range", "लक्ष्य सीमा"),
        "targetHint" to arrayOf("Зелёная зона на графике и расчёт времени в норме", "Зелена зона на графіку й розрахунок часу в нормі", "Green band on the chart and time in range", "चार्ट का हरा क्षेत्र और सीमा में समय"),
        "lowLimit" to arrayOf("Нижняя граница", "Нижня межа", "Low limit", "निचली सीमा"),
        "highLimit" to arrayOf("Верхняя граница", "Верхня межа", "High limit", "ऊपरी सीमा"),
        "alarms" to arrayOf("Тревоги", "Тривоги", "Alarms", "अलार्म"),
        "alarmLow" to arrayOf("Тревога при низком сахаре", "Тривога при низькому цукрі", "Low glucose alarm", "कम ग्लूकोज़ अलार्म"),
        "alarmHigh" to arrayOf("Тревога при высоком сахаре", "Тривога при високому цукрі", "High glucose alarm", "उच्च ग्लूकोज़ अलार्म"),
        "alarmLoss" to arrayOf("Тревога при потере связи с датчиком", "Тривога при втраті зв'язку з датчиком", "Alarm when the sensor signal is lost", "सेंसर सिग्नल खोने पर अलार्म"),
        "below" to arrayOf("Сработает ниже", "Спрацює нижче", "Alarm below", "इससे नीचे"),
        "above" to arrayOf("Сработает выше", "Спрацює вище", "Alarm above", "इससे ऊपर"),
        "alarmNote" to arrayOf("Звук, вибрацию и повтор тревог можно настроить в расширенном режиме.", "Звук, вібрацію та повтор тривог можна налаштувати в розширеному режимі.", "Sound, vibration and repeat can be set in advanced mode.", "ध्वनि, कंपन और दोहराव उन्नत मोड में सेट करें।"),
        "reliability" to arrayOf("Надёжность", "Надійність", "Reliability", "विश्वसनीयता"),
        "homeOn" to arrayOf("Открывать экран GlucoLuma при запуске", "Відкривати екран GlucoLuma під час запуску", "Open the GlucoLuma screen at start", "शुरू में GlucoLuma स्क्रीन खोलें"),
        "done" to arrayOf("Готово", "Готово", "Done", "हो गया"),
        "allSettings" to arrayOf("Экспертные настройки", "Експертні налаштування", "Expert settings", "विशेषज्ञ सेटिंग्स"),
        "allGood" to arrayOf("Всё работает", "Усе працює", "Everything works", "सब ठीक है"),
        "needsAttention" to arrayOf("Нужно внимание: {n}", "Потрібна увага: {n}", "Needs attention: {n}", "ध्यान दें: {n}"),
        "tips" to arrayOf("Советы: {n}", "Поради: {n}", "Tips: {n}", "सुझाव: {n}"),
        "checkTitle" to arrayOf("Проверка работы", "Перевірка роботи", "Health check", "जाँच"),
        "fix" to arrayOf("Исправить", "Виправити", "Fix it", "ठीक करें"),
        "h_stale_title" to arrayOf("Нет данных {n} мин", "Немає даних {n} хв", "No data for {n} min", "{n} मिनट से डेटा नहीं"),
        "h_stale_body" to arrayOf("Держите телефон рядом с датчиком и проверьте его в расширенном режиме. Если датчик закончился — подключите новый.", "Тримайте телефон поруч із датчиком і перевірте його в розширеному режимі. Якщо датчик закінчився — підключіть новий.", "Keep the phone near the sensor and check it in advanced mode. If the sensor has ended, connect a new one.", "फ़ोन सेंसर के पास रखें और उन्नत मोड में जाँचें।"),
        "h_bluetooth_title" to arrayOf("Bluetooth выключен", "Bluetooth вимкнено", "Bluetooth is off", "Bluetooth बंद है"),
        "h_bluetooth_body" to arrayOf("Без Bluetooth телефон не получает значения от датчика.", "Без Bluetooth телефон не отримує значення від датчика.", "Without Bluetooth the phone gets no values from the sensor.", "Bluetooth के बिना सेंसर से मान नहीं आते।"),
        "h_nearby_title" to arrayOf("Нет разрешения «Устройства поблизости»", "Немає дозволу «Пристрої поблизу»", "No \"Nearby devices\" permission", "\"Nearby devices\" अनुमति नहीं"),
        "h_nearby_body" to arrayOf("Оно нужно, чтобы подключаться к датчику по Bluetooth. Откройте Разрешения и включите его.", "Він потрібен для підключення до датчика через Bluetooth. Відкрийте Дозволи й увімкніть його.", "It is needed to connect to the sensor over Bluetooth. Open Permissions and allow it.", "सेंसर से Bluetooth जुड़ने के लिए ज़रूरी।"),
        "h_notifications_title" to arrayOf("Уведомления запрещены", "Сповіщення заборонено", "Notifications are off", "सूचनाएँ बंद हैं"),
        "h_notifications_body" to arrayOf("Без них не будет тревог и значка с сахаром.", "Без них не буде тривог і значка з цукром.", "Without them there are no alarms and no glucose icon.", "इनके बिना अलार्म नहीं आएँगे।"),
        "h_battery_title" to arrayOf("Включена экономия батареи", "Увімкнено економію батареї", "Battery optimisation is on", "बैटरी ऑप्टिमाइज़ेशन चालू है"),
        "h_battery_body" to arrayOf("Телефон может останавливать приложение, и связь с датчиком будет пропадать. Разрешите работу без ограничений.", "Телефон може зупиняти застосунок, і зв'язок із датчиком зникатиме. Дозвольте роботу без обмежень.", "The phone may stop the app and the sensor connection will drop. Allow it to run unrestricted.", "फ़ोन ऐप रोक सकता है। बिना प्रतिबंध चलने दें।"),
        "h_restricted_title" to arrayOf("Работа в фоне ограничена", "Робота у фоні обмежена", "Background use is restricted", "बैकग्राउंड उपयोग सीमित है"),
        "h_restricted_body" to arrayOf("В настройках приложения → Батарея выберите «Без ограничений».", "У налаштуваннях застосунку → Батарея виберіть «Без обмежень».", "In app settings → Battery choose \"Unrestricted\".", "ऐप सेटिंग्स → बैटरी → \"Unrestricted\" चुनें।"),
        "h_exact_title" to arrayOf("Нет разрешения на точные будильники", "Немає дозволу на точні будильники", "Exact alarms are not allowed", "सटीक अलार्म की अनुमति नहीं"),
        "h_exact_body" to arrayOf("Тревоги и переподключение могут срабатывать с опозданием.", "Тривоги й перепідключення можуть спрацьовувати із запізненням.", "Alarms and reconnection may come late.", "अलार्म देर से आ सकते हैं।"),
        "h_cloud_title" to arrayOf("Облако не получает данные", "Хмара не отримує даних", "The cloud is not getting data", "क्लाउड को डेटा नहीं मिल रहा"),
        "h_cloud_body" to arrayOf("Датчик работает, но близкие не видят свежих значений. Проверьте интернет или войдите в GlucoLuma заново.", "Датчик працює, але близькі не бачать свіжих значень. Перевірте інтернет або увійдіть у GlucoLuma знову.", "The sensor works but your family does not see fresh values. Check the internet or sign in to GlucoLuma again.", "परिवार को नए मान नहीं दिख रहे। इंटरनेट जाँचें।"),
        "h_autostart_title" to arrayOf("Разрешите автозапуск", "Дозвольте автозапуск", "Allow autostart", "ऑटोस्टार्ट चालू करें"),
        "h_autostart_body" to arrayOf("На вашем телефоне система сама закрывает фоновые приложения. Включите автозапуск для GlucoLuma Sensor.", "На вашому телефоні система сама закриває фонові застосунки. Увімкніть автозапуск для GlucoLuma Sensor.", "Your phone closes background apps on its own. Turn on autostart for GlucoLuma Sensor.", "आपका फ़ोन बैकग्राउंड ऐप बंद करता है। ऑटोस्टार्ट चालू करें।"),
        "siBody" to arrayOf("Версия для сайта. GlucoLuma Sensor не содержит библиотек SIBIONICS — их можно скопировать на этом телефоне из установленного Juggluco (лучше: там нужные версии для всех поколений, включая новые SIBIONICS) или из официального приложения SIBIONICS.", "Тестовий режим. GlucoLuma Sensor не містить бібліотек SIBIONICS. Їх можна скопіювати на цьому телефоні зі встановленого застосунку SIBIONICS GS1 або Juggluco.", "Test mode. GlucoLuma Sensor contains no SIBIONICS libraries. You can copy them on this phone from an installed SIBIONICS GS1 or Juggluco app.", "परीक्षण मोड। लाइब्रेरी इस फ़ोन पर SIBIONICS GS1 या Juggluco ऐप से कॉपी करें।"),
        "siNone" to arrayOf("Библиотеки не установлены", "Бібліотеки не встановлено", "Libraries not installed", "लाइब्रेरी इंस्टॉल नहीं"),
        "siReady" to arrayOf("Библиотек установлено: {n}", "Бібліотек встановлено: {n}", "Libraries installed: {n}", "इंस्टॉल लाइब्रेरी: {n}"),
        "siImport" to arrayOf("Скопировать с телефона", "Скопіювати з телефона", "Copy from this phone", "इस फ़ोन से कॉपी करें"),
        "siNoSource" to arrayOf("Не найдено ни SIBIONICS GS1, ни Juggluco. Установите одно из них и повторите.", "Не знайдено ні SIBIONICS GS1, ні Juggluco. Встановіть один із них і повторіть.", "Neither SIBIONICS GS1 nor Juggluco is installed. Install one and try again.", "SIBIONICS GS1 या Juggluco इंस्टॉल करें।"),
        "siNotFound" to arrayOf("Приложение найдено, но нужных библиотек в нём нет.", "Застосунок знайдено, але потрібних бібліотек у ньому немає.", "The app was found but it has no matching libraries.", "ऐप मिला पर लाइब्रेरी नहीं।"),
        "siDone" to arrayOf("Готово. Полностью закройте GlucoLuma Sensor, откройте снова и нажмите «Подключить или сменить датчик».", "Готово. Повністю закрийте GlucoLuma Sensor і відкрийте знову, потім додайте датчик: розширений режим → Меню → Фото → код на упаковці.", "Done. Fully close GlucoLuma Sensor and open it again, then add the sensor: advanced mode → Menu → Photo → code on the package.", "हो गया। ऐप बंद कर फिर खोलें, फिर सेंसर जोड़ें।"),
        "siRemove" to arrayOf("Удалить библиотеки", "Видалити бібліотеки", "Remove libraries", "लाइब्रेरी हटाएँ"),
        "engSensorTitle" to arrayOf("Подключение датчика", "Підключення датчика", "Connecting a sensor", "सेंसर जोड़ना"),
        "engSensorBody" to arrayOf("Сейчас откроется технический экран датчика.\n\n• Libre: приложите телефон к датчику задней стороной и держите 2–3 секунды.\n• Dexcom, SIBIONICS и другие: нажмите ☰ (меню) вверху слева → «Фото» и наведите камеру на код с упаковки датчика.\n\nПервые данные появятся через 1–60 минут, в зависимости от датчика.", "Зараз відкриється технічний екран датчика.\n\n• Libre: прикладіть телефон до датчика задньою стороною й тримайте 2–3 секунди.\n• Dexcom, SIBIONICS та інші: натисніть ☰ (меню) вгорі ліворуч → «Фото» і наведіть камеру на код з упаковки датчика.\n\nПерші дані з'являться через 1–60 хвилин, залежно від датчика.", "The technical sensor screen will open now.\n\n• Libre: hold the back of the phone to the sensor for 2–3 seconds.\n• Dexcom, SIBIONICS and others: tap ☰ (menu) at the top left → Photo and point the camera at the code on the sensor box.\n\nThe first readings appear 1–60 minutes after connecting, depending on the sensor.", "अब सेंसर की तकनीकी स्क्रीन खुलेगी।\n\n• Libre: फ़ोन का पिछला हिस्सा सेंसर से 2–3 सेकंड लगाएँ।\n• Dexcom, SIBIONICS आदि: ऊपर बाएँ ☰ → Photo, फिर बॉक्स के कोड पर कैमरा रखें।"),
        "engSettingsTitle" to arrayOf("Экспертные настройки", "Експертні налаштування", "Expert settings", "विशेषज्ञ सेटिंग्स"),
        "engSettingsBody" to arrayOf("Сейчас откроется технический экран движка датчика (на основе Juggluco). Все настройки там: ☰ (меню) вверху слева → «Настройки». Обычно сюда заходить не нужно — основное есть на экране GlucoLuma.", "Зараз відкриється технічний екран рушія датчика (на основі Juggluco). Усі налаштування там: ☰ (меню) вгорі ліворуч → «Налаштування». Зазвичай сюди заходити не потрібно — основне є на екрані GlucoLuma.", "The technical sensor-engine screen (based on Juggluco) will open now. Every setting is there: ☰ (menu) at the top left → Settings. You usually don't need it: the essentials are on the GlucoLuma screen.", "अब सेंसर इंजन की तकनीकी स्क्रीन खुलेगी। सभी सेटिंग्स: ऊपर बाएँ ☰ → Settings।"),
        "engReturn" to arrayOf("Вернуться — зелёная кнопка «← GlucoLuma» внизу экрана.", "Повернутися — зелена кнопка «← GlucoLuma» внизу екрана.", "To come back, tap the green \"← GlucoLuma\" button at the bottom.", "वापस आने के लिए नीचे हरा «← GlucoLuma» बटन दबाएँ।"),
        "engGo" to arrayOf("Открыть", "Відкрити", "Open", "खोलें"),
        "engCancel" to arrayOf("Отмена", "Скасувати", "Cancel", "रद्द करें"),
        "menu" to arrayOf("Меню", "Меню", "Menu", "मेनू"),
        "m_account" to arrayOf("Аккаунт и семья", "Акаунт і родина", "Account and family", "खाता और परिवार"),
        "m_noAccount" to arrayOf("Не выполнен вход", "Вхід не виконано", "Not signed in", "साइन इन नहीं"),
        "m_signInHint" to arrayOf("Войдите, чтобы близкие видели показания", "Увійдіть, щоб близькі бачили показники", "Sign in so family can see readings", "परिवार को रीडिंग दिखाने हेतु साइन इन करें"),
        "m_share" to arrayOf("Поделиться показанием", "Поділитися показником", "Share current reading", "वर्तमान रीडिंग साझा करें"),
        "m_shareHint" to arrayOf("Отправить текущий сахар в мессенджер", "Надіслати поточний цукор у месенджер", "Send the current glucose to a messenger", "मैसेंजर में भेजें"),
        "m_signOut" to arrayOf("Выйти из аккаунта", "Вийти з акаунта", "Sign out", "साइन आउट"),
        "m_signOutHint" to arrayOf("Передача в облако остановится", "Передавання в хмару зупиниться", "Cloud upload will stop", "क्लाउड अपलोड रुकेगा"),
        "m_signOutConfirm" to arrayOf("Показания перестанут уходить в облако, и близкие их не увидят. Датчик на этом телефоне продолжит работать.", "Показники перестануть надходити в хмару, і близькі їх не побачать. Датчик на цьому телефоні працюватиме далі.", "Readings will stop going to the cloud and family won't see them. The sensor keeps working on this phone.", "रीडिंग क्लाउड में नहीं जाएगी।"),
        "m_sensor" to arrayOf("Датчик", "Датчик", "Sensor", "सेंसर"),
        "m_siHint" to arrayOf("Тестовый режим для датчиков SIBIONICS", "Тестовий режим для датчиків SIBIONICS", "Test mode for SIBIONICS sensors", "SIBIONICS परीक्षण मोड"),
        "m_notif" to arrayOf("Уведомления и звук тревог", "Сповіщення і звук тривог", "Notifications and alarm sound", "सूचनाएँ और अलार्म ध्वनि"),
        "m_notifHint" to arrayOf("Системные настройки уведомлений", "Системні налаштування сповіщень", "System notification settings", "सिस्टम सूचना सेटिंग्स"),
        "m_expertHint" to arrayOf("Все технические настройки движка датчика", "Усі технічні налаштування рушія датчика", "All technical sensor-engine settings", "सभी तकनीकी सेटिंग्स"),
        "m_help" to arrayOf("Помощь и о программе", "Допомога і про програму", "Help and about", "सहायता"),
        "m_guide" to arrayOf("Инструкция", "Інструкція", "Guide", "गाइड"),
        "m_guideHint" to arrayOf("Пошаговое подключение на сайте", "Покрокове підключення на сайті", "Step-by-step setup on the website", "वेबसाइट पर चरण-दर-चरण"),
        "m_support" to arrayOf("Написать в поддержку", "Написати в підтримку", "Contact support", "सहायता से संपर्क"),
        "m_privacy" to arrayOf("Политика конфиденциальности", "Політика конфіденційності", "Privacy policy", "गोपनीयता नीति"),
        "m_about" to arrayOf("О программе", "Про програму", "About", "ऐप के बारे में"),
        "m_aboutBody" to arrayOf("Бесплатная программа с открытым кодом для чтения датчиков глюкозы.\n\nОснована на Juggluco (© Jaap Korthals Altes), лицензия GPL-3.0.\n© 2026 CWLL «SC.MEGAKOMP».\n\nНе является медицинским изделием. Решения о лечении принимайте по глюкометру и с врачом.", "Безкоштовна програма з відкритим кодом для читання датчиків глюкози.\n\nЗаснована на Juggluco (© Jaap Korthals Altes), ліцензія GPL-3.0.\n© 2026 CWLL «SC.MEGAKOMP».\n\nНе є медичним виробом. Рішення щодо лікування приймайте за глюкометром і з лікарем.", "Free open-source app for reading glucose sensors.\n\nBased on Juggluco (© Jaap Korthals Altes), GPL-3.0 licence.\n© 2026 CWLL «SC.MEGAKOMP».\n\nNot a medical device. Make treatment decisions with a meter and your doctor.", "मुफ़्त ओपन-सोर्स ग्लूकोज़ सेंसर ऐप। Juggluco पर आधारित, GPL-3.0। चिकित्सा उपकरण नहीं।"),
        "m_source" to arrayOf("Исходный код", "Вихідний код", "Source code", "सोर्स कोड"),
        "m_exit" to arrayOf("Выход", "Вихід", "Exit", "बाहर निकलें"),
        "m_exitHint" to arrayOf("Полностью остановить программу", "Повністю зупинити програму", "Stop the app completely", "ऐप पूरी तरह बंद करें"),
        "m_exitConfirm" to arrayOf("Датчик перестанет читаться, тревоги и передача близким не будут работать, пока вы снова не откроете программу.", "Датчик перестане зчитуватися, тривоги й передавання близьким не працюватимуть, доки ви знову не відкриєте програму.", "The sensor won't be read, and alarms and family sharing won't work until you open the app again.", "जब तक ऐप फिर न खोलें, सेंसर, अलार्म और साझा करना बंद रहेगा।"),
        "chartHint" to arrayOf("👆 Проведите пальцем по графику — увидите сахар в любое время", "👆 Проведіть пальцем по графіку — побачите цукор у будь-який час", "👆 Slide a finger along the chart to see glucose at any time", "👆 किसी भी समय का ग्लूकोज़ देखने हेतु ग्राफ़ पर उँगली चलाएँ"),
        "chartEmpty" to arrayOf("Пока нет данных за этот период", "Поки немає даних за цей період", "No data for this period yet", "इस अवधि का डेटा नहीं"),
        "chainTitle" to arrayOf("Тревога: низкий сахар", "Тривога: низький цукор", "Alarm: low glucose", "अलार्म: कम ग्लूकोज़"),
        "chainUrgent" to arrayOf("Срочно: очень низкий сахар", "Терміново: дуже низький цукор", "Urgent: very low glucose", "तुरंत: बहुत कम ग्लूकोज़"),
        "chainBody" to arrayOf("Глюкоза {v}. Близким ушло сообщение в Telegram. Нажмите, если вы в порядке или уже рядом — повторы остановятся.", "Глюкоза {v}. Близькі отримують тривогу, доки хтось її не підтвердить.", "Glucose {v}. Family keep getting the alarm until someone confirms it.", "ग्लूकोज़ {v}। पुष्टि होने तक परिवार को अलार्म मिलता रहेगा।"),
        "chainAck" to arrayOf("✋ Вижу, всё под контролем", "✋ Бачу, все під контролем", "✋ I see it, all under control", "✋ देख लिया, सब ठीक है"),
        "connTitle" to arrayOf("Подключить датчик", "Підключити датчик", "Connect a sensor", "सेंसर जोड़ें"),
        "connNfcTitle" to arrayOf("FreeStyle Libre — приложите телефон", "FreeStyle Libre — прикладіть телефон", "FreeStyle Libre — touch the phone", "Libre — फ़ोन लगाएँ"),
        "connNfcBody" to arrayOf("Поднесите телефон задней стороной к датчику и подержите 2–3 секунды. Прямо сейчас, этот экран можно не закрывать.", "Піднесіть телефон задньою стороною до датчика й потримайте 2–3 секунди. Просто зараз, цей екран можна не закривати.", "Hold the back of the phone to the sensor for 2–3 seconds. Right now — no need to close this screen.", "फ़ोन का पिछला हिस्सा 2–3 सेकंड सेंसर से लगाएँ।"),
        "connNfcOff" to arrayOf("NFC выключен — нажмите, чтобы включить", "NFC вимкнено — натисніть, щоб увімкнути", "NFC is off — tap to turn it on", "NFC बंद है — चालू करें"),
        "connNfcNone" to arrayOf("В этом телефоне нет NFC — подключите датчик по коду камерой.", "У цьому телефоні немає NFC — підключіть датчик за кодом камерою.", "This phone has no NFC — connect the sensor by its code.", "इस फ़ोन में NFC नहीं है।"),
        "connCamTitle" to arrayOf("Dexcom и другие — по коду", "Dexcom та інші — за кодом", "Dexcom and others — by code", "Dexcom — कोड से"),
        "connCamBody" to arrayOf("Наведите камеру на код с упаковки или аппликатора датчика.", "Наведіть камеру на код з упаковки або аплікатора датчика.", "Point the camera at the code on the sensor box or applicator.", "कैमरा बॉक्स के कोड पर रखें।"),
        "connCamButton" to arrayOf("📷 Открыть камеру", "📷 Відкрити камеру", "📷 Open camera", "📷 कैमरा खोलें"),
        "connWait" to arrayOf("Новому датчику нужно время на запуск: от 1 до 60 минут, в зависимости от модели. Держите телефон рядом.", "Новому датчику потрібен час на запуск: від 1 до 60 хвилин, залежно від моделі. Тримайте телефон поруч.", "A new sensor needs 1–60 minutes to warm up, depending on the model. Keep the phone nearby.", "नए सेंसर को 1–60 मिनट लगते हैं।"),
        "connOther" to arrayOf("Другие способы (для опытных)", "Інші способи (для досвідчених)", "Other ways (advanced)", "अन्य तरीके"),
        "scanTitle" to arrayOf("Датчик найден — читаю…", "Датчик знайдено — читаю…", "Sensor found — reading…", "सेंसर मिला — पढ़ रहे हैं…"),
        "scanBody" to arrayOf("Держите телефон у датчика ещё пару секунд. Если датчик новый, он запускается — первые данные появятся позже.", "Тримайте телефон біля датчика ще кілька секунд. Якщо датчик новий, він запускається — перші дані з'являться пізніше.", "Keep the phone on the sensor a couple more seconds. A new sensor is starting up — first readings come a little later.", "कुछ सेकंड और रखें।"),
        "theme" to arrayOf("Оформление", "Оформлення", "Appearance", "रूप"),
        "themeAuto" to arrayOf("Как в телефоне", "Як у телефоні", "Like the phone", "फ़ोन जैसा"),
        "themeLight" to arrayOf("Светлая", "Світла", "Light", "हल्का"),
        "themeDark" to arrayOf("Тёмная", "Темна", "Dark", "गहरा"),
        "alarmVeryLow" to arrayOf("Очень низкий сахар — срочно", "Дуже низький цукор — терміново", "Very low glucose — urgent", "बहुत कम ग्लूकोज़ — तुरंत"),
        "alarmSoon" to arrayOf("Предупредить заранее: скоро будет низкий", "Попередити заздалегідь: скоро буде низький", "Warn early: low coming soon", "पहले चेतावनी: जल्द कम होगा"),
        "alarmLoud" to arrayOf("Звучать даже в беззвучном режиме и «Не беспокоить»", "Звучати навіть у беззвучному режимі та «Не турбувати»", "Sound even in silent and Do Not Disturb", "साइलेंट में भी बजे"),
        "alarmDnd" to arrayOf("⚠ Разрешите GlucoLuma режим «Не беспокоить» — нажмите", "⚠ Дозвольте GlucoLuma режим «Не турбувати» — натисніть", "⚠ Allow GlucoLuma through Do Not Disturb — tap", "⚠ DND अनुमति दें"),
        "alarmTest" to arrayOf("Проверить звук тревоги", "Перевірити звук тривоги", "Test the alarm sound", "अलार्म ध्वनि जाँचें"),
        "h_lowoff_title" to arrayOf("Тревога низкого сахара выключена", "Тривогу низького цукру вимкнено", "Low glucose alarm is off", "कम ग्लूकोज़ अलार्म बंद है"),
        "h_lowoff_body" to arrayOf("Включите её — это главная защита. Нажмите «Исправить».", "Увімкніть її — це головний захист. Натисніть «Виправити».", "Turn it on — it's the main protection. Tap Fix.", "इसे चालू करें।"),
        "h_dnd_title" to arrayOf("Тревога может молчать в режиме «Не беспокоить»", "Тривога може мовчати в режимі «Не турбувати»", "Alarms may stay silent in Do Not Disturb", "DND में अलार्म चुप रह सकता है"),
        "h_dnd_body" to arrayOf("Разрешите GlucoLuma Sensor звучать в этом режиме, чтобы не пропустить низкий сахар ночью.", "Дозвольте GlucoLuma Sensor звучати в цьому режимі, щоб не пропустити низький цукор уночі.", "Allow GlucoLuma Sensor through it so a night low is never missed.", "रात में कम ग्लूकोज़ न छूटे।"),
        "h_fullscreen_title" to arrayOf("Тревога не на весь экран", "Тривога не на весь екран", "Alarm can't take the full screen", "अलार्म पूर्ण स्क्रीन नहीं"),
        "h_fullscreen_body" to arrayOf("Разрешите полноэкранные уведомления — тревога будет видна даже на заблокированном экране.", "Дозвольте повноекранні сповіщення — тривогу буде видно навіть на заблокованому екрані.", "Allow full-screen notifications so the alarm shows on the lock screen.", "पूर्ण स्क्रीन सूचना अनुमति दें।"),
        "s_title" to arrayOf("Мои датчики", "Мої датчики", "My sensors", "मेरे सेंसर"),
        "s_hint" to arrayOf("Какие датчики подключены, сколько дней осталось", "Які датчики підключені, скільки днів залишилось", "Connected sensors and days left", "जुड़े सेंसर और बचे दिन"),
        "s_none" to arrayOf("Датчиков пока нет. Нажмите «Подключить новый датчик».", "Датчиків поки немає. Натисніть «Підключити новий датчик».", "No sensors yet. Tap “Connect a new sensor”.", "अभी कोई सेंसर नहीं। “नया सेंसर जोड़ें” दबाएँ।"),
        "s_active" to arrayOf("работает", "працює", "working", "चालू"),
        "s_ended" to arrayOf("закончен", "завершено", "ended", "समाप्त"),
        "s_stop" to arrayOf("Завершить датчик", "Завершити датчик", "Stop this sensor", "यह सेंसर बंद करें"),
        "s_stopConfirm" to arrayOf("Датчик перестанет читаться в этом приложении. Делайте это только если датчик снят или сломан.", "Датчик перестане читатися в цьому застосунку. Робіть це лише якщо датчик знято або він зламаний.", "The app will stop reading this sensor. Only do this if the sensor is removed or broken.", "ऐप यह सेंसर पढ़ना बंद कर देगा। केवल तभी करें जब सेंसर हटा दिया गया हो या खराब हो।"),
        "s_new" to arrayOf("Подключить новый датчик", "Підключити новий датчик", "Connect a new sensor", "नया सेंसर जोड़ें"),
        "snd_title" to arrayOf("Звуки тревог", "Звуки тривог", "Alarm sounds", "अलार्म ध्वनियाँ"),
        "snd_hint" to arrayOf("Мелодия, вибрация, вспышка для каждой тревоги", "Мелодія, вібрація, спалах для кожної тривоги", "Melody, vibration and flash for each alarm", "हर अलार्म के लिए धुन, कंपन, फ़्लैश"),
        "snd_intro" to arrayOf("Для каждой тревоги выберите свою мелодию — так сразу понятно, что случилось, даже не глядя на экран.", "Для кожної тривоги оберіть свою мелодію — так одразу зрозуміло, що сталося, навіть не дивлячись на екран.", "Pick a different melody for each alarm so you know what happened without looking.", "हर अलार्म के लिए अलग धुन चुनें ताकि बिना देखे पता चल जाए।"),
        "snd_default" to arrayOf("Стандартный сигнал", "Стандартний сигнал", "Default sound", "डिफ़ॉल्ट ध्वनि"),
        "snd_change" to arrayOf("Сменить", "Змінити", "Change", "बदलें"),
        "snd_vibrate" to arrayOf("Вибрация", "Вібрація", "Vibration", "कंपन"),
        "snd_flash" to arrayOf("Мигать фонариком", "Блимати ліхтариком", "Flash the torch", "टॉर्च चमकाएँ"),
        "snd_untilTap" to arrayOf("Звенеть, пока не нажму", "Дзвонити, доки не натисну", "Ring until I tap", "टैप करने तक बजाएँ"),
        "st_title" to arrayOf("Статистика", "Статистика", "Statistics", "आँकड़े"),
        "st_hint" to arrayOf("Время в норме, средний сахар, отчёт для врача", "Час у нормі, середній цукор, звіт для лікаря", "Time in range, average, report for the doctor", "लक्ष्य में समय, औसत, डॉक्टर रिपोर्ट"),
        "st_day" to arrayOf("День", "День", "Day", "दिन"),
        "st_week" to arrayOf("7 дней", "7 днів", "7 days", "7 दिन"),
        "st_2weeks" to arrayOf("14 дней", "14 днів", "14 days", "14 दिन"),
        "st_month" to arrayOf("30 дней", "30 днів", "30 days", "30 दिन"),
        "st_loading" to arrayOf("Считаю…", "Рахую…", "Calculating…", "गणना हो रही है…"),
        "st_empty" to arrayOf("Пока мало данных. Статистика появится, когда датчик поработает хотя бы несколько часов.", "Поки мало даних. Статистика з'явиться, коли датчик попрацює хоча б кілька годин.", "Not enough data yet. Statistics appear after the sensor has worked for a few hours.", "अभी पर्याप्त डेटा नहीं। सेंसर के कुछ घंटे चलने के बाद आँकड़े दिखेंगे।"),
        "st_tir" to arrayOf("Время в норме", "Час у нормі", "Time in range", "लक्ष्य सीमा में समय"),
        "st_good" to arrayOf("Отлично! Цель — больше 70%", "Чудово! Мета — понад 70%", "Great! The goal is over 70%", "बढ़िया! लक्ष्य 70% से अधिक"),
        "st_goal" to arrayOf("Цель — больше 70%", "Мета — понад 70%", "The goal is over 70%", "लक्ष्य 70% से अधिक"),
        "st_veryHigh" to arrayOf("Очень высокий", "Дуже високий", "Very high", "बहुत अधिक"),
        "st_high" to arrayOf("Высокий", "Високий", "High", "अधिक"),
        "st_inRange" to arrayOf("В норме", "У нормі", "In range", "सीमा में"),
        "st_low" to arrayOf("Низкий", "Низький", "Low", "कम"),
        "st_veryLow" to arrayOf("Очень низкий", "Дуже низький", "Very low", "बहुत कम"),
        "st_avg" to arrayOf("Средний сахар", "Середній цукор", "Average", "औसत"),
        "st_cv" to arrayOf("Колебания (CV)", "Коливання (CV)", "Variability (CV)", "उतार-चढ़ाव (CV)"),
        "st_lows" to arrayOf("Эпизоды низкого", "Епізоди низького", "Low episodes", "कम ग्लूकोज़ घटनाएँ"),
        "st_pattern" to arrayOf("Средний сахар по часам", "Середній цукор за годинами", "Average by hour of day", "दिन के घंटे अनुसार औसत"),
        "st_readings" to arrayOf("Показаний", "Показань", "Readings", "रीडिंग"),
        "st_coverage" to arrayOf("датчик работал", "датчик працював", "sensor active", "सेंसर सक्रिय"),
        "st_report" to arrayOf("Отчёт для врача (PDF)", "Звіт для лікаря (PDF)", "Report for the doctor (PDF)", "डॉक्टर के लिए रिपोर्ट (PDF)"),
        "st_reportTitle" to arrayOf("отчёт о глюкозе", "звіт про глюкозу", "glucose report", "ग्लूकोज़ रिपोर्ट"),
        "st_note" to arrayOf("Это не медицинский диагноз. Решения о лечении принимайте вместе с врачом.", "Це не медичний діагноз. Рішення щодо лікування приймайте разом із лікарем.", "This is not a medical diagnosis. Make treatment decisions with your doctor.", "यह चिकित्सा निदान नहीं है। उपचार के निर्णय डॉक्टर के साथ लें।"),
        "st_pdfNote" to arrayOf("Создано в GlucoLuma Sensor. Не является медицинским диагнозом.", "Створено в GlucoLuma Sensor. Не є медичним діагнозом.", "Made with GlucoLuma Sensor. Not a medical diagnosis.", "GlucoLuma Sensor से बनाया गया। चिकित्सा निदान नहीं।"),
        "modRunning" to arrayOf("Модуль датчика работает — всё в GlucoLuma", "Модуль датчика працює — усе в GlucoLuma", "Sensor module running — everything is in GlucoLuma", "सेंसर मॉड्यूल चल रहा है — सब GlucoLuma में"),
        "liveStop" to arrayOf("Выключить тревогу", "Вимкнути тривогу", "Stop alarm", "अलार्म बंद करें"),
        "ex_intro" to arrayOf("Редкие инструменты для опытных. Каждый открывается отдельно и возвращает сюда.", "Рідкісні інструменти для досвідчених. Кожен відкривається окремо і повертає сюди.", "Rarely needed tools. Each opens on its own and returns here.", "कम उपयोग होने वाले टूल। हर एक अलग खुलता है और यहीं लौटाता है।"),
        "ex_notif" to arrayOf("Уведомления и экран", "Сповіщення та екран", "Notifications and screen", "सूचनाएँ और स्क्रीन"),
        "ex_always" to arrayOf("Сахар в уведомлении всегда", "Цукор у сповіщенні завжди", "Always show glucose in notification", "सूचना में हमेशा ग्लूकोज़"),
        "ex_alwaysHint" to arrayOf("Видно в шторке и на экране блокировки", "Видно в шторці та на екрані блокування", "Visible in the shade and on the lock screen", "शेड और लॉक स्क्रीन पर दिखता है"),
        "ex_card" to arrayOf("Карточка GlucoLuma", "Картка GlucoLuma", "GlucoLuma card", "GlucoLuma कार्ड"),
        "ex_cardHint" to arrayOf("Крупный цветной сахар, стрелка, изменение и график за 3 часа", "Великий кольоровий цукор, стрілка, зміна і графік за 3 години", "Big coloured value, arrow, change and a 3-hour chart", "बड़ा रंगीन मान, तीर, बदलाव और 3 घंटे का चार्ट"),
        "ex_live" to arrayOf("Живая активность", "Жива активність", "Live Activity", "लाइव एक्टिविटी"),
        "ex_liveHint" to arrayOf("Как на iPhone: сахар в строке состояния и на экране блокировки (Android 16)", "Як на iPhone: цукор у рядку стану та на екрані блокування (Android 16)", "Like iPhone: glucose in the status bar and on the lock screen (Android 16)", "iPhone जैसा: स्टेटस बार और लॉक स्क्रीन पर ग्लूकोज़ (Android 16)"),
        "ex_liveAllow" to arrayOf("Разрешить живые уведомления", "Дозволити живі сповіщення", "Allow Live Updates", "लाइव अपडेट की अनुमति दें"),
        "ex_liveAllowHint" to arrayOf("Если сахар не появился в строке состояния — включите здесь", "Якщо цукор не з'явився в рядку стану — увімкніть тут", "If glucose is not in the status bar, turn it on here", "यदि स्टेटस बार में ग्लूकोज़ नहीं है, यहाँ चालू करें"),
        "ex_liveOld" to arrayOf("Живая активность в строке состояния есть с Android 16. На вашем телефоне показывается карточка GlucoLuma в шторке и на экране блокировки.", "Жива активність у рядку стану є з Android 16. На вашому телефоні показується картка GlucoLuma у шторці та на екрані блокування.", "The status-bar Live Activity needs Android 16. Your phone shows the GlucoLuma card in the shade and on the lock screen.", "स्टेटस बार लाइव एक्टिविटी के लिए Android 16 चाहिए। आपके फ़ोन पर शेड और लॉक स्क्रीन में GlucoLuma कार्ड दिखता है।"),
        "ex_float" to arrayOf("Сахар поверх всех приложений", "Цукор поверх усіх застосунків", "Glucose on top of all apps", "सभी ऐप्स के ऊपर ग्लूकोज़"),
        "ex_floatHint" to arrayOf("Маленькое окошко с сахаром на экране", "Маленьке віконце з цукром на екрані", "A small floating glucose window", "छोटी तैरती ग्लूकोज़ विंडो"),
        "ex_floatCfg" to arrayOf("Вид окошка", "Вигляд віконця", "Floating window look", "विंडो का रूप"),
        "ex_floatCfgHint" to arrayOf("Размер, цвет, положение", "Розмір, колір, положення", "Size, colour, position", "आकार, रंग, स्थिति"),
        "ex_reminders" to arrayOf("Напоминания", "Нагадування", "Reminders", "अनुस्मारक"),
        "ex_remindersHint" to arrayOf("Инсулин, еда, замена датчика", "Інсулін, їжа, заміна датчика", "Insulin, meals, sensor change", "इंसुलिन, भोजन, सेंसर बदलना"),
        "ex_talk" to arrayOf("Произносить сахар голосом", "Промовляти цукор голосом", "Speak glucose aloud", "ग्लूकोज़ बोलकर बताएँ"),
        "ex_talkHint" to arrayOf("Удобно для слабовидящих", "Зручно для людей зі слабким зором", "Helpful for low vision", "कम दृष्टि वालों के लिए उपयोगी"),
        "ex_upload" to arrayOf("Отправка в облака", "Надсилання в хмари", "Upload to clouds", "क्लाउड पर भेजें"),
        "ex_nsHint" to arrayOf("Отправлять показания на ваш сайт Nightscout", "Надсилати показники на ваш сайт Nightscout", "Send readings to your Nightscout site", "अपनी Nightscout साइट पर भेजें"),
        "ex_lvHint" to arrayOf("Отправлять в LibreView для врача", "Надсилати в LibreView для лікаря", "Send to LibreView for your doctor", "डॉक्टर के लिए LibreView पर भेजें"),
        "ex_clarityHint" to arrayOf("Загрузка данных Dexcom", "Завантаження даних Dexcom", "Dexcom data download", "Dexcom डेटा"),
        "ex_healthHint" to arrayOf("Записывать сахар в Health Connect", "Записувати цукор у Health Connect", "Write glucose to Health Connect", "Health Connect में ग्लूकोज़ लिखें"),
        "ex_apps" to arrayOf("Другие приложения", "Інші застосунки", "Other apps", "अन्य ऐप्स"),
        "ex_xdripHint" to arrayOf("Передавать сахар в xDrip+, AAPS, помпы", "Передавати цукор у xDrip+, AAPS, помпи", "Send glucose to xDrip+, AAPS, pumps", "xDrip+, AAPS, पंप को भेजें"),
        "ex_gdHint" to arrayOf("Для GlucoDataHandler и часов", "Для GlucoDataHandler і годинників", "For GlucoDataHandler and watches", "GlucoDataHandler और घड़ियों के लिए"),
        "ex_llHint" to arrayOf("Для приложений, ждущих LibreLink", "Для застосунків, що чекають LibreLink", "For apps expecting LibreLink", "LibreLink की प्रतीक्षा करने वाले ऐप्स के लिए"),
        "ex_esHint" to arrayOf("Формат Eversense для других программ", "Формат Eversense для інших програм", "Eversense format for other apps", "अन्य ऐप्स के लिए Eversense प्रारूप"),
        "ex_web" to arrayOf("Веб-сервер на телефоне", "Веб-сервер на телефоні", "Web server on the phone", "फ़ोन पर वेब सर्वर"),
        "ex_webHint" to arrayOf("Показания для часов и программ по адресу 127.0.0.1", "Показники для годинників і програм за адресою 127.0.0.1", "Readings for watches and apps at 127.0.0.1", "127.0.0.1 पर घड़ियों और ऐप्स के लिए"),
        "ex_phones" to arrayOf("Несколько телефонов", "Кілька телефонів", "Several phones", "कई फ़ोन"),
        "ex_mirror" to arrayOf("Зеркало между телефонами", "Дзеркало між телефонами", "Mirror between phones", "फ़ोनों के बीच मिरर"),
        "ex_mirrorHint" to arrayOf("Передача напрямую по Wi-Fi или интернету", "Передавання напряму через Wi-Fi або інтернет", "Direct transfer over Wi-Fi or internet", "Wi-Fi या इंटरनेट से सीधे"),
        "ex_accuracy" to arrayOf("Точность", "Точність", "Accuracy", "सटीकता"),
        "ex_cal" to arrayOf("Калибровка", "Калібрування", "Calibration", "कैलिब्रेशन"),
        "ex_calHint" to arrayOf("Подправить показания по глюкометру", "Підправити показники за глюкометром", "Adjust readings to a meter", "मीटर के अनुसार समायोजित करें"),
        "ex_meters" to arrayOf("Глюкометры", "Глюкометри", "Blood glucose meters", "ग्लूकोमीटर"),
        "ex_metersHint" to arrayOf("Подключение глюкометров по Bluetooth", "Підключення глюкометрів через Bluetooth", "Connect meters via Bluetooth", "Bluetooth से मीटर जोड़ें"),
        "ex_data" to arrayOf("Данные", "Дані", "Data", "डेटा"),
        "ex_export" to arrayOf("Экспорт данных", "Експорт даних", "Export data", "डेटा निर्यात"),
        "ex_exportHint" to arrayOf("Сохранить все показания в файл", "Зберегти всі показники у файл", "Save all readings to a file", "सभी रीडिंग फ़ाइल में सहेजें"),
        "ex_general" to arrayOf("Общие", "Загальні", "General", "सामान्य"),
        "ex_24h" to arrayOf("24-часовой формат времени", "24-годинний формат часу", "24-hour time", "24 घंटे का समय"),
        "ex_nfcSound" to arrayOf("Звук при сканировании", "Звук під час сканування", "Sound when scanning", "स्कैन करते समय ध्वनि"),
        "ex_nfcSoundHint" to arrayOf("Сигнал, когда датчик прочитан", "Сигнал, коли датчик прочитано", "A beep when the sensor is read", "सेंसर पढ़ने पर बीप"),
        "ex_support" to arrayOf("Для службы поддержки", "Для служби підтримки", "For support", "सहायता के लिए"),
        "ex_old" to arrayOf("Старый экран настроек", "Старий екран налаштувань", "Old settings screen", "पुरानी सेटिंग स्क्रीन"),
        "ex_oldHint" to arrayOf("Только если попросит поддержка", "Лише якщо попросить підтримка", "Only if support asks", "केवल सहायता के कहने पर"),
        "g1_title" to arrayOf("Точность SIBIONICS GS1", "Точність SIBIONICS GS1", "SIBIONICS GS1 accuracy", "SIBIONICS GS1 सटीकता"),
        "g1_hint" to arrayOf("Сравнение официального и открытого расчёта", "Порівняння офіційного та відкритого розрахунку", "Official vs open calculation", "आधिकारिक बनाम खुली गणना"),
        "g1_intro" to arrayOf("Пока датчик GS1 работает, программа считает сахар двумя способами: официальной библиотекой SIBIONICS (её вы видите на экране) и открытым способом без библиотек. Каждая пара записывается в файл. На экране всегда только официальное значение.", "Поки датчик GS1 працює, програма рахує цукор двома способами: офіційною бібліотекою SIBIONICS (її ви бачите на екрані) і відкритим способом без бібліотек. Кожна пара записується у файл. На екрані завжди лише офіційне значення.", "While a GS1 sensor works, the app calculates glucose two ways: with the official SIBIONICS library (shown on screen) and with the open method without libraries. Each pair is saved to a file. Only the official value is ever shown.", "GS1 सेंसर चलते समय ऐप दो तरीकों से गणना करता है: आधिकारिक SIBIONICS लाइब्रेरी (स्क्रीन पर) और बिना लाइब्रेरी के खुला तरीका। हर जोड़ी फ़ाइल में सहेजी जाती है। स्क्रीन पर केवल आधिकारिक मान दिखता है।"),
        "g1_dual" to arrayOf("Двойная проверка", "Подвійна перевірка", "Double check", "दोहरी जाँच"),
        "g1_dualHint" to arrayOf("Записывать пары значений в файл", "Записувати пари значень у файл", "Save value pairs to a file", "मान जोड़ियाँ फ़ाइल में सहेजें"),
        "g1_empty" to arrayOf("Пар пока нет. Они появятся, когда датчик GS1 пришлёт первые значения по Bluetooth.", "Пар поки немає. Вони з'являться, коли датчик GS1 надішле перші значення через Bluetooth.", "No pairs yet. They appear once a GS1 sensor sends values over Bluetooth.", "अभी कोई जोड़ी नहीं। GS1 सेंसर के Bluetooth से मान भेजने पर दिखेंगी।"),
        "g1_newsi" to arrayOf("Ваш датчик передаёт зашифрованные данные — это новый SIBIONICS (newSI), а не GS1. Открытый расчёт для него пока невозможен.", "Ваш датчик передає зашифровані дані — це новий SIBIONICS (newSI), а не GS1. Відкритий розрахунок для нього поки неможливий.", "Your sensor sends encrypted data — it is a newer SIBIONICS (newSI), not GS1. The open calculation can't work for it yet.", "आपका सेंसर एन्क्रिप्टेड डेटा भेजता है — यह नया SIBIONICS (newSI) है, GS1 नहीं।"),
        "g1_pairs" to arrayOf("Пар записано", "Пар записано", "Pairs recorded", "दर्ज जोड़ियाँ"),
        "g1_within" to arrayOf("В пределах 15/15", "У межах 15/15", "Within 15/15", "15/15 के भीतर"),
        "g1_bias" to arrayOf("Средний сдвиг открытого", "Середній зсув відкритого", "Average offset of open", "खुले का औसत अंतर"),
        "g1_rawGap" to arrayOf("Сырое число выше официального на", "Сире число вище офіційного на", "Raw figure above official by", "कच्चा मान आधिकारिक से अधिक"),
        "g1_more" to arrayOf("Нужно больше данных: хотя бы 300 пар (примерно сутки–двое ношения).", "Потрібно більше даних: хоча б 300 пар (приблизно добу–дві носіння).", "More data needed: at least 300 pairs (about one or two days).", "अधिक डेटा चाहिए: कम से कम 300 जोड़ियाँ।"),
        "g1_good" to arrayOf("Открытый расчёт близок к официальному. Можно готовить версию для Google Play.", "Відкритий розрахунок близький до офіційного. Можна готувати версію для Google Play.", "The open calculation is close to the official one. A Google Play version can be prepared.", "खुली गणना आधिकारिक के करीब है।"),
        "g1_bad" to arrayOf("Открытый расчёт пока заметно отличается. Пришлите файл — подстрою формулу.", "Відкритий розрахунок поки помітно відрізняється. Надішліть файл — підлаштую формулу.", "The open calculation still differs noticeably. Send the file to tune the formula.", "खुली गणना अभी अलग है। फ़ाइल भेजें।"),
        "g1_last" to arrayOf("Последние значения, ммоль/л", "Останні значення, ммоль/л", "Latest values, mmol/L", "नवीनतम मान, mmol/L"),
        "g1_time" to arrayOf("Время", "Час", "Time", "समय"),
        "g1_official" to arrayOf("Официал.", "Офіц.", "Official", "आधिकारिक"),
        "g1_open" to arrayOf("Открытый", "Відкритий", "Open", "खुला"),
        "g1_share" to arrayOf("Отправить файл точности", "Надіслати файл точності", "Share the accuracy file", "सटीकता फ़ाइल भेजें"),
        "g1_clear" to arrayOf("Очистить записи", "Очистити записи", "Clear records", "रिकॉर्ड साफ़ करें"),
        "g1_clearConfirm" to arrayOf("Удалить все записанные пары?", "Видалити всі записані пари?", "Delete all recorded pairs?", "सभी जोड़ियाँ हटाएँ?"),
        "cp_title" to arrayOf("Другие датчики", "Інші датчики", "Other sensors", "अन्य सेंसर"),
        "cp_hint" to arrayOf("Medtronic, Eversense, Dexcom, Ottai, Syai и др. через их приложение", "Medtronic, Eversense, Dexcom, Ottai, Syai та ін. через їхній застосунок", "Medtronic, Eversense, Dexcom, Ottai, Syai and more via their app", "Medtronic, Eversense, Dexcom, Ottai, Syai आदि उनके ऐप से"),
        "cp_connect" to arrayOf("Другой датчик (Medtronic, Eversense, Dexcom…)", "Інший датчик (Medtronic, Eversense, Dexcom…)", "Another sensor (Medtronic, Eversense, Dexcom…)", "अन्य सेंसर (Medtronic, Eversense, Dexcom…)"),
        "cp_intro" to arrayOf("Если ваш датчик работает со своим приложением, GlucoLuma берёт сахар из его уведомления — как xDrip+. Вы получаете наши тревоги, семейную цепочку, часы, живую активность и статистику. Приложение производителя должно оставаться установленным и показывать сахар в уведомлении.", "Якщо ваш датчик працює зі своїм застосунком, GlucoLuma бере цукор з його сповіщення — як xDrip+. Ви отримуєте наші тривоги, сімейний ланцюжок, годинник, живу активність і статистику. Застосунок виробника має залишатися встановленим і показувати цукор у сповіщенні.", "If your sensor works with its own app, GlucoLuma reads glucose from that app's notification — like xDrip+. You get our alarms, family chain, watches, Live Activity and statistics. Keep the maker's app installed with glucose shown in its notification.", "यदि आपका सेंसर अपने ऐप से चलता है, GlucoLuma उसकी सूचना से ग्लूकोज़ पढ़ता है — xDrip+ की तरह।"),
        "cp_accessOk" to arrayOf("Доступ к уведомлениям разрешён", "Доступ до сповіщень дозволено", "Notification access granted", "सूचना पहुँच मिली"),
        "cp_accessNeed" to arrayOf("Разрешите GlucoLuma читать уведомления", "Дозвольте GlucoLuma читати сповіщення", "Allow GlucoLuma to read notifications", "GlucoLuma को सूचनाएँ पढ़ने दें"),
        "cp_grant" to arrayOf("Разрешить", "Дозволити", "Allow", "अनुमति दें"),
        "cp_on" to arrayOf("Принимать сахар из приложений датчиков", "Приймати цукор із застосунків датчиків", "Receive glucose from sensor apps", "सेंसर ऐप्स से ग्लूकोज़ लें"),
        "cp_last" to arrayOf("Последнее значение", "Останнє значення", "Latest value", "नवीनतम मान"),
        "cp_waiting" to arrayOf("Ждём уведомление с сахаром от приложения датчика…", "Чекаємо сповіщення з цукром від застосунку датчика…", "Waiting for a glucose notification from the sensor app…", "सेंसर ऐप की सूचना की प्रतीक्षा…"),
        "cp_supported" to arrayOf("Распознаются автоматически", "Розпізнаються автоматично", "Recognised automatically", "स्वतः पहचाने जाते हैं"),
        "cp_supportedHint" to arrayOf("Включите в приложении производителя постоянное уведомление с сахаром.", "Увімкніть у застосунку виробника постійне сповіщення з цукром.", "Turn on the persistent glucose notification in the maker's app.", "निर्माता ऐप में स्थायी ग्लूकोज़ सूचना चालू करें।"),
        "cp_other" to arrayOf("Другое приложение", "Інший застосунок", "Another app", "अन्य ऐप"),
        "cp_otherHint" to arrayOf("Приложения, которые недавно показывали уведомления. Включите то, где виден сахар.", "Застосунки, що нещодавно показували сповіщення. Увімкніть той, де видно цукор.", "Apps that recently showed notifications. Turn on the one that shows glucose.", "हाल में सूचना दिखाने वाले ऐप्स।"),
        "cp_note" to arrayOf("Точность и задержка — как у приложения производителя. Если в нашей программе подключён собственный датчик, его данные важнее.", "Точність і затримка — як у застосунку виробника. Якщо в нашій програмі підключено власний датчик, його дані важливіші.", "Accuracy and delay are those of the maker's app. A sensor connected directly in GlucoLuma takes priority.", "सटीकता निर्माता ऐप जैसी है।"),
        "g6_menuHint" to arrayOf("Прямое подключение передатчика G6", "Пряме підключення передавача G6", "Direct G6 transmitter connection", "G6 ट्रांसमीटर सीधा कनेक्शन"),
        "g6_intro" to arrayOf("Прямое подключение без приложения Dexcom. Каждые 5 минут программа сама связывается с передатчиком. Если G6 сейчас работает с приложением Dexcom или xDrip+, закройте их: передатчик говорит только с одним телефоном-приложением.", "Пряме підключення без застосунку Dexcom. Кожні 5 хвилин програма сама зв'язується з передавачем. Якщо G6 зараз працює із застосунком Dexcom або xDrip+, закрийте їх: передавач говорить лише з одним застосунком.", "Direct connection without the Dexcom app. Every 5 minutes the app talks to the transmitter itself. If your G6 currently works with the Dexcom app or xDrip+, close them: the transmitter talks to one app only.", "Dexcom ऐप के बिना सीधा कनेक्शन। हर 5 मिनट ऐप ट्रांसमीटर से बात करता है।"),
        "g6_status" to arrayOf("Состояние", "Стан", "Status", "स्थिति"),
        "g6_sensor" to arrayOf("Сенсор", "Сенсор", "Sensor", "सेंसर"),
        "g6_idTitle" to arrayOf("Номер передатчика", "Номер передавача", "Transmitter ID", "ट्रांसमीटर ID"),
        "g6_idHint" to arrayOf("6 знаков на коробке и на самом передатчике, например 8G1AB2.", "6 символів на коробці та на самому передавачі, наприклад 8G1AB2.", "6 characters on the box and on the transmitter, e.g. 8G1AB2.", "बॉक्स और ट्रांसमीटर पर 6 अक्षर, जैसे 8G1AB2।"),
        "g6_connect" to arrayOf("Подключить", "Підключити", "Connect", "कनेक्ट करें"),
        "g6_forget" to arrayOf("Отключить этот передатчик", "Відключити цей передавач", "Forget this transmitter", "यह ट्रांसमीटर हटाएँ"),
        "g6_startTitle" to arrayOf("Запуск нового сенсора", "Запуск нового сенсора", "Start a new sensor", "नया सेंसर शुरू करें"),
        "g6_startHint" to arrayOf("Только для нового сенсора. 4 цифры кода — на бумажной наклейке аппликатора. Потом 2 часа прогрева, значений не будет.", "Лише для нового сенсора. 4 цифри коду — на паперовій наклейці аплікатора. Потім 2 години прогріву, значень не буде.", "Only for a new sensor. The 4-digit code is on the applicator label. Then a 2-hour warm-up with no values.", "केवल नए सेंसर के लिए। 4 अंकों का कोड एप्लिकेटर पर। फिर 2 घंटे वार्म-अप।"),
        "g6_code" to arrayOf("Код сенсора", "Код сенсора", "Sensor code", "सेंसर कोड"),
        "g6_badCode" to arrayOf("Такого кода не бывает — проверьте цифры.", "Такого коду не буває — перевірте цифри.", "That code doesn't exist — check the digits.", "यह कोड मान्य नहीं।"),
        "g6_start" to arrayOf("Запустить сенсор", "Запустити сенсор", "Start sensor", "सेंसर शुरू करें"),
        "g6_startConfirm" to arrayOf("Запустить новый сенсор? Если сенсор уже работает, его сессия начнётся заново с прогревом.", "Запустити новий сенсор? Якщо сенсор уже працює, його сесія почнеться знову з прогрівом.", "Start a new sensor? If a sensor is already running, its session restarts with a warm-up.", "नया सेंसर शुरू करें?"),
        "g6_note" to arrayOf("Первое подключение: телефон попросит разрешить сопряжение с Dexcom — нажмите «Подключить». Это прямое подключение по открытому коду xDrip+; сравните первые значения с глюкометром.", "Перше підключення: телефон попросить дозволити з'єднання з Dexcom — натисніть «Підключити». Це пряме підключення за відкритим кодом xDrip+; порівняйте перші значення з глюкометром.", "First connection: the phone will ask to pair with Dexcom — tap Pair. This is a direct connection based on xDrip+ open code; compare the first values with a meter.", "पहली बार फ़ोन Dexcom से पेयर करने को कहेगा — Pair दबाएँ।"),
        "g6_s_off" to arrayOf("Не настроен", "Не налаштовано", "Not set up", "सेट नहीं"),
        "g6_s_bluetoothOff" to arrayOf("Bluetooth выключен", "Bluetooth вимкнено", "Bluetooth is off", "Bluetooth बंद"),
        "g6_s_searching" to arrayOf("Ищу передатчик… (до 5 минут)", "Шукаю передавач… (до 5 хвилин)", "Looking for the transmitter… (up to 5 min)", "ट्रांसमीटर खोज रहे हैं…"),
        "g6_s_notFound" to arrayOf("Передатчик не найден, пробую снова", "Передавач не знайдено, пробую знову", "Transmitter not found, retrying", "नहीं मिला, फिर प्रयास"),
        "g6_s_scanFailed" to arrayOf("Ошибка поиска Bluetooth", "Помилка пошуку Bluetooth", "Bluetooth scan error", "Bluetooth त्रुटि"),
        "g6_s_permission" to arrayOf("Нет разрешения Bluetooth", "Немає дозволу Bluetooth", "No Bluetooth permission", "Bluetooth अनुमति नहीं"),
        "g6_s_waiting" to arrayOf("Жду следующую связь (каждые 5 мин)", "Чекаю наступний зв'язок (кожні 5 хв)", "Waiting for the next contact (every 5 min)", "अगले संपर्क की प्रतीक्षा"),
        "g6_s_connected" to arrayOf("Связь есть", "Зв'язок є", "Connected", "कनेक्टेड"),
        "g6_s_noService" to arrayOf("Это не передатчик G6", "Це не передавач G6", "Not a G6 transmitter", "G6 ट्रांसमीटर नहीं"),
        "g6_s_authenticating" to arrayOf("Проверка передатчика…", "Перевірка передавача…", "Authenticating…", "प्रमाणीकरण…"),
        "g6_s_wrongId" to arrayOf("Неверный номер передатчика", "Невірний номер передавача", "Wrong transmitter ID", "गलत ट्रांसमीटर ID"),
        "g6_s_bonding" to arrayOf("Сопряжение — подтвердите на экране", "Сполучення — підтвердьте на екрані", "Pairing — confirm on screen", "पेयरिंग — पुष्टि करें"),
        "g6_s_bonded" to arrayOf("Сопряжено", "Сполучено", "Paired", "पेयर हुआ"),
        "g6_s_reading" to arrayOf("Читаю сахар…", "Читаю цукор…", "Reading glucose…", "ग्लूकोज़ पढ़ रहे हैं…"),
        "g6_s_ok" to arrayOf("Работает", "Працює", "Working", "चालू"),
        "g6_s_sensor" to arrayOf("Передатчик на связи, сенсор не даёт значений", "Передавач на зв'язку, сенсор не дає значень", "Transmitter connected, sensor gives no values", "सेंसर मान नहीं दे रहा"),
        "g6_s_startPending" to arrayOf("Запуск сенсора при следующей связи", "Запуск сенсора при наступному зв'язку", "Sensor will start at next contact", "अगले संपर्क पर शुरू होगा"),
        "g6_st_ok" to arrayOf("в норме", "в нормі", "OK", "ठीक"),
        "g6_st_warmup" to arrayOf("прогрев (2 часа)", "прогрів (2 години)", "warming up (2 h)", "वार्म-अप"),
        "g6_st_calibration" to arrayOf("нужна калибровка", "потрібне калібрування", "needs calibration", "कैलिब्रेशन चाहिए"),
        "g6_st_noise" to arrayOf("помехи, подождите", "завади, зачекайте", "noise, please wait", "शोर, प्रतीक्षा करें"),
        "g6_st_stopped" to arrayOf("остановлен — запустите новый", "зупинено — запустіть новий", "stopped — start a new one", "रुका"),
        "g6_st_expired" to arrayOf("срок истёк — замените", "термін минув — замініть", "expired — replace it", "समाप्त"),
        "g6_st_failed" to arrayOf("сбой сенсора — замените", "збій сенсора — замініть", "sensor failed — replace it", "सेंसर विफल"),
        "g6_st_transmitter" to arrayOf("проблема передатчика", "проблема передавача", "transmitter problem", "ट्रांसमीटर समस्या"),
        "g6_st_started" to arrayOf("запущен", "запущено", "started", "शुरू"),
        "g6_st_unknown" to arrayOf("неизвестно", "невідомо", "unknown", "अज्ञात"),
        "si_pick" to arrayOf("Выберите вашу модель — она написана на коробке", "Оберіть вашу модель — вона написана на коробці", "Choose your model — it's printed on the box", "अपना मॉडल चुनें — बॉक्स पर लिखा है"),
        "si_new" to arrayOf("новые SIBIONICS", "нові SIBIONICS", "newer SIBIONICS", "नए SIBIONICS"),
        "si_gs1Body" to arrayOf("Отсканируйте камерой QR-код с упаковки или аппликатора датчика.", "Відскануйте камерою QR-код з упаковки або аплікатора датчика.", "Scan the QR code on the sensor box or applicator with the camera.", "कैमरे से बॉक्स या एप्लिकेटर का QR कोड स्कैन करें।"),
        "si_libs" to arrayOf("Сначала нажмите «Скопировать» в Настройки → SIBIONICS", "Спочатку натисніть «Скопіювати» в Налаштування → SIBIONICS", "First tap Copy in Settings → SIBIONICS", "पहले सेटिंग्स → SIBIONICS में Copy दबाएँ"),
        "si_scan" to arrayOf("Сканировать код SIBIONICS", "Сканувати код SIBIONICS", "Scan the SIBIONICS code", "SIBIONICS कोड स्कैन करें"),
        "si_gs3Body" to arrayOf("Просто приложите телефон задней стороной к датчику на 2–3 секунды — как Libre.", "Просто прикладіть телефон задньою стороною до датчика на 2–3 секунди — як Libre.", "Just touch the back of the phone to the sensor for 2–3 seconds — like Libre.", "फ़ोन का पिछला हिस्सा 2–3 सेकंड सेंसर पर रखें।"),
        "si_app" to arrayOf("Через приложение SIBIONICS (если датчик уже работает в нём)", "Через застосунок SIBIONICS (якщо датчик уже працює в ньому)", "Via the SIBIONICS app (if the sensor already runs there)", "SIBIONICS ऐप के माध्यम से"),
        "ex_gscan" to arrayOf("Сканер кодов Google", "Сканер кодів Google", "Google code scanner", "Google कोड स्कैनर"),
        "ex_gscanHint" to arrayOf("Как в Juggluco. Если не читает — выключите, будет встроенный сканер", "Як у Juggluco. Якщо не читає — вимкніть, буде вбудований сканер", "As in Juggluco. If it doesn't read, turn off for the built-in scanner", "Juggluco जैसा"),
        "signinShort" to arrayOf("Вход", "Вхід", "Sign in", "साइन इन"),
        "createShort" to arrayOf("Регистрация", "Реєстрація", "Create account", "खाता बनाएँ"),
        "welcomeBack" to arrayOf("С возвращением! Войдите в свой аккаунт GlucoLuma.", "З поверненням! Увійдіть у свій акаунт GlucoLuma.", "Welcome back! Sign in to your GlucoLuma account.", "फिर से स्वागत है! साइन इन करें।"),
        "emailShort" to arrayOf("Эл. почта", "Ел. пошта", "Email", "ईमेल"),
        "passShort" to arrayOf("Пароль (от 6 символов)", "Пароль (від 6 символів)", "Password (6+ characters)", "पासवर्ड (6+ अक्षर)"),
        "typo" to arrayOf("Возможно, вы имели в виду:", "Можливо, ви мали на увазі:", "Did you mean:", "क्या आपका मतलब:"),
        "rememberMe" to arrayOf("Запомнить меня на этом телефоне", "Запам'ятати мене на цьому телефоні", "Remember me on this phone", "इस फ़ोन पर याद रखें"),
        "forgot" to arrayOf("Забыли пароль?", "Забули пароль?", "Forgot password?", "पासवर्ड भूल गए?"),
        "forgotBody" to arrayOf("Отправим на вашу почту письмо со ссылкой — по ней можно задать новый пароль.", "Надішлемо на вашу пошту лист із посиланням — за ним можна задати новий пароль.", "We'll email you a link to set a new password.", "हम नया पासवर्ड सेट करने का लिंक ईमेल करेंगे।"),
        "forgotSend" to arrayOf("Отправить ссылку", "Надіслати посилання", "Send the link", "लिंक भेजें"),
        "forgotSent" to arrayOf("Письмо отправлено на {email}. Проверьте также папку «Спам».", "Лист надіслано на {email}. Перевірте також теку «Спам».", "Email sent to {email}. Check your Spam folder too.", "{email} पर ईमेल भेजा गया। स्पैम भी देखें।"),
        "b_family" to arrayOf("Близкие видят сахар", "Рідні бачать цукор", "Family sees glucose", "परिवार देखता है"),
        "b_alarms" to arrayOf("Тревоги не пропустить", "Тривоги не пропустити", "Alarms you won't miss", "अलार्म न चूकें"),
        "b_watch" to arrayOf("На часах и экране", "На годиннику й екрані", "On watch & lock screen", "घड़ी पर"),
        "pw_weak" to arrayOf("Слабый пароль", "Слабкий пароль", "Weak password", "कमज़ोर पासवर्ड"),
        "pw_ok" to arrayOf("Нормальный пароль", "Нормальний пароль", "OK password", "ठीक पासवर्ड"),
        "pw_good" to arrayOf("Хороший пароль", "Добрий пароль", "Good password", "अच्छा पासवर्ड"),
        "pw_strong" to arrayOf("Надёжный пароль", "Надійний пароль", "Strong password", "मज़बूत पासवर्ड"),
        "si_scan2" to arrayOf("Не читает? Попробовать другой сканер", "Не читає? Спробувати інший сканер", "Not reading? Try the other scanner", "नहीं पढ़ रहा? दूसरा स्कैनर आज़माएँ"),
        "g1_frames" to arrayOf("Данные от датчика по Bluetooth (с запуска программы)", "Дані від датчика через Bluetooth (з запуску програми)", "Data from the sensor over Bluetooth (since app start)", "सेंसर से Bluetooth डेटा"),
        "g1_ours" to arrayOf("Наша формула", "Наша формула", "Our formula", "हमारा फ़ॉर्मूला"),
        "g1_oursLegend" to arrayOf("Наша формула (эксперимент)", "Наша формула (експеримент)", "Our formula (experiment)", "हमारा फ़ॉर्मूला (प्रयोग)"),
        "g1_plain" to arrayOf("открытых", "відкритих", "plain", "खुले"),
        "g1_enc" to arrayOf("зашифрованных", "зашифрованих", "encrypted", "एन्क्रिप्टेड"),
        "g1_none" to arrayOf("От датчика ничего не приходит: связь держит другое приложение (Juggluco), нет разрешения Bluetooth или датчик далеко.", "Від датчика нічого не надходить: зв'язок тримає інший застосунок (Juggluco), немає дозволу Bluetooth або датчик далеко.", "Nothing arrives from the sensor: another app (Juggluco) holds it, Bluetooth permission is missing or the sensor is far away.", "सेंसर से कुछ नहीं आ रहा।"),
        "g1_noOfficial" to arrayOf("Данные приходят, но официальная библиотека не выдаёт сахар — проверьте ✓ GS1 в Настройки → SIBIONICS или идёт прогрев.", "Дані надходять, але офіційна бібліотека не видає цукор — перевірте ✓ GS1 у Налаштування → SIBIONICS або йде прогрів.", "Data arrives but the official library gives no glucose — check ✓ GS1 in Settings → SIBIONICS, or the sensor is warming up.", "डेटा आ रहा है पर ग्लूकोज़ नहीं।"),
        "g1_flow" to arrayOf("Данные идут", "Дані надходять", "Data is flowing", "डेटा आ रहा है"),
        "s_diag" to arrayOf("Диагностика Bluetooth", "Діагностика Bluetooth", "Bluetooth diagnostics", "Bluetooth निदान"),
        "s_diagShare" to arrayOf("Отправить диагностику", "Надіслати діагностику", "Share diagnostics", "निदान भेजें"),
        "searching" to arrayOf("Ищу датчик…", "Шукаю датчик…", "Looking for the sensor…", "सेंसर खोज रहे हैं…"),
        "searchingHint" to arrayOf("Связь по Bluetooth, до 10 минут", "Зв'язок через Bluetooth, до 10 хвилин", "Bluetooth link, up to 10 minutes", "Bluetooth, 10 मिनट तक"),
        "s_btRestart" to arrayOf("Перезапустить Bluetooth для датчиков", "Перезапустити Bluetooth для датчиків", "Restart Bluetooth for sensors", "सेंसर Bluetooth पुनः आरंभ"),
        "alarmTrial" to arrayOf("Пробная тревога «низкий сахар»", "Пробна тривога «низький цукор»", "Trial \"low glucose\" alarm", "परीक्षण अलार्म"),
        "alarmTrialHint" to arrayOf("Настоящая тревога целиком: звук, уведомление с кнопкой «Выключить», прорыв через «Не беспокоить». Никуда не отправляется.", "Справжня тривога повністю: звук, сповіщення з кнопкою «Вимкнути», прорив крізь «Не турбувати». Нікуди не надсилається.", "The whole real alarm: sound, notification with Stop, through Do Not Disturb. Nothing is sent anywhere.", "पूरा असली अलार्म।"),
        "secAgo" to arrayOf("{n} с назад", "{n} с тому", "{n} s ago", "{n} से. पहले"),
        "nextIn" to arrayOf("следующее через {n} с", "наступне через {n} с", "next in {n} s", "अगला {n} से. में"),
        "nextSoon" to arrayOf("следующее вот‑вот", "наступне ось‑ось", "next any moment", "अगला जल्द"),
        "cMin" to arrayOf("Мин", "Мін", "Min", "न्यून"),
        "cAvg" to arrayOf("Средний", "Середній", "Average", "औसत"),
        "cMax" to arrayOf("Макс", "Макс", "Max", "अधिक"),
        "w_title" to arrayOf("Часы", "Годинник", "Watches", "घड़ियाँ"),
        "w_menuHint" to arrayOf("Сахар на руке: Wear OS, Garmin, Xiaomi, Amazfit и другие", "Цукор на руці: Wear OS, Garmin, Xiaomi, Amazfit та інші", "Glucose on your wrist: Wear OS, Garmin, Xiaomi, Amazfit and more", "कलाई पर ग्लूकोज़"),
        "w_intro" to arrayOf("Включите вашу марку часов — сахар будет на руке. Можно включить несколько.", "Увімкніть вашу марку годинника — цукор буде на руці. Можна кілька.", "Switch on your watch brand and glucose appears on your wrist. You can switch on several.", "अपनी घड़ी का ब्रांड चालू करें।"),
        "w_any" to arrayOf("Любые часы и браслеты", "Будь-який годинник і браслет", "Any watch or band", "कोई भी घड़ी"),
        "w_anyHint" to arrayOf("Сахар в уведомлении телефона — часы, которые показывают уведомления, покажут и его.", "Цукор у сповіщенні телефона — годинник, що показує сповіщення, покаже і його.", "Glucose in a phone notification — any watch that shows notifications shows it too.", "सूचना में ग्लूकोज़।"),
        "w_wearHint" to arrayOf("Samsung Galaxy Watch 4 и новее, Pixel Watch, TicWatch. Нужно приложение GlucoLuma на часах.", "Samsung Galaxy Watch 4 і новіші, Pixel Watch, TicWatch. Потрібен застосунок GlucoLuma на годиннику.", "Samsung Galaxy Watch 4 and newer, Pixel Watch, TicWatch. Needs the GlucoLuma app on the watch.", "Wear OS घड़ियाँ।"),
        "w_garminHint" to arrayOf("Циферблат и поле данных Kerfstok из Garmin Connect IQ.", "Циферблат і поле даних Kerfstok з Garmin Connect IQ.", "Kerfstok watch face and data field from Garmin Connect IQ.", "Garmin के लिए Kerfstok।"),
        "w_garminGet" to arrayOf("Установить Kerfstok на часы Garmin →", "Встановити Kerfstok на годинник Garmin →", "Get Kerfstok for your Garmin →", "Kerfstok प्राप्त करें →"),
        "w_dripHint" to arrayOf("Через бесплатное приложение Watchdrip+ — циферблаты с сахаром для Mi Band и Amazfit.", "Через безкоштовний застосунок Watchdrip+ — циферблати з цукром для Mi Band і Amazfit.", "Through the free Watchdrip+ app — glucose watch faces for Mi Band and Amazfit.", "Watchdrip+ के माध्यम से।"),
        "w_dripGet" to arrayOf("Установить Watchdrip+ →", "Встановити Watchdrip+ →", "Get Watchdrip+ →", "Watchdrip+ प्राप्त करें →"),
        "w_gadgetHint" to arrayOf("Если ваши часы подключены через Gadgetbridge (Pebble, Bangle.js, Amazfit и др.).", "Якщо годинник підключено через Gadgetbridge (Pebble, Bangle.js, Amazfit тощо).", "If your watch is paired through Gadgetbridge (Pebble, Bangle.js, Amazfit and others).", "Gadgetbridge के साथ।"),
        "w_server" to arrayOf("Другие часы (xDrip-совместимые)", "Інші годинники (xDrip-сумісні)", "Other watches (xDrip-compatible)", "अन्य घड़ियाँ"),
        "w_serverHint" to arrayOf("Fitbit, циферблаты Garmin для xDrip и другие приложения читают сахар с этого телефона.", "Fitbit, циферблати Garmin для xDrip та інші застосунки читають цукор із цього телефона.", "Fitbit, Garmin xDrip faces and other apps read glucose from this phone.", "Fitbit आदि।"),
        "w_note" to arrayOf("Часы показывают сахар с задержкой до минуты и не заменяют тревоги на телефоне.", "Годинник показує цукор із затримкою до хвилини й не замінює тривог на телефоні.", "Watches can lag up to a minute and do not replace the phone's alarms.", "घड़ी फ़ोन अलार्म की जगह नहीं।"),
        "noSensorTitle" to arrayOf("На этом телефоне нет датчика", "На цьому телефоні немає датчика", "No sensor on this phone", "इस फ़ोन पर सेंसर नहीं"),
        "noSensorBody" to arrayOf("GlucoLuma Sensor — бесплатная программа для телефона, к которому подключён датчик. Чтобы следить за сахаром близкого с другого телефона, установите GlucoLuma.", "GlucoLuma Sensor — безкоштовна програма для телефона, до якого під'єднано датчик. Щоб стежити за цукром близької людини з іншого телефона, встановіть GlucoLuma.", "GlucoLuma Sensor is free for the phone the sensor is connected to. To follow a loved one's glucose from another phone, install GlucoLuma.", "दूसरे फ़ोन से देखने के लिए GlucoLuma इंस्टॉल करें।"),
        "followTitle" to arrayOf("Следить за близким — GlucoLuma", "Стежити за близькими — GlucoLuma", "Follow a loved one — GlucoLuma", "परिवार को देखें — GlucoLuma"),
        "tagline" to arrayOf("Бесплатно. Датчик → облако → близкие видят сахар", "Безкоштовно. Датчик → хмара → близькі бачать цукор", "Free. Sensor → cloud → your family sees glucose", "मुफ़्त। सेंसर → क्लाउड → परिवार ग्लूकोज़ देखता है"),
        "create" to arrayOf("Создать аккаунт GlucoLuma", "Створити акаунт GlucoLuma", "Create a GlucoLuma account", "GlucoLuma खाता बनाएँ"),
        "signin" to arrayOf("Войти в GlucoLuma", "Увійти в GlucoLuma", "Sign in to GlucoLuma", "GlucoLuma में साइन इन"),
        "why" to arrayOf("Облако настроится само — без адресов и ключей. Тот же аккаунт откроет сахар в GlucoLuma на iPhone и Android.", "Хмара налаштується сама — без адрес і ключів. Той самий акаунт відкриє цукор у GlucoLuma на iPhone та Android.", "The cloud sets itself up — no addresses or keys. The same account shows glucose in GlucoLuma on iPhone and Android.", "क्लाउड अपने आप सेट होगा। यही खाता iPhone और Android पर GlucoLuma में ग्लूकोज़ दिखाएगा।"),
        "email" to arrayOf("Эл. почта", "Ел. пошта", "Email", "ईमेल"),
        "password" to arrayOf("Пароль (не меньше 6 символов)", "Пароль (щонайменше 6 символів)", "Password (6+ characters)", "पासवर्ड (कम से कम 6 अक्षर)"),
        "check" to arrayOf("Проверьте почту и пароль", "Перевірте пошту і пароль", "Check your email and password", "ईमेल और पासवर्ड जाँचें"),
        "have" to arrayOf("Уже есть аккаунт? Войти", "Вже є акаунт? Увійти", "Have an account? Sign in", "खाता है? साइन इन करें"),
        "noacc" to arrayOf("Нет аккаунта? Создать", "Немає акаунта? Створити", "No account? Create one", "खाता नहीं? बनाएँ"),
        "later" to arrayOf("Пропустить — только датчик, без облака", "Пропустити — лише датчик, без хмари", "Skip — sensor only, no cloud", "छोड़ें — केवल सेंसर"),
        "err_invalid_credentials" to arrayOf("Неверная почта или пароль", "Невірна пошта або пароль", "Wrong email or password", "गलत ईमेल या पासवर्ड"),
        "err_account_exists" to arrayOf("Такой аккаунт уже есть — войдите", "Такий акаунт вже є — увійдіть", "Account exists — please sign in", "खाता पहले से है — साइन इन करें"),
        "err_network" to arrayOf("Нет интернета", "Немає інтернету", "No internet connection", "इंटरनेट नहीं है"),
        "err_server" to arrayOf("Сервер не ответил. Попробуйте ещё раз", "Сервер не відповів. Спробуйте ще раз", "The server did not answer. Try again", "सर्वर ने जवाब नहीं दिया"),
        "connected" to arrayOf("Облако подключено", "Хмару підключено", "Cloud connected", "क्लाउड कनेक्टेड"),
        "connectedBody" to arrayOf("Каждое новое показание датчика сразу уходит в облако GlucoLuma.", "Кожне нове показання датчика одразу йде в хмару GlucoLuma.", "Every new sensor reading goes straight to your GlucoLuma cloud.", "हर नई रीडिंग सीधे GlucoLuma क्लाउड में जाती है।"),
        "sensorTitle" to arrayOf("Подключите датчик", "Підключіть датчик", "Connect your sensor", "सेंसर कनेक्ट करें"),
        "sensorBody" to arrayOf("Libre 2/3: приложите телефон к датчику. Dexcom G7, Aidex, CareSens Air, Accu-Chek: Меню → Фото → наведите камеру на код на упаковке. Первое значение придёт через 2–10 минут.", "Libre 2/3: прикладіть телефон до датчика. Dexcom G7, Aidex, CareSens Air, Accu-Chek: Меню → Фото → наведіть камеру на код на упаковці. Перше значення прийде за 2–10 хвилин.", "Libre 2/3: hold the phone to the sensor. Dexcom G7, Aidex, CareSens Air, Accu-Chek: Menu → Photo → scan the code on the package. The first value arrives in 2–10 minutes.", "Libre 2/3: फ़ोन को सेंसर से लगाएँ। Dexcom G7, Aidex, CareSens Air, Accu-Chek: Menu → Photo → पैकेज का कोड स्कैन करें। पहला मान 2–10 मिनट में आएगा।"),
        "batteryTitle" to arrayOf("Не давайте телефону выключать приложение", "Не давайте телефону вимикати застосунок", "Keep it running in the background", "बैकग्राउंड में चालू रखें"),
        "batteryBody" to arrayOf("Отключите экономию батареи для GlucoLuma Sensor и не скрывайте его уведомление. На Xiaomi, Samsung и Huawei также разрешите автозапуск — иначе связь с датчиком будет пропадать.", "Вимкніть економію батареї для GlucoLuma Sensor і не приховуйте його сповіщення. На Xiaomi, Samsung і Huawei також дозвольте автозапуск — інакше зв'язок із датчиком зникатиме.", "Turn off battery optimisation for GlucoLuma Sensor and keep its notification visible. On Xiaomi, Samsung and Huawei also allow autostart, or the sensor connection will drop.", "GlucoLuma Sensor के लिए बैटरी ऑप्टिमाइज़ेशन बंद करें। Xiaomi, Samsung, Huawei पर ऑटोस्टार्ट भी चालू करें।"),
        "openSettings" to arrayOf("Открыть настройки батареи", "Відкрити налаштування батареї", "Open battery settings", "बैटरी सेटिंग्स खोलें"),
        "familyTitle" to arrayOf("Позовите близких", "Покличте близьких", "Invite your family", "परिवार को बुलाएँ"),
        "familyBody" to arrayOf("Пусть установят GlucoLuma на iPhone или Android и войдут в этот же аккаунт — они увидят сахар и получат тревоги.", "Нехай встановлять GlucoLuma на iPhone або Android і увійдуть у цей самий акаунт — вони побачать цукор і отримають тривоги.", "Ask them to install GlucoLuma on iPhone or Android and sign in with this account — they will see glucose and get alerts.", "उन्हें iPhone या Android पर GlucoLuma इंस्टॉल कर इसी खाते से साइन इन करने को कहें।"),
        "share" to arrayOf("Отправить приглашение", "Надіслати запрошення", "Send an invitation", "निमंत्रण भेजें"),
        "shareText" to arrayOf("Установи GlucoLuma (iPhone/Android) и войди в аккаунт {email}, чтобы видеть мой сахар: https://glucoluma.megakomp.com.ua", "Встанови GlucoLuma (iPhone/Android) і увійди в акаунт {email}, щоб бачити мій цукор: https://glucoluma.megakomp.com.ua", "Install GlucoLuma (iPhone/Android) and sign in as {email} to see my glucose: https://glucoluma.megakomp.com.ua", "GlucoLuma (iPhone/Android) इंस्टॉल करें और {email} से साइन इन करें: https://glucoluma.megakomp.com.ua"),
        "start" to arrayOf("Готово", "Готово", "Done", "हो गया"),
        "disconnect" to arrayOf("Отключить облако", "Відключити хмару", "Disconnect cloud", "क्लाउड डिस्कनेक्ट करें"),
        "source" to arrayOf("Исходный код (GPL-3.0)", "Вихідний код (GPL-3.0)", "Source code (GPL-3.0)", "सोर्स कोड (GPL-3.0)"),
        "gpl" to arrayOf("Основано на Juggluco © Jaap Korthals Altes. Свободная программа под лицензией GPL-3.0.", "Засновано на Juggluco © Jaap Korthals Altes. Вільна програма за ліцензією GPL-3.0.", "Based on Juggluco © Jaap Korthals Altes. Free software under GPL-3.0.", "Juggluco © Jaap Korthals Altes पर आधारित। GPL-3.0 के तहत मुफ़्त सॉफ़्टवेयर।"),
    )

    fun get(lang: String, key: String): String {
        val row = t[key] ?: return key
        return row[when (lang) { "ru" -> 0; "uk" -> 1; "hi" -> 3; else -> 2 }]
    }
}
