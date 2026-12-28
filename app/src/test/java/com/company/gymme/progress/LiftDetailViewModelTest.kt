package com.company.gymme.progress

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.testing.FakeLocaleManager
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
class LiftDetailViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var exercises: ExerciseRepository
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate.of(2026, 11, 4)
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
        kotlinx.coroutines.runBlocking { exercises.ensureLoaded() }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(exerciseId: String, language: AppLanguage = AppLanguage.ENGLISH) = vmScope.create {
        LiftDetailViewModel(
            SavedStateHandle(mapOf("exerciseId" to exerciseId)), FakeUidAuth("u1"), workouts, exercises,
            FakeLocaleManager(language), SystemLanguageProvider { "en" }, dispatcher,
        )
    }

    private suspend fun LiftDetailViewModel.await(condition: (LiftDetailUiState) -> Boolean): LiftDetailUiState =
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

    private suspend fun seedThree() {
        seedSession("a", today.minusDays(4), "chest_press_machine", 20.0, 10)
        seedSession("b", today.minusDays(2), "chest_press_machine", 25.0, 8)
        seedSession("c", today, "chest_press_machine", 22.5, 8) // not a record
        seedSession("o", today, "leg_press_machine", 50.0, 10) // another exercise
    }

    @Test fun pointsAndRecordsForOneExercise() = runTest {
        seedThree()
        val state = newViewModel("chest_press_machine").await { it.points.isNotEmpty() }
        assertThat(state.loading).isFalse()
        assertThat(state.points).hasSize(3)
        assertThat(state.records).isEqualTo(1)
        assertThat(state.name).isEqualTo(exercises.get("chest_press_machine")!!.name.en)
    }

    @Test fun listIsNewestFirstAndChartOldestFirst() = runTest {
        seedThree()
        val state = newViewModel("chest_press_machine").await { it.points.isNotEmpty() }
        assertThat(state.points.map { it.sessionId }).containsExactly("c", "b", "a").inOrder()
        assertThat(state.chartPoints.map { it.sessionId }).containsExactly("a", "b", "c").inOrder()
    }

    @Test fun recordsAreFlagged() = runTest {
        seedThree()
        val state = newViewModel("chest_press_machine").await { it.points.isNotEmpty() }
        assertThat(state.points.filter { it.isRecord }.map { it.sessionId }).containsExactly("b")
    }

    @Test fun nameFollowsTheUserLanguage() = runTest {
        seedThree()
        val state = newViewModel("chest_press_machine", AppLanguage.FRENCH).await { it.points.isNotEmpty() }
        assertThat(state.name).isEqualTo(exercises.get("chest_press_machine")!!.name.fr)
    }

    @Test fun unknownIdIsEmpty() = runTest {
        seedThree()
        val state = newViewModel("nope").await { !it.loading }
        assertThat(state.points).isEmpty()
        assertThat(state.chartPoints).isEmpty()
        assertThat(state.records).isEqualTo(0)
    }

    @Test fun exerciseWithoutSessionsIsEmpty() = runTest {
        val state = newViewModel("chest_press_machine").await { !it.loading }
        assertThat(state.points).isEmpty()
        assertThat(state.name).isEqualTo(exercises.get("chest_press_machine")!!.name.en)
    }
}
