package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.profile.model.Profile

/** A plan day cut down to about [MINUTES] minutes, for today only; the plan never changes. */
object ExpressSession {
    const val MINUTES = 20
    private const val MAX_SETS = 2
    private const val MAX_REST_SEC = 60
    private const val MAX_CHOICES = 12

    /**
     * The short version of [day]: its whole warm-up, then the exercises that fit with at most [MAX_SETS] sets and a
     * short rest (longer from age 50, as in the plan), in the day's order. Among the choices that fit, the best one
     * trains a priority area, then breaks the fewest equipment-mix rules ([PlanRules.mixErrors]), then trains the
     * most priority areas, then the most areas, then has the most exercises, then the day's first ones. Null when [day] already fits in [MINUTES]
     * or has no exercise.
     */
    fun of(day: PlanDayVariant, library: Map<String, Exercise>, profile: Profile?): PlanDayVariant? {
        if (day.exercises.isEmpty() || minutes(day, library) <= MINUTES) return null
        val archetype = PlanRules.archetypeFor(profile?.focusAreas.orEmpty())
        val priority = PlanRules.priorityAreas(archetype)
        val maxRest = MAX_REST_SEC + (profile?.let { PlanTuning.of(it).age.extraRestSec } ?: 0)
        val short = day.exercises.take(MAX_CHOICES)
            .map { it.copy(sets = minOf(it.sets, MAX_SETS), restSec = minOf(it.restSec, maxRest)) }
        fun exercises(items: List<PlanExercise>) = items.mapNotNull { library[it.exerciseId] }
        fun areas(items: List<PlanExercise>) =
            exercises(items).flatMapTo(mutableSetOf()) { e -> e.primaryMuscles.map { it.focusArea } }
        // A day without a dumbbell exercise cannot give one.
        val hasDumbbells = exercises(day.exercises).any { it.equipment == Equipment.DUMBBELL }

        // Every choice of exercises; a day has few of them.
        val choices = (1 until (1 shl short.size)).map { bits -> short.filterIndexed { i, _ -> bits shr i and 1 == 1 } }
        // One exercise is always allowed: a session is never only a warm-up.
        val fitting = choices.filter { it.size == 1 || minutes(PlanDayVariant(day.warmup, it), library) <= MINUTES }
        val best = fitting.maxWith(
            compareBy<List<PlanExercise>> { items -> areas(items).any { it in priority } }
                .thenBy { -PlanRules.mixErrors(exercises(it), archetype, hasDumbbells).size }
                .thenBy { items -> areas(items).count { it in priority } }
                .thenBy { areas(it).size }
                .thenBy { it.size }
                .thenBy { items -> -items.sumOf { short.indexOf(it) } },
        )
        return PlanDayVariant(day.warmup, best)
    }

    /** About how long [day] takes, as [PlanEstimate.minutes]. */
    fun minutes(day: PlanDayVariant, library: Map<String, Exercise>): Int =
        PlanEstimate.minutes(PlanDay(name = "", warmup = day.warmup, exercises = day.exercises), library)
}
