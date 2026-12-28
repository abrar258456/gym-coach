package com.company.gymme.data.sync

import androidx.work.ListenableWorker
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.workout.SessionRemoteDataSource
import com.company.gymme.data.workout.WorkoutDao
import com.company.gymme.data.workout.toDomain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

class SessionSync @Inject constructor(
    private val dao: WorkoutDao,
    private val remote: SessionRemoteDataSource,
    private val auth: AuthRepository,
) {
    suspend fun uploadPending(): ListenableWorker.Result {
        val uid = auth.currentUid.value ?: return ListenableWorker.Result.success()
        var failed = false
        for (row in dao.pendingFinished(uid)) {
            try {
                withTimeout(UPLOAD_TIMEOUT_MS) { remote.upload(row.toDomain()) }
                dao.markSynced(row.session.id, row.session.updatedAt)
            } catch (e: TimeoutCancellationException) {
                failed = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            }
        }
        for (row in dao.pendingDeletes(uid)) {
            try {
                withTimeout(UPLOAD_TIMEOUT_MS) { remote.delete(uid, row.id) }
                dao.removeDelete(row.id)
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
