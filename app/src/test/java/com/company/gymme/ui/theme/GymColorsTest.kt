package com.company.gymme.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import kotlin.math.pow

class GymColorsTest {
    private fun lum(c: Color): Double {
        fun ch(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val l1 = lum(a)
        val l2 = lum(b)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun check(name: String, fg: Color, bg: Color, min: Double = 4.5) {
        val c = contrast(fg, bg)
        assertWithMessage(name).that(c).isAtLeast(min)
    }

    private fun verify(label: String, g: GymColors, s: ColorScheme) {
        val surfaces = mapOf("background" to s.background, "card" to g.card, "raised" to g.raised)
        for ((sn, bg) in surfaces) {
            check("$label onSurface/$sn", s.onSurface, bg)
            check("$label textDim/$sn", g.textDim, bg)
            check("$label accentText/$sn", g.accentText, bg)
            check("$label info/$sn", g.info, bg)
            check("$label warn/$sn", g.warn, bg)
        }
        check("$label onAccent", g.onAccent, g.accent)
        check("$label navBarContent", g.navBarContent, g.navBar)
        check("$label navBarSelected", g.navBarSelected, g.navBar)
        check("$label onPrimary", s.onPrimary, s.primary)
        check("$label primaryContainer", s.onPrimaryContainer, s.primaryContainer)
        check("$label secondaryContainer", s.onSecondaryContainer, s.secondaryContainer)
        check("$label tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer)
        check("$label errorContainer", s.onErrorContainer, s.errorContainer)
        check("$label error", s.onError, s.error)
        check("$label surfaceVariant", s.onSurfaceVariant, s.surfaceVariant)
        check("$label outline", s.outline, s.background, 3.0)
        check("$label bodyMain/card", g.bodyMain, g.card, 3.0)
        check("$label bodySecond/card", g.bodySecond, g.card, 3.0)
    }

    @Test fun darkContrast() = verify("dark", DarkGymColors, DarkColors)

    @Test fun lightContrast() = verify("light", LightGymColors, LightColors)

    @Test fun specValues() {
        assertThat(DarkColors.primary).isEqualTo(Color(0xFFC8F53C))
        assertThat(DarkColors.background).isEqualTo(Color(0xFF0D0F12))
        assertThat(LightColors.primary).isEqualTo(Color(0xFF14171A))
        assertThat(LightColors.background).isEqualTo(Color(0xFFF4F5F1))
        assertThat(LightGymColors.accentText).isEqualTo(Color(0xFF4A6800))
        assertThat(DarkGymColors.card).isEqualTo(Color(0xFF16191E))
        assertThat(DarkColors.surfaceContainerHighest.toArgb()).isEqualTo(Color(0xFF2A2F38).toArgb())
    }
}
