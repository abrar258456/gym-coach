package com.company.gymme.workout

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
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.sampleSession
import com.company.gymme.testing.seed
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.FakeProfileRemote
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class WorkoutViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var exercises: ExerciseRepository
    private lateinit var timer: RestTimer
    private lateinit var profiles: ProfileRepository
    private lateinit var machines: GymMachineRepository
    private val restPermission = object : RestPermission {
        override val ask = MutableStateFlow(false)
        override fun refresh() = Unit
        override fun answered() {
            ask.value = false
        }
    }
    private val now = 1_000L + 65_000L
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
            SyncScheduler(WorkManager.getInstance(context)), clock, IdGenerator { "new" },
        )
        exercises = ExerciseRepository(vmScope.db.exerciseDao()) { LIBRARY }
        timer = RestTimer(clock) { }
        val sync = SyncScheduler(WorkManager.getInstance(context))
        profiles = ProfileRepository(vmScope.db.profileDao(), vmScope.db.onboardingDraftDao(), FakeProfileRemote(), sync, clock)
        val noPhotos = object : MachinePhotos {
            override fun dirFor(machineId: String) = error("No photos in these tests")
            override fun deleteFor(machineId: String) = Unit
            override fun deleteAll() = Unit
        }
        machines = GymMachineRepository(vmScope.db.gymMachineDao(), vmScope.db, noPhotos, FakeGymMachineRemote(), sync, clock)
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private suspend fun newViewModel(id: String = "s1"): WorkoutViewModel {
        exercises.ensureLoaded()
        return vmScope.create {
            WorkoutViewModel(
                SavedStateHandle(mapOf("sessionId" to id)), workouts, exercises,
                SwapFinder(workouts, exercises, profiles, machines), timer, restPermission, clock,
                FakeLocaleManager(AppLanguage.ENGLISH), SystemLanguageProvider { "en" },
            )
        }
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun WorkoutViewModel.await(condition: (WorkoutUiState) -> Boolean): WorkoutUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private fun set(slot: Int, exerciseId: String, n: Int) =
        LoggedSet("s1_${slot}_$n", "s1", exerciseId, slot, n, 20.0, 10, null, Effort.GOOD, 1_500L + n)

    @Test fun rowsInSortOrderWithSetCounts() = runTest {
        val base = sampleSession(finishedAt = null)
        vmScope.db.seed(
            base.copy(
                exercises = listOf(
                    SessionExercise(0, 1, "bench", false),
                    SessionExercise(1, 0, "plank", true),
                ),
                sets = listOf(set(0, "bench", 1), set(0, "bench", 2), set(1, "plank", 1)),
            ),
        )
        val state = newViewModel().await { !it.loading }
        assertThat(state.rows.map { it.slot }).containsExactly(1, 0).inOrder()
        assertThat(state.rows.map { it.name }).containsExactly("Plank", "Bench press").inOrder()
        assertThat(state.rows.map { it.sets }).containsExactly(1, 2).inOrder()
        assertThat(state.rows.map { it.stopped }).containsExactly(true, false).inOrder()
        assertThat(state.rows[1].equipment).isEqualTo(Equipment.MACHINE)
        assertThat(state.elapsed).isEqualTo("1:05")
        assertThat(state.gone).isFalse()
    }

    @Test fun rowShowsSetsOfTarget() = runTest {
        val base = sampleSession(finishedAt = null)
        vmScope.db.seed(
            base.copy(
                exercises = listOf(
                    SessionExercise(0, 0, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90),
                    SessionExercise(1, 1, "plank", false),
                ),
                sets = listOf(set(0, "bench", 1), set(0, "bench", 2)),
            ),
        )
        val state = newViewModel().await { !it.loading }
        assertThat(state.rows.map { it.targetSets }).containsExactly(3, null).inOrder()
        assertThat(state.rows.map { it.sets }).containsExactly(2, 0).inOrder()
    }

    @Test fun doLaterOnlyForWorkingExercisesWithoutASetThatAreNotLast() = runTest {
        vmScope.db.seed(
            sampleSession(finishedAt = null).copy(
                exercises = listOf(
                    SessionExercise(0, 0, "plank", false, targetSets = 1, targetReps = "30s"),
                    SessionExercise(1, 1, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90),
                    SessionExercise(2, 2, "plank", false, targetSets = 3, targetReps = "30s", restSec = 45),
                    SessionExercise(3, 3, "bench", false),
                    SessionExercise(4, 4, "plank", false),
                ),
                sets = listOf(set(2, "plank", 1)),
            ),
        )
        val state = newViewModel().await { !it.loading }
        // Warm-up move, working exercise, one with a set, an added one, and the last one.
        assertThat(state.rows.map { it.canDoLater }).containsExactly(false, true, false, true, false).inOrder()
    }

    @Test fun doLaterMovesTheRowToTheEnd() = runTest {
        vmScope.db.seed(
            sampleSession(finishedAt = null).copy(
                exercises = listOf(SessionExercise(0, 0, "bench", false), SessionExercise(1, 1, "plank", false)),
                sets = emptyList(),
            ),
        )
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.doLater(0)
        val state = vm.await { it.rows.firstOrNull()?.slot == 1 }
        assertThat(state.rows.map { it.exerciseId }).containsExactly("plank", "bench").inOrder()
        // Now last, the moved row offers it no more.
        assertThat(state.rows.map { it.canDoLater }).containsExactly(true, false).inOrder()
    }

    @Test fun doLaterIgnoredForARowWithASet() = runTest {
        vmScope.db.seed(
            sampleSession(finishedAt = null).copy(
                exercises = listOf(SessionExercise(0, 0, "bench", false), SessionExercise(1, 1, "plank", false)),
                sets = listOf(set(0, "bench", 1)),
            ),
        )
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.doLater(0)
        withContext(Dispatchers.Default) { delay(200) }
        val session = workouts.observeSession("s1").first()!!
        assertThat(session.exercises.map { it.exerciseId }).containsExactly("bench", "plank").inOrder()
    }

    @Test fun replaceOnlyForWorkingExercisesWithoutASet() = runTest {
        vmScope.db.seed(
            sampleSession(finishedAt = null).copy(
                exercises = listOf(
                    SessionExercise(0, 0, "plank", false, targetSets = 1, targetReps = "30s"),
                    SessionExercise(1, 1, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90),
                    SessionExercise(2, 2, "plank", false, targetSets = 3, targetReps = "30s", restSec = 45),
                    SessionExercise(3, 3, "bench", false),
                ),
                sets = listOf(set(2, "plank", 1)),
            ),
        )
        val state = newViewModel().await { !it.loading && it.rows.last().name == "Bench press" }
        // The last row offers it too: only "do it later" makes no sense there.
        assertThat(state.rows.map { it.canReplace }).containsExactly(false, true, false, true).inOrder()
    }

    @Test fun pickSwapReplacesTheRowInPlace() = runTest {
        vmScope.db.seed(
            sampleSession(finishedAt = null).copy(
                exercises = listOf(
                    SessionExercise(0, 0, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90),
                    SessionExercise(1, 1, "plank", false),
                ),
                sets = emptyList(),
            ),
        )
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.openSwap(0)
        assertThat(vm.await { it.swapOptions != null }.swapOptions!!.map { it.id }).containsExactly("push_up")
        vm.pickSwap("push_up")
        val state = vm.await { it.rows.firstOrNull()?.exerciseId == "push_up" }
        assertThat(state.swapOptions).isNull()
        assertThat(state.rows.map { it.slot }).containsExactly(0, 1).inOrder()
        assertThat(state.rows[0].targetSets).isEqualTo(3)
        // Nothing is open any more: a stray second pick changes nothing.
        vm.pickSwap("bench")
        withContext(Dispatchers.Default) { delay(200) }
        assertThat(workouts.observeSession("s1").first()!!.exercises[0].exerciseId).isEqualTo("push_up")
    }

    @Test fun theRestNoticeIsOfferedUntilAnswered() = runTest {
        restPermission.ask.value = true
        vmScope.db.seed(sampleSession(finishedAt = null))
        val vm = newViewModel()
        vm.await { it.askRestNotice }
        vm.onRestNoticeAnswered()
        assertThat(vm.await { !it.askRestNotice }.loading).isFalse()
    }

    @Test fun finishWithSetsShowsSummary() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = null))
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.finish()
        val state = vm.await { it.summary != null }
        assertThat(state.summary).isEqualTo(FinishSummary(minutes = 1, exercises = 1, sets = 1))
        assertThat(state.gone).isFalse()
        assertThat(workouts.observeSession("s1").first()!!.finishedAt).isNotNull()
    }

    @Test fun finishSummaryCountsOnlyExercisesWithASet() = runTest {
        val s = sampleSession(finishedAt = null)
        vmScope.db.seed(s.copy(exercises = s.exercises + SessionExercise(1, 1, "plank", false)))
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.finish()
        val state = vm.await { it.summary != null }
        assertThat(state.summary).isEqualTo(FinishSummary(minutes = 1, exercises = 1, sets = 1))
    }

    @Test fun finishWithoutSetsAsksToDiscard() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = null).copy(sets = emptyList()))
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.finish()
        val state = vm.await { it.confirmEmptyFinish }
        assertThat(state.summary).isNull()
        assertThat(workouts.observeSession("s1").first()!!.finishedAt).isNull()
        vm.dismissDialogs()
        assertThat(vm.await { !it.confirmEmptyFinish }.gone).isFalse()
    }

    @Test fun discardRemovesSessionAndLeaves() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = null))
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.requestDiscard()
        assertThat(vm.await { it.confirmDiscard }.confirmDiscard).isTrue()
        vm.confirmDiscard()
        val state = vm.await { it.gone }
        assertThat(state.confirmDiscard).isFalse()
        assertThat(workouts.observeSession("s1").first()).isNull()
    }

    @Test fun manualSessionShowsItsDateAndNoRest() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = null).copy(planDayId = null, manualFinishAt = 3_000L))
        val vm = newViewModel()
        timer.start(90)
        val state = vm.await { !it.loading }
        assertThat(state.manualStartedAt).isEqualTo(1_000L)
        assertThat(state.rest).isNull()
    }

    @Test fun liveSessionHasNoManualStart() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = null))
        val state = newViewModel().await { !it.loading }
        assertThat(state.manualStartedAt).isNull()
    }

    @Test fun restFromTimerShown() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = null))
        val vm = newViewModel()
        timer.start(90)
        assertThat(vm.await { it.rest != null }.rest).isEqualTo(90)
        vm.extendRest()
        assertThat(vm.await { it.rest == 120 }.rest).isEqualTo(120)
        vm.skipRest()
        assertThat(vm.await { it.rest == null && !it.loading }.rest).isNull()
    }

    @Test fun finishedSessionLeaves() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = 2_000))
        assertThat(newViewModel().await { !it.loading }.gone).isTrue()
    }

    @Test fun doubleFinishKeepsSummary() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = null))
        val vm = newViewModel()
        vm.await { !it.loading }
        vm.finish()
        vm.finish()
        vm.await { it.summary != null }
        vm.finish()
        withContext(Dispatchers.Default) { delay(200) }
        val state = vm.await { it.summary != null }
        assertThat(state.summary).isEqualTo(FinishSummary(minutes = 1, exercises = 1, sets = 1))
        assertThat(state.gone).isFalse()
    }

    @Test fun finishClearsRunningRest() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = null))
        val vm = newViewModel()
        timer.start(90)
        vm.await { it.rest != null }
        vm.finish()
        // The rest is cleared once the repository has finished the session.
        assertThat(vm.await { it.summary != null && it.rest == null }.rest).isNull()
        assertThat(timer.endsAt.value).isNull()
    }

    private companion object {
        fun entry(id: String, equipment: String, name: String) =
            """
            { "id": "$id", "equipment": "$equipment", "primaryMuscles": ["chest"], "secondaryMuscles": [],
              "measure": "REPS", "warmupOnly": false, "beginnerSafe": true, "avoidIf": [], "avoidReason": "",
              "name": {"en": "$name", "fr": "$name", "ar": "$name"},
              "setupSteps": {"en": ["a","b","c"], "fr": ["a","b","c"], "ar": ["a","b","c"]},
              "commonMistakes": {"en": ["a","b"], "fr": ["a","b"], "ar": ["a","b"]},
              "videoIds": {"en": "XXXXXXXXXXX"} }
            """.trimIndent()

        val LIBRARY = """{ "libraryVersion": 1, "exercises": [ ${
            listOf(entry("bench", "MACHINE", "Bench press"), entry("plank", "MAT", "Plank"), entry("push_up", "BODYWEIGHT", "Push-up")).joinToString(",")
        } ] }"""
    }
}
