package com.company.gymme.workout

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.exercise.ExerciseRow
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.profile.model.Injury
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.sampleSession
import com.company.gymme.testing.seed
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
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class PickExerciseViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private val plain = ExerciseRow("plank", "Plank", Equipment.MAT, emptySet())
    private val avoided = ExerciseRow("deadlift", "Deadlift", Equipment.DUMBBELL, setOf(Injury.LOWER_BACK_PAIN))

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
            SyncScheduler(WorkManager.getInstance(context)), Clock { 5_000L }, IdGenerator { "new" },
        )
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private suspend fun newViewModel(): PickExerciseViewModel {
        vmScope.db.seed(sampleSession(finishedAt = null))
        return vmScope.create { PickExerciseViewModel(SavedStateHandle(mapOf("sessionId" to "s1")), workouts) }
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun exerciseIds() = withContext(Dispatchers.Default) {
        workouts.observeSession("s1").first()!!.exercises.map { it.exerciseId }
    }

    private suspend fun awaitAdded(count: Int) = withContext(Dispatchers.Default) {
        withTimeout(5_000) { while (exerciseIds().size < count) delay(10) }
    }

    @Test fun pickAddsAndReturns() = runTest {
        val vm = newViewModel()
        var added = 0
        vm.onPick(plain) { added++ }
        awaitAdded(2)
        assertThat(exerciseIds()).containsExactly("bench", "plank").inOrder()
        assertThat(added).isEqualTo(1)
        assertThat(vm.pendingAvoid.value).isNull()
    }

    @Test fun doubleTapAddsOnce() = runTest {
        val vm = newViewModel()
        // The callback runs on Room's thread: count with an atomic.
        val added = java.util.concurrent.atomic.AtomicInteger()
        // The second tap arrives while the first add is still in flight (its callback has not returned).
        vm.onPick(plain) {
            added.incrementAndGet()
            vm.onPick(plain) { added.incrementAndGet() }
        }
        awaitAdded(2)
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { while (added.get() < 1) delay(10) }
            // A short settle: a wrongly started second add would show up here.
            delay(100)
        }
        assertThat(exerciseIds()).containsExactly("bench", "plank").inOrder()
        assertThat(added.get()).isEqualTo(1)
    }

    @Test fun avoidedAsksFirst() = runTest {
        val vm = newViewModel()
        var added = 0
        vm.onPick(avoided) { added++ }
        assertThat(vm.pendingAvoid.value).isEqualTo(avoided)
        assertThat(added).isEqualTo(0)
        assertThat(exerciseIds()).containsExactly("bench")
    }

    @Test fun confirmAvoidAdds() = runTest {
        val vm = newViewModel()
        var added = 0
        vm.onPick(avoided) { added++ }
        vm.confirmAvoid { added++ }
        awaitAdded(2)
        assertThat(exerciseIds()).containsExactly("bench", "deadlift").inOrder()
        assertThat(added).isEqualTo(1)
        assertThat(vm.pendingAvoid.value).isNull()
    }

    @Test fun dismissAvoidDoesNotAdd() = runTest {
        val vm = newViewModel()
        vm.onPick(avoided) { }
        vm.dismissAvoid()
        assertThat(vm.pendingAvoid.value).isNull()
        assertThat(exerciseIds()).containsExactly("bench")
    }
}
