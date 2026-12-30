package com.company.gymme.progress

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.testing.FakeBodyMetricRemote
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.seed
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutSession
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
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class MonthRecapViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var profiles: ProfileRepository
    private lateinit var exercises: ExerciseRepository
    private lateinit var body: BodyMetricRepository
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate.of(2026, 11, 4) // Wednesday
    private val clock = Clock { at(today, 18) }

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        val db = vmScope.db
        val sync = SyncScheduler(WorkManager.getInstance(context))
        workouts = WorkoutRepository(db.workoutDao(), db, FakeSessionRemote(), sync, clock, IdGenerator { "id" })
        exercises = ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }
        profiles = ProfileRepository(db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(), sync, clock)
        body = BodyMetricRepository(db.bodyMetricDao(), db, FakeBodyMetricRemote(), profiles, sync, clock)
        kotlinx.coroutines.runBlocking { exercises.ensureLoaded() }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(month: String = "") = vmScope.create {
        MonthRecapViewModel(SavedStateHandle(mapOf("month" to month)), FakeUidAuth("u1"), workouts, body, exercises, clock, dispatcher)
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun MonthRecapViewModel.await(condition: (MonthRecapUiState) -> Boolean): MonthRecapUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private fun at(date: LocalDate, hour: Int = 10): Long =
        date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private suspend fun seedSession(id: String, date: LocalDate, exerciseId: String, weight: Double, reps: Int) =
        vmScope.db.seed(
            WorkoutSession(
                id = id, uid = "u1", planDayId = null, startedAt = at(date), finishedAt = at(date, 11),
                updatedAt = at(date, 11),
                exercises = listOf(SessionExercise(0, 0, exerciseId, false)),
                sets = listOf(LoggedSet("${id}_0_1", id, exerciseId, 0, 1, weight, reps, null, Effort.GOOD, at(date))),
            ),
        )

    @Test fun movesBetweenTheFirstMonthAndThisOne() = runTest {
        seedSession("a", today.minusMonths(2), "chest_press_machine", 20.0, 10) // September
        val vm = newViewModel()
        var state = vm.await { it.hasPrevious }
        assertThat(state.recap!!.month).isEqualTo(YearMonth.of(2026, 11))
        assertThat(state.current).isTrue()
        assertThat(state.hasNext).isFalse()
        vm.next() // nothing after this month
        vm.previous()
        state = vm.await { it.recap?.month == YearMonth.of(2026, 10) }
        assertThat(state.hasNext).isTrue()
        vm.previous()
        state = vm.await { it.recap?.month == YearMonth.of(2026, 9) }
        assertThat(state.recap!!.sessions).isEqualTo(1)
        assertThat(state.hasPrevious).isFalse()
    }

    @Test fun opensOnTheAskedMonth() = runTest {
        body.save("u1", BodyMetric(LocalDate.of(2026, 10, 2), 70.0, null))
        val state = newViewModel("2026-10").await { !it.loading && it.recap != null }
        assertThat(state.recap!!.month).isEqualTo(YearMonth.of(2026, 10))
        assertThat(state.current).isFalse()
    }
}
