package com.company.gymme.progress

import com.company.gymme.workout.WorkoutFormat
import java.util.Locale
import kotlin.math.roundToInt

/** Number texts of the Progress screens; digits are always Latin (0-9). */
object ProgressFormat {
    private const val LRI = '⁦'
    private const val PDI = '⁩'
    private const val MINUS = '−'

    /**
     * "+1.5" or "−1.5" (a real minus sign) from the change and its already formatted size, isolated left to right
     * so the sign stays before the number inside Arabic (RTL) text.
     */
    fun signed(value: Double, magnitude: String): String = "$LRI${if (value < 0) MINUS else '+'}$magnitude$PDI"

    /** Weight axis label: at most one decimal, no trailing ".0". */
    fun weightAxis(value: Double): String = WorkoutFormat.weightText(Math.round(value * 10) / 10.0)

    /** Waist axis label: whole centimetres. */
    fun wholeAxis(value: Double): String = String.format(Locale.ROOT, "%d", value.roundToInt())
}
