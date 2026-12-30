package com.company.gymme.reminder

import com.company.gymme.data.profile.Clock
import com.company.gymme.testing.FakeReminderNotifier
import com.company.gymme.testing.FakeReminderQueue
import com.company.gymme.testing.FakeReminderStore
import com.company.gymme.testing.testReminders
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class RemindersTest {
    private val sunday = LocalDate.of(2027, 1, 3)
    private val clock = Clock { sunday.atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    private val store = FakeReminderStore()
    private val queue = FakeReminderQueue()
    private val notifier = FakeReminderNotifier()
    private val reminders = testReminders(store, queue, notifier, clock)

    @Test fun onlyAChangedPlanTouchesTheJobs() {
        reminders.update { it.copy(checkInNotify = true) }
        assertThat(queue.planned).containsExactly(Triple(ReminderKind.CHECK_IN, sunday.atTime(9, 0), ReminderQueue.Mode.REPLACE))
        reminders.update { it.copy(bannerHiddenOn = sunday) }
        assertThat(queue.planned).hasSize(1)
        reminders.update { it.copy(checkInTime = LocalTime.of(10, 30)) }
        assertThat(queue.planned.last().second).isEqualTo(sunday.atTime(10, 30))
        reminders.update { it.copy(frequency = CheckInFrequency.NEVER) }
        assertThat(queue.cancelled).containsExactly(ReminderKind.CHECK_IN)
    }

    @Test fun startKeepsWaitingJobsAndAJobPlansItsSuccessor() {
        reminders.ensurePlanned()
        assertThat(queue.planned).isEmpty()
        store.save(ReminderSettings(sessionNotify = true))
        reminders.ensurePlanned()
        reminders.planNext(ReminderKind.SESSION)
        assertThat(queue.planned.map { it.third })
            .containsExactly(ReminderQueue.Mode.KEEP, ReminderQueue.Mode.AFTER_CURRENT).inOrder()
    }

    @Test fun clearForgetsEverything() {
        reminders.update { it.copy(sessionNotify = true) }
        reminders.clear()
        assertThat(reminders.settings.value).isEqualTo(ReminderSettings())
        assertThat(queue.cancelled).containsExactlyElementsIn(ReminderKind.entries)
        assertThat(notifier.cleared).containsExactlyElementsIn(ReminderKind.entries)
    }

    @Test fun switchWaitsForThePermission() {
        notifier.allowed = false
        val vm = RemindersViewModel(reminders, notifier)
        var asked = 0
        vm.onNotify(ReminderKind.SESSION, true) { asked++ }
        vm.onPermission() // refused
        assertThat(asked).isEqualTo(1)
        assertThat(reminders.settings.value.sessionNotify).isFalse()
        vm.onNotify(ReminderKind.SESSION, true) { notifier.allowed = true }
        vm.onPermission()
        assertThat(reminders.settings.value.sessionNotify).isTrue()
        vm.onNotify(ReminderKind.SESSION, false) { asked++ }
        assertThat(reminders.settings.value.sessionNotify).isFalse()
        assertThat(asked).isEqualTo(1)
    }

    @Test fun blockedLineOnlyWhenItMatters() {
        assertThat(RemindersUiState(allowed = false).showsBlocked).isFalse()
        assertThat(RemindersUiState(allowed = false, refused = true).showsBlocked).isTrue()
        assertThat(RemindersUiState(ReminderSettings(sessionNotify = true), allowed = false).showsBlocked).isTrue()
        assertThat(RemindersUiState(ReminderSettings(sessionNotify = true), allowed = true).showsBlocked).isFalse()
    }
}
