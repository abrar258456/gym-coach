package com.company.gymme.progress.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.testing.repoFile
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutSession
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test

class SessionStatsTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 11, 11)
    private val library: Map<String, Exercise> by lazy {
        ExerciseLibraryJson.parse(repoFile("library/exercises.json").readText()).exercises.associateBy { it.id }
    }

    private var counter = 0

    private fun ms(date: LocalDate, hour: Int = 10, minute: Int = 0) =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun set(sessionId: String, ex: String, w: Double?, reps: Int?, effort: Effort = Effort.GOOD, slot: Int = 1) =
        LoggedSet("s${counter++}", sessionId, ex, slot, 1, w, reps, null, effort, 1L)

    private fun session(
        id: String,
        date: LocalDate,
        sets: List<LoggedSet> = emptyList(),
        finished: Boolean = true,
        manual: Boolean = false,
        entries: List<SessionExercise> = emptyList(),
        planDayId: String? = null,
        minutes: Int = 30,
    ) = WorkoutSession(
        id, "u", planDayId, ms(date), if (finished) ms(date) + minutes * 60_000L else null, 1L, entries, sets,
        manualFinishAt = if (manual) ms(date) + minutes * 60_000L else null,
    )

    private fun d(month: Int, day: Int) = LocalDate.of(2026, month, day)

    private fun lifts(sessions: List<WorkoutSession>) = ProgressStats.summarize(sessions, library, 3, today, zone).lifts

    @Test
    fun planDayIndexParsesTextAfterLastHash() {
        assertThat(SessionStats.planDayIndex("p1#2")).isEqualTo(2)
        assertThat(SessionStats.planDayIndex("a#b#0")).isEqualTo(0)
        assertThat(SessionStats.planDayIndex(null)).isNull()
        assertThat(SessionStats.planDayIndex("p1")).isNull()
        assertThat(SessionStats.planDayIndex("p1#x")).isNull()
        assertThat(SessionStats.planDayIndex("p1#-1")).isNull()
    }

    @Test
    fun recapsDropUnfinishedAndOrderNewestFirst() {
        val entries = listOf(
            SessionExercise(1, 0, "chest_press_machine", false),
            SessionExercise(2, 1, "lat_pulldown", false),
        )
        val old = session("old", d(11, 2), listOf(set("old", "chest_press_machine", 20.0, 10)))
        val recent = session(
            "recent", d(11, 9),
            listOf(
                set("recent", "chest_press_machine", 20.0, 10),
                set("recent", "chest_press_machine", 20.0, 10),
                set("recent", "lat_pulldown", 30.0, 10, slot = 2),
            ),
            entries = entries, planDayId = "p1#2", minutes = 47,
        )
        val hand = session("hand", d(11, 5), manual = true)
        val open = session("open", d(11, 10), finished = false)
        val recaps = SessionStats.recaps(listOf(old, open, recent, hand), lifts(listOf(old, recent, hand)))
        assertThat(recaps.map { it.id }).containsExactly("recent", "hand", "old").inOrder()
        val r = recaps.first()
        assertThat(r.minutes).isEqualTo(47)
        assertThat(r.planDayIndex).isEqualTo(2)
        assertThat(r.manual).isFalse()
        assertThat(r.exercises).isEqualTo(2)
        assertThat(r.sets).isEqualTo(3)
        assertThat(recaps[1].manual).isTrue()
        assertThat(recaps[1].planDayIndex).isNull()
    }

    @Test
    fun recapsCountOnlyExercisesWithASet() {
        val entries = listOf(
            SessionExercise(1, 0, "chest_press_machine", false),
            // Replaced for today (machine busy) and never logged.
            SessionExercise(2, 1, "lat_pulldown", false),
        )
        val s = session("s", d(11, 9), listOf(set("s", "chest_press_machine", 20.0, 10)), entries = entries)
        val recap = SessionStats.recaps(listOf(s), lifts(listOf(s))).single()
        assertThat(recap.exercises).isEqualTo(1)
        assertThat(recap.sets).isEqualTo(1)
    }

    @Test
    fun recordsFollowDates() {
        val a = session("a", d(11, 2), listOf(set("a", "chest_press_machine", 20.0, 10)))
        val b = session("b", d(11, 4), listOf(set("b", "chest_press_machine", 22.5, 8)))
        val hand = session("h", d(10, 30), listOf(set("h", "chest_press_machine", 25.0, 8)), manual = true)

        val all = SessionStats.recaps(listOf(a, b, hand), lifts(listOf(a, b, hand))).associate { it.id to it.records }
        assertThat(all).containsExactly("h", 0, "a", 0, "b", 0)

        val without = SessionStats.recaps(listOf(a, b), lifts(listOf(a, b))).associate { it.id to it.records }
        assertThat(without).containsExactly("a", 0, "b", 1)
    }

    @Test
    fun totalMinutesSums() {
        val recaps = listOf(
            SessionRecap("a", 1L, 30, null, false, 1, 1, 0),
            SessionRecap("b", 2L, 47, 1, false, 1, 1, 0),
        )
        assertThat(SessionStats.totalMinutes(recaps)).isEqualTo(77)
        assertThat(SessionStats.totalMinutes(emptyList())).isEqualTo(0)
    }

    @Test
    fun recordSetIdsPicksTheBestWorkingSet() {
        val entries = listOf(
            SessionExercise(0, 0, "chest_press_machine", false, targetSets = 1),
            SessionExercise(1, 1, "chest_press_machine", false, targetSets = 3, restSec = 90),
        )
        val a = session("a", d(11, 2), listOf(set("a", "chest_press_machine", 20.0, 10)))
        val light = set("b", "chest_press_machine", 20.0, 10)
        val best = set("b", "chest_press_machine", 22.5, 8)
        val warm = set("b", "chest_press_machine", 60.0, 8, slot = 0)
        val pain = set("b", "chest_press_machine", 70.0, 8, Effort.PAIN)
        val b = session("b", d(11, 4), listOf(light, best, warm, pain), entries = entries)
        val series = lifts(listOf(a, b))
        assertThat(SessionStats.recordSetIds(b, library, series)).containsExactly(best.id)
        assertThat(SessionStats.recordSetIds(a, library, series)).isEmpty()
    }

    @Test
    fun overnightSessionIsOneRecapOnItsStartDate() {
        val start = ms(d(11, 3), 23, 50)
        val s = WorkoutSession("n", "u", null, start, start + 50 * 60_000L, 1L, emptyList(), emptyList())
        val recaps = SessionStats.recaps(listOf(s), emptyList())
        assertThat(recaps).hasSize(1)
        assertThat(recaps.single().minutes).isEqualTo(50)
        assertThat(recaps.single().startedAt).isEqualTo(start)
    }
}
