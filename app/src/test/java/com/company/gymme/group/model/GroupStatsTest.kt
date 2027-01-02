package com.company.gymme.group.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Measure
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.WorkoutSession
import com.company.gymme.workout.model.exercise
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class GroupStatsTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 30) // Wednesday; its Monday is the 28th
    private val library = listOf(exercise("bench", Equipment.MACHINE, Measure.REPS)).associateBy { it.id }

    private fun ms(date: LocalDate, hour: Int = 10) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun session(id: String, date: LocalDate, kg: Double = 20.0, manual: Boolean = false) = WorkoutSession(
        id, "u", null, ms(date), ms(date, 11), 1, emptyList(),
        listOf(LoggedSet("$id-1", id, "bench", 0, 1, kg, 10, null, Effort.GOOD, 1)), manualFinishAt = if (manual) ms(date, 11) else null,
    )

    private fun card(
        weekDone: Int = 0, planned: Int = 3, month: Int = 0, weeksAgo: List<Int> = emptyList(), joinedWeeksAgo: Int = 30,
        weekStart: String = "2026-12-28", monthKey: String = "2026-12",
    ) = GroupCard("A", 0, month, monthKey, 0, weekStart, weekDone, planned, weeksAgo.map(::week), week(joinedWeeksAgo))

    private fun week(ago: Int) = LocalDate.of(2026, 12, 28).minusWeeks(ago.toLong()).toString()
    private fun streak(vararg cards: GroupCard) = GroupStats.streak(cards.toList(), today)

    @Test fun cardCountsTheWeekTheMonthAndTheActiveWeeks() {
        val c = GroupStats.card(
            " Lina ", listOf(session("a", LocalDate.of(2026, 12, 1)), session("b", LocalDate.of(2026, 12, 28)), session("c", today), session("old", today.minusWeeks(40))),
            library, 3, "2026-12-21", today, zone,
        )
        assertThat(c.name).isEqualTo("Lina")
        assertThat(c.weekStart).isEqualTo("2026-12-28")
        assertThat(c.weekDone).isEqualTo(2)
        assertThat(c.workoutsThisMonth).isEqualTo(3)
        assertThat(c.month).isEqualTo("2026-12")
        assertThat(c.activeWeeks).containsExactly("2026-12-28", "2026-11-30").inOrder()
    }

    @Test fun activeWeeksNeverExceedWhatTheServerAccepts() {
        val many = (0L..60).map { session("s$it", today.minusWeeks(it)) }
        assertThat(GroupStats.card("A", many, library, 3, week(0), today, zone).activeWeeks).hasSize(GroupStats.WEEKS_SHARED)
    }

    @Test fun anOldCardCountsForNothingThisWeekOrMonth() {
        val old = card(weekDone = 3, month = 9, weekStart = "2026-11-23", monthKey = "2026-11")
        assertThat(GroupStats.progress(Challenge(ChallengeType.TOGETHER, 20), listOf(old, card(month = 4)), 2, today).done).isEqualTo(4)
        assertThat(GroupStats.progress(Challenge(ChallengeType.PERFECT_WEEK, 1), listOf(old), 1, today).done).isEqualTo(0)
    }

    @Test fun perfectWeekNeedsEveryMemberEvenOneWithoutACard() {
        val done = card(weekDone = 3)
        val p = GroupStats.progress(Challenge(ChallengeType.PERFECT_WEEK, 1), listOf(done, done), 3, today)
        assertThat(p).isEqualTo(ChallengeProgress(2, 3))
        assertThat(p.reached).isFalse()
    }

    @Test fun streakStopsWhereSomebodyMissedAWeek() {
        assertThat(streak(card(weeksAgo = listOf(1, 2, 3)), card(weeksAgo = listOf(1, 2, 4)))).isEqualTo(2)
    }

    @Test fun currentWeekCountsOnlyOnceEverybodyTrained() {
        assertThat(streak(card(weeksAgo = listOf(0, 1)), card(weeksAgo = listOf(1)))).isEqualTo(1)
        assertThat(streak(card(weeksAgo = listOf(0, 1)), card(weeksAgo = listOf(0, 1)))).isEqualTo(2)
    }

    @Test fun aNewcomerDoesNotBreakTheStreak() {
        assertThat(streak(card(weeksAgo = listOf(1, 2, 3)), card(weeksAgo = emptyList(), joinedWeeksAgo = 1))).isEqualTo(3)
        assertThat(streak(card(weeksAgo = listOf(1, 2, 3)), card(weeksAgo = emptyList(), joinedWeeksAgo = 2))).isEqualTo(0)
    }

    @Test fun weeksBeforeAnybodyJoinedDoNotCount() {
        assertThat(streak(card(weeksAgo = listOf(1, 2, 3, 4), joinedWeeksAgo = 2))).isEqualTo(2)
        assertThat(streak()).isEqualTo(0)
    }

    @Test fun announcesNewSessionsAndTheirRecordsButNeverWeights() {
        val sessions = listOf(session("a", today.minusDays(9)), session("b", today.minusDays(2), kg = 25.0), session("c", today, manual = true))
        val news = GroupStats.announcements("u", sessions, library, since = ms(today.minusDays(5)))
        assertThat(news.map { it.id }).containsExactly("workout-b", "record-b-bench").inOrder()
        assertThat(news[0].params).containsExactly("exercises", 1, "minutes", 60)
        assertThat(news[1].params).containsExactly("exerciseId", "bench")
        assertThat(GroupStats.announcements("u", sessions, library, since = ms(today))).isEmpty()
    }

    @Test fun theDoneIdIsStableInAPeriodAndNewInTheNext() {
        val together = Challenge(ChallengeType.TOGETHER, 10)
        assertThat(GroupStats.doneId(together, emptyList(), today)).isEqualTo("done-TOGETHER-10-2026-12")
        assertThat(GroupStats.doneId(together, emptyList(), today.plusDays(2))).isEqualTo("done-TOGETHER-10-2027-01")
        val streak = Challenge(ChallengeType.STREAK, 2)
        val before = listOf(card(weeksAgo = listOf(1, 2)))
        val after = listOf(card(weeksAgo = listOf(0, 1, 2)))
        assertThat(GroupStats.doneId(streak, before, today)).isEqualTo("done-STREAK-2-${week(2)}")
        assertThat(GroupStats.doneId(streak, after, today)).isEqualTo("done-STREAK-2-${week(2)}")
    }

    @Test fun codesAreReadHoweverTheyAreTyped() {
        assertThat(GroupCodes.normalize(" abc-2 3k ")).isEqualTo("ABC23K")
        assertThat(GroupCodes.normalize("ABC10K")).isNull()
        assertThat(GroupCodes.normalize("ABC23")).isNull()
        repeat(200) { val c = GroupCodes.generate(kotlin.random.Random(it)); assertThat(GroupCodes.normalize(c)).isEqualTo(c) }
    }
}
