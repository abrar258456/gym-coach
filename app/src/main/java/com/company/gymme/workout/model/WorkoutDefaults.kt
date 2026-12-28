package com.company.gymme.workout.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Measure

object WorkoutDefaults {
    val WEIGHT_RANGE = 0.0..300.0
    val REPS_RANGE = 1..100
    val DURATION_RANGE = 5..3600
    val PAST_DURATION_MIN = 5..300
    const val PAST_DEFAULT_MIN = 45
    const val REST_EXTEND_SEC = 30
    const val RECENT_LIMIT = 5
    const val SWAP_LIMIT = 5

    private const val DEFAULT_REPS = 10
    private const val DEFAULT_DURATION_SEC = 30
    private const val DEFAULT_WARMUP_SEC = 300

    /**
     * Warm-up cardio and the finisher walk: one timed set, no weight, no rest after it, never progressed and
     * never a working exercise in the stats.
     */
    fun isCardio(e: Exercise): Boolean = e.warmupOnly || e.finisherOnly

    fun hasWeight(e: Exercise): Boolean = !isCardio(e) && when (e.equipment) {
        Equipment.MACHINE, Equipment.CABLE, Equipment.DUMBBELL -> true
        Equipment.MAT, Equipment.BODYWEIGHT -> false
    }

    fun isDuration(e: Exercise): Boolean =
        e.measure == Measure.DURATION_SEC || e.measure == Measure.DURATION_PER_SIDE_SEC

    fun weightStep(e: Exercise): Double = if (e.equipment == Equipment.DUMBBELL) 1.0 else 2.5

    fun durationStep(e: Exercise): Int = if (isCardio(e)) 30 else 5

    fun restSec(e: Exercise): Int? = when {
        isCardio(e) -> null
        e.equipment == Equipment.MAT || e.equipment == Equipment.BODYWEIGHT -> 45
        else -> 90
    }

    /**
     * Whether [slot] is a warm-up move of a planned session ([entries] by sortOrder): an entry with a target
     * placed before the first working exercise, the first entry with a rest time. Plan exercises always
     * carry their rest and warm-up moves never do, so a swap inside the warm-up (it inherits the target)
     * still counts; exercises without a target (free workouts, added ones) never do.
     */
    fun isWarmup(entries: List<SessionExercise>, slot: Int): Boolean {
        val working = entries.indexOfFirst { it.restSec != null }.takeIf { it >= 0 } ?: entries.size
        return entries.take(working).any { it.slot == slot && it.targetSets != null }
    }

    fun defaultInput(e: Exercise): SetInput = when {
        !isDuration(e) -> SetInput(null, DEFAULT_REPS, null)
        isCardio(e) -> SetInput(null, null, DEFAULT_WARMUP_SEC)
        else -> SetInput(null, null, DEFAULT_DURATION_SEC)
    }

    fun isValid(e: Exercise, input: SetInput): Boolean {
        val weightOk = if (hasWeight(e)) input.weightKg?.let { it in WEIGHT_RANGE } == true else input.weightKg == null
        val amountOk = if (isDuration(e)) {
            input.reps == null && input.durationSec?.let { it in DURATION_RANGE } == true
        } else {
            input.durationSec == null && input.reps?.let { it in REPS_RANGE } == true
        }
        return weightOk && amountOk
    }
}
