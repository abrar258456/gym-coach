package com.company.gymme.history

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.plan.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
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
class HistoryViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var exercises: ExerciseRepository
    private lateinit var profiles: ProfileRepository
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate.of(2026, 11, 12)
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
        kotlinx.coroutines.runBlocking { exercises.ensureLoaded() }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(uid: String? = "u1") = vmScope.create {
        HistoryViewModel(FakeUidAuth(uid), workouts, exercises, profiles, clock, dispatcher)
    }

    private suspend fun HistoryViewModel.await(condition: (HistoryUiState) -> Boolean): HistoryUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private fun at(date: LocalDate, hour: Int = 10, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private suspend fun seedSession(
        id: String,
        date: LocalDate,
        minutes: Int,
        finished: Boolean = true,
        manual: Boolean = false,
        place: com.company.gymme.profile.model.Place = com.company.gymme.profile.model.Place.GYM,
        planDayId: String? = null,
    ) {
        val start = at(date)
        val end = start + minutes * 60_000L
        vmScope.db.seed(
            WorkoutSession(
                id = id, uid = "u1", planDayId = planDayId, startedAt = start, finishedAt = if (finished) end else null,
                updatedAt = end,
                exercises = listOf(SessionExercise(0, 0, "chest_press_machine", false)),
                sets = listOf(LoggedSet("${id}_0_1", id, "chest_press_machine", 0, 1, 20.0, 10, null, Effort.GOOD, start)),
                manualFinishAt = if (manual) end else null,
                place = place,
            ),
        )
    }

    @Test fun noUidIsEmpty() = runTest {
        val state = newViewModel(uid = null).await { !it.loading }
        assertThat(state.count).isEqualTo(0)
        assertThat(state.months).isEmpty()
        assertThat(state.totalMinutes).isEqualTo(0)
    }

    @Test fun groupsByMonthNewestFirst() = runTest {
        seedSession("nov9", LocalDate.of(2026, 11, 9), 50)
        seedSession("oct28", LocalDate.of(2026, 10, 28), 40)
        seedSession("nov4", LocalDate.of(2026, 11, 4), 30)
        seedSession("live", today, 10, finished = false)

        val state = newViewModel().await { !it.loading && it.count == 3 && it.sessionInProgress }
        assertThat(state.totalMinutes).isEqualTo(120)
        assertThat(state.months.map { it.month }).containsExactly(YearMonth.of(2026, 11), YearMonth.of(2026, 10)).inOrder()
        assertThat(state.months[0].sessions.map { it.id }).containsExactly("nov9", "nov4").inOrder()
        assertThat(state.months[1].sessions.map { it.id }).containsExactly("oct28")
    }

    @Test fun plannedSessionsCarryTheirPlanDayName() = runTest {
        val plan = com.company.gymme.testing.samplePlan().let { p ->
            p.copy(days = listOf(p.days[0].copy(name = "Glutes and legs"), p.days[1].copy(name = "Glutes and legs 2")))
        }
        vmScope.db.planDao().upsert(plan.toEntity(com.company.gymme.data.local.SyncState.SYNCED))
        seedSession("a", LocalDate.of(2026, 11, 9), 50, planDayId = "p1#1")
        seedSession("b", LocalDate.of(2026, 11, 4), 50, planDayId = "gone#0")
        seedSession("c", LocalDate.of(2026, 11, 2), 50)
        val state = newViewModel().await { s -> s.months.flatMap { it.sessions }.any { it.planDayName != null } }
        val byId = state.months.flatMap { it.sessions }.associateBy { it.id }
        assertThat(byId.getValue("a").planDayName).isEqualTo("Glutes and legs 2")
        // A plan no longer on the device, and a free session, have none.
        assertThat(byId.getValue("b").planDayName).isNull()
        assertThat(byId.getValue("c").planDayName).isNull()
    }

    @Test fun noSessionInProgress() = runTest {
        seedSession("nov9", LocalDate.of(2026, 11, 9), 50)
        val state = newViewModel().await { !it.loading && it.count == 1 }
        assertThat(state.sessionInProgress).isFalse()
    }

    @Test fun handAddedSessionIsManual() = runTest {
        seedSession("past", LocalDate.of(2026, 11, 2), 45, manual = true)
        seedSession("live", LocalDate.of(2026, 11, 9), 50)
        val state = newViewModel().await { !it.loading && it.count == 2 }
        val byId = state.months.flatMap { it.sessions }.associateBy { it.id }
        assertThat(byId.getValue("past").manual).isTrue()
        assertThat(byId.getValue("live").manual).isFalse()
    }

    @Test fun eachSessionCarriesItsPlace() = runTest {
        seedSession("home", LocalDate.of(2026, 11, 2), 30, place = com.company.gymme.profile.model.Place.HOME)
        seedSession("gym", LocalDate.of(2026, 11, 9), 50)
        val state = newViewModel().await { !it.loading && it.count == 2 }
        val byId = state.months.flatMap { it.sessions }.associateBy { it.id }
        assertThat(byId.getValue("home").place).isEqualTo(com.company.gymme.profile.model.Place.HOME)
        assertThat(byId.getValue("gym").place).isEqualTo(com.company.gymme.profile.model.Place.GYM)
    }
}
