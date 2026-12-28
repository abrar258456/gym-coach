package com.company.gymme.data.body

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.testing.FakeBodyMetricRemote
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.sampleProfile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class BodyMetricRepositoryTest {
    private lateinit var db: GymDatabase
    private lateinit var workManager: WorkManager
    private val remote = FakeBodyMetricRemote()
    private lateinit var repo: BodyMetricRepository
    private lateinit var profiles: ProfileRepository
    private val today = LocalDate.of(2026, 6, 15)
    private var now = today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Before fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        workManager = WorkManager.getInstance(context)
        db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).allowMainThreadQueries().build()
        val scheduler = SyncScheduler(workManager)
        profiles = ProfileRepository(db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(), scheduler, Clock { now })
        repo = BodyMetricRepository(db.bodyMetricDao(), db, remote, profiles, scheduler, Clock { now })
    }

    @After fun tearDown() {
        db.close()
    }

    private fun d(daysAgo: Long) = today.minusDays(daysAgo)
    private fun m(daysAgo: Long = 0, weight: Double? = 70.0, waist: Int? = 80) = BodyMetric(d(daysAgo), weight, waist)
    private suspend fun live() = repo.observe("u1").first()
    private suspend fun seedProfile() = db.profileDao().upsert(sampleProfile().toEntity(SyncState.SYNCED))
    private fun syncWork() = workManager.getWorkInfosForUniqueWork(SyncScheduler.ONE_TIME_WORK).get()

    @Test fun saveThenObserveIsDateAscending() = runTest {
        assertThat(repo.save("u1", m(0))).isEqualTo(SaveResult.SAVED)
        repo.save("u1", m(5, 71.0, null))
        assertThat(live()).containsExactly(m(5, 71.0, null), m(0)).inOrder()
        assertThat(db.bodyMetricDao().get("u1", d(0).toString())!!.syncState).isEqualTo(SyncState.PENDING)
        assertThat(syncWork()).isNotEmpty()
    }

    @Test fun sameDateReplaces() = runTest {
        repo.save("u1", m(0, 70.0, 80))
        repo.save("u1", m(0, 69.0, null))
        assertThat(live()).containsExactly(m(0, 69.0, null))
    }

    @Test fun invalidEntriesAreRejectedAndNothingIsStored() = runTest {
        val bad = listOf(m(0, weight = 29.9), m(0, weight = 250.1), m(0, waist = 39), m(0, waist = 201), m(0, null, null), m(-1))
        for (entry in bad) assertThat(repo.save("u1", entry)).isEqualTo(SaveResult.INVALID)
        assertThat(live()).isEmpty()
        assertThat(repo.hasUnsent("u1")).isFalse()
        assertThat(syncWork()).isEmpty()
    }

    @Test fun boundaryValuesAreAccepted() = runTest {
        assertThat(repo.save("u1", m(0, 30.0, 40))).isEqualTo(SaveResult.SAVED)
        assertThat(repo.save("u1", m(1, 250.0, 200))).isEqualTo(SaveResult.SAVED)
    }

    @Test fun weightIsRoundedToOneDecimal() = runTest {
        repo.save("u1", m(0, 72.46))
        assertThat(live().single().weightKg).isEqualTo(72.5)
    }

    @Test fun weightRoundsHalfUp() = runTest {
        repo.save("u1", m(0, 72.45))
        assertThat(live().single().weightKg).isEqualTo(72.5)
    }

    @Test fun deleteHidesTheRowAndLeavesAPendingTombstone() = runTest {
        repo.save("u1", m(0))
        db.bodyMetricDao().markSynced("u1", d(0).toString(), now)
        now += 1_000
        repo.delete("u1", d(0))
        assertThat(live()).isEmpty()
        val row = db.bodyMetricDao().get("u1", d(0).toString())!!
        assertThat(row.deleted).isTrue()
        assertThat(row.syncState).isEqualTo(SyncState.PENDING)
        assertThat(row.updatedAt).isEqualTo(now)
        assertThat(repo.hasUnsent("u1")).isTrue()
    }

    @Test fun deleteOfUnknownDateIsIgnored() = runTest {
        repo.delete("u1", d(3))
        assertThat(db.bodyMetricDao().get("u1", d(3).toString())).isNull()
        assertThat(syncWork()).isEmpty()
    }

    @Test fun saveAfterDeleteRevivesTheRow() = runTest {
        repo.save("u1", m(0))
        repo.delete("u1", d(0))
        now += 1_000
        repo.save("u1", m(0, 68.0, null))
        assertThat(live()).containsExactly(m(0, 68.0, null))
        assertThat(db.bodyMetricDao().get("u1", d(0).toString())!!.deleted).isFalse()
    }

    @Test fun savingTheLatestDateUpdatesProfileWithNonNullFieldsOnly() = runTest {
        seedProfile()
        repo.save("u1", m(0, 66.4, null))
        val p = profiles.getLocal("u1")!!
        assertThat(p.weightKg).isEqualTo(66.4)
        assertThat(p.waistCm).isEqualTo(70)
        assertThat(db.profileDao().get("u1")!!.syncState).isEqualTo(SyncState.PENDING)
        repo.save("u1", m(0, null, 75))
        assertThat(profiles.getLocal("u1")!!.weightKg).isEqualTo(66.4)
        assertThat(profiles.getLocal("u1")!!.waistCm).isEqualTo(75)
    }

    @Test fun savingAnOlderDateLeavesTheProfileAlone() = runTest {
        seedProfile()
        repo.save("u1", m(0, 66.0, 79))
        repo.save("u1", m(10, 90.0, 99))
        val p = profiles.getLocal("u1")!!
        assertThat(p.weightKg).isEqualTo(66.0)
        assertThat(p.waistCm).isEqualTo(79)
    }

    @Test fun aDeletedNewerEntryDoesNotBlockTheLatestRule() = runTest {
        seedProfile()
        repo.save("u1", m(0, 66.0, 79))
        repo.delete("u1", d(0))
        repo.save("u1", m(3, 65.0, 78))
        assertThat(profiles.getLocal("u1")!!.weightKg).isEqualTo(65.0)
    }

    @Test fun deletingTheLatestEntryLeavesTheProfileAlone() = runTest {
        seedProfile()
        repo.save("u1", m(0, 66.0, 79))
        repo.delete("u1", d(0))
        assertThat(profiles.getLocal("u1")!!.weightKg).isEqualTo(66.0)
    }

    @Test fun savingWithoutALocalProfileStillStoresTheEntry() = runTest {
        assertThat(repo.save("u1", m(0))).isEqualTo(SaveResult.SAVED)
        assertThat(profiles.getLocal("u1")).isNull()
    }

    @Test fun pullInsertsAbsentRowsOnlyAndSetsTheMarker() = runTest {
        repo.save("u1", m(1, 70.0, 80)) // PENDING local
        repo.save("u1", m(2))
        repo.delete("u1", d(2)) // local tombstone
        remote.fetchResult = listOf(
            RemoteBodyMetric(m(1, 99.0, 99), 1), RemoteBodyMetric(m(2, 99.0, 99), 1), RemoteBodyMetric(m(3, 65.0, null), 7),
        )
        repo.pullOnce("u1")
        assertThat(live()).containsExactly(m(3, 65.0, null), m(1, 70.0, 80)).inOrder()
        assertThat(db.bodyMetricDao().get("u1", d(1).toString())!!.syncState).isEqualTo(SyncState.PENDING)
        assertThat(db.bodyMetricDao().get("u1", d(2).toString())!!.deleted).isTrue()
        val pulled = db.bodyMetricDao().get("u1", d(3).toString())!!
        assertThat(pulled.syncState).isEqualTo(SyncState.SYNCED)
        assertThat(pulled.updatedAt).isEqualTo(7L)
        assertThat(db.bodyMetricDao().hasMarker(BodyMetricRepository.pullMarkerKey("u1"))).isTrue()
    }

    @Test fun secondPullIsANoOp() = runTest {
        repo.pullOnce("u1")
        repo.pullOnce("u1")
        assertThat(remote.fetchCalls).isEqualTo(1)
    }

    @Test fun failedPullThrowsAndLeavesNoMarker() = runTest {
        remote.fetchError = IOException("offline")
        val failure = runCatching { repo.pullOnce("u1") }.exceptionOrNull()
        assertThat(failure).isInstanceOf(IOException::class.java)
        assertThat(db.bodyMetricDao().hasMarker(BodyMetricRepository.pullMarkerKey("u1"))).isFalse()
        remote.fetchError = null
        repo.pullOnce("u1")
        assertThat(remote.fetchCalls).isEqualTo(2)
    }

    @Test fun clearLocalRemovesRowsAndMarkersSoNextPullRuns() = runTest {
        repo.save("u1", m(0))
        repo.pullOnce("u1")
        repo.clearLocal()
        assertThat(live()).isEmpty()
        repo.pullOnce("u1")
        assertThat(remote.fetchCalls).isEqualTo(2)
    }
}
