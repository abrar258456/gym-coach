package com.company.gymme.data.sync

import android.util.Log
import androidx.work.ListenableWorker
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.body.BodyMetricDao
import com.company.gymme.data.body.BodyMetricEntity
import com.company.gymme.data.body.BodyMetricRemoteDataSource
import com.company.gymme.data.body.toDomain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.time.LocalDate
import javax.inject.Inject

class BodyMetricSync @Inject constructor(
    private val dao: BodyMetricDao,
    private val remote: BodyMetricRemoteDataSource,
    private val auth: AuthRepository,
) {
    suspend fun uploadPending(): ListenableWorker.Result {
        val uid = auth.currentUid.value ?: return ListenableWorker.Result.success()
        var failed = false
        for (row in dao.pending(uid)) {
            try {
                if (row.deleted) removeRemote(uid, row) else uploadRow(uid, row)
            } catch (e: TimeoutCancellationException) {
                failed = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                // A row that cannot be decoded will never upload: skip it instead of retrying forever.
                Log.w(TAG, "Skipping undecodable body metric ${row.date}", e)
            } catch (e: Exception) {
                failed = true
            }
        }
        return if (failed) ListenableWorker.Result.retry() else ListenableWorker.Result.success()
    }

    private suspend fun removeRemote(uid: String, row: BodyMetricEntity) {
        withTimeout(UPLOAD_TIMEOUT_MS) { remote.delete(uid, LocalDate.parse(row.date)) }
        // Only if it is still the same tombstone: a save in between revived it.
        dao.deleteTombstone(uid, row.date, row.updatedAt)
    }

    private suspend fun uploadRow(uid: String, row: BodyMetricEntity) {
        withTimeout(UPLOAD_TIMEOUT_MS) { remote.upload(uid, row.toDomain(), row.updatedAt) }
        // Stays PENDING if the row was edited while uploading.
        dao.markSynced(uid, row.date, row.updatedAt)
    }

    private companion object {
        const val TAG = "BodyMetricSync"
        const val UPLOAD_TIMEOUT_MS = 30_000L
    }
}
