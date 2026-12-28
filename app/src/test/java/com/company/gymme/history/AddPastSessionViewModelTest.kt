package com.company.gymme.history

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.sampleSession
import com.company.gymme.testing.seed
import com.company.gymme.workout.model.WorkoutDefaults
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import com.company.gymme.data.local.toEntity
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AddPastSessionViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var profiles: com.company.gymme.data.profile.ProfileRepository
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.of(2026, 11, 11)
    private val now = at(today, 12, 0)
    private val clock = Clock { now }

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        workouts = WorkoutRepository(
            vmScope.db.workoutDao(), vmScope.db, FakeSessionRemote(),
            SyncScheduler(WorkManager.getInstance(context)), clock, IdGenerator { "past1" },
        )
        profiles = com.company.gymme.data.profile.ProfileRepository(
            vmScope.db.profileDao(), vmScope.db.onboardingDraftDao(), com.company.gymme.testing.FakeProfileRemote(),
            SyncScheduler(WorkManager.getInstance(context)), clock,
        )
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel() = vmScope.create { AddPastSessionViewModel(FakeUidAuth("u1"), workouts, profiles, clock) }

    private fun at(date: LocalDate, hour: Int, minute: Int) =
        date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    /** Submits and waits (in real time: Room answers on its own threads) until the call ends. */
    private suspend fun AddPastSessionViewModel.submitAndWait(): String? {
        var started: String? = null
        submit { started = it }
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first { !it.saving } } }
        return started
    }

    @Test fun startsWithYesterdayAtSixInTheEvening() = runTest {
        val state = newViewModel().uiState.value
        assertThat(state.today).isEqualTo(today)
        assertThat(state.date).isEqualTo(today.minusDays(1))
        assertThat(state.hour).isEqualTo(18)
        assertThat(state.minute).isEqualTo(0)
        assertThat(state.durationText).isEqualTo(WorkoutDefaults.PAST_DEFAULT_MIN.toString())
        assertThat(state.error).isNull()
    }

    @Test fun submitStoresAManualSessionAndReportsItsId() = runTest {
        val vm = newViewModel()
        assertThat(vm.submitAndWait()).isEqualTo("past1")
        val session = workouts.observeSession("past1").first()!!
        val day = today.minusDays(1)
        assertThat(session.startedAt).isEqualTo(at(day, 18, 0))
        assertThat(session.manualFinishAt).isEqualTo(at(day, 18, 45))
        assertThat(session.planDayId).isNull()
    }

    @Test fun anInvalidDurationStoresNothing() = runTest {
        for (text in listOf("4", "301", "abc", "")) {
            val vm = newViewModel()
            vm.onDuration(text)
            assertThat(vm.submitAndWait()).isNull()
            assertThat(vm.uiState.value.error).isEqualTo(PastError.DURATION)
        }
        assertThat(workouts.observeSession("past1").first()).isNull()
    }

    @Test fun aSessionEndingInTheFutureIsRefused() = runTest {
        val vm = newViewModel()
        vm.onDate(today)
        vm.onTime(11, 30)
        assertThat(vm.submitAndWait()).isNull()
        assertThat(vm.uiState.value.error).isEqualTo(PastError.FUTURE)
    }

    @Test fun aSessionInProgressBlocksIt() = runTest {
        vmScope.db.seed(sampleSession(id = "live", finishedAt = null))
        val vm = newViewModel()
        assertThat(vm.submitAndWait()).isNull()
        assertThat(vm.uiState.value.error).isEqualTo(PastError.BUSY)
    }

    @Test fun aStorageFailureIsReported() = runTest {
        val failing = WorkoutRepository(
            vmScope.db.workoutDao(), vmScope.db, FakeSessionRemote(),
            SyncScheduler(WorkManager.getInstance(ApplicationProvider.getApplicationContext())), clock,
            IdGenerator { error("disk full") },
        )
        val vm = vmScope.create { AddPastSessionViewModel(FakeUidAuth("u1"), failing, profiles, clock) }
        assertThat(vm.submitAndWait()).isNull()
        assertThat(vm.uiState.value.error).isEqualTo(PastError.FAILED)
        vm.onDuration("50")
        assertThat(vm.uiState.value.error).isNull()
    }

    @Test fun noUserIsReportedAsAFailure() = runTest {
        val vm = vmScope.create { AddPastSessionViewModel(FakeUidAuth(null), workouts, profiles, clock) }
        var started: String? = null
        vm.submit { started = it }
        assertThat(started).isNull()
        assertThat(vm.uiState.value.error).isEqualTo(PastError.FAILED)
        assertThat(vm.uiState.value.saving).isFalse()
    }

    @Test fun editingAnyFieldClearsTheError() = runTest {
        val vm = newViewModel()
        vm.onDuration("4")
        vm.submitAndWait()
        assertThat(vm.uiState.value.error).isEqualTo(PastError.DURATION)
        vm.onDuration("45")
        assertThat(vm.uiState.value.error).isNull()
        vm.onDuration("4")
        vm.submitAndWait()
        vm.onTime(17, 0)
        assertThat(vm.uiState.value.error).isNull()
        vm.onDuration("4")
        vm.submitAndWait()
        vm.onDate(today.minusDays(2))
        assertThat(vm.uiState.value.error).isNull()
    }

    @Test fun theSessionTakesTheUsualPlace() = runTest {
        // Without a profile: the gym.
        assertThat(newViewModel().submitAndWait()).isEqualTo("past1")
        assertThat(workouts.observeSession("past1").first()!!.place).isEqualTo(com.company.gymme.profile.model.Place.GYM)
    }

    @Test fun theSessionTakesTheUsualPlaceHome() = runTest {
        vmScope.db.profileDao().upsert(
            com.company.gymme.testing.sampleProfile().copy(defaultPlace = com.company.gymme.profile.model.Place.HOME)
                .toEntity(com.company.gymme.data.local.SyncState.SYNCED),
        )
        assertThat(newViewModel().submitAndWait()).isEqualTo("past1")
        assertThat(workouts.observeSession("past1").first()!!.place).isEqualTo(com.company.gymme.profile.model.Place.HOME)
    }
}
