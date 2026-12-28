package com.company.gymme.data.sync

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.workout.SessionDeleteEntity
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.seed
import com.company.gymme.testing.sampleSession
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SessionSyncTest {
    private lateinit var db: GymDatabase
    private val remote = FakeSessionRemote()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GymDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        db.close()
    }

    private fun sync(uid: String?) = SessionSync(db.workoutDao(), remote, FakeUidAuth(uid))

    private suspend fun stateOf(id: String) = db.workoutDao().get(id)!!.session.syncState

    // runBlocking: runTest virtual time would fire the upload timeout while Room runs on its executor.
    @Test fun uploadsOnlyFinishedPendingAndMarksSynced() = runBlocking {
        db.seed(sampleSession("done"))
        db.seed(sampleSession("active", finishedAt = null))
        db.seed(sampleSession("old"), SyncState.SYNCED)
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded.map { it.id }).containsExactly("done")
        assertThat(stateOf("done")).isEqualTo(SyncState.SYNCED)
        assertThat(stateOf("active")).isEqualTo(SyncState.PENDING)
    }

    @Test fun uploadOnlyCurrentUid() = runBlocking {
        db.seed(sampleSession("mine", uid = "u1"))
        db.seed(sampleSession("theirs", uid = "u2"))
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded.map { it.id }).containsExactly("mine")
        assertThat(stateOf("theirs")).isEqualTo(SyncState.PENDING)
    }

    @Test fun failureReturnsRetryAndKeepsPending() = runBlocking {
        db.seed(sampleSession("done"))
        remote.uploadError = IOException("boom")
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.retry())
        assertThat(stateOf("done")).isEqualTo(SyncState.PENDING)
    }

    @Test fun editedAfterUploadStaysPending() = runBlocking {
        db.seed(sampleSession("done"))
        remote.onUpload = {
            val row = db.workoutDao().get("done")!!.session
            db.workoutDao().updateSession(row.copy(updatedAt = row.updatedAt + 1, syncState = SyncState.PENDING))
        }
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(stateOf("done")).isEqualTo(SyncState.PENDING)
    }

    @Test fun signedOutUploadsNothing() = runBlocking {
        db.seed(sampleSession("done"))
        assertThat(sync(null).uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded).isEmpty()
    }

    @Test fun failingRowDoesNotBlockLaterRows() = runBlocking {
        db.seed(sampleSession("first"))
        db.seed(sampleSession("second").copy(startedAt = 5_000, finishedAt = 6_000, updatedAt = 6_000))
        var calls = 0
        remote.onUpload = { if (calls++ == 0) throw IOException("boom") }
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.retry())
        assertThat(remote.uploaded).hasSize(1)
        val states = listOf("first", "second").map { stateOf(it) }
        assertThat(states).containsExactly(SyncState.PENDING, SyncState.SYNCED).inOrder()
    }

    @Test fun queuedDeleteIsSentAndRemoved() = runBlocking {
        db.workoutDao().queueDelete(SessionDeleteEntity("gone", "u1"))
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(remote.deleted).containsExactly("gone")
        assertThat(db.workoutDao().pendingDeletes("u1")).isEmpty()
    }

    @Test fun deleteFailureKeepsRowAndRetries() = runBlocking {
        db.workoutDao().queueDelete(SessionDeleteEntity("gone", "u1"))
        remote.deleteError = IOException("boom")
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.retry())
        assertThat(db.workoutDao().pendingDeletes("u1").map { it.id }).contains("gone")
    }

    @Test fun failingUploadDoesNotBlockAQueuedDelete() = runBlocking {
        db.seed(sampleSession("done"))
        db.workoutDao().queueDelete(SessionDeleteEntity("gone", "u1"))
        remote.uploadError = IOException("boom")
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.retry())
        assertThat(remote.deleted).containsExactly("gone")
        assertThat(db.workoutDao().pendingDeletes("u1")).isEmpty()
        assertThat(stateOf("done")).isEqualTo(SyncState.PENDING)
    }

    @Test fun uploadsHappenBeforeDeletes() = runBlocking {
        db.seed(sampleSession("done"))
        db.workoutDao().queueDelete(SessionDeleteEntity("gone", "u1"))
        val order = mutableListOf<String>()
        remote.onUpload = { order += "upload" }
        remote.onDelete = { order += "delete" }
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(order).containsExactly("upload", "delete").inOrder()
    }
}
