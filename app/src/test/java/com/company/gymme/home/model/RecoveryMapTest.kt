package com.company.gymme.home.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.testing.repoFile
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutSession
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test

class RecoveryMapTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 29)
    private val library: Map<String, Exercise> by lazy {
        ExerciseLibraryJson.parse(repoFile("library/exercises.json").readText()).exercises.associateBy { it.id }
    }
    private var counter = 0

    private fun ms(date: LocalDate) = date.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

    /** [n] sets of [exercise], [daysAgo] days before today. */
    private fun session(
        daysAgo: Long,
        n: Int,
        exercise: String = "chest_press_machine",
        effort: Effort = Effort.GOOD,
        finished: Boolean = true,
        entries: List<SessionExercise> = emptyList(),
    ): WorkoutSession {
        val id = "s${counter++}"
        val start = ms(today.minusDays(daysAgo))
        val sets = List(n) { LoggedSet("${id}_$it", id, exercise, 0, it + 1, 20.0, 10, null, effort, 1L) }
        return WorkoutSession(id, "u", null, start, if (finished) start + 1_800_000L else null, 1L, entries, sets)
    }

    private fun map(vararg sessions: WorkoutSession) = RecoveryMap.of(sessions.toList(), library, today, zone)

    private fun chest(vararg sessions: WorkoutSession) = map(*sessions).loads.getValue(Muscle.CHEST)

    @Test fun nothingLoggedIsAllRest() {
        val map = map()
        assertThat(map.isEmpty).isTrue()
        assertThat(map.loads.keys).containsExactlyElementsIn(Muscle.entries)
        assertThat(map.recovering).isEmpty()
        assertThat(RecoveryMap()).isEqualTo(map)
    }

    @Test fun levelsFollowTheLoad() {
        assertThat(chest(session(0, 1))).isEqualTo(MuscleLoad.LOW)
        assertThat(chest(session(0, 2))).isEqualTo(MuscleLoad.LOW)
        assertThat(chest(session(0, 3))).isEqualTo(MuscleLoad.MEDIUM)
        assertThat(chest(session(1, 5))).isEqualTo(MuscleLoad.MEDIUM)
        assertThat(chest(session(1, 6))).isEqualTo(MuscleLoad.HIGH)
    }

    @Test fun olderSessionsCountLess() {
        assertThat(chest(session(2, 4))).isEqualTo(MuscleLoad.LOW) // 2.4
        assertThat(chest(session(3, 5))).isEqualTo(MuscleLoad.MEDIUM) // 3.0
        assertThat(chest(session(4, 9))).isEqualTo(MuscleLoad.LOW) // 2.7
        assertThat(chest(session(6, 10))).isEqualTo(MuscleLoad.MEDIUM) // 3.0
        assertThat(chest(session(6, 10), session(2, 5))).isEqualTo(MuscleLoad.HIGH) // 3.0 + 3.0
    }

    @Test fun theWindowIsTheLastSevenDays() {
        assertThat(chest(session(6, 1))).isEqualTo(MuscleLoad.LOW)
        assertThat(map(session(7, 10)).isEmpty).isTrue()
        assertThat(map(session(-1, 10)).isEmpty).isTrue()
    }

    @Test fun secondaryMusclesCountHalf() {
        val press = library.getValue("chest_press_machine")
        val secondary = press.secondaryMuscles.first()
        assertThat(map(session(0, 5)).loads[secondary]).isEqualTo(MuscleLoad.LOW) // 2.5
        assertThat(map(session(0, 6)).loads[secondary]).isEqualTo(MuscleLoad.MEDIUM) // 3.0
        assertThat(map(session(0, 6)).recovering).containsExactlyElementsIn(press.primaryMuscles)
    }

    /** Two sets is a whole exercise in the learning week. */
    @Test fun recoveringNeedsTwoSetsTodayOrYesterday() {
        assertThat(map(session(1, 1)).recovering).isEmpty()
        assertThat(map(session(1, 2)).recovering).containsExactly(Muscle.CHEST)
        assertThat(map(session(0, 1), session(1, 1)).recovering).containsExactly(Muscle.CHEST)
        assertThat(map(session(2, 9)).recovering).isEmpty()
    }

    @Test fun aSmallRecentSessionIsNotRested() {
        assertThat(map(session(0, 1)).workedRecently).isTrue()
        assertThat(map(session(1, 1)).workedRecently).isTrue()
        assertThat(map(session(2, 9)).workedRecently).isFalse()
        assertThat(map().workedRecently).isFalse()
    }

    /** 23:30 UTC on the 27th is already the 28th, yesterday, in Tunis. */
    @Test fun daysFollowTheUsersZone() {
        val late = LocalDate.of(2026, 12, 27).atTime(23, 30).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val sessions = listOf(session(0, 3).copy(startedAt = late, finishedAt = late + 1_000L))
        assertThat(RecoveryMap.of(sessions, library, today, ZoneId.of("Africa/Tunis")).recovering).containsExactly(Muscle.CHEST)
        assertThat(RecoveryMap.of(sessions, library, today, ZoneId.of("UTC")).recovering).isEmpty()
    }

    @Test fun onlyWorkingSetsOfFinishedSessionsCount() {
        assertThat(map(session(0, 6, effort = Effort.PAIN)).isEmpty).isTrue()
        assertThat(map(session(0, 6, finished = false)).isEmpty).isTrue()
        assertThat(map(session(0, 1, exercise = "bike_5min")).isEmpty).isTrue()
        assertThat(map(session(0, 6, exercise = "gone")).isEmpty).isTrue()
    }
}
