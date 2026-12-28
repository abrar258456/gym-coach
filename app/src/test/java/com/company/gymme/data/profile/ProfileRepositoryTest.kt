package com.company.gymme.data.profile

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.OnboardingDraftEntity
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.sync.SyncScheduler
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

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ProfileRepositoryTest {
    private lateinit var db: GymDatabase
    private lateinit var workManager: WorkManager
    private lateinit var repo: ProfileRepository

    @Before fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        workManager = WorkManager.getInstance(context)
        db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = ProfileRepository(
            db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(),
            SyncScheduler(workManager), Clock { 1000L },
        )
    }

    @After fun tearDown() {
        db.close()
    }

    @Test fun saveStoresPendingWithNewTimestampAndTriggersSync() = runTest {
        repo.save(sampleProfile(updatedAt = 5))
        val row = db.profileDao().get("u1")!!
        assertThat(row.syncState).isEqualTo(SyncState.PENDING)
        assertThat(row.updatedAt).isEqualTo(1000L)
        assertThat(workManager.getWorkInfosForUniqueWork(SyncScheduler.ONE_TIME_WORK).get()).hasSize(1)
        assertThat(repo.observe("u1").first()?.updatedAt).isEqualTo(1000L)
        assertThat(repo.getLocal("u1")?.name).isEqualTo("A")
    }

    @Test fun storeFromRemoteIsSynced() = runTest {
        repo.storeFromRemote(sampleProfile(updatedAt = 77))
        val row = db.profileDao().get("u1")!!
        assertThat(row.syncState).isEqualTo(SyncState.SYNCED)
        assertThat(row.updatedAt).isEqualTo(77L)
    }

    @Test fun clearLocalRemovesProfileAndDraft() = runTest {
        repo.save(sampleProfile())
        db.onboardingDraftDao().upsert(
            OnboardingDraftEntity(
                uid = "u1", step = 2, name = null, sex = null, age = null, heightCm = null,
                weightKg = null, waistCm = null, goals = emptySet(), focusAreas = emptySet(),
                injuries = emptySet(), injuriesAnswered = false, trainingDays = emptySet(), updatedAt = 1,
            ),
        )
        repo.clearLocal()
        assertThat(db.profileDao().get("u1")).isNull()
        assertThat(db.onboardingDraftDao().get("u1")).isNull()
    }

    @Test fun hasPendingTrueOnlyForPendingRow() = runTest {
        assertThat(repo.hasPending("u1")).isFalse()
        db.profileDao().upsert(sampleProfile().toEntity(SyncState.SYNCED))
        assertThat(repo.hasPending("u1")).isFalse()
        repo.save(sampleProfile())
        assertThat(repo.hasPending("u1")).isTrue()
    }
}
