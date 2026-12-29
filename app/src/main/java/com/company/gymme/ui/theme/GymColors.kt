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

val DarkGymColors = GymColors(
    accent = Lime, onAccent = OnLime, accentText = Lime,
    card = NightCard, cardBorder = NightBorder, raised = NightRaised, textDim = NightTextDim,
    info = Info, warn = Amber,
    navBar = NightRaised, navBarBorder = NightNavBorder, navBarContent = NightTextDim, navBarSelected = Lime,
    bodyBase = NightBody, bodyMain = Lime, bodySecond = Info,
)

val LightGymColors = GymColors(
    accent = Lime, onAccent = OnLime, accentText = LimeDeep,
    card = DayWhite, cardBorder = DayBorder, raised = DayRaised, textDim = DayTextDim,
    info = InfoLight, warn = AmberLight,
    navBar = Ink, navBarBorder = Ink, navBarContent = NightTextDim, navBarSelected = Lime,
    bodyBase = DayBody, bodyMain = DayBodyMain, bodySecond = InfoLight,
)

val LocalGymColors = staticCompositionLocalOf { DarkGymColors }

object GymTheme {
    val colors: GymColors
        @Composable @ReadOnlyComposable get() = LocalGymColors.current
}
