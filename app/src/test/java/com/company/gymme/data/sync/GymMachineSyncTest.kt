package com.company.gymme.data.sync

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.gym.toEntity
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.sampleMachine
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

private class RecordingPhotos : MachinePhotos {
    val deleted = mutableListOf<String>()
    override fun dirFor(machineId: String) = File("machines/$machineId")
    override fun deleteFor(machineId: String) {
        deleted += machineId
    }
    override fun deleteAll() = Unit
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class GymMachineSyncTest {
    private lateinit var db: GymDatabase
    private val remote = FakeGymMachineRemote()
    private val photos = RecordingPhotos()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GymDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        db.close()
    }

    private val dao get() = db.gymMachineDao()

    private fun sync(uid: String? = "u1") = GymMachineSync(dao, remote, photos, FakeUidAuth(uid))

    private suspend fun seed(
        id: String,
        uid: String = "u1",
        deleted: Boolean = false,
        everSynced: Boolean = false,
        state: SyncState = SyncState.PENDING,
        photo: String? = null,
        sticker: String? = null,
        updatedAt: Long = 1_000,
        createdAt: Long = 500,
    ) = dao.upsert(
        sampleMachine(id, uid, photo, sticker, updatedAt = updatedAt).copy(createdAt = createdAt)
            .toEntity(state, deleted, everSynced),
    )

    private fun jpg(name: String) = File.createTempFile(name, ".jpg").also { it.deleteOnExit() }

    // runBlocking: runTest virtual time would fire the upload timeout while Room runs on its executor.
    @Test fun uploadsPhotoThenDocAndMarksSynced() = runBlocking {
        val photo = jpg("photo")
        val sticker = jpg("sticker")
        seed("m1", photo = photo.path, sticker = sticker.path)
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(remote.photoUploads).containsExactly("m1/machine.jpg", "m1/sticker.jpg").inOrder()
        assertThat(remote.uploaded).hasSize(1)
        assertThat(remote.uploaded[0].photoUrl).isEqualTo("https://photos/u1/m1/machine.jpg")
        assertThat(remote.uploaded[0].stickerPhotoUrl).isEqualTo("https://photos/u1/m1/sticker.jpg")
        val row = dao.get("m1")!!
        assertThat(row.syncState).isEqualTo(SyncState.SYNCED)
        assertThat(row.everSynced).isTrue()
        assertThat(row.photoUrl).isEqualTo("https://photos/u1/m1/machine.jpg")
        assertThat(row.updatedAt).isEqualTo(1_000L)
        assertThat(row.localPhotoPath).isEqualTo(photo.path)
    }

    @Test fun photoWithUrlAlreadySetIsNotUploadedAgain() = runBlocking {
        val photo = jpg("photo")
        dao.upsert(
            sampleMachine("m1", localPhotoPath = photo.path, photoUrl = "https://old").toEntity(SyncState.PENDING),
        )
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(remote.photoUploads).isEmpty()
        assertThat(remote.uploaded[0].photoUrl).isEqualTo("https://old")
    }

    @Test fun missingLocalFileIsIgnored() = runBlocking {
        seed("m1", photo = "/does/not/exist.jpg")
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(remote.photoUploads).isEmpty()
        assertThat(remote.uploaded[0].photoUrl).isNull()
        assertThat(dao.get("m1")!!.syncState).isEqualTo(SyncState.SYNCED)
    }

    @Test fun failingRowDoesNotStopTheNextAndRetries() = runBlocking {
        seed("first", createdAt = 1)
        seed("second", createdAt = 2)
        var calls = 0
        remote.onUpload = { if (calls++ == 0) throw IOException("boom") }
        assertThat(sync().uploadPending()).isEqualTo(Result.retry())
        assertThat(remote.uploaded.map { it.id }).containsExactly("second")
        assertThat(dao.get("first")!!.syncState).isEqualTo(SyncState.PENDING)
        assertThat(dao.get("second")!!.syncState).isEqualTo(SyncState.SYNCED)
    }

    @Test fun photoFailureRetriesAndSkipsDoc() = runBlocking {
        seed("m1", photo = jpg("photo").path)
        remote.photoError = IOException("boom")
        assertThat(sync().uploadPending()).isEqualTo(Result.retry())
        assertThat(remote.uploaded).isEmpty()
        assertThat(dao.get("m1")!!.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun tombstoneDeletesRemoteThenRowAndFiles() = runBlocking {
        seed("m1", deleted = true, everSynced = true)
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(remote.deleted).containsExactly("m1")
        assertThat(remote.uploaded).isEmpty()
        assertThat(dao.get("m1")).isNull()
        assertThat(photos.deleted).containsExactly("m1").inOrder()
    }

    @Test fun tombstoneDeleteFailureKeepsRowAndRetries() = runBlocking {
        seed("m1", deleted = true, everSynced = true)
        remote.deleteError = IOException("boom")
        assertThat(sync().uploadPending()).isEqualTo(Result.retry())
        assertThat(dao.get("m1")).isNotNull()
        assertThat(photos.deleted).isEmpty()
    }

    @Test fun editedDuringUploadStaysPending() = runBlocking {
        seed("m1")
        remote.onUpload = {
            val row = dao.get("m1")!!
            dao.upsert(row.copy(updatedAt = row.updatedAt + 1, syncState = SyncState.PENDING))
        }
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(dao.get("m1")!!.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun removedDuringUploadDeletesTheOrphanedDoc() = runBlocking {
        seed("m1")
        remote.onUpload = { dao.deleteRow("m1") }
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded).hasSize(1)
        assertThat(remote.deleted).containsExactly("m1").inOrder()
    }

    @Test fun orphanDeleteFailureIsOnlyLogged() = runBlocking {
        seed("m1")
        remote.onUpload = { dao.deleteRow("m1") }
        remote.deleteError = IOException("boom")
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
    }

    @Test fun undecodableRowIsSkippedWithoutRetry() = runBlocking {
        seed("bad")
        dao.upsert(dao.get("bad")!!.copy(source = "ROBOT"))
        seed("good", createdAt = 600)
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded.map { it.id }).containsExactly("good")
        assertThat(dao.get("bad")!!.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun onlyCurrentUidAndSignedOutUploadsNothing() = runBlocking {
        seed("mine")
        seed("theirs", uid = "u2")
        assertThat(sync(null).uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded).isEmpty()
        assertThat(sync().uploadPending()).isEqualTo(Result.success())
        assertThat(remote.uploaded.map { it.id }).containsExactly("mine")
        assertThat(dao.get("theirs")!!.syncState).isEqualTo(SyncState.PENDING)
    }
}
