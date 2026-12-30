package com.company.gymme.testing

import com.company.gymme.data.profile.Clock
import com.company.gymme.reminder.ReminderKind
import com.company.gymme.reminder.ReminderNotifier
import com.company.gymme.reminder.ReminderQueue
import com.company.gymme.reminder.ReminderSettings
import com.company.gymme.reminder.ReminderStore
import com.company.gymme.reminder.Reminders
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDateTime

class FakeReminderStore(initial: ReminderSettings = ReminderSettings()) : ReminderStore {
    override val settings = MutableStateFlow(initial)
    override fun save(settings: ReminderSettings) { this.settings.value = settings }
    override fun clear() { settings.value = ReminderSettings() }
}

class FakeReminderQueue : ReminderQueue {
    val planned = mutableListOf<Triple<ReminderKind, LocalDateTime, ReminderQueue.Mode>>()
    val cancelled = mutableListOf<ReminderKind>()
    override fun plan(kind: ReminderKind, at: LocalDateTime, mode: ReminderQueue.Mode) { planned += Triple(kind, at, mode) }
    override fun cancel(kind: ReminderKind) { cancelled += kind }
}

class FakeReminderNotifier(var allowed: Boolean = true) : ReminderNotifier {
    val shown = mutableListOf<ReminderKind>()
    val cleared = mutableListOf<ReminderKind>()
    override fun isAllowed() = allowed
    override fun show(kind: ReminderKind) { shown += kind }
    override fun clear(kind: ReminderKind) { cleared += kind }
}

fun testReminders(
    store: ReminderStore = FakeReminderStore(),
    queue: ReminderQueue = FakeReminderQueue(),
    notifier: ReminderNotifier = FakeReminderNotifier(),
    clock: Clock = Clock { 0L },
) = Reminders(store, queue, notifier, clock)
