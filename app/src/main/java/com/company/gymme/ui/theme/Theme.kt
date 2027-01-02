package com.company.gymme.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember

internal fun colorScheme(accent: Accent, dark: Boolean): ColorScheme = if (dark) darkColors(accent) else lightColors(accent)

private fun darkColors(a: Accent): ColorScheme = darkColorScheme(
    primary = a.color, onPrimary = a.onColor,
    primaryContainer = a.nightContainer, onPrimaryContainer = a.onNightContainer,
    secondary = a.info, onSecondary = a.onInfo,
    secondaryContainer = a.nightContainer, onSecondaryContainer = a.onNightContainer,
    tertiary = Amber, onTertiary = NightOnTertiary,
    tertiaryContainer = NightTertiaryContainer, onTertiaryContainer = NightOnTertiaryContainer,
    background = NightBackground, onBackground = NightText,
    surface = NightBackground, onSurface = NightText,
    surfaceVariant = NightRaised, onSurfaceVariant = NightTextDim,
    surfaceContainerLowest = NightLowest, surfaceContainerLow = NightLow,
    surfaceContainer = NightCard, surfaceContainerHigh = NightRaised, surfaceContainerHighest = NightHighest,
    outline = NightOutline, outlineVariant = NightBorder,
    error = NightError, onError = NightOnError,
    errorContainer = NightErrorContainer, onErrorContainer = NightOnErrorContainer,
    inverseSurface = NightText, inverseOnSurface = Ink, inversePrimary = a.deep,
)

private fun lightColors(a: Accent): ColorScheme = lightColorScheme(
    primary = Ink, onPrimary = a.color,
    primaryContainer = a.color, onPrimaryContainer = a.onColor,
    secondary = a.infoDeep, onSecondary = DayWhite,
    secondaryContainer = a.dayContainer, onSecondaryContainer = a.onDayContainer,
    tertiary = AmberLight, onTertiary = DayWhite,
    tertiaryContainer = DayTertiaryContainer, onTertiaryContainer = NightOnTertiary,
    background = DayBackground, onBackground = Ink,
    surface = DayBackground, onSurface = Ink,
    surfaceVariant = DayVariant, onSurfaceVariant = DayTextDim,
    surfaceContainerLowest = DayWhite, surfaceContainerLow = DayWhite,
    surfaceContainer = DayWhite, surfaceContainerHigh = DayRaised, surfaceContainerHighest = DayVariant,
    outline = DayOutline, outlineVariant = DayBorder,
    error = DayError, onError = DayWhite,
    errorContainer = DayErrorContainer, onErrorContainer = DayOnErrorContainer,
    inverseSurface = Ink, inverseOnSurface = NightText, inversePrimary = a.color,
)

@Composable
fun GymCoachTheme(accent: Accent = Accent.LIME, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = remember(accent, dark) { gymColors(accent, dark) }
    val scheme = remember(accent, dark) { colorScheme(accent, dark) }
    CompositionLocalProvider(LocalGymColors provides colors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
