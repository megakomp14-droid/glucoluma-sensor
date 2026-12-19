/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Remembers the e-mail, and (only if the user asks) the password encrypted with an Android Keystore key. */
object CredStore {
    private const val PREFS = "glucoluma_login"
    private const val ALIAS = "glucoluma_login_key"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun email(c: Context): String = prefs(c).getString("email", "") ?: ""
    fun remember(c: Context): Boolean = prefs(c).getBoolean("remember", true)

    fun password(c: Context): String {
        if (android.os.Build.VERSION.SDK_INT < 23) return ""
        val enc = prefs(c).getString("pass", null) ?: return ""
        return runCatching {
            val raw = Base64.decode(enc, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            String(cipher.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun save(c: Context, email: String, password: String, remember: Boolean) {
        val e = prefs(c).edit().putString("email", email).putBoolean("remember", remember)
        if (remember && password.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= 23) {
            runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key())
                val out = cipher.iv + cipher.doFinal(password.toByteArray(Charsets.UTF_8))
                e.putString("pass", Base64.encodeToString(out, Base64.NO_WRAP))
            }.onFailure { e.remove("pass") }
        } else e.remove("pass")
        e.apply()
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        return g.generateKey()
    }
}
