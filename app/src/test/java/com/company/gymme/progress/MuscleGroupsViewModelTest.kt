package com.company.gymme.progress

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.progress.model.GroupPeriod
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
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class MuscleGroupsViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var exercises: ExerciseRepository
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate.of(2026, 11, 11)
    private val clock = Clock { at(today, 18) }

    private val radarOrder = listOf(
        FocusArea.CHEST, FocusArea.SHOULDERS, FocusArea.ARMS, FocusArea.CORE,
        FocusArea.LEGS, FocusArea.GLUTES, FocusArea.BACK,
    )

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
        kotlinx.coroutines.runBlocking { exercises.ensureLoaded() }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(auth: AuthRepository = FakeUidAuth("u1")) = vmScope.create {
        MuscleGroupsViewModel(SavedStateHandle(), auth, workouts, exercises, clock, dispatcher)
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun MuscleGroupsViewModel.await(condition: (MuscleGroupsUiState) -> Boolean): MuscleGroupsUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private fun at(date: LocalDate, hour: Int = 10): Long =
        date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Seeds a finished session; [blocks] are (exerciseId, set count, effort) in slot order. */
    private suspend fun seedSession(id: String, date: LocalDate, blocks: List<Triple<String, Int, Effort>>) {
        val entries = blocks.mapIndexed { slot, (ex, n, _) ->
            // A leading glute bridge without rest is the warm-up slot.
            SessionExercise(slot, slot, ex, false, targetSets = n, restSec = if (ex == "glute_bridge") null else 90)
        }
        val sets = blocks.flatMapIndexed { slot, (ex, n, effort) ->
            List(n) { LoggedSet("${id}_${slot}_${it + 1}", id, ex, slot, it + 1, 20.0, 10, null, effort, at(date) + slot * 100L + it) }
        }
        vmScope.db.seed(
            WorkoutSession(
                id = id, uid = "u1", planDayId = null, startedAt = at(date), finishedAt = at(date, 11),
                updatedAt = at(date, 11), exercises = entries, sets = sets,
            ),
        )
    }

    /** The session of MuscleGroupStatsTest: a warm-up glute bridge first, a painful curl. */
    private suspend fun seedRecent() = seedSession(
        "a", today.minusDays(2),
        listOf(
            Triple("glute_bridge", 1, Effort.GOOD),
            Triple("chest_press_machine", 3, Effort.GOOD),
            Triple("lat_pulldown", 4, Effort.GOOD),
            Triple("leg_press", 3, Effort.GOOD),
            Triple("plank", 2, Effort.GOOD),
            Triple("dumbbell_curl", 1, Effort.PAIN),
        ),
    )

    @Test fun noUserIsEmpty() = runTest {
        val state = newViewModel(FakeUidAuth(null)).await { !it.loading }
        assertThat(state.empty).isTrue()
        assertThat(state.counts).isEmpty()
    }

    @Test fun countsFollowRadarOrderForThirtyDays() = runTest {
        seedRecent()
        val state = newViewModel().await { !it.loading && !it.empty }
        assertThat(state.period).isEqualTo(GroupPeriod.DAYS_30)
        assertThat(state.counts.map { it.area }).containsExactlyElementsIn(radarOrder).inOrder()
        assertThat(state.counts.map { it.sets }).containsExactly(3, 0, 0, 2, 3, 3, 4).inOrder()
        assertThat(state.counts.map { it.previous }.toSet()).containsExactly(0)
    }

    @Test fun allTimeHasNoPreviousAndCountsOlderSessions() = runTest {
        seedRecent()
        seedSession("old", today.minusDays(100), listOf(Triple("chest_press_machine", 2, Effort.GOOD)))
        val vm = newViewModel()
        vm.await { !it.loading && !it.empty }
        vm.onPeriod(GroupPeriod.ALL)
        val state = vm.await { it.period == GroupPeriod.ALL && !it.loading }
        assertThat(state.empty).isFalse()
        assertThat(state.counts.map { it.previous }.toSet()).containsExactly(null)
        assertThat(state.counts.first { it.area == FocusArea.CHEST }.sets).isEqualTo(5)
    }

    @Test fun historyOlderThanTheWindowIsNotEmpty() = runTest {
        seedSession("old", today.minusDays(100), listOf(Triple("chest_press_machine", 2, Effort.GOOD)))
        val state = newViewModel().await { !it.loading }
        assertThat(state.empty).isFalse()
        assertThat(state.counts.map { it.sets }.toSet()).containsExactly(0)
        assertThat(state.counts.map { it.previous }.toSet()).containsExactly(0)
    }

    @Test fun onlyNonWorkingSetsIsStillEmpty() = runTest {
        seedSession("warm", today.minusDays(100), listOf(Triple("glute_bridge", 1, Effort.GOOD)))
        val state = newViewModel().await { !it.loading }
        assertThat(state.empty).isTrue()
    }

    @Test fun startsWithThePeriodOfTheRoute() = runTest {
        val vm = vmScope.create {
            MuscleGroupsViewModel(SavedStateHandle(mapOf("period" to GroupPeriod.DAYS_90)), FakeUidAuth("u1"), workouts, exercises, clock, dispatcher)
        }
        assertThat(vm.await { !it.loading }.period).isEqualTo(GroupPeriod.DAYS_90)
    }

    @Test fun onlyAPreviousPeriodSessionIsNotEmpty() = runTest {
        seedSession("p", today.minusDays(40), listOf(Triple("chest_press_machine", 2, Effort.GOOD)))
        val state = newViewModel().await { !it.loading }
        assertThat(state.empty).isFalse()
        assertThat(state.counts.first().sets).isEqualTo(0)
        assertThat(state.counts.first().previous).isEqualTo(2)
    }
}
