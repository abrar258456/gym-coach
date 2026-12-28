package com.company.gymme.data.sync

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.sync.SyncScheduler.Companion.ONE_TIME_WORK
import com.company.gymme.data.sync.SyncScheduler.Companion.PERIODIC_WORK
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SyncSchedulerTest {
    private lateinit var context: Context
    private lateinit var workManager: WorkManager
    private lateinit var scheduler: SyncScheduler

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        workManager = WorkManager.getInstance(context)
        scheduler = SyncScheduler(workManager)
    }

    @Test fun schedulePeriodicEnqueuesOneJobRequiringNetwork() {
        scheduler.schedulePeriodic()
        val infos = workManager.getWorkInfosForUniqueWork(PERIODIC_WORK).get()
        assertThat(infos).hasSize(1)
        assertThat(infos[0].state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(infos[0].constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
    }

    @Test fun schedulePeriodicTwiceKeepsSingleJob() {
        scheduler.schedulePeriodic()
        val first = workManager.getWorkInfosForUniqueWork(PERIODIC_WORK).get()
        scheduler.schedulePeriodic()
        val second = workManager.getWorkInfosForUniqueWork(PERIODIC_WORK).get()
        assertThat(second).hasSize(1)
        assertThat(second[0].id).isEqualTo(first[0].id)
    }

    @Test fun syncNowEnqueuesOneTimeJobRequiringNetwork() {
        scheduler.syncNow()
        val infos = workManager.getWorkInfosForUniqueWork(ONE_TIME_WORK).get()
        assertThat(infos).hasSize(1)
        assertThat(infos[0].state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(infos[0].constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
    }

    @Test fun syncNowWhileEnqueuedDoesNotDropRequest() {
        scheduler.syncNow()
        scheduler.syncNow()
        val states = workManager.getWorkInfosForUniqueWork(ONE_TIME_WORK).get().map { it.state }
        assertThat(states).containsExactly(WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED)
    }
}
