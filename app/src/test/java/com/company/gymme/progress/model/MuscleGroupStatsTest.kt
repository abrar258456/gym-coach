package com.company.gymme.progress.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.testing.repoFile
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutSession
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test

class MuscleGroupStatsTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 11, 11)
    private val library: Map<String, Exercise> by lazy {
        ExerciseLibraryJson.parse(repoFile("library/exercises.json").readText()).exercises.associateBy { it.id }
    }

    private var counter = 0

    private fun ms(date: LocalDate) = date.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

    private fun sets(sessionId: String, ex: String, n: Int, slot: Int = 1, effort: Effort = Effort.GOOD) =
        List(n) { LoggedSet("s${counter++}", sessionId, ex, slot, it + 1, 20.0, 10, null, effort, 1L) }

    private fun session(id: String, date: LocalDate, sets: List<LoggedSet>, entries: List<SessionExercise> = emptyList()) =
        WorkoutSession(id, "u", null, ms(date), ms(date) + 1_800_000L, 1L, entries, sets)

    private fun counts(sessions: List<WorkoutSession>, period: GroupPeriod = GroupPeriod.DAYS_30) =
        MuscleGroupStats.counts(sessions, library, period, today, zone)

    private fun chest(id: String, date: LocalDate, n: Int = 1) = session(id, date, sets(id, "chest_press_machine", n))

    private val order = listOf(
        FocusArea.CHEST, FocusArea.SHOULDERS, FocusArea.ARMS, FocusArea.CORE,
        FocusArea.LEGS, FocusArea.GLUTES, FocusArea.BACK,
    )

    @Test
    fun countsFollowRadarOrderAndCountEachGroupOnce() {
        val entries = listOf(
            SessionExercise(0, 0, "glute_bridge", false, targetSets = 1),
            SessionExercise(1, 1, "chest_press_machine", false, targetSets = 3, restSec = 90),
        )
        val id = "a"
        val all = sets(id, "chest_press_machine", 3) + sets(id, "lat_pulldown", 4, slot = 2) +
            sets(id, "leg_press", 3, slot = 3) + sets(id, "plank", 2, slot = 4) +
            sets(id, "dumbbell_curl", 1, slot = 5, effort = Effort.PAIN) + sets(id, "glute_bridge", 1, slot = 0)
        val result = counts(listOf(session(id, LocalDate.of(2026, 11, 9), all, entries)))
        assertThat(MuscleGroupStats.RADAR_ORDER).containsExactlyElementsIn(order).inOrder()
        assertThat(result.map { it.area }).containsExactlyElementsIn(order).inOrder()
        assertThat(result.map { it.sets }).containsExactly(3, 0, 0, 2, 3, 3, 4).inOrder()
    }

    @Test
    fun previousWindowIsCountedSeparately() {
        val result = counts(listOf(chest("a", LocalDate.of(2026, 11, 9), 3), chest("b", LocalDate.of(2026, 10, 10), 2)))
        val c = result.first { it.area == FocusArea.CHEST }
        assertThat(c.sets).isEqualTo(3)
        assertThat(c.previous).isEqualTo(2)
    }

    @Test
    fun windowEdges() {
        val result = counts(
            listOf(
                chest("in", today.minusDays(29)),
                chest("p1", today.minusDays(30)),
                chest("p2", today.minusDays(59)),
                chest("out", today.minusDays(60)),
            ),
        ).first { it.area == FocusArea.CHEST }
        assertThat(result.sets).isEqualTo(1)
        assertThat(result.previous).isEqualTo(2)
    }

    @Test
    fun ninetyDaysAndAllTime() {
        val sessions = listOf(chest("a", today.minusDays(89)), chest("b", today.minusDays(90)), chest("c", today.minusDays(400)))
        val d90 = counts(sessions, GroupPeriod.DAYS_90)
        assertThat(d90.first().sets).isEqualTo(1)
        assertThat(d90.first().previous).isEqualTo(1)
        val all = counts(sessions, GroupPeriod.ALL)
        assertThat(all.first().sets).isEqualTo(3)
        assertThat(all.map { it.previous }.toSet()).containsExactly(null)
    }

    @Test
    fun exercisesOfListsWorkingExercisesWithFirstAndLatestPoint() {
        val a = chest("a", today.minusDays(5), 2)
        val b = chest("b", today.minusDays(1), 1)
        val pain = session("p", today.minusDays(2), sets("p", "dumbbell_bench_press", 2, effort = Effort.PAIN))
        val sessions = listOf(a, b, pain)
        val lifts = ProgressStats.summarize(sessions, library, 3, today, zone).lifts
        val rows = MuscleGroupStats.exercisesOf(FocusArea.CHEST, sessions, library, lifts, GroupPeriod.DAYS_30, today, zone)
        val row = rows.single()
        assertThat(row.exerciseId).isEqualTo("chest_press_machine")
        assertThat(row.sets).isEqualTo(3)
        assertThat(row.first.sessionId).isEqualTo("a")
        assertThat(row.latest.sessionId).isEqualTo("b")
        assertThat(row.measure).isEqualTo(LiftMeasure.WEIGHT)
    }

    @Test
    fun exercisesOfLeavesOutExercisesWithoutPointsInTheWindow() {
        val sessions = listOf(chest("old", today.minusDays(100)))
        val lifts = ProgressStats.summarize(sessions, library, 3, today, zone).lifts
        assertThat(MuscleGroupStats.exercisesOf(FocusArea.CHEST, sessions, library, lifts, GroupPeriod.DAYS_30, today, zone)).isEmpty()
        assertThat(MuscleGroupStats.exercisesOf(FocusArea.CHEST, sessions, library, lifts, GroupPeriod.ALL, today, zone)).hasSize(1)
    }

    @Test
    fun scaleMaxRoundsUpToMultipleOfFour() {
        assertThat(MuscleGroupStats.scaleMax(0)).isEqualTo(4)
        assertThat(MuscleGroupStats.scaleMax(4)).isEqualTo(4)
        assertThat(MuscleGroupStats.scaleMax(5)).isEqualTo(8)
        assertThat(MuscleGroupStats.scaleMax(24)).isEqualTo(24)
        assertThat(MuscleGroupStats.scaleMax(25)).isEqualTo(28)
    }
}
