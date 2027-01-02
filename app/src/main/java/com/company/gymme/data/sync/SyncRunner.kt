package com.company.gymme.data.sync

import androidx.work.ListenableWorker
import javax.inject.Inject

/** Runs every upload; asks for a retry when any of them needs one. */
class SyncRunner @Inject constructor(
    private val profileSync: ProfileSync,
    private val sessionSync: SessionSync,
    private val planSync: PlanSync,
    private val gymMachineSync: GymMachineSync,
    private val bodyMetricSync: BodyMetricSync,
    private val groupSync: GroupSync,
) {
    suspend fun run(): ListenableWorker.Result {
        val results = listOf(profileSync.uploadPending(), sessionSync.uploadPending(), planSync.uploadPending(),
            gymMachineSync.uploadPending(), bodyMetricSync.uploadPending(), groupSync.publish(),
        )
        return if (results.any { it == ListenableWorker.Result.retry() }) {
            ListenableWorker.Result.retry()
        } else {
            ListenableWorker.Result.success()
        }
    }
}
