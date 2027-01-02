package com.company.gymme.ui.theme

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

enum class ThemeMode { SYSTEM, LIGHT, DARK }

fun ThemeMode.toNightMode(): Int = when (this) {
    ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
    ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
}

interface ThemeModeStore {
    val mode: StateFlow<ThemeMode>
    fun get(): ThemeMode = mode.value

    /** Stores the mode, then applies it to the app. */
    fun set(mode: ThemeMode)
}

class PrefsThemeModeStore @Inject constructor(
    @ApplicationContext context: Context,
) : ThemeModeStore {
    private val prefs = context.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme_mode", null) } ?: ThemeMode.DARK,
    )
    override val mode: StateFlow<ThemeMode> = state

    override fun set(mode: ThemeMode) {
        prefs.edit().putString("theme_mode", mode.name).apply()
        state.value = mode
        AppCompatDelegate.setDefaultNightMode(mode.toNightMode())
    }
}
