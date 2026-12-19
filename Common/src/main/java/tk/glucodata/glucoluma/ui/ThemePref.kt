/* GlucoLuma Sensor UI. Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later. */
package tk.glucodata.glucoluma.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Light / dark / follow the phone, like the iPhone app. Every open screen follows a change at once. */
object ThemePref {
    var mode by mutableStateOf("auto")
        private set

    fun load(c: Context) {
        mode = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE).getString("theme", "auto") ?: "auto"
    }

    fun set(c: Context, value: String) {
        mode = value
        c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE).edit().putString("theme", value).apply()
    }

    @Composable
    fun dark(): Boolean = when (mode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
}
