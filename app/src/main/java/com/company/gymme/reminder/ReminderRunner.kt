package com.company.gymme.reminder

import android.util.Log
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.WorkoutRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

/** What a reminder job does: notifies when it still makes sense, then plans the next look. */
class ReminderRunner @Inject constructor(
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val workouts: WorkoutRepository,
    private val body: BodyMetricRepository,
    private val reminders: Reminders,
    private val notifier: ReminderNotifier,
    private val clock: Clock,
) {
    suspend fun run(kind: ReminderKind, target: LocalDateTime) {
        val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(clock.now()), ZoneId.systemDefault())
        val onTime = ReminderRules.isOnTime(kind, target, now)
        try {
            if (onTime && isWanted(kind, now.toLocalDate())) notifier.show(kind)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // One missed reminder must not end the chain.
            Log.w("ReminderRunner", "Reminder skipped: " + e.javaClass.simpleName)
        }
        reminders.planNext(kind, late = !onTime && now > target)
    }

    private suspend fun isWanted(kind: ReminderKind, today: LocalDate): Boolean {
        val uid = auth.currentUid.value ?: return false
        return when (kind) {
            ReminderKind.CHECK_IN -> {
                val last = body.observe(uid).first().lastOrNull()?.date
                ReminderRules.isCheckInDue(last, reminders.settings.value, today)
            }
            ReminderKind.SESSION -> {
                val profile = profiles.getLocal(uid) ?: return false
                today.dayOfWeek in profile.trainingDays &&
                    workouts.observeActive(uid).first()?.startedAt?.let(::dayOf) != today &&
                    workouts.observeFinished(uid).first().none { dayOf(it.startedAt) == today }
            }
        }
    }

    private fun dayOf(epochMs: Long): LocalDate = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate()
}
