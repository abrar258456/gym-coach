package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile

/**
 * The home version of a plan's days, for starting a session at home or showing it. Never
 * stored: a plan without home variants is never changed by this.
 */
object HomeDays {
    /** The warm-up cardio at home. */
    const val HOME_CARDIO = "march_in_place_5min"

    /** Floor moves for a home day that would otherwise be empty, in this order. */
    private val FLOOR_FALLBACK = listOf("glute_bridge", "dead_bug", "bird_dog", "superman")
    private const val FALLBACK_SETS = 3
    private const val FALLBACK_REPS = "8-12"
    private const val FALLBACK_REST_SEC = 60

    /**
     * Each day's home version: the stored [PlanDay.home]; when it is null (plans made before home variants), the
     * builder's home variant for that day index with [profile]'s home equipment; when the builder cannot serve
     * [profile], the gym day without what home lacks and with [HOME_CARDIO] as warm-up cardio. Never a
     * MACHINE/CABLE exercise and never an empty day.
     */
    fun of(plan: Plan, profile: Profile, library: List<Exercise>, templates: TemplatesFile): List<PlanDayVariant> {
        if (plan.days.all { it.home != null }) return plan.days.map { it.home!! }
        val built = try {
            PlanBuilder.homeVariants(profile, library, templates, plan.stage)
        } catch (_: IllegalStateException) {
            // No template for this profile (no template for its archetype): filter the gym days instead.
            emptyList()
        }
        val byId = library.associateBy { it.id }
        return plan.days.mapIndexed { i, day ->
            day.home ?: built.getOrNull(i)?.takeIf { it.exercises.isNotEmpty() } ?: filtered(day, profile, byId)
        }
    }

    private fun filtered(day: PlanDay, profile: Profile, byId: Map<String, Exercise>): PlanDayVariant {
        fun suits(id: String) = byId[id]?.let { PlanRules.suits(it, profile, emptySet(), Place.HOME) } == true
        val activation = day.warmup.filter { id -> byId[id]?.warmupOnly == false && suits(id) }
        val exercises = day.exercises.filter { suits(it.exerciseId) }.ifEmpty {
            FLOOR_FALLBACK.filter(::suits).map { id ->
                PlanExercise(id, FALLBACK_SETS, RepsTokens.forMeasure(FALLBACK_REPS, byId.getValue(id).measure), FALLBACK_REST_SEC)
            }
        }
        return PlanDayVariant(warmup = listOf(HOME_CARDIO) + activation, exercises = exercises)
    }
}
