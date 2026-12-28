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
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.progress.model.GroupPeriod
import com.company.gymme.progress.model.LiftMeasure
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
class MuscleGroupViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var exercises: ExerciseRepository
    private val dispatcher = UnconfinedTestDispatcher()
    private val today = LocalDate.of(2026, 11, 11)
    private val clock = Clock { at(today, 18) }
    private val locale = FakeLocaleManager(AppLanguage.ENGLISH)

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

    // The route's arguments, as navigation stores them in the saved state.
    private fun newViewModel(area: FocusArea, period: GroupPeriod) = vmScope.create {
        MuscleGroupViewModel(
            SavedStateHandle(mapOf("area" to area, "period" to period)), FakeUidAuth("u1"), workouts, exercises,
            locale, SystemLanguageProvider { "en" }, clock, dispatcher,
        )
    }

    private suspend fun MuscleGroupViewModel.await(condition: (MuscleGroupUiState) -> Boolean): MuscleGroupUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private fun at(date: LocalDate, hour: Int = 10): Long =
        date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private suspend fun seedChest(id: String, date: LocalDate, weights: List<Double>) {
        vmScope.db.seed(
            WorkoutSession(
                id = id, uid = "u1", planDayId = null, startedAt = at(date), finishedAt = at(date, 11), updatedAt = at(date, 11),
                exercises = listOf(SessionExercise(0, 0, "chest_press_machine", false, targetSets = 3, restSec = 90)),
                sets = weights.mapIndexed { i, w ->
                    LoggedSet("${id}_0_${i + 1}", id, "chest_press_machine", 0, i + 1, w, 10, null, Effort.GOOD, at(date) + i)
                },
            ),
        )
    }

    @Test fun chestRowWithTheFrenchName() = runTest {
        seedChest("a", today.minusDays(5), listOf(20.0, 22.5))
        seedChest("b", today.minusDays(1), listOf(25.0))
        val vm = newViewModel(FocusArea.CHEST, GroupPeriod.DAYS_30)
        val english = vm.await { !it.loading && it.rows.isNotEmpty() }
        assertThat(english.area).isEqualTo(FocusArea.CHEST)
        assertThat(english.period).isEqualTo(GroupPeriod.DAYS_30)

        val french = exercises.get("chest_press_machine")!!.name.fr
        locale.current = AppLanguage.FRENCH
        vm.refreshLanguage()
        val state = vm.await { it.rows.firstOrNull()?.name == french }
        val row = state.rows.single()
        assertThat(row.exerciseId).isEqualTo("chest_press_machine")
        assertThat(row.sets).isEqualTo(3)
        assertThat(row.measure).isEqualTo(LiftMeasure.WEIGHT)
        assertThat(row.first.weightKg).isEqualTo(22.5)
        assertThat(row.latest.weightKg).isEqualTo(25.0)
    }

    @Test fun areaWithoutSetsHasNoRows() = runTest {
        seedChest("a", today.minusDays(5), listOf(20.0))
        val state = newViewModel(FocusArea.LEGS, GroupPeriod.DAYS_30).await { !it.loading }
        assertThat(state.area).isEqualTo(FocusArea.LEGS)
        assertThat(state.rows).isEmpty()
    }
}
