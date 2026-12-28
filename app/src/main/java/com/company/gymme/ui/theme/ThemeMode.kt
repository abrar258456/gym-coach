package com.company.gymme.ui.theme

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

enum class ThemeMode { SYSTEM, LIGHT, DARK }

fun ThemeMode.toNightMode(): Int = when (this) {
    ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
    ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
}

interface ThemeModeStore {
    fun get(): ThemeMode

    /** Stores the mode, then applies it to the app. */
    fun set(mode: ThemeMode)
}

class PrefsThemeModeStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ThemeModeStore {
    private val prefs get() = context.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)

    override fun get(): ThemeMode =
        ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme_mode", null) } ?: ThemeMode.DARK

    override fun set(mode: ThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        AppCompatDelegate.setDefaultNightMode(mode.toNightMode())
    }
}
