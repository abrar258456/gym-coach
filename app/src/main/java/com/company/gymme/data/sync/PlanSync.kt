package com.company.gymme.data.sync

import android.util.Log
import androidx.work.ListenableWorker
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.plan.PlanDao
import com.company.gymme.data.plan.PlanRemoteDataSource
import com.company.gymme.data.plan.toDomain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

class PlanSync @Inject constructor(
    private val dao: PlanDao,
    private val remote: PlanRemoteDataSource,
    private val auth: AuthRepository,
) {
    suspend fun uploadPending(): ListenableWorker.Result {
        val uid = auth.currentUid.value ?: return ListenableWorker.Result.success()
        var failed = false
        for (row in dao.pending(uid)) {
            // A row that cannot be decoded will never upload: skip it instead of retrying forever.
            val plan = try {
                row.toDomain()
            } catch (e: IllegalArgumentException) {
                Log.w("PlanSync", "Skipping undecodable plan ${row.id}", e)
                continue
            }
            try {
                withTimeout(UPLOAD_TIMEOUT_MS) { remote.upload(plan) }
                dao.markSynced(row.id, row.updatedAt)
            } catch (e: TimeoutCancellationException) {
                failed = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            }
        }
        return if (failed) ListenableWorker.Result.retry() else ListenableWorker.Result.success()
    }

    private companion object {
        const val UPLOAD_TIMEOUT_MS = 30_000L
    }
}
