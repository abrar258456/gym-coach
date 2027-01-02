package com.company.gymme.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class GymColors(
    val accent: Color,
    val onAccent: Color,
    val accentText: Color,
    val card: Color,
    val cardBorder: Color,
    val raised: Color,
    val textDim: Color,
    val info: Color,
    val warn: Color,
    val navBar: Color,
    val navBarBorder: Color,
    val navBarContent: Color,
    val navBarSelected: Color,
    /** The body map: the resting body, main muscles and secondary muscles. */
    val bodyBase: Color,
    val bodyMain: Color,
    val bodySecond: Color,
)

/** The same base colours for every [Accent]. */
fun gymColors(accent: Accent, dark: Boolean): GymColors = if (dark) darkGymColors(accent) else lightGymColors(accent)

private fun darkGymColors(a: Accent) = GymColors(
    accent = a.color, onAccent = a.onColor, accentText = a.color,
    card = NightCard, cardBorder = NightBorder, raised = NightRaised, textDim = NightTextDim,
    info = a.info, warn = Amber,
    navBar = NightRaised, navBarBorder = NightNavBorder, navBarContent = NightTextDim, navBarSelected = a.color,
    bodyBase = NightBody, bodyMain = a.color, bodySecond = a.info,
)

private fun lightGymColors(a: Accent) = GymColors(
    accent = a.color, onAccent = a.onColor, accentText = a.deep,
    card = DayWhite, cardBorder = DayBorder, raised = DayRaised, textDim = DayTextDim,
    info = a.infoDeep, warn = AmberLight,
    navBar = Ink, navBarBorder = Ink, navBarContent = NightTextDim, navBarSelected = a.color,
    bodyBase = DayBody, bodyMain = a.body, bodySecond = a.infoDeep,
)

val LocalGymColors = staticCompositionLocalOf { gymColors(Accent.LIME, dark = true) }

object GymTheme {
    val colors: GymColors
        @Composable @ReadOnlyComposable get() = LocalGymColors.current
}
