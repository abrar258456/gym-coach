package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.samplePlan
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.Test

class PlanEstimateTest {
    private val library: Map<String, Exercise> by lazy {
        ExerciseLibraryJson.parse(repoFile("library/exercises.json").readText()).exercises.associateBy { it.id }
    }
    private val dayA = samplePlan().days[0]
    private val dayB = samplePlan().days[1]

    private fun day(vararg exercises: PlanExercise) = PlanDay("Full body A", emptyList(), exercises.toList())

    @Test fun setCountAddsTheWorkingSets() {
        assertThat(PlanEstimate.setCount(dayA)).isEqualTo(3)
    }

    @Test fun minutesOfDayA() {
        // Warm-up 5 + 1 min, clamshell 3 × (60 + 45) s + 60 s = 12.25 min → 10.
        assertThat(PlanEstimate.minutes(dayA, library)).isEqualTo(10)
    }

    @Test fun minutesOfDayB() {
        // Warm-up 5 min, glute bridge 3 × (40 + 90) s + 60 s = 12.5 min → 15.
        assertThat(PlanEstimate.minutes(dayB, library)).isEqualTo(15)
    }

    @Test fun unknownIdsGiveAtLeastFiveMinutes() {
        val unknown = PlanDay("Full body A", listOf("nope"), listOf(PlanExercise("ghost", 1, "8-12", 0)))
        assertThat(PlanEstimate.minutes(unknown, library)).isEqualTo(5)
    }

    @Test fun theFinisherWalkIsCountedApart() {
        val walk = PlanExercise("incline_treadmill_walk", 1, "20min", 0)
        assertThat(PlanEstimate.minutes(dayA.copy(finisher = walk), library)).isEqualTo(PlanEstimate.minutes(dayA, library))
        assertThat(PlanEstimate.finisherMinutes(dayA.copy(finisher = walk))).isEqualTo(20)
        assertThat(PlanEstimate.finisherMinutes(dayA)).isNull()
    }

    @Test fun focusAreasCountAnAreaOncePerExercise() {
        // Hip abductors and glutes are the same area.
        assertThat(PlanEstimate.focusAreas(dayA, library)).containsExactly(FocusArea.GLUTES)
    }

    @Test fun focusAreasSortBySets() {
        val d = day(
            PlanExercise("chest_press_machine", 3, "8-12", 90),
            PlanExercise("lat_pulldown", 4, "8-12", 90),
            PlanExercise("plank", 2, "20-30s", 45),
        )
        assertThat(PlanEstimate.focusAreas(d, library))
            .containsExactly(FocusArea.BACK, FocusArea.CHEST, FocusArea.CORE).inOrder()
    }

    @Test fun focusAreasWithEqualSetsFollowEnumOrder() {
        val d = day(
            PlanExercise("plank", 3, "20-30s", 45),
            PlanExercise("lat_pulldown", 3, "8-12", 90),
            PlanExercise("chest_press_machine", 3, "8-12", 90),
        )
        assertThat(PlanEstimate.focusAreas(d, library))
            .containsExactly(FocusArea.CHEST, FocusArea.BACK, FocusArea.CORE).inOrder()
    }

    @Test fun focusAreasTruncateToMax() {
        val d = day(
            PlanExercise("chest_press_machine", 3, "8-12", 90),
            PlanExercise("lat_pulldown", 4, "8-12", 90),
            PlanExercise("plank", 2, "20-30s", 45),
        )
        assertThat(PlanEstimate.focusAreas(d, library, max = 2)).containsExactly(FocusArea.BACK, FocusArea.CHEST).inOrder()
    }

    @Test fun musclesArePrimaryOnlyAndSkipUnknownExercises() {
        val d = day(
            PlanExercise("chest_press_machine", 3, "8-12", 90),
            PlanExercise("goblet_squat", 3, "8-12", 90),
            PlanExercise("gone", 3, "8-12", 90),
        )
        assertThat(PlanEstimate.muscles(d, library)).containsExactly(Muscle.CHEST, Muscle.QUADS, Muscle.GLUTES)
    }

    @Test fun blockWeek() {
        val start = LocalDate.of(2026, 10, 26)
        val end = LocalDate.of(2026, 11, 22)
        assertThat(PlanEstimate.blockWeek(start, end, start)).isEqualTo(1 to 4)
        assertThat(PlanEstimate.blockWeek(start, end, LocalDate.of(2026, 11, 11))).isEqualTo(3 to 4)
        assertThat(PlanEstimate.blockWeek(start, end, LocalDate.of(2026, 12, 25))).isEqualTo(4 to 4)
    }

    @Test fun blockWeekNull() {
        val start = LocalDate.of(2026, 10, 26)
        val end = LocalDate.of(2026, 11, 22)
        assertThat(PlanEstimate.blockWeek(null, end, start)).isNull()
        assertThat(PlanEstimate.blockWeek(start, null, start)).isNull()
        assertThat(PlanEstimate.blockWeek(start, end, start.minusDays(1))).isNull()
    }
}
