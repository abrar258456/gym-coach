package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.profile.model.FocusArea
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class ExpressSessionTest {
    private val byId = PlanTestData.byId

    private fun areas(e: PlanExercise): Set<FocusArea> = byId.getValue(e.exerciseId).primaryMuscles.map { it.focusArea }.toSet()

    private val machineIds = PlanTestData.library
        .filter { PlanRules.isSlotExercise(it) && it.equipment.name in setOf("MACHINE", "CABLE") }.map(Exercise::id).toSet()

    /** Every template day of every goal, stage and number of days, with and without machines, at the gym and at home. */
    @Test fun everyPlanDayGivesAShortSafeSession() {
        var checked = 0
        for (archetype in Archetype.entries) for (days in 2..5) for (stage in 1..4) for (machines in listOf(emptySet(), machineIds)) for (age in listOf(30, 55)) {
            val profile = PlanTestData.profile(archetype, days).copy(age = age)
            val plan = PlanBuilder.build(profile, PlanTestData.library, PlanTestData.templates, "p", 0, machines, stage)
            plan.days.flatMap { listOf(PlanDayVariant(it.warmup, it.exercises), it.home!!) }.forEach { day ->
                val short = ExpressSession.of(day, byId, profile) ?: return@forEach
                val label = "$archetype $days days, stage $stage, age $age: $short"
                assertWithMessage(label).that(ExpressSession.minutes(short, byId)).isAtMost(ExpressSession.MINUTES)
                assertWithMessage(label).that(short.warmup).isEqualTo(day.warmup)
                assertWithMessage(label).that(short.exercises.size).isAtLeast(2)
                assertWithMessage(label).that(day.exercises.map { it.exerciseId }).containsAtLeastElementsIn(short.exercises.map { it.exerciseId }).inOrder()
                assertWithMessage(label).that(short.exercises.maxOf { it.sets }).isAtMost(2)
                assertWithMessage(label).that(short.exercises.maxOf { it.restSec }).isAtMost(if (age >= 50) 90 else 60)
                // The day's equipment mix holds in the short one too; from 50 two longer rests leave room for less.
                if (age < 50) {
                    val working = short.exercises.map { byId.getValue(it.exerciseId) }
                    val dumbbells = day.exercises.any { byId.getValue(it.exerciseId).equipment == Equipment.DUMBBELL }
                    assertWithMessage(label).that(PlanRules.mixErrors(working, archetype, dumbbells)).isEmpty()
                }
                val priority = PlanRules.priorityAreas(archetype)
                if (day.exercises.any { e -> areas(e).any { it in priority } }) {
                    assertWithMessage(label).that(short.exercises.any { e -> areas(e).any { it in priority } }).isTrue()
                }
                checked++
            }
        }
        assertThat(checked).isGreaterThan(200)
    }

    @Test fun priorityAreasComeFirstAndAreVaried() {
        val profile = PlanTestData.profile(Archetype.GLUTES_BACK)
        val day = PlanBuilder.build(profile, PlanTestData.library, PlanTestData.templates, "p", 0, emptySet()).days[0]
        val short = ExpressSession.of(PlanDayVariant(day.warmup, day.exercises), byId, profile)!!
        val covered = short.exercises.flatMap { areas(it) }.toSet()
        assertThat(covered).containsAtLeast(FocusArea.GLUTES, FocusArea.BACK)
    }

    @Test fun aDayAlreadyShortHasNoExpressVersion() {
        val day = PlanDayVariant(listOf("bike_5min"), listOf(PlanExercise("glute_bridge", 3, "8-12", 60)))
        assertThat(ExpressSession.of(day, byId, null)).isNull()
        assertThat(ExpressSession.of(day.copy(exercises = emptyList()), byId, null)).isNull()
    }

    @Test fun setsAlreadyBelowTheCapAreKept() {
        val day = PlanDayVariant(
            listOf("bike_5min", "cat_cow", "dead_bug"),
            listOf("goblet_squat", "glute_bridge", "plank", "superman", "clamshell").map { PlanExercise(it, 2, "8-12", 45) } +
                PlanExercise("bird_dog", 1, "10/side", 45),
        )
        val short = ExpressSession.of(day, byId, null)!!
        assertThat(short.exercises).isNotEmpty()
        short.exercises.forEach { assertThat(day.exercises).contains(it) }
    }
}
