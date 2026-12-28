package com.company.gymme.data.sync

import androidx.work.ListenableWorker
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.local.ProfileDao
import com.company.gymme.data.local.toProfile
import com.company.gymme.data.profile.ProfileRemoteDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

class ProfileSync @Inject constructor(
    private val dao: ProfileDao,
    private val remote: ProfileRemoteDataSource,
    private val auth: AuthRepository,
) {
    suspend fun uploadPending(): ListenableWorker.Result {
        val uid = auth.currentUid.value
        val rows = dao.pending().filter { it.uid == uid }
        for (row in rows) {
            try {
                withTimeout(UPLOAD_TIMEOUT_MS) { remote.upload(row.toProfile()) }
                dao.markSynced(row.uid, row.updatedAt)
            } catch (e: TimeoutCancellationException) {
                return ListenableWorker.Result.retry()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return ListenableWorker.Result.retry()
            }
        }
        return ListenableWorker.Result.success()
    }

    private companion object {
        const val UPLOAD_TIMEOUT_MS = 30_000L
    }
}
