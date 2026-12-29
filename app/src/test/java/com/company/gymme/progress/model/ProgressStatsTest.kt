package com.company.gymme.progress.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Measure
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutSession
import com.company.gymme.workout.model.exercise
import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test

class ProgressStatsTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 11, 4) // Wednesday

    private val bench = exercise("bench", Equipment.MACHINE, Measure.REPS)
    private val db = exercise("db", Equipment.DUMBBELL, Measure.REPS)
    private val plank = exercise("plank", Equipment.MAT, Measure.DURATION_SEC)
    private val bike = exercise("bike", Equipment.MACHINE, Measure.DURATION_SEC, warmupOnly = true)
    private val walk = exercise("walk", Equipment.MACHINE, Measure.DURATION_SEC, finisherOnly = true)
    private val library = listOf(bench, db, plank, bike, walk).associateBy { it.id }

    @Test
    fun theFinisherWalkIsNeverAWorkingSetNorALift() {
        val s = session(
            "a", d(20),
            set("bench", 40.0, 10, slot = 0),
            set("walk", null, null, slot = 1, dur = 900),
            entries = listOf(
                SessionExercise(0, 0, "bench", false, 3, "8-12", 90),
                SessionExercise(1, 1, "walk", false, 1, "15min", null),
            ),
        )
        assertThat(ProgressStats.workingSets(s, library).map { it.exerciseId }).containsExactly("bench")
        assertThat(summarize(listOf(s)).lifts.map { it.exerciseId }).containsExactly("bench")
    }

    /** The exercise screen and the lift history must agree. */
    @Test
    fun liftOfMatchesTheSummary() {
        val sessions = listOf(
            session("b", d(22), set("bench", 42.5, 10), set("db", 10.0, 12, slot = 1)),
            session("a", d(20), set("bench", 40.0, 10)),
            session("c", d(23), set("bench", 60.0, 10), finished = false),
        )
        val lifts = summarize(sessions).lifts.associateBy { it.exerciseId }
        assertThat(ProgressStats.liftOf(bench, sessions)).isEqualTo(lifts.getValue("bench"))
        assertThat(ProgressStats.liftOf(bench, sessions)!!.points).hasSize(2)
        assertThat(ProgressStats.liftOf(db, sessions)).isEqualTo(lifts.getValue("db"))
        assertThat(ProgressStats.liftOf(plank, sessions)).isNull()
    }

    private var counter = 0

    private fun ms(date: LocalDate, hour: Int = 10) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun set(ex: String, w: Double?, reps: Int?, effort: Effort = Effort.GOOD, slot: Int = 0, dur: Int? = null) =
        LoggedSet("s${counter++}", "x", ex, slot, 1, w, reps, dur, effort, 1L)

    private fun session(
        id: String,
        date: LocalDate,
        vararg sets: LoggedSet,
        finished: Boolean = true,
        entries: List<SessionExercise> = emptyList(),
    ) = WorkoutSession(
        id, "u", null, ms(date), if (finished) ms(date, 11) else null, 1L, entries, sets.toList(),
    )

    private fun summarize(sessions: List<WorkoutSession>, days: Int = 3, on: LocalDate = today) =
        ProgressStats.summarize(sessions, library, days, on, zone)

    private fun d(day: Int) = LocalDate.of(2026, 10, day)

    @Test
    fun bestSetIsHeaviestThenMoreReps() {
        val s = session("a", d(1), set("bench", 20.0, 12), set("bench", 30.0, 6), set("bench", 30.0, 8))
        val p = summarize(listOf(s)).lifts.single().points.single()
        assertThat(p.weightKg).isEqualTo(30.0)
        assertThat(p.reps).isEqualTo(8)
    }

    @Test
    fun recordSequence() {
        val sessions = listOf(
            session("a", d(1), set("bench", 20.0, 10)),
            session("b", d(3), set("bench", 22.5, 8)),
            session("c", d(5), set("bench", 22.5, 8)),
            session("d", d(7), set("bench", 22.5, 9)),
        )
        val series = summarize(sessions).lifts.single()
        assertThat(series.points.map { it.isRecord }).containsExactly(false, true, false, true).inOrder()
        assertThat(series.records).isEqualTo(2)
        assertThat(series.latest.sessionId).isEqualTo("d")
        assertThat(summarize(sessions).prCount).isEqualTo(2)
    }

    @Test
    fun excludesWarmupPainWarmupOnlyAndUnfinished() {
        val entries = listOf(
            SessionExercise(0, 0, "db", false, targetSets = 1),
            SessionExercise(1, 1, "bench", false, targetSets = 3, restSec = 90),
        )
        val s = session(
            "a", d(1),
            set("db", 5.0, 10, slot = 0),
            set("bench", 50.0, 10, Effort.PAIN, slot = 1),
            set("bench", 40.0, 10, slot = 1),
            set("bike", null, null, slot = 2, dur = 300),
            entries = entries,
        )
        val unfinished = session("b", d(2), set("bench", 100.0, 10), finished = false)
        val out = summarize(listOf(s, unfinished))
        assertThat(out.lifts.map { it.exerciseId }).containsExactly("bench")
        assertThat(out.lifts.single().latest.weightKg).isEqualTo(40.0)
    }

    @Test
    fun sessionWithOnlyPainGivesNoPoint() {
        val s = session("a", d(1), set("bench", 40.0, 10, Effort.PAIN))
        assertThat(summarize(listOf(s)).lifts).isEmpty()
    }

    @Test
    fun setsAcrossWorkingSlotsCountTogether() {
        val s = session("a", d(1), set("bench", 20.0, 10, slot = 0), set("bench", 30.0, 10, slot = 1))
        assertThat(summarize(listOf(s)).lifts.single().points.single().weightKg).isEqualTo(30.0)
    }

    @Test
    fun zeroKgDumbbellMoveComparesReps() {
        val sessions = listOf(
            session("a", d(1), set("db", 0.0, 10)),
            session("b", d(3), set("db", null, 12)),
        )
        val series = summarize(sessions).lifts.single()
        assertThat(series.measure).isEqualTo(LiftMeasure.REPS)
        assertThat(series.points.map { it.value }).containsExactly(10.0, 12.0).inOrder()
        assertThat(series.records).isEqualTo(1)
    }

    @Test
    fun mixedZeroAndWeightedIsWeightMeasure() {
        val sessions = listOf(
            session("a", d(1), set("db", 0.0, 15)),
            session("b", d(3), set("db", 5.0, 8)),
        )
        val series = summarize(sessions).lifts.single()
        assertThat(series.measure).isEqualTo(LiftMeasure.WEIGHT)
        assertThat(series.points.map { it.value }).containsExactly(0.0, 5.0).inOrder()
        assertThat(series.points.map { it.isRecord }).containsExactly(false, true).inOrder()
    }

    @Test
    fun durationExerciseUsesSeconds() {
        val sessions = listOf(
            session("a", d(1), set("plank", null, null, dur = 30), set("plank", null, null, dur = 45)),
            session("b", d(3), set("plank", null, null, dur = 40)),
        )
        val series = summarize(sessions).lifts.single()
        assertThat(series.measure).isEqualTo(LiftMeasure.SECONDS)
        assertThat(series.points.map { it.value }).containsExactly(45.0, 40.0).inOrder()
        assertThat(series.records).isEqualTo(0)
    }

    @Test
    fun unknownExerciseSkipped() {
        assertThat(summarize(listOf(session("a", d(1), set("ghost", 1.0, 1)))).lifts).isEmpty()
    }

    @Test
    fun liftsOrderedByLatestSessionDescending() {
        val sessions = listOf(
            session("a", d(1), set("bench", 20.0, 10), set("db", 5.0, 10)),
            session("b", d(3), set("bench", 20.0, 10)),
        )
        assertThat(summarize(sessions).lifts.map { it.exerciseId }).containsExactly("bench", "db").inOrder()
    }

    @Test
    fun workoutsThisMonthUsesStartDate() {
        val sessions = listOf(
            session("a", LocalDate.of(2026, 10, 31)),
            session("b", LocalDate.of(2026, 11, 1)),
            session("c", LocalDate.of(2026, 11, 3)),
            session("d", LocalDate.of(2026, 11, 3), finished = false),
        )
        assertThat(summarize(sessions).workoutsThisMonth).isEqualTo(2)
    }

    // Weeks start Monday; today is Wed 2026-11-04, so this week starts 2026-11-02.
    private fun weekSessions(weeksAgo: Int, n: Int) = (0 until n).map {
        session("w$weeksAgo-$it", LocalDate.of(2026, 11, 2).minusWeeks(weeksAgo.toLong()).plusDays(it.toLong()))
    }

    @Test
    fun streakCountsPastWeeksWhenCurrentBelowBar() {
        val s = weekSessions(1, 2) + weekSessions(2, 2) + weekSessions(3, 2) + weekSessions(0, 1)
        assertThat(summarize(s).streakWeeks).isEqualTo(3)
    }

    @Test
    fun streakIncludesCurrentWeekWhenMet() {
        val s = weekSessions(1, 2) + weekSessions(2, 2) + weekSessions(3, 2) + weekSessions(0, 2)
        assertThat(summarize(s).streakWeeks).isEqualTo(4)
    }

    @Test
    fun streakBrokenByLastWeekBelowBar() {
        val s = weekSessions(1, 1) + weekSessions(2, 2) + weekSessions(3, 2)
        assertThat(summarize(s).streakWeeks).isEqualTo(0)
    }

    @Test
    fun streakBarFollowsTrainingDays() {
        val s = weekSessions(1, 1) + weekSessions(2, 1)
        assertThat(summarize(s, days = 1).streakWeeks).isEqualTo(2)
        assertThat(summarize(s, days = 0).streakWeeks).isEqualTo(2)
        assertThat(summarize(s, days = 2).streakWeeks).isEqualTo(0)
    }

    @Test
    fun sessionWeekUsesStartDateNotFinish() {
        val sunday = LocalDate.of(2026, 11, 1)
        val s = listOf(
            WorkoutSession("a", "u", null, ms(sunday, 23), ms(sunday.plusDays(1), 1), 1L, emptyList(), emptyList()),
        )
        assertThat(summarize(s, days = 1).streakWeeks).isEqualTo(1) // started in last week
    }
}
