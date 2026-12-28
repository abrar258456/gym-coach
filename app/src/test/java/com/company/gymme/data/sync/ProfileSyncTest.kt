package com.company.gymme.data.sync

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import com.company.gymme.auth.AuthRepository
import com.company.gymme.auth.AuthResult
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.sampleProfile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

private class FakeAuth(uid: String?) : AuthRepository {
    override val currentUid: StateFlow<String?> = MutableStateFlow(uid)
    override suspend fun signUp(email: String, password: String): AuthResult = AuthResult.Success
    override suspend fun signIn(email: String, password: String): AuthResult = AuthResult.Success
    override suspend fun sendPasswordReset(email: String): AuthResult = AuthResult.Success
    override fun signOut() = Unit
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ProfileSyncTest {
    private lateinit var db: GymDatabase
    private val remote = FakeProfileRemote()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GymDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        db.close()
    }

    private fun sync(uid: String?) = ProfileSync(db.profileDao(), remote, FakeAuth(uid))

    @Test fun uploadsPendingAndMarksSynced() = runTest {
        db.profileDao().upsert(sampleProfile(updatedAt = 5).toEntity(SyncState.PENDING))
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded.map { it.uid }).containsExactly("u1")
        assertThat(db.profileDao().get("u1")!!.syncState).isEqualTo(SyncState.SYNCED)
    }

    // runBlocking: runTest virtual time would fire the upload timeout while Room runs on its executor.
    @Test fun keepsPendingWhenEditedDuringUpload() = runBlocking {
        db.profileDao().upsert(sampleProfile(updatedAt = 5).toEntity(SyncState.PENDING))
        remote.onUpload = {
            db.profileDao().upsert(sampleProfile(updatedAt = 6).toEntity(SyncState.PENDING))
        }
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
        val row = db.profileDao().get("u1")!!
        assertThat(row.syncState).isEqualTo(SyncState.PENDING)
        assertThat(row.updatedAt).isEqualTo(6L)
    }

    @Test fun retryOnUploadFailure() = runTest {
        db.profileDao().upsert(sampleProfile().toEntity(SyncState.PENDING))
        remote.uploadError = IOException("boom")
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.retry())
        assertThat(db.profileDao().get("u1")!!.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun skipsRowsOfOtherUser() = runTest {
        db.profileDao().upsert(sampleProfile(uid = "a").toEntity(SyncState.PENDING))
        assertThat(sync("b").uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded).isEmpty()
        assertThat(db.profileDao().get("a")!!.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun successWhenNothingPending() = runTest {
        assertThat(sync("u1").uploadPending()).isEqualTo(Result.success())
    }
}
