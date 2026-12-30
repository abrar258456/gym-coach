package com.company.gymme.reminder

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ReminderRulesTest {
    private val sunday = LocalDate.of(2027, 1, 3)
    private val on = ReminderSettings(checkInNotify = true, sessionNotify = true)
    private fun due(last: LocalDate, frequency: CheckInFrequency) =
        ReminderRules.checkInDueDate(last, ReminderSettings(frequency), sunday)

    @Test fun weeklyFallsOnTheChosenDayButNotRightAfterACheckIn() {
        assertThat(due(sunday, CheckInFrequency.WEEKLY)).isEqualTo(sunday.plusWeeks(1))
        assertThat(due(sunday.plusDays(3), CheckInFrequency.WEEKLY)).isEqualTo(sunday.plusWeeks(1)) // Wednesday
        assertThat(due(sunday.plusDays(6), CheckInFrequency.WEEKLY)).isEqualTo(sunday.plusWeeks(2)) // Saturday
    }

    @Test fun slowerFrequencies() {
        assertThat(due(sunday, CheckInFrequency.EVERY_TWO_WEEKS)).isEqualTo(sunday.plusWeeks(2))
        assertThat(due(sunday, CheckInFrequency.MONTHLY)).isEqualTo(sunday.plusWeeks(4))
        assertThat(due(sunday, CheckInFrequency.NEVER)).isNull()
    }

    @Test fun bannerFromTheDueDateUnlessPutOffToday() {
        val settings = ReminderSettings()
        val next = sunday.plusWeeks(1)
        assertThat(ReminderRules.showsBanner(sunday, settings, next.minusDays(1))).isFalse()
        assertThat(ReminderRules.showsBanner(sunday, settings, next)).isTrue()
        assertThat(ReminderRules.showsBanner(sunday, settings, next.plusDays(2))).isTrue()
        assertThat(ReminderRules.showsBanner(sunday, settings.copy(bannerHiddenOn = next), next)).isFalse()
        assertThat(ReminderRules.showsBanner(sunday, settings.copy(bannerHiddenOn = next), next.plusDays(1))).isTrue()
        assertThat(ReminderRules.showsBanner(null, settings, sunday)).isTrue()
        assertThat(ReminderRules.showsBanner(null, settings.copy(frequency = CheckInFrequency.NEVER), sunday)).isFalse()
    }

    @Test fun nextLookIsStrictlyLater() {
        val nine = sunday.atTime(9, 0)
        assertThat(ReminderRules.nextLook(ReminderKind.CHECK_IN, on, nine.minusMinutes(1))).isEqualTo(nine)
        assertThat(ReminderRules.nextLook(ReminderKind.CHECK_IN, on, nine)).isEqualTo(nine.plusWeeks(1))
        assertThat(ReminderRules.nextLook(ReminderKind.SESSION, on, sunday.atTime(16, 0))).isEqualTo(sunday.atTime(17, 0))
        assertThat(ReminderRules.nextLook(ReminderKind.SESSION, on, sunday.atTime(17, 0))).isEqualTo(sunday.plusDays(1).atTime(17, 0))
    }

    @Test fun nothingToLookAtWhenOff() {
        val now: LocalDateTime = sunday.atTime(8, 0)
        ReminderKind.entries.forEach { assertThat(ReminderRules.nextLook(it, ReminderSettings(), now)).isNull() }
        assertThat(ReminderRules.nextLook(ReminderKind.CHECK_IN, on.copy(frequency = CheckInFrequency.NEVER), now)).isNull()
    }

    @Test fun onTimeOnlyTheSameDayAndNotLateForASession() {
        val at = sunday.atTime(9, 0)
        assertThat(ReminderRules.isOnTime(ReminderKind.CHECK_IN, at, at.minusHours(1))).isFalse()
        assertThat(ReminderRules.isOnTime(ReminderKind.CHECK_IN, at, sunday.atTime(23, 0))).isTrue()
        assertThat(ReminderRules.isOnTime(ReminderKind.CHECK_IN, at, at.plusDays(1))).isFalse()
        assertThat(ReminderRules.isOnTime(ReminderKind.SESSION, at, at.plusHours(3))).isTrue()
        assertThat(ReminderRules.isOnTime(ReminderKind.SESSION, at, at.plusHours(4))).isFalse()
    }
}
