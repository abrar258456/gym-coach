package com.company.gymme.profile.model

import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.WEDNESDAY

object ProfileRules {
    val AGE = 16..80
    val HEIGHT_CM = 120..220
    val WAIST_CM = 40..200
    val WEIGHT_KG = 30.0..250.0
    const val NAME_MAX = 40
    val FOCUS_AREAS = 1..3
    val TRAINING_DAY_COUNT = 2..5

    /** What onboarding and the Profile form let the user pick; 4 or 5 days only come with the next-block offer. */
    val CHOOSABLE_TRAINING_DAY_COUNT = 2..3
    val SESSION_MINUTES = listOf(30, 45, 60)
    const val DEFAULT_SESSION_MINUTES = 60
    val DEFAULT_PLACE = Place.GYM
    val DEFAULT_TRAINING_DAYS: Set<DayOfWeek> = setOf(MONDAY, WEDNESDAY, FRIDAY)

    /** Trimmed name, or null if blank or longer than [NAME_MAX]. */
    fun normalizeName(raw: String): String? =
        raw.trim().takeIf { it.isNotEmpty() && it.length <= NAME_MAX }

    /**
     * 2..5 days (Sunday and Monday count as consecutive). Up to 3 days: never two in a row; 4 days: never three
     * in a row; 5 days: never four in a row and at most one run of three.
     */
    fun isValidTrainingDays(days: Set<DayOfWeek>): Boolean {
        if (days.size !in TRAINING_DAY_COUNT) return false
        val runs = runsInARow(days)
        return when (days.size) {
            in 2..3 -> runs.all { it == 1 }
            4 -> runs.all { it <= 2 }
            else -> runs.all { it <= 3 } && runs.count { it == 3 } <= 1
        }
    }

    /** Lengths of the runs of consecutive days in [days], wrapping from Sunday to Monday (fewer than 7 days). */
    private fun runsInARow(days: Set<DayOfWeek>): List<Int> =
        days.filter { it.minus(1) !in days }.map { start ->
            generateSequence(start) { it.plus(1) }.takeWhile { it in days }.count()
        }

    /** [isValidTrainingDays] within [CHOOSABLE_TRAINING_DAY_COUNT]: what onboarding and the Profile form accept. */
    fun isChoosableTrainingDays(days: Set<DayOfWeek>): Boolean =
        days.size in CHOOSABLE_TRAINING_DAY_COUNT && isValidTrainingDays(days)

    fun isValidGoals(goals: Set<Goal>): Boolean = goals.isNotEmpty()

    fun isValidFocusAreas(areas: Set<FocusArea>): Boolean = areas.size in FOCUS_AREAS
}
