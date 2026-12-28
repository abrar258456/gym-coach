package com.company.gymme.profile.model

import java.math.BigDecimal
import java.math.RoundingMode

object NumberInput {
    fun parseInt(raw: String, range: IntRange): Int? =
        normalize(raw).toIntOrNull()?.takeIf { it in range }

    /** Parses a decimal, rounds half-up to one decimal, then checks [range]. */
    fun parseDecimal(raw: String, range: ClosedFloatingPointRange<Double>): Double? {
        val text = normalize(raw)
        if (!DECIMAL.matches(text)) return null
        val value = BigDecimal(text).setScale(1, RoundingMode.HALF_UP).toDouble()
        return value.takeIf { it in range }
    }

    private val DECIMAL = Regex("""\d+(\.\d+)?""")

    private fun normalize(raw: String): String = buildString {
        for (c in raw.trim()) {
            when (c) {
                in '\u0660'..'\u0669' -> append('0' + (c - '\u0660'))
                in '\u06F0'..'\u06F9' -> append('0' + (c - '\u06F0'))
                ',', '\u066B' -> append('.')
                ' ' -> Unit
                else -> append(c)
            }
        }
    }
}
