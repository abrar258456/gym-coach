package com.company.gymme.reminder

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.company.gymme.data.profile.Clock
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** Wakes the app at a chosen moment, also after a restart of the phone. One waiting job per kind. */
interface ReminderQueue {
    enum class Mode { KEEP, REPLACE, AFTER_CURRENT }

    fun plan(kind: ReminderKind, at: LocalDateTime, mode: Mode)
    fun cancel(kind: ReminderKind)
}

class WorkReminderQueue @Inject constructor(
    private val workManager: WorkManager,
    private val clock: Clock,
) : ReminderQueue {
    override fun plan(kind: ReminderKind, at: LocalDateTime, mode: ReminderQueue.Mode) {
        val delay = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - clock.now()
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay.coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(KIND to kind.name, TARGET to at.toString()))
            .build()
        val policy = when (mode) {
            ReminderQueue.Mode.KEEP -> ExistingWorkPolicy.KEEP
            ReminderQueue.Mode.REPLACE -> ExistingWorkPolicy.REPLACE
            ReminderQueue.Mode.AFTER_CURRENT -> ExistingWorkPolicy.APPEND_OR_REPLACE
        }
        workManager.enqueueUniqueWork(workName(kind), policy, request)
    }

    override fun cancel(kind: ReminderKind) {
        workManager.cancelUniqueWork(workName(kind))
    }

    companion object {
        const val KIND = "kind"
        const val TARGET = "target"
        fun workName(kind: ReminderKind) = "reminder-" + kind.name.lowercase()
    }
}

@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted ctx: Context,
    @Assisted params: WorkerParameters,
    private val runner: ReminderRunner,
) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val kind = ReminderKind.entries.firstOrNull { it.name == inputData.getString(WorkReminderQueue.KIND) }
        val target = inputData.getString(WorkReminderQueue.TARGET)?.let(LocalDateTime::parse)
        if (kind != null && target != null) runner.run(kind, target)
        return Result.success()
    }
}
