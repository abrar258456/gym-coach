package com.company.gymme.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.company.gymme.R

@OptIn(ExperimentalTextApi::class)
private fun readex(weight: FontWeight) = Font(
    R.font.readex_pro,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private val ReadexPro = FontFamily(readex(FontWeight.W400), readex(FontWeight.W500), readex(FontWeight.W600))

private fun style(size: Int, line: Int, weight: FontWeight) = TextStyle(
    fontFamily = ReadexPro,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
)

val AppTypography = Typography(
    displaySmall = style(36, 44, FontWeight.W600),
    headlineLarge = style(32, 40, FontWeight.W600),
    headlineMedium = style(28, 36, FontWeight.W600),
    headlineSmall = style(24, 32, FontWeight.W600),
    titleLarge = style(22, 28, FontWeight.W600),
    titleMedium = style(16, 24, FontWeight.W600),
    titleSmall = style(14, 20, FontWeight.W600),
    bodyLarge = style(16, 24, FontWeight.W400),
    bodyMedium = style(14, 20, FontWeight.W400),
    bodySmall = style(12, 16, FontWeight.W400),
    labelLarge = style(14, 20, FontWeight.W600),
    labelMedium = style(12, 16, FontWeight.W500),
    labelSmall = style(11, 16, FontWeight.W500),
)
