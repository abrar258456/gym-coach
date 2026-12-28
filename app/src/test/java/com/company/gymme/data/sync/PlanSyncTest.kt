package com.company.gymme.data.sync

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.plan.toEntity
import com.company.gymme.plan.model.PlanStatus
import com.company.gymme.testing.FakePlanRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.samplePlan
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
class PlanSyncTest {
    private lateinit var db: GymDatabase
    private val remote = FakePlanRemote()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GymDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        db.close()
    }

    private fun sync(uid: String?) = PlanSync(db.planDao(), remote, FakeUidAuth(uid))

    private suspend fun seed(id: String, status: PlanStatus, uid: String = "u1", state: SyncState = SyncState.PENDING) =
        db.planDao().upsert(samplePlan(id = id, uid = uid, status = status).toEntity(state))

    private suspend fun stateOf(id: String) = db.planDao().get(id)!!.syncState

    // runBlocking: runTest virtual time would fire the upload timeout while Room runs on its executor.
    @Test fun uploadsActiveAndArchivedPendingAndMarksSynced() = runBlocking {
        seed("act", PlanStatus.ACTIVE)
        seed("arch", PlanStatus.ARCHIVED)
        seed("old", PlanStatus.ARCHIVED, state = SyncState.SYNCED)
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded.map { it.id }).containsExactly("act", "arch")
        assertThat(stateOf("act")).isEqualTo(SyncState.SYNCED)
        assertThat(stateOf("arch")).isEqualTo(SyncState.SYNCED)
    }

    @Test fun proposedNeverUploaded() = runBlocking {
        seed("prop", PlanStatus.PROPOSED)
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded).isEmpty()
        assertThat(stateOf("prop")).isEqualTo(SyncState.PENDING)
    }

    @Test fun uploadOnlyCurrentUid() = runBlocking {
        seed("mine", PlanStatus.ACTIVE)
        seed("theirs", PlanStatus.ACTIVE, uid = "u2")
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded.map { it.id }).containsExactly("mine")
        assertThat(stateOf("theirs")).isEqualTo(SyncState.PENDING)
    }

    @Test fun failureReturnsRetryAndKeepsPending() = runBlocking {
        seed("act", PlanStatus.ACTIVE)
        remote.uploadError = IOException("boom")
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.retry())
        assertThat(stateOf("act")).isEqualTo(SyncState.PENDING)
    }

    @Test fun editedAfterUploadStaysPending() = runBlocking {
        seed("act", PlanStatus.ACTIVE)
        remote.onUpload = {
            val row = db.planDao().get("act")!!
            db.planDao().upsert(row.copy(updatedAt = row.updatedAt + 1, syncState = SyncState.PENDING))
        }
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(stateOf("act")).isEqualTo(SyncState.PENDING)
    }

    @Test fun undecodableRowIsSkippedWithoutRetryAndStaysPending() = runBlocking {
        seed("bad", PlanStatus.ARCHIVED)
        db.planDao().upsert(db.planDao().get("bad")!!.copy(daysJson = "not json"))
        seed("good", PlanStatus.ACTIVE)
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded.map { it.id }).containsExactly("good")
        assertThat(stateOf("bad")).isEqualTo(SyncState.PENDING)
        assertThat(stateOf("good")).isEqualTo(SyncState.SYNCED)
    }

    @Test fun signedOutUploadsNothing()= runBlocking {
        seed("act", PlanStatus.ACTIVE)
        assertThat(sync(null).uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded).isEmpty()
    }

    @Test fun failingRowDoesNotBlockLaterRows() = runBlocking {
        seed("first", PlanStatus.ARCHIVED)
        seed("second", PlanStatus.ACTIVE)
        var calls = 0
        remote.onUpload = { if (calls++ == 0) throw IOException("boom") }
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.retry())
        assertThat(remote.uploaded).hasSize(1)
        // Rows upload ordered by (createdAt, id), so "first" is the one that failed.
        assertThat(listOf("first", "second").map { stateOf(it) })
            .containsExactly(SyncState.PENDING, SyncState.SYNCED).inOrder()
    }
}
