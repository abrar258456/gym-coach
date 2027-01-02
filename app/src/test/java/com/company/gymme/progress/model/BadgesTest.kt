package com.company.gymme.progress.model

import com.company.gymme.testing.sampleSession
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BadgesTest {
    private val zone = ZoneId.of("UTC")
    private val monday = LocalDate.of(2026, 11, 2)

    private fun session(day: LocalDate, finished: Boolean = true) = sampleSession().copy(
        id = "s-$day-$finished",
        startedAt = day.atTime(18, 0).atZone(zone).toInstant().toEpochMilli(),
        finishedAt = if (finished) day.atTime(19, 0).atZone(zone).toInstant().toEpochMilli() else null,
    )

    private fun rows(days: List<LocalDate>, checkIns: List<LocalDate> = emptyList(), today: LocalDate = days.maxOrNull() ?: monday) =
        Badges.of(days.map { session(it) }, checkIns, 3, today, zone).associateBy { it.family }

    private fun BadgeRow.earned() = badges.filter { it.earnedOn != null }.associate { it.level to it.earnedOn }

    /** Monday and Wednesday of [count] weeks from [from]. */
    private fun weeks(from: LocalDate, count: Int) = (0L until count).flatMap { listOf(from.plusWeeks(it), from.plusWeeks(it).plusDays(2)) }

    @Test fun `nothing is earned without any history`() {
        val rows = Badges.of(emptyList(), emptyList(), 3, monday, zone)
        assertThat(rows.map { it.family }).containsExactlyElementsIn(BadgeFamily.entries).inOrder()
        assertThat(rows.flatMap { it.badges }.mapNotNull { it.earnedOn }).isEmpty()
        assertThat(rows.map { it.value }.toSet()).containsExactly(0)
        assertThat(Badges.latestNew(rows, monday)).isNull()
    }

    @Test fun `session badges carry the date of that session, in any order`() {
        val days = (0L until 10).map { monday.plusDays(it * 2) }
        val row = rows(days.shuffled()).getValue(BadgeFamily.SESSIONS)
        assertThat(row.earned()).containsExactly(1, days[0], 10, days[9])
        assertThat(row.value).isEqualTo(10)
        assertThat(row.next?.level).isEqualTo(25)
    }

    @Test fun `a session in progress does not count`() {
        val rows = Badges.of(listOf(session(monday, finished = false)), emptyList(), 3, monday, zone)
        assertThat(rows.first { it.family == BadgeFamily.SESSIONS }.value).isEqualTo(0)
    }

    @Test fun `weeks are earned on the day the last week is complete`() {
        val row = rows(weeks(monday, 4)).getValue(BadgeFamily.WEEKS)
        assertThat(row.earned()).containsExactly(2, monday.plusWeeks(1).plusDays(2), 4, monday.plusWeeks(3).plusDays(2))
        assertThat(row.value).isEqualTo(4)
    }

    @Test fun `a broken streak keeps its badges and restarts the count`() {
        val row = rows(weeks(monday, 2) + weeks(monday.plusWeeks(4), 1)).getValue(BadgeFamily.WEEKS)
        assertThat(row.earned().keys).containsExactly(2)
        assertThat(row.value).isEqualTo(1)
    }

    @Test fun `one session a week is not enough with three training days`() {
        val row = rows((0L until 5).map { monday.plusWeeks(it) }).getValue(BadgeFamily.WEEKS)
        assertThat(row.earned()).isEmpty()
    }

    @Test fun `first steps come with the first session after two weeks`() {
        val before = rows(listOf(monday, monday.plusDays(13)), today = monday.plusDays(20))
        assertThat(before.getValue(BadgeFamily.FIRST_STEPS).earned()).isEmpty()
        val after = rows(listOf(monday, monday.plusDays(14)))
        assertThat(after.getValue(BadgeFamily.FIRST_STEPS).earned()).containsExactly(1, monday.plusDays(14))
        assertThat(after.getValue(BadgeFamily.FIRST_STEPS).next).isNull()
    }

    @Test fun `check-ins count once a day`() {
        val row = rows(emptyList(), checkIns = listOf(monday, monday, monday.plusDays(7))).getValue(BadgeFamily.CHECK_INS)
        assertThat(row.value).isEqualTo(2)
        assertThat(row.earned()).containsExactly(1, monday)
    }

    @Test fun `home shows a badge for seven days`() {
        val rows = rows(listOf(monday)).values.toList()
        assertThat(Badges.latestNew(rows, monday.plusDays(6))?.family).isEqualTo(BadgeFamily.SESSIONS)
        assertThat(Badges.latestNew(rows, monday.plusDays(7))).isNull()
    }

    @Test fun `of several new badges the latest and hardest is shown`() {
        val days = (0L until 10).map { monday.plusDays(it) }
        val rows = rows(days, checkIns = listOf(days.last())).values.toList()
        assertThat(Badges.latestNew(rows, days.last())).isEqualTo(Badge(BadgeFamily.SESSIONS, 10, days.last()))
    }
}
