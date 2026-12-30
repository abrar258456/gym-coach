package com.company.gymme.reminder

import com.company.gymme.data.profile.Clock
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** The reminder settings together with the jobs and notifications that follow them. */
@Singleton
class Reminders @Inject constructor(
    private val store: ReminderStore,
    private val queue: ReminderQueue,
    private val notifier: ReminderNotifier,
    private val clock: Clock,
) {
    val settings: StateFlow<ReminderSettings> = store.settings

    /** Stores the change and plans the jobs again. */
    fun update(change: (ReminderSettings) -> ReminderSettings) {
        val before = store.settings.value
        val after = change(before)
        if (after == before) return
        store.save(after)
        ReminderKind.entries.forEach { kind ->
            val now = now()
            val next = ReminderRules.nextLook(kind, after, now)
            // Only a changed plan replaces the job: hiding the banner must not touch it.
            if (next != ReminderRules.nextLook(kind, before, now)) {
                if (next == null) queue.cancel(kind) else queue.plan(kind, next, ReminderQueue.Mode.REPLACE)
            }
        }
    }

    /**
     * At app start: plans what is missing. A waiting job stays, because the system may have started the app just to
     * run it.
     */
    fun ensurePlanned() = ReminderKind.entries.forEach { kind ->
        ReminderRules.nextLook(kind, settings.value, now())?.let { queue.plan(kind, it, ReminderQueue.Mode.KEEP) }
    }

    /**
     * From a running job of [kind], as its last action: plans the look after this one. A job that ran [late] replaces
     * the whole chain: with two jobs in it (the app was killed in between), each would wait for the one before and be
     * late for ever.
     */
    fun planNext(kind: ReminderKind, late: Boolean = false) {
        val mode = if (late) ReminderQueue.Mode.REPLACE else ReminderQueue.Mode.AFTER_CURRENT
        ReminderRules.nextLook(kind, settings.value, now())?.let { queue.plan(kind, it, mode) }
    }

    /** An entry was saved; [last] is now the latest one. An old day filled in later leaves the check-in due. */
    fun checkInSaved(last: LocalDate, today: LocalDate) {
        if (!ReminderRules.isCheckInDue(last, settings.value, today)) notifier.clear(ReminderKind.CHECK_IN)
    }

    /** Sign-out: back to the defaults, nothing planned, nothing left in the shade. */
    fun clear() {
        store.clear()
        ReminderKind.entries.forEach {
            queue.cancel(it)
            notifier.clear(it)
        }
    }

    private fun now(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(clock.now()), ZoneId.systemDefault())
}
