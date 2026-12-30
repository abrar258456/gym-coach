package com.company.gymme.progress.model

import com.company.gymme.data.body.BodyMeasure
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.testing.repoFile
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.WorkoutSession
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class MonthRecapTest {
    private val zone = ZoneId.of("UTC")
    private val december = YearMonth.of(2026, 12)
    private val library by lazy {
        ExerciseLibraryJson.parse(repoFile("library/exercises.json").readText()).exercises.associateBy { it.id }
    }

    private fun session(id: String, date: LocalDate, exercise: String, sets: Int, kg: Double, open: Boolean = false): WorkoutSession {
        val start = date.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val logged = List(sets) { LoggedSet("$id$it", id, exercise, 1, it + 1, kg, 10, null, Effort.GOOD, start) }
        return WorkoutSession(id, "u", null, start, if (open) null else start + 1_800_000L, start, emptyList(), logged)
    }

    private fun recap(sessions: List<WorkoutSession>, metrics: List<BodyMetric> = emptyList(), month: YearMonth = december) =
        MonthRecap.of(sessions, library, metrics, month, zone)

    @Test fun countsOnlyFinishedSessionsOfTheMonth() {
        val recap = recap(
            listOf(
                session("nov", LocalDate.of(2026, 11, 30), "chest_press_machine", 3, 20.0),
                session("a", LocalDate.of(2026, 12, 1), "chest_press_machine", 3, 22.5),
                session("b", LocalDate.of(2026, 12, 31), "lat_pulldown", 4, 20.0),
                session("open", LocalDate.of(2026, 12, 5), "leg_press", 3, 20.0, open = true),
                session("jan", LocalDate.of(2027, 1, 1), "chest_press_machine", 3, 25.0),
            ),
        )
        assertThat(recap.sessions).isEqualTo(2)
        assertThat(recap.previousSessions).isEqualTo(1)
        assertThat(recap.minutes).isEqualTo(60)
        assertThat(recap.sets).isEqualTo(7)
        // 22.5 beats November's 20; January's 25 belongs to January.
        assertThat(recap.records).isEqualTo(1)
        assertThat(recap.topAreas).containsExactly(FocusArea.BACK, FocusArea.CHEST).inOrder()
    }

    @Test fun bodyChangeAgainstTheValueBeforeTheMonth() {
        fun m(day: LocalDate, weight: Double?, waist: Int?, thigh: Int? = null) = BodyMetric(day, weight, waist, thigh)
        val recap = recap(
            emptyList(),
            listOf(
                m(LocalDate.of(2026, 11, 1), 75.0, null),
                m(LocalDate.of(2026, 11, 29), 74.0, null),
                m(LocalDate.of(2026, 12, 6), 73.8, 90, 55),
                m(LocalDate.of(2026, 12, 27), 73.1, 88),
                m(LocalDate.of(2027, 1, 3), 70.0, 80, 50),
            ),
        )
        // Waist: no value before December, so its first one. Thigh: a single value says nothing.
        assertThat(recap.bodyChanges).containsExactly(BodyMeasure.WEIGHT, -0.9, BodyMeasure.WAIST, -2.0)
    }

    @Test fun emptyMonth() {
        val recap = recap(emptyList())
        assertThat(recap.sessions).isEqualTo(0)
        assertThat(recap.topAreas).isEmpty()
        assertThat(recap.bodyChanges).isEmpty()
    }
}
