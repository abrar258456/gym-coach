package com.company.gymme.ui.theme

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * The app's colour and the shades derived from it. [deep] is its text on light surfaces, [body] its shapes on
 * light surfaces, [info] the second colour next to it.
 */
enum class Accent(
    val color: Color,
    val onColor: Color,
    val deep: Color,
    val body: Color,
    val nightContainer: Color,
    val onNightContainer: Color,
    val dayContainer: Color,
    val onDayContainer: Color,
    val info: Color = Info,
    val onInfo: Color = NightOnSecondary,
    val infoDeep: Color = InfoLight,
) {
    LIME(
        color = Lime, onColor = OnLime, deep = LimeDeep, body = DayBodyMain,
        nightContainer = NightPrimaryContainer, onNightContainer = NightOnPrimaryContainer,
        dayContainer = DaySecondaryContainer, onDayContainer = DayOnSecondaryContainer,
    ),
    BLUE(
        color = Color(0xFF7DB9FF), onColor = Color(0xFF06182B), deep = Color(0xFF0B57B0), body = Color(0xFF2F7FD6),
        nightContainer = Color(0xFF12304F), onNightContainer = Color(0xFFCFE4FF),
        dayContainer = Color(0xFFD3E6FF), onDayContainer = Color(0xFF00213F),
        // The usual sky blue is too close to this accent.
        info = Color(0xFF5FD9B8), onInfo = Color(0xFF00291F), infoDeep = Color(0xFF0B6E58),
    ),
    // Away from the error red: both mean something side by side, such as added and removed exercises.
    PINK(
        color = Color(0xFFFF8FD0), onColor = Color(0xFF2B0620), deep = Color(0xFFA01E78), body = Color(0xFFD1479F),
        nightContainer = Color(0xFF4A1638), onNightContainer = Color(0xFFFFD8EC),
        dayContainer = Color(0xFFFFD8EC), onDayContainer = Color(0xFF3A0028),
    ),
    VIOLET(
        color = Color(0xFFB9A3FF), onColor = Color(0xFF160B33), deep = Color(0xFF5B3FB5), body = Color(0xFF7A5BD6),
        nightContainer = Color(0xFF2F2457), onNightContainer = Color(0xFFE4DBFF),
        dayContainer = Color(0xFFE6DEFF), onDayContainer = Color(0xFF1E0C4F),
    ),
}

interface AccentStore {
    val accent: StateFlow<Accent>
    fun set(accent: Accent)
}

class PrefsAccentStore @Inject constructor(@ApplicationContext context: Context) : AccentStore {
    private val prefs = context.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(Accent.entries.firstOrNull { it.name == prefs.getString(KEY, null) } ?: Accent.LIME)
    override val accent: StateFlow<Accent> = state

    override fun set(accent: Accent) {
        prefs.edit { putString(KEY, accent.name) }
        state.value = accent
    }

    private companion object {
        const val KEY = "accent"
    }
}
