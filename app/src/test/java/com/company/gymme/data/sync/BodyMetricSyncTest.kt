package com.company.gymme.data.sync

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.data.body.BodyMetricEntity
import com.company.gymme.data.body.BodyMetricRemoteDataSource
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.testing.FakeBodyMetricRemote
import com.company.gymme.testing.FakeUidAuth
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class BodyMetricSyncTest {
    private lateinit var db: GymDatabase
    private val remote = FakeBodyMetricRemote()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GymDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        db.close()
    }

    private val dao get() = db.bodyMetricDao()

    private fun sync(uid: String? = "u1") = BodyMetricSync(dao, remote, FakeUidAuth(uid))

    private suspend fun seed(
        date: String,
        deleted: Boolean = false,
        state: SyncState = SyncState.PENDING,
        updatedAt: Long = 1_000,
        uid: String = "u1",
    ) = dao.upsert(BodyMetricEntity(uid, date, 70.5, 80, deleted, updatedAt, state))

    // runBlocking: runTest virtual time would fire the upload timeout while Room runs on its executor.
    @Test fun uploadsPendingRowAndMarksItSynced() = runBlocking {
        seed("2026-03-02")
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded.single().metric).isEqualTo(BodyMetric(LocalDate.of(2026, 3, 2), 70.5, 80))
        assertThat(remote.uploaded.single().updatedAt).isEqualTo(1_000L)
        assertThat(dao.get("u1", "2026-03-02")!!.syncState).isEqualTo(SyncState.SYNCED)
    }

    @Test fun deletesTombstoneRemotelyThenLocally() = runBlocking {
        seed("2026-03-02", deleted = true)
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(remote.deleted).containsExactly(LocalDate.of(2026, 3, 2))
        assertThat(dao.get("u1", "2026-03-02")).isNull()
    }

    @Test fun syncedRowsAndOtherUsersAreNotUploaded() = runBlocking {
        seed("2026-03-02", state = SyncState.SYNCED)
        seed("2026-03-03", uid = "u2")
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded).isEmpty()
    }

    @Test fun signedOutDoesNothing() = runBlocking {
        seed("2026-03-02")
        assertThat(sync(null).uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded).isEmpty()
    }

    @Test fun uploadFailureRetriesAndKeepsRowPending() = runBlocking {
        seed("2026-03-02")
        remote.uploadError = IOException("boom")
        assertThat(sync().uploadPending()).isEqualTo(Result.retry())
        assertThat(dao.get("u1", "2026-03-02")!!.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun deleteFailureRetriesAndKeepsTombstone() = runBlocking {
        seed("2026-03-02", deleted = true)
        remote.deleteError = IOException("boom")
        assertThat(sync().uploadPending()).isEqualTo(Result.retry())
        assertThat(dao.get("u1", "2026-03-02")!!.deleted).isTrue()
    }

    @Test fun rowEditedDuringUploadStaysPending() = runBlocking {
        seed("2026-03-02")
        remote.onUpload = { seed("2026-03-02", updatedAt = 2_000) }
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        val row = dao.get("u1", "2026-03-02")!!
        assertThat(row.syncState).isEqualTo(SyncState.PENDING)
        assertThat(row.updatedAt).isEqualTo(2_000L)
    }

    @Test fun tombstoneRevivedDuringDeleteIsKept() = runBlocking {
        seed("2026-03-02", deleted = true)
        val racing = object : BodyMetricRemoteDataSource by remote {
            override suspend fun delete(uid: String, date: LocalDate) {
                remote.delete(uid, date)
                seed("2026-03-02", updatedAt = 2_000)
            }
        }
        BodyMetricSync(dao, racing, FakeUidAuth("u1")).uploadPending()
        val row = dao.get("u1", "2026-03-02")!!
        assertThat(row.deleted).isFalse()
        assertThat(row.syncState).isEqualTo(SyncState.PENDING)
    }
}
