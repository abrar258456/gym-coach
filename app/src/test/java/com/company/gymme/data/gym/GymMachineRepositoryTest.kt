package com.company.gymme.data.gym

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.exercise.LibraryMetaEntity
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.gym.model.GymMachine
import com.company.gymme.gym.model.MachineSource
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.sampleMachine
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

private class FakePhotos : MachinePhotos {
    val deleted = mutableListOf<String>()
    var deleteAllCalls = 0
    override fun dirFor(machineId: String) = File("machines/$machineId")
    override fun deleteFor(machineId: String) {
        deleted += machineId
    }
    override fun deleteAll() {
        deleteAllCalls++
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class GymMachineRepositoryTest {
    private lateinit var db: GymDatabase
    private lateinit var workManager: WorkManager
    private lateinit var photos: FakePhotos
    private val remote = FakeGymMachineRemote()
    private lateinit var repo: GymMachineRepository
    private var now = 1_000L

    @Before fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        workManager = WorkManager.getInstance(context)
        db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).allowMainThreadQueries().build()
        photos = FakePhotos()
        repo = GymMachineRepository(db.gymMachineDao(), db, photos, remote, SyncScheduler(workManager), Clock { now })
    }

    @After fun tearDown() {
        db.close()
    }

    private fun machine(id: String = "m1", uid: String = "u1") = GymMachine(
        id = id, uid = uid, name = "Chest press", exerciseIds = listOf("chest_press", "incline_press"),
        source = MachineSource.AI, confidence = 0.9, localPhotoPath = "/p.jpg", localStickerPath = null,
        photoUrl = null, stickerPhotoUrl = null, createdAt = 0, updatedAt = 0,
    )

    private fun syncWork() = workManager.getWorkInfosForUniqueWork(SyncScheduler.ONE_TIME_WORK).get()

    @Test fun exerciseIdsIsTheUnionOfTheUsersMachines() = runTest {
        repo.save(machine("m1"))
        repo.save(machine("m2").copy(exerciseIds = listOf("incline_press", "lat_pulldown")))
        repo.save(machine("m3", uid = "u2").copy(exerciseIds = listOf("leg_press")))
        assertThat(repo.exerciseIds("u1")).containsExactly("chest_press", "incline_press", "lat_pulldown")
        assertThat(repo.observeExerciseIds("u1").first()).containsExactly("chest_press", "incline_press", "lat_pulldown")
        assertThat(repo.exerciseIds("nobody")).isEmpty()
    }

    @Test fun exerciseIdsIgnoreRemovedMachines() = runTest {
        repo.save(machine("m1"))
        repo.save(machine("m2").copy(exerciseIds = listOf("lat_pulldown")))
        // Uploaded once, so its removal leaves a tombstone row.
        db.gymMachineDao().markSynced("m2", now)
        repo.remove("m2")
        assertThat(db.gymMachineDao().get("m2")!!.deleted).isTrue()
        assertThat(repo.exerciseIds("u1")).containsExactly("chest_press", "incline_press")
        assertThat(repo.observeExerciseIds("u1").first()).containsExactly("chest_press", "incline_press")
        repo.remove("m1")
        assertThat(repo.exerciseIds("u1")).isEmpty()
    }

    @Test fun saveThenObserveAllReturnsIt() = runTest {
        repo.save(machine())
        val all = repo.observeAll("u1").first()
        assertThat(all).hasSize(1)
        assertThat(all[0].exerciseIds).containsExactly("chest_press", "incline_press").inOrder()
        assertThat(all[0].createdAt).isEqualTo(1_000L)
        assertThat(all[0].updatedAt).isEqualTo(1_000L)
        assertThat(syncWork()).isNotEmpty()
    }

    @Test fun saveTwiceKeepsCreatedAtBumpsUpdatedAtAndIsPending() = runTest {
        repo.save(machine())
        db.gymMachineDao().markSynced("m1", 1_000L)
        now = 2_000L
        repo.save(machine().copy(name = "Renamed"))
        val row = db.gymMachineDao().get("m1")!!
        assertThat(row.createdAt).isEqualTo(1_000L)
        assertThat(row.updatedAt).isEqualTo(2_000L)
        assertThat(row.syncState).isEqualTo(SyncState.PENDING)
        assertThat(row.everSynced).isTrue()
        assertThat(row.name).isEqualTo("Renamed")
    }

    @Test fun observeAllIsNewestFirstAndFiltersByUid() = runTest {
        repo.save(machine("a"))
        now = 2_000L
        repo.save(machine("b"))
        repo.save(machine("c", uid = "u2"))
        assertThat(repo.observeAll("u1").first().map { it.id }).containsExactly("b", "a").inOrder()
        assertThat(repo.observeAll("u2").first().map { it.id }).containsExactly("c")
    }

    @Test fun removeNeverSyncedDeletesRowAndPhotos() = runTest {
        repo.save(machine())
        repo.remove("m1")
        assertThat(db.gymMachineDao().get("m1")).isNull()
        assertThat(photos.deleted).containsExactly("m1")
        assertThat(repo.hasUnsent("u1")).isFalse()
    }

    @Test fun removeNeverSyncedWithUploadedPhotosBecomesATombstoneSoSyncDeletesThem() = runTest {
        repo.save(machine().copy(photoUrl = "https://p"))
        repo.remove("m1")
        assertThat(repo.observe("m1").first()).isNull()
        val pending = db.gymMachineDao().pending("u1")
        assertThat(pending.map { it.id }).containsExactly("m1")
        assertThat(pending[0].deleted).isTrue()
        assertThat(repo.hasUnsent("u1")).isTrue()

        repo.save(machine("m2").copy(stickerPhotoUrl = "https://s"))
        repo.remove("m2")
        assertThat(db.gymMachineDao().get("m2")!!.deleted).isTrue()
    }

    @Test fun removeSyncedRowLeavesAHiddenTombstone() = runTest {
        repo.save(machine())
        db.gymMachineDao().markSynced("m1", 1_000L)
        now = 2_000L
        repo.remove("m1")
        assertThat(repo.observeAll("u1").first()).isEmpty()
        assertThat(repo.observe("m1").first()).isNull()
        val pending = db.gymMachineDao().pending("u1")
        assertThat(pending.map { it.id }).containsExactly("m1")
        assertThat(pending[0].deleted).isTrue()
        assertThat(photos.deleted).isEmpty()
        assertThat(repo.hasUnsent("u1")).isTrue()
    }

    @Test fun removeUnknownOrAlreadyRemovedIsANoOp() = runTest {
        repo.remove("nope")
        repo.save(machine())
        db.gymMachineDao().markSynced("m1", 1_000L)
        now = 2_000L
        repo.remove("m1")
        now = 3_000L
        repo.remove("m1")
        assertThat(db.gymMachineDao().get("m1")!!.updatedAt).isEqualTo(2_000L)
    }

    @Test fun saveOfATombstonedMachineUndeletesIt() = runTest {
        repo.save(machine())
        db.gymMachineDao().markSynced("m1", 1_000L)
        repo.remove("m1")
        repo.save(machine())
        assertThat(repo.observe("m1").first()).isNotNull()
        assertThat(db.gymMachineDao().get("m1")!!.deleted).isFalse()
    }

    @Test fun markSyncedWithStaleUpdatedAtLeavesPending() = runTest {
        repo.save(machine())
        now = 2_000L
        repo.save(machine())
        db.gymMachineDao().markSynced("m1", 1_000L)
        assertThat(db.gymMachineDao().get("m1")!!.syncState).isEqualTo(SyncState.PENDING)
        assertThat(repo.hasUnsent("u1")).isTrue()
        db.gymMachineDao().markSynced("m1", 2_000L)
        val row = db.gymMachineDao().get("m1")!!
        assertThat(row.syncState).isEqualTo(SyncState.SYNCED)
        assertThat(row.everSynced).isTrue()
        assertThat(repo.hasUnsent("u1")).isFalse()
    }

    @Test fun clearLocalRemovesRowsAndOnlyMachineMarkers() = runTest {
        repo.save(machine())
        val dao = db.gymMachineDao()
        dao.setMarker(LibraryMetaEntity(GymMachineRepository.pullMarkerKey("u1"), 1))
        dao.setMarker(LibraryMetaEntity("plans_pulled:u1", 1))
        repo.clearLocal()
        assertThat(dao.get("m1")).isNull()
        assertThat(dao.hasMarker("machines_pulled:u1")).isFalse()
        assertThat(dao.hasMarker("plans_pulled:u1")).isTrue()
        assertThat(photos.deleteAllCalls).isEqualTo(1)
    }

    @Test fun removeOfASyncedTombstoneDoesNotMakeItPendingAgain() = runTest {
        repo.save(machine())
        db.gymMachineDao().markSynced("m1", 1_000L)
        now = 2_000L
        repo.remove("m1")
        db.gymMachineDao().markSynced("m1", 2_000L)
        now = 3_000L
        repo.remove("m1")
        val row = db.gymMachineDao().get("m1")!!
        assertThat(row.syncState).isEqualTo(SyncState.SYNCED)
        assertThat(row.updatedAt).isEqualTo(2_000L)
    }

    @Test fun pullInsertsSyncedRowsWithoutLocalPathsAndSetsMarker() = runTest {
        remote.fetchResult = listOf(sampleMachine("a", photoUrl = "https://x"), sampleMachine("b"))
        repo.pullOnce("u1")
        val a = db.gymMachineDao().get("a")!!
        assertThat(a.syncState).isEqualTo(SyncState.SYNCED)
        assertThat(a.everSynced).isTrue()
        assertThat(a.deleted).isFalse()
        assertThat(a.localPhotoPath).isNull()
        assertThat(a.photoUrl).isEqualTo("https://x")
        assertThat(repo.observeAll("u1").first()).hasSize(2)
        assertThat(db.gymMachineDao().hasMarker("machines_pulled:u1")).isTrue()
    }

    @Test fun pullNeverOverwritesALocalRowOrResurrectsATombstone() = runTest {
        repo.save(machine("local").copy(name = "Mine"))
        repo.save(machine("gone"))
        db.gymMachineDao().markSynced("gone", 1_000L)
        repo.remove("gone")
        remote.fetchResult = listOf(sampleMachine("local"), sampleMachine("gone"))
        repo.pullOnce("u1")
        assertThat(db.gymMachineDao().get("local")!!.name).isEqualTo("Mine")
        assertThat(db.gymMachineDao().get("gone")!!.deleted).isTrue()
        assertThat(repo.observeAll("u1").first().map { it.id }).containsExactly("local")
    }

    @Test fun secondPullDoesNotFetch() = runTest {
        repo.pullOnce("u1")
        repo.pullOnce("u1")
        assertThat(remote.fetchCalls).isEqualTo(1)
    }

    @Test fun pullFailureThrowsAndSetsNoMarker() = runTest {
        remote.fetchError = java.io.IOException("offline")
        var thrown: Exception? = null
        try {
            repo.pullOnce("u1")
        } catch (e: java.io.IOException) {
            thrown = e
        }
        assertThat(thrown).isNotNull()
        assertThat(db.gymMachineDao().hasMarker("machines_pulled:u1")).isFalse()
        remote.fetchError = null
        repo.pullOnce("u1")
        assertThat(remote.fetchCalls).isEqualTo(2)
    }

    @Test fun pullSettledAfterASuccessOrAFailure() = runTest {
        assertThat(repo.observePullSettled("u1").first()).isFalse()
        remote.fetchError = java.io.IOException("offline")
        runCatching { repo.pullOnce("u1") }
        assertThat(repo.observePullSettled("u1").first()).isTrue()
        assertThat(repo.observePullSettled("u2").first()).isFalse()
        repo.clearLocal()
        assertThat(repo.observePullSettled("u1").first()).isFalse()
        remote.fetchError = null
        repo.pullOnce("u1")
        assertThat(repo.observePullSettled("u1").first()).isTrue()
    }
}
