package com.company.gymme.data.sync

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.gym.toEntity
import com.company.gymme.data.plan.toEntity
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.FakePlanRemote
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.samplePlan
import com.company.gymme.testing.sampleMachine
import com.company.gymme.testing.sampleProfile
import com.company.gymme.testing.sampleSession
import com.company.gymme.testing.seed
import com.company.gymme.testing.testGroups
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
class SyncRunnerTest {
    private lateinit var db: GymDatabase
    private val profileRemote = FakeProfileRemote()
    private val sessionRemote = FakeSessionRemote()
    private val planRemote = FakePlanRemote()
    private val machineRemote = FakeGymMachineRemote()
    private val bodyRemote = com.company.gymme.testing.FakeBodyMetricRemote()

    @Before fun setUp() {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(ApplicationProvider.getApplicationContext())
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), GymDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        db.close()
    }

    private fun runner(): SyncRunner {
        val auth = FakeUidAuth("u1")
        return SyncRunner(
            ProfileSync(db.profileDao(), profileRemote, auth),
            SessionSync(db.workoutDao(), sessionRemote, auth),
            PlanSync(db.planDao(), planRemote, auth),
            GymMachineSync(
                db.gymMachineDao(), machineRemote,
                object : MachinePhotos {
                    override fun dirFor(machineId: String) = java.io.File("machines/$machineId")
                    override fun deleteFor(machineId: String) = Unit
                    override fun deleteAll() = Unit
                },
                auth,
            ),
            BodyMetricSync(db.bodyMetricDao(), bodyRemote, auth),
            GroupSync(testGroups(db, ApplicationProvider.getApplicationContext()), auth),
        )
    }

    private suspend fun seedAll() {
        db.profileDao().upsert(sampleProfile().toEntity(SyncState.PENDING))
        db.seed(sampleSession())
        db.planDao().upsert(samplePlan().toEntity(SyncState.PENDING))
        db.gymMachineDao().upsert(sampleMachine().toEntity(SyncState.PENDING))
        db.bodyMetricDao().upsert(com.company.gymme.data.body.BodyMetricEntity("u1", "2026-03-02", 70.0, null, false, 1, SyncState.PENDING))
    }

    @Test fun successWhenAllSucceed() = runBlocking {
        seedAll()
        assertThat(runner().run()).isEqualTo(Result.success())
        assertThat(profileRemote.uploaded).hasSize(1)
        assertThat(sessionRemote.uploaded).hasSize(1)
        assertThat(planRemote.uploaded).hasSize(1)
        assertThat(machineRemote.uploaded).hasSize(1)
        assertThat(bodyRemote.uploaded).hasSize(1)
    }

    @Test fun retryIfSessionsRetry() = runBlocking {
        seedAll()
        sessionRemote.uploadError = IOException("boom")
        assertThat(runner().run()).isEqualTo(Result.retry())
        assertThat(profileRemote.uploaded).hasSize(1) // a failing session upload does not skip the profile
    }

    @Test fun retryIfProfileRetries() = runBlocking {
        seedAll()
        profileRemote.uploadError = IOException("boom")
        assertThat(runner().run()).isEqualTo(Result.retry())
        assertThat(sessionRemote.uploaded).hasSize(1) // and the other way round
        assertThat(planRemote.uploaded).hasSize(1)
    }

    @Test fun retryIfPlansRetry() = runBlocking {
        seedAll()
        planRemote.uploadError = IOException("boom")
        assertThat(runner().run()).isEqualTo(Result.retry())
        assertThat(profileRemote.uploaded).hasSize(1)
        assertThat(sessionRemote.uploaded).hasSize(1)
    }

    @Test fun retryIfOnlyMachinesRetry() = runBlocking {
        seedAll()
        machineRemote.uploadError = IOException("boom")
        assertThat(runner().run()).isEqualTo(Result.retry())
        assertThat(profileRemote.uploaded).hasSize(1)
        assertThat(sessionRemote.uploaded).hasSize(1)
        assertThat(planRemote.uploaded).hasSize(1)
    }
}
