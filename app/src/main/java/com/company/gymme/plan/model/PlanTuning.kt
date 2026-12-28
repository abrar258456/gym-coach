package com.company.gymme.plan.model

import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Profile

/** Goal class of the plan: heavier main lifts for [MUSCLE], lighter and faster for [LEAN]. */
enum class GoalClass { MUSCLE, LEAN }

/** Age band: older users rest longer, do fewer sets per day and start lighter. */
enum class AgeBand(val extraRestSec: Int, val maxSetsPerDay: Int, val loadFactor: Double) {
    UNDER_50(0, 20, 1.0),
    FROM_50(30, 16, 0.8),
    FROM_65(30, 14, 0.7),
}

enum class BuildClass { BMI_UNDER_30, BMI_30_PLUS }

/** The main lift of a day for a [Phase]: [reps] is a plain reps token, [sets] null keeps the template's sets. */
data class MainLift(val reps: String, val sets: Int?, val restSec: Int)

/** The profile turned into plan settings. */
data class PlanTuning(val goal: GoalClass, val age: AgeBand, val build: BuildClass, val sessionMinutes: Int) {
    val mainReps: String get() = if (goal == GoalClass.MUSCLE) "8-12" else "10-15"
    val mainRestSec: Int get() = (if (goal == GoalClass.MUSCLE) 90 else 75) + age.extraRestSec
    val accessoryRestSec: Int get() = 60 + age.extraRestSec

    /** [slotReps] is a template token; main-lift tokens ("8-12", "10-12", with or without "/side") take [mainReps] and keep "/side"; others are returned unchanged. */
    fun reps(slotReps: String): String {
        val token = slotReps.removeSuffix(SIDE)
        if (token !in MAIN_TOKENS) return slotReps
        return mainReps + slotReps.removePrefix(token)
    }

    /**
     * The main lift of [phase]: reps by goal class, at least 10 from age 50 ("10-12" when
     * the phase goes lower), 4 sets from stage 2 (null: the template's sets), and the rest of the phase with the
     * age's extra rest ([LEARN][Phase.LEARN] and [BUILD][Phase.BUILD] keep [rest] of the slot).
     */
    fun mainLift(phase: Phase, slotRestSec: Int): MainLift {
        val muscle = goal == GoalClass.MUSCLE
        val reps = when (phase) {
            Phase.LEARN, Phase.BUILD -> mainReps
            Phase.STRENGTH -> if (muscle) "8-10" else "10-12"
            Phase.VOLUME -> if (muscle) "10-12" else "12-15"
        }
        val floored = if (age != AgeBand.UNDER_50 && reps.substringBefore('-').toInt() < AGE_MIN_REPS) AGE_REPS else reps
        val restSec = when (phase) {
            Phase.LEARN, Phase.BUILD -> rest(slotRestSec)
            Phase.STRENGTH -> STRENGTH_REST_SEC + age.extraRestSec
            Phase.VOLUME -> VOLUME_REST_SEC + age.extraRestSec
        }
        return MainLift(reps = floored, sets = if (phase == Phase.LEARN) null else MAIN_SETS, restSec = restSec)
    }

    /** Template rest 90 becomes [mainRestSec], 60 becomes [accessoryRestSec], any other (45) itself plus the age's extra rest. */
    fun rest(slotRestSec: Int): Int = when (slotRestSec) {
        90 -> mainRestSec
        60 -> accessoryRestSec
        else -> slotRestSec + age.extraRestSec
    }

    companion object {
        private const val SIDE = "/side"
        private val MAIN_TOKENS = setOf("8-12", "10-12")
        private const val OBESE_BMI = 30.0
        private const val AGE_MIN_REPS = 10
        private const val AGE_REPS = "10-12"
        private const val MAIN_SETS = 4
        private const val STRENGTH_REST_SEC = 120
        private const val VOLUME_REST_SEC = 90

        /** Knee-heavy moves, listed last for [BuildClass.BMI_30_PLUS]. */
        val KNEE_HEAVY: List<String> = listOf("reverse_lunge", "step_up", "goblet_squat")

        fun of(profile: Profile): PlanTuning {
            val muscle = profile.goals.any { it == Goal.BUILD_MUSCLE || it == Goal.GET_STRONGER }
            val age = when {
                profile.age >= 65 -> AgeBand.FROM_65
                profile.age >= 50 -> AgeBand.FROM_50
                else -> AgeBand.UNDER_50
            }
            val weight = profile.weightKg
            val heightM = profile.heightCm / 100.0
            val bmi = if (weight != null && heightM > 0) weight / (heightM * heightM) else 0.0
            return PlanTuning(
                goal = if (muscle) GoalClass.MUSCLE else GoalClass.LEAN,
                age = age,
                build = if (bmi >= OBESE_BMI) BuildClass.BMI_30_PLUS else BuildClass.BMI_UNDER_30,
                sessionMinutes = profile.sessionMinutes,
            )
        }
    }
}
