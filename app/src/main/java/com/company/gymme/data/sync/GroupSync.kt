package com.company.gymme.data.sync

import android.util.Log
import androidx.work.ListenableWorker
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.group.GroupRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** Shares my new sessions and figures with my group. */
class GroupSync @Inject constructor(private val groups: GroupRepository, private val auth: AuthRepository) {
    suspend fun publish(): ListenableWorker.Result {
        val uid = auth.currentUid.value ?: return ListenableWorker.Result.success()
        return try {
            withTimeout(TIMEOUT_MS) { groups.publish(uid) }
            ListenableWorker.Result.success()
        } catch (e: TimeoutCancellationException) {
            ListenableWorker.Result.retry()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("GroupSync", "Publishing failed", e)
            ListenableWorker.Result.retry()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 30_000L
    }
}
