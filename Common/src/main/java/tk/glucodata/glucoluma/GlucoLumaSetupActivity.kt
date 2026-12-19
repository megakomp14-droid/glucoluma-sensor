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

/**
 * First run of GlucoLuma Sensor: sign in or create a GlucoLuma account and the
 * cloud upload is configured automatically. Then three short steps: sensor, battery, family.
 * Built with plain views so it adds no new dependencies to the Juggluco build.
 */
class GlucoLumaSetupActivity : Activity() {
    private val lang = GlucoLuma.language()
    private fun t(key: String) = Texts.get(lang, key)

    private val mint = Color.rgb(11, 138, 114)
    private val ink = Color.rgb(11, 26, 23)
    private val grey = Color.rgb(95, 111, 107)
    private val red = Color.rgb(209, 59, 59)

    private lateinit var root: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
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
        root.removeAllViews()
        header()
        val c = card()
        c.addView(text(t(if (register) "create" else "signin"), 22f, bold = true))
        c.addView(text(t("why"), 14f, grey).apply { setPadding(0, dp(6), 0, 0) })
        val email = field(t("email"), false)
        val password = field(t("password"), true)
        val error = text("", 14f, red).apply { visibility = View.GONE; setPadding(0, dp(8), 0, 0) }
        val busy = ProgressBar(this).apply { visibility = View.GONE }
        c.addView(email); c.addView(password); c.addView(error); c.addView(busy)
        lateinit var go: Button
        go = primary(t(if (register) "create" else "signin")) {
            val e = email.text.toString().trim(); val p = password.text.toString()
            if (!e.contains("@") || p.length < 6) { error.text = t("check"); error.visibility = View.VISIBLE; return@primary }
            go.isEnabled = false; busy.visibility = View.VISIBLE; error.visibility = View.GONE
            Thread {
                val result = runCatching { GlucoLuma.authenticate(if (register) "register" else "login", e, p) }
                runOnUiThread {
                    go.isEnabled = true; busy.visibility = View.GONE
                    result.onSuccess { GlucoLuma.apply(this, it); showDone() }
                    result.onFailure { f ->
                        val code = (f as? GlucoLuma.Failure)?.code ?: "server"
                        error.text = t("err_$code").takeIf { it != "err_$code" } ?: t("err_server")
                        error.visibility = View.VISIBLE
                        if (code == "account_exists") showSignIn(register = false)
                    }
                }
            }.start()
        }
        c.addView(go)
        c.addView(link(t(if (register) "have" else "noacc")) { showSignIn(!register) })
        root.addView(c)
        root.addView(link(t("later"), grey) { GlucoLuma.skip(this); finish() }.apply { gravity = Gravity.CENTER_HORIZONTAL })
        root.addView(text(t("gpl"), 11f, grey, center = true).apply { setPadding(0, dp(12), 0, 0) })
    }

    // ---------- step 2: what to do next ----------
    private fun showDone() {
        root.removeAllViews()
        header()
        val ok = card()
        ok.addView(text("✓ " + t("connected"), 20f, mint, bold = true))
        ok.addView(text(GlucoLuma.email(this) ?: "", 15f, ink).apply { setPadding(0, dp(4), 0, 0) })
        ok.addView(text(t("connectedBody"), 14f, grey).apply { setPadding(0, dp(6), 0, 0) })
        root.addView(ok)

        root.addView(step("1", t("sensorTitle"), t("sensorBody"), null, null))
        root.addView(step("2", t("batteryTitle"), t("batteryBody"), t("openSettings")) {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        })
        root.addView(step("3", t("familyTitle"), t("familyBody"), t("share")) {
            val msg = t("shareText").replace("{email}", GlucoLuma.email(this) ?: "")
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), t("share")))
        })
        root.addView(primary(t("start")) { finish() })
        root.addView(link(t("disconnect"), red) { GlucoLuma.disconnect(this); showSignIn(register = false) }.apply { gravity = Gravity.CENTER_HORIZONTAL })
        root.addView(link(t("source"), grey) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/megakomp14-droid/glucoluma-sensor")))
        }.apply { gravity = Gravity.CENTER_HORIZONTAL })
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
