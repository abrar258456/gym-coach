package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Measure
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.profile.model.FocusArea
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/** Pure estimates of a plan day (duration, sets, muscle groups) and of the week of a block. */
object PlanEstimate {
    private const val WARMUP_CARDIO_MIN = 5.0
    private const val WARMUP_MOVE_MIN = 1.0
    private const val WORK_SEC = 40
    private const val WORK_SIDES_OR_TIMED_SEC = 60
    private const val MOVE_AROUND_SEC = 60

    fun setCount(day: PlanDay): Int = day.exercises.sumOf { it.sets }

    /**
     * About how long [day] takes: 5 min per warm-up cardio item and 1 min per other warm-up item, then per
     * working set its work (40 s, or 60 s for per-side and timed moves) plus its rest, plus 1 min per exercise;
     * rounded to the nearest 5 min, at least 5. The finisher walk is not counted ([finisherMinutes]).
     */
    fun minutes(day: PlanDay, library: Map<String, Exercise>): Int {
        val warmup = day.warmup.sumOf { if (library[it]?.warmupOnly == true) WARMUP_CARDIO_MIN else WARMUP_MOVE_MIN }
        val workSec = day.exercises.sumOf { item ->
            item.sets * (work(library[item.exerciseId]) + item.restSec) + MOVE_AROUND_SEC
        }
        val total = warmup + workSec / 60.0
        return (floor(total / 5 + 0.5).toInt() * 5).coerceAtLeast(5)
    }

    /** Minutes of [day]'s finisher walk, shown apart from [minutes] ("+ 15 min walk"); null without one. */
    fun finisherMinutes(day: PlanDay): Int? = finisherMinutes(day.finisher)

    /** Minutes of a [finisher] walk; null without one. */
    fun finisherMinutes(finisher: PlanExercise?): Int? =
        (finisher?.let { RepsTokens.parse(it.reps) } as? RepsToken.Minutes)?.n

    /** The [max] focus areas with the most working sets among the primary muscles (ties: enum order). */
    fun focusAreas(day: PlanDay, library: Map<String, Exercise>, max: Int = 3): List<FocusArea> {
        val sets = mutableMapOf<FocusArea, Int>()
        day.exercises.forEach { item ->
            val areas = library[item.exerciseId]?.primaryMuscles.orEmpty().map { it.focusArea }.distinct()
            areas.forEach { sets[it] = (sets[it] ?: 0) + item.sets }
        }
        return sets.entries
            .sortedWith(compareByDescending<Map.Entry<FocusArea, Int>> { it.value }.thenBy { it.key.ordinal })
            .take(max)
            .map { it.key }
    }

    /** The primary muscles of [day]'s working exercises, for its body map; unknown exercises are skipped. */
    fun muscles(day: PlanDay, library: Map<String, Exercise>): Set<Muscle> =
        day.exercises.flatMapTo(mutableSetOf()) { library[it.exerciseId]?.primaryMuscles.orEmpty() }

    /** (week, weeks) of the block running from [start] to [end] on [today]; null without dates or before start. */
    fun blockWeek(start: LocalDate?, end: LocalDate?, today: LocalDate): Pair<Int, Int>? {
        if (start == null || end == null || today < start) return null
        val weeks = maxOf(1, ((ChronoUnit.DAYS.between(start, end) + 1) / 7).toInt())
        val week = (ChronoUnit.DAYS.between(start, today) / 7 + 1).toInt().coerceIn(1, weeks)
        return week to weeks
    }

    private fun work(exercise: Exercise?): Int = when (exercise?.measure) {
        Measure.REPS_PER_SIDE, Measure.DURATION_SEC, Measure.DURATION_PER_SIDE_SEC -> WORK_SIDES_OR_TIMED_SEC
        else -> WORK_SEC
    }
}
