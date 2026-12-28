package com.company.gymme.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

internal val DarkColors: ColorScheme = darkColorScheme(
    primary = Lime, onPrimary = OnLime,
    primaryContainer = NightPrimaryContainer, onPrimaryContainer = NightOnPrimaryContainer,
    secondary = Info, onSecondary = NightOnSecondary,
    secondaryContainer = NightPrimaryContainer, onSecondaryContainer = NightOnPrimaryContainer,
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
    inverseSurface = NightText, inverseOnSurface = Ink, inversePrimary = LimeDeep,
)

internal val LightColors: ColorScheme = lightColorScheme(
    primary = Ink, onPrimary = Lime,
    primaryContainer = Lime, onPrimaryContainer = OnLime,
    secondary = InfoLight, onSecondary = DayWhite,
    secondaryContainer = DaySecondaryContainer, onSecondaryContainer = DayOnSecondaryContainer,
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
    inverseSurface = Ink, inverseOnSurface = NightText, inversePrimary = Lime,
)

@Composable
fun GymCoachTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGymColors provides if (dark) DarkGymColors else LightGymColors) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
