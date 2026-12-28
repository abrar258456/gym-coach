package com.company.gymme.workout.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.plan.model.PlanTuning
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.Sex
import kotlin.math.floor

/**
 * A cautious first weight for an exercise never logged before, from the profile's weight, sex and age.
 * Always rounded DOWN; pure.
 */
object StartingLoad {
    /** Fractions of body weight for a male beginner; dumbbells are per hand. `back_extension` has none. */
    val FRACTIONS: Map<String, Double> = mapOf(
        "chest_press_machine" to 0.30,
        "pec_deck" to 0.20,
        "shoulder_press_machine" to 0.20,
        "lat_pulldown" to 0.35,
        "seated_row_machine" to 0.30,
        "seated_cable_row" to 0.30,
        "leg_press" to 0.70,
        "leg_extension" to 0.25,
        "seated_leg_curl" to 0.20,
        "hip_abduction_machine" to 0.30,
        "hip_adduction_machine" to 0.30,
        "glute_kickback_machine" to 0.15,
        "calf_raise_machine" to 0.40,
        "ab_crunch_machine" to 0.15,
        "cable_chest_fly" to 0.08,
        "cable_glute_kickback" to 0.05,
        "cable_biceps_curl" to 0.10,
        "dumbbell_bench_press" to 0.10,
        "incline_dumbbell_press" to 0.09,
        "seated_dumbbell_shoulder_press" to 0.07,
        "dumbbell_lateral_raise" to 0.03,
        "one_arm_dumbbell_row" to 0.12,
        "goblet_squat" to 0.12,
        "dumbbell_romanian_deadlift" to 0.10,
        "dumbbell_hip_thrust" to 0.15,
        "dumbbell_curl" to 0.05,
        "overhead_dumbbell_triceps_extension" to 0.06,
        "reverse_lunge" to 0.05,
        "step_up" to 0.05,
        "cable_lateral_raise" to 0.03,
        "face_pull" to 0.10,
        "cable_pull_through" to 0.15,
        "triceps_pushdown" to 0.12,
        "pallof_press" to 0.06,
    )

    private val UPPER_BODY = setOf(
        Muscle.CHEST, Muscle.SHOULDERS, Muscle.UPPER_BACK, Muscle.LATS, Muscle.BICEPS, Muscle.TRICEPS,
    )
    private const val FEMALE_UPPER = 0.6
    private const val FEMALE_OTHER = 0.8
    private const val LEARNING_FACTOR = 0.8
    private const val MACHINE_FLOOR_KG = 5.0
    private const val DUMBBELL_FLOOR_KG = 2.0

    /** Body weight counts up to the weight at this BMI: fat mass does not lift. */
    private const val LOAD_BMI_CAP = 27.0

    // Guards against 24.999999… rounding down a whole step.
    private const val EPSILON = 1e-9

    /** The lightest load suggested for [e]: 2 kg dumbbells, 5 kg on machines and cables. */
    fun minimumKg(e: Exercise): Double = if (e.equipment == Equipment.DUMBBELL) DUMBBELL_FLOOR_KG else MACHINE_FLOOR_KG

    /**
     * Null when the weight is unknown, the exercise has no weight, the id has no fraction, or it is a
     * dumbbell move without confirmed dumbbells (body-weight mode included): nothing is assumed.
     */
    fun suggest(e: Exercise, profile: Profile, learningPhase: Boolean): Double? {
        val weight = profile.weightKg ?: return null
        if (!WorkoutDefaults.hasWeight(e)) return null
        val fraction = FRACTIONS[e.id] ?: return null
        val dumbbell = e.equipment == Equipment.DUMBBELL
        val rackMax = profile.availableEquipment?.dumbbellsMaxKg
        if (dumbbell && rackMax == null) return null

        val sex = when {
            profile.sex != Sex.FEMALE -> 1.0
            e.primaryMuscles.isNotEmpty() && e.primaryMuscles.all { it in UPPER_BODY } -> FEMALE_UPPER
            else -> FEMALE_OTHER
        }
        val age = PlanTuning.of(profile).age.loadFactor
        val learning = if (learningPhase) LEARNING_FACTOR else 1.0
        val heightM = profile.heightCm / 100.0
        val counted = if (heightM > 0) minOf(weight, LOAD_BMI_CAP * heightM * heightM) else weight
        val raw = counted * fraction * sex * age * learning

        val step = WorkoutDefaults.weightStep(e)
        val load = maxOf(floor(raw / step + EPSILON) * step, minimumKg(e))
        return if (dumbbell && rackMax != null) minOf(load, rackMax.toDouble()) else load
    }
}
