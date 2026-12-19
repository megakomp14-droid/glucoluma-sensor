/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tk.glucodata.glucoluma.ui.LocalLuma
import tk.glucodata.glucoluma.ui.OrbitBackground
import tk.glucodata.glucoluma.ui.PrimaryButton
import kotlin.math.sin

/** The first screen: language, sign in / create account, show password, remember me, forgot password. */
@Composable
fun SignInScreen(activity: Activity, startRegister: Boolean, onSignedIn: (GlucoLuma.Account) -> Unit, onLater: () -> Unit) {
    val c = LocalLuma.current
    var lang by remember { mutableStateOf(GlucoLuma.language()) }
    fun t(k: String) = Texts.get(lang, k)
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    var register by remember { mutableStateOf(startRegister && CredStore.email(activity).isEmpty()) }
    var email by remember { mutableStateOf(CredStore.email(activity)) }
    var password by remember { mutableStateOf(if (CredStore.remember(activity)) CredStore.password(activity) else "") }
    var show by remember { mutableStateOf(false) }
    var rememberMe by remember { mutableStateOf(CredStore.remember(activity)) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var forgot by remember { mutableStateOf(false) }
    var forgotMsg by remember { mutableStateOf<String?>(null) }
    val shake = remember { Animatable(0f) }
    val passFocus = remember { FocusRequester() }

    val emailOk = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(email.trim())
    val typo = remember(email) { emailTypo(email.trim()) }
    val strength = passwordStrength(password)

    fun submit() {
        focus.clearFocus()
        if (!emailOk || password.length < 6) {
            error = t("check"); scope.launch { shakeIt(shake) }; return
        }
        busy = true; error = null
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { GlucoLuma.authenticate(if (register) "register" else "login", email.trim(), password) }
            }
            busy = false
            r.onSuccess {
                CredStore.save(activity, email.trim().lowercase(), password, rememberMe)
                onSignedIn(it)
            }.onFailure { f ->
                val code = (f as? GlucoLuma.Failure)?.code ?: "server"
                error = t("err_$code").takeIf { it != "err_$code" } ?: t("err_server")
                if (code == "account_exists") register = false
                shakeIt(shake)
            }
        }
    }

    OrbitBackground {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().imePadding()
                .padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Language
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                listOf("uk" to "🇺🇦 UA", "en" to "🇬🇧 EN", "ru" to "RU", "hi" to "🇮🇳 HI").forEach { (k, label) ->
                    val on = k == lang
                    Text(
                        label, fontSize = 13.sp, fontWeight = if (on) FontWeight.Black else FontWeight.Medium,
                        color = if (on) c.accentInk else c.text,
                        modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (on) c.accent else c.card.copy(alpha = 0.7f))
                            .clickable { lang = k; GlucoLuma.setLanguage(activity, k) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            GlowLogo()
            Spacer(Modifier.height(14.dp))
            Text("GlucoLuma", fontSize = 34.sp, fontWeight = FontWeight.Black, color = c.text)
            Text(t("tagline"), fontSize = 15.sp, color = c.secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(16.dp))
            Benefits(::t)
            Spacer(Modifier.height(18.dp))

            // Card
            Column(
                Modifier.fillMaxWidth().offset(x = shake.value.dp).clip(RoundedCornerShape(28.dp))
                    .background(c.card.copy(alpha = if (c.dark) 0.92f else 0.96f))
                    .border(1.dp, c.accent.copy(alpha = 0.18f), RoundedCornerShape(28.dp))
                    .padding(18.dp),
            ) {
                ModeSwitch(register, t("signinShort"), t("createShort")) { register = it; error = null }
                Spacer(Modifier.height(14.dp))
                AnimatedContent(register, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }, label = "title") { r ->
                    Text(t(if (r) "why" else "welcomeBack"), fontSize = 14.sp, color = c.secondary)
                }
                Spacer(Modifier.height(14.dp))

                Field("✉", t("emailShort"), email, { email = it.replace(" ", ""); error = null },
                    KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    KeyboardActions(onNext = { passFocus.requestFocus() }),
                    ok = email.isNotEmpty() && emailOk)
                AnimatedVisibility(typo != null) {
                    Text("💡 " + t("typo") + " " + (typo ?: ""), fontSize = 13.sp, color = c.high,
                        modifier = Modifier.padding(top = 6.dp).clickable { typo?.let { email = it } })
                }
                Spacer(Modifier.height(10.dp))
                Field("🔒", t("passShort"), password, { password = it; error = null },
                    KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    KeyboardActions(onDone = { submit() }),
                    secret = !show, modifier = Modifier.focusRequester(passFocus),
                    trailing = {
                        Text(if (show) "🙈" else "👁", fontSize = 20.sp, modifier = Modifier.clip(CircleShape).clickable { show = !show }.padding(8.dp))
                    })
                AnimatedVisibility(register && password.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    StrengthBar(strength, ::t)
                }

                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("rememberMe"), fontSize = 14.sp, color = c.text, modifier = Modifier.weight(1f))
                    Switch(rememberMe, { rememberMe = it }, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
                }

                AnimatedVisibility(error != null, enter = slideInVertically() + fadeIn(), exit = fadeOut()) {
                    Text("⚠ " + (error ?: ""), fontSize = 14.sp, color = c.low, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton(t(if (register) "create" else "signin"), busy = busy) { submit() }
                if (busy) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = c.accent, strokeWidth = 2.5.dp)
                }
                if (!register) {
                    Text(t("forgot"), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.accent,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp).clickable { forgot = !forgot; forgotMsg = null })
                }
                AnimatedVisibility(forgot && !register) {
                    Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card2).padding(14.dp)) {
                        Text(t("forgotBody"), fontSize = 13.sp, color = c.secondary)
                        Spacer(Modifier.height(10.dp))
                        var sending by remember { mutableStateOf(false) }
                        PrimaryButton(t("forgotSend"), enabled = emailOk, busy = sending) {
                            sending = true
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { GlucoLuma.forgotPassword(email.trim()) }
                                sending = false
                                forgotMsg = if (ok) "✅ " + t("forgotSent").replace("{email}", email.trim()) else "⚠ " + t("err_server")
                            }
                        }
                        forgotMsg?.let { Text(it, fontSize = 13.sp, color = c.text, modifier = Modifier.padding(top = 8.dp)) }
                    }
                }
            }

            Text(t("later"), fontSize = 14.sp, color = c.secondary, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 16.dp).clickable { onLater() }.padding(8.dp))
            Text(t("gpl"), fontSize = 11.sp, color = c.secondary.copy(alpha = 0.8f), textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 12.dp))
        }
    }
}

private suspend fun shakeIt(a: Animatable<Float, *>) {
    for (x in listOf(14f, -12f, 9f, -6f, 3f, 0f)) a.animateTo(x, tween(55))
}

@Composable
private fun GlowLogo() {
    val c = LocalLuma.current
    val inf = rememberInfiniteTransition(label = "logo")
    val pulse by inf.animateFloat(0.92f, 1.06f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "s")
    var appeared by remember { mutableStateOf(false) }
    val enter by animateFloatAsState(if (appeared) 1f else 0.6f, spring(dampingRatio = 0.45f), label = "e")
    androidx.compose.runtime.LaunchedEffect(Unit) { appeared = true }
    Box(Modifier.size(132.dp).scale(enter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(c.accent.copy(alpha = 0.45f), Color.Transparent), center, r * pulse), r * pulse)
            // orbiting dots
            for (i in 0 until 3) {
                val a = Math.toRadians((spin + i * 120).toDouble())
                val o = Offset(center.x + (r * 0.86f) * kotlin.math.cos(a).toFloat(), center.y + (r * 0.86f) * sin(a).toFloat())
                drawCircle(listOf(c.accent, c.violet, c.blue)[i].copy(alpha = 0.85f), 5.dp.toPx(), o)
            }
        }
        Image(painterResource(tk.glucodata.R.drawable.glucoluma_logo), null,
            Modifier.size(86.dp).scale(pulse).clip(RoundedCornerShape(24.dp)))
    }
}

@Composable
private fun Benefits(t: (String) -> String) {
    val c = LocalLuma.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("👨‍👩‍👧" to "b_family", "🚨" to "b_alarms", "⌚" to "b_watch").forEachIndexed { i, (icon, k) ->
            var shown by remember { mutableStateOf(false) }
            androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(200L + i * 150L); shown = true }
            val a by animateFloatAsState(if (shown) 1f else 0f, tween(500), label = "b$i")
            Column(
                Modifier.weight(1f).alpha(a).offset(y = ((1 - a) * 12).dp).clip(RoundedCornerShape(18.dp))
                    .background(c.card.copy(alpha = 0.75f)).padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(icon, fontSize = 22.sp)
                Text(t(k), fontSize = 12.sp, color = c.text, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun ModeSwitch(register: Boolean, signIn: String, create: String, onChange: (Boolean) -> Unit) {
    val c = LocalLuma.current
    Box(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(16.dp)).background(c.card2)) {
        Row(Modifier.fillMaxSize()) {
            listOf(false to signIn, true to create).forEach { (r, label) ->
                val on = r == register
                val bg by animateColorAsState(if (on) c.accent else Color.Transparent, label = "bg")
                Box(Modifier.weight(1f).fillMaxSize().padding(3.dp).clip(RoundedCornerShape(13.dp)).background(bg).clickable { onChange(r) },
                    contentAlignment = Alignment.Center) {
                    Text(label, fontSize = 15.sp, fontWeight = FontWeight.Black, color = if (on) c.accentInk else c.secondary)
                }
            }
        }
    }
}

@Composable
private fun Field(
    icon: String, label: String, value: String, onChange: (String) -> Unit,
    keyboard: KeyboardOptions, actions: KeyboardActions, secret: Boolean = false, ok: Boolean = false,
    modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null,
) {
    val c = LocalLuma.current
    var focused by remember { mutableStateOf(false) }
    val border by animateColorAsState(if (focused) c.accent else if (ok) c.target.copy(alpha = 0.6f) else c.secondary.copy(alpha = 0.25f), label = "f")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card2).border(1.5.dp, border, RoundedCornerShape(18.dp))
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icon, fontSize = 18.sp)
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 8.dp, bottom = 8.dp)) {
            Text(label, fontSize = 11.sp, color = if (focused) c.accent else c.secondary, fontWeight = FontWeight.Bold)
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = TextStyle(fontSize = 17.sp, color = c.text, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = keyboard, keyboardActions = actions,
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = modifier.fillMaxWidth().padding(top = 2.dp).onFocusChanged { focused = it.isFocused },
            )
        }
        if (ok) Text("✓", fontSize = 18.sp, color = c.target, fontWeight = FontWeight.Black, modifier = Modifier.padding(end = 6.dp))
        trailing?.invoke()
    }
}

@Composable
private fun StrengthBar(level: Int, t: (String) -> String) {
    val c = LocalLuma.current
    val colors = listOf(c.low, c.high, c.target, c.target)
    val p by animateFloatAsState((level + 1) / 4f, tween(300), label = "s")
    Column(Modifier.padding(top = 8.dp)) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(c.card2)) {
            Box(Modifier.fillMaxWidth(p).height(6.dp).clip(RoundedCornerShape(3.dp)).background(colors[level]))
        }
        Text(t(listOf("pw_weak", "pw_ok", "pw_good", "pw_strong")[level]), fontSize = 12.sp, color = colors[level], modifier = Modifier.padding(top = 3.dp))
    }
}

/** 0 weak … 3 strong. */
private fun passwordStrength(p: String): Int {
    if (p.length < 6) return 0
    var s = 0
    if (p.length >= 8) s++
    if (p.any { it.isDigit() } && p.any { it.isLetter() }) s++
    if (p.any { it.isUpperCase() } || p.any { !it.isLetterOrDigit() } || p.length >= 12) s++
    return s.coerceIn(0, 3)
}

/** Catches common e-mail domain typos like gamail.com → gmail.com. */
private fun emailTypo(e: String): String? {
    val at = e.lastIndexOf('@'); if (at < 1) return null
    val d = e.substring(at + 1).lowercase()
    val fixes = mapOf(
        "gamail.com" to "gmail.com", "gmial.com" to "gmail.com", "gmai.com" to "gmail.com", "gmail.co" to "gmail.com",
        "gmal.com" to "gmail.com", "gmail.ru" to "gmail.com", "gmali.com" to "gmail.com", "gnail.com" to "gmail.com",
        "ukr.nt" to "ukr.net", "ukrnet.net" to "ukr.net", "yandex.com.ru" to "yandex.ru", "yahooo.com" to "yahoo.com",
        "yaho.com" to "yahoo.com", "hotmial.com" to "hotmail.com", "outlok.com" to "outlook.com", "icloud.co" to "icloud.com",
    )
    return fixes[d]?.let { e.substring(0, at + 1) + it }
}
