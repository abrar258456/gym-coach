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
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.plan.toEntity
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.LearningPhase
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.plan.PlanLabels
import com.company.gymme.plan.model.PlanDay
import com.company.gymme.plan.model.PlanExercise
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.NumberInput
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Sex
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakeAiPlanGenerator
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.FakePlanRemote
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.sampleMachine
import com.company.gymme.testing.samplePlan
import com.company.gymme.testing.sampleProfile
import com.company.gymme.testing.sampleSession
import com.company.gymme.testing.seed
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.ProgressionReason
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutDefaults
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.atomic.AtomicInteger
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
class ExerciseLoggerViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var exercises: ExerciseRepository
    private lateinit var profiles: ProfileRepository
    private lateinit var learningPhase: LearningPhase
    private lateinit var plans: PlanRepository
    private lateinit var machines: GymMachineRepository
    private lateinit var timer: RestTimer
    @Volatile private var now = 10_000L
    private val clock = Clock { now }
    private val ids = AtomicInteger()

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        val scheduler = SyncScheduler(WorkManager.getInstance(context))
        workouts = WorkoutRepository(
            vmScope.db.workoutDao(), vmScope.db, FakeSessionRemote(), scheduler, clock,
            IdGenerator { "id${ids.incrementAndGet()}" },
        )
        exercises = ExerciseRepository(vmScope.db.exerciseDao()) { LIBRARY }
        profiles = ProfileRepository(
            vmScope.db.profileDao(), vmScope.db.onboardingDraftDao(), FakeProfileRemote(), scheduler, clock,
        )
        plans = PlanRepository(
            vmScope.db.planDao(), vmScope.db.workoutDao(), vmScope.db, FakePlanRemote(), scheduler, clock,
            IdGenerator { "p${ids.incrementAndGet()}" }, exercises, FakeAiPlanGenerator(),
        ) { "{}" }
        learningPhase = LearningPhase(vmScope.db.workoutDao())
        machines = GymMachineRepository(
            vmScope.db.gymMachineDao(), vmScope.db, NoPhotos, FakeGymMachineRemote(), scheduler, clock,
        )
        timer = RestTimer(clock) { }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    /** An in-progress session "s1" with the given exercises in slots 0, 1, ... and no sets. */
    private suspend fun seedSession(vararg exerciseIds: String) = seedEntries(
        *exerciseIds.mapIndexed { i, id -> SessionExercise(i, i, id, false) }.toTypedArray(),
    )

    private suspend fun seedEntries(vararg entries: SessionExercise) {
        vmScope.db.seed(
            sampleSession(finishedAt = null).copy(
                exercises = entries.toList(),
                sets = emptyList(),
            ),
        )
    }

    private suspend fun newViewModel(slot: Int = 0): ExerciseLoggerViewModel {
        exercises.ensureLoaded()
        return vmScope.create {
            ExerciseLoggerViewModel(
                SavedStateHandle(mapOf("sessionId" to "s1", "slot" to slot)), workouts, exercises, profiles,
                SwapFinder(workouts, exercises, profiles, machines),
                learningPhase, timer, clock, FakeLocaleManager(AppLanguage.ENGLISH), SystemLanguageProvider { "en" },
            )
        }
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun ExerciseLoggerViewModel.await(condition: (LoggerUiState) -> Boolean): LoggerUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private suspend fun ExerciseLoggerViewModel.loaded() = await { !it.loading }

    private suspend fun ExerciseLoggerViewModel.logWith(effort: Effort) {
        logSet()
        await { it.choosingEffort }
        onEffort(effort)
    }

    @Test fun prefillsFromLastFinishedSession() = runTest {
        val old = sampleSession(id = "old", finishedAt = 2_000)
        vmScope.db.seed(old.copy(sets = old.sets.map { it.copy(weightKg = 22.5, reps = 8) }), SyncState.SYNCED)
        seedSession("bench")
        val state = newViewModel().loaded()
        assertThat(state.weightText).isEqualTo("22.5")
        assertThat(state.repsText).isEqualTo("8")
        assertThat(state.durationText).isEmpty()
        assertThat(state.canLog).isTrue()
    }

    @Test fun showsTargetAndSetOfTotal() = runTest {
        seedEntries(SessionExercise(0, 0, "bench", false, targetSets = 2, targetReps = "8-12", restSec = 75))
        val vm = newViewModel()
        val first = vm.loaded()
        assertThat(first.target).isEqualTo(LoggerTarget(2, PlanLabels.reps("8-12")))
        assertThat(first.nextSet).isEqualTo(1)
        // Without history the lower bound pre-fills the reps.
        assertThat(first.repsText).isEqualTo("8")
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        assertThat(vm.await { it.sets.size == 1 && !it.choosingEffort }.nextSet).isEqualTo(2)
        vm.logWith(Effort.GOOD)
        // Beyond the target no set number is shown, but logging stays possible.
        val done = vm.await { it.sets.size == 2 && !it.choosingEffort }
        assertThat(done.nextSet).isNull()
        assertThat(done.target).isNotNull()
        assertThat(done.canLog).isTrue()
    }

    @Test fun planRestOverridesDefault() = runTest {
        seedEntries(SessionExercise(0, 0, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 75))
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        assertThat(vm.await { it.sets.size == 1 && it.rest != null }.rest).isEqualTo(75)
    }

    @Test fun noTargetKeepsDefaults() = runTest {
        seedSession("bench")
        val state = newViewModel().loaded()
        assertThat(state.target).isNull()
        assertThat(state.nextSet).isNull()
        assertThat(state.repsText).isEqualTo("10")
    }

    @Test fun warmupTargetPrefillsMinutesAsSeconds() = runTest {
        seedEntries(SessionExercise(0, 0, "bike", false, targetSets = 1, targetReps = "8min"))
        assertThat(newViewModel().loaded().durationText).isEqualTo("480")
    }

    @Test fun exerciseMissingFromLibraryShowsNotFound() = runTest {
        seedSession("no_such_exercise")
        val state = newViewModel().await { it.notFound }
        assertThat(state.loading).isFalse()
        assertThat(state.gone).isFalse()
        assertThat(state.exercise).isNull()
    }

    @Test fun prefillsDefaultsWithoutHistory() = runTest {
        seedSession("db_press", "plank")
        val press = newViewModel(slot = 0).loaded()
        assertThat(press.weightText).isEmpty()
        assertThat(press.repsText).isEqualTo("10")
        assertThat(press.canLog).isFalse()
        val plank = newViewModel(slot = 1).loaded()
        assertThat(plank.durationText).isEqualTo("30")
        assertThat(plank.weightText).isEmpty()
        assertThat(plank.repsText).isEmpty()
        assertThat(plank.canLog).isTrue()
    }

    @Test fun logSetDisabledForInvalidWeight() = runTest {
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onReps("10")
        for (text in listOf("", "abc", "-5")) {
            vm.onWeight(text)
            assertThat(vm.await { it.weightText == text }.canLog).isFalse()
        }
        vm.onWeight("2,5")
        val expected = NumberInput.parseDecimal("2,5", WorkoutDefaults.WEIGHT_RANGE) != null
        assertThat(vm.await { it.weightText == "2,5" }.canLog).isEqualTo(expected)
        vm.logSet()
        if (expected) assertThat(vm.await { it.choosingEffort }.weightText).isEqualTo("2,5")
    }

    @Test fun logSetIgnoredWhenInvalid() = runTest {
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("")
        vm.logSet()
        assertThat(vm.await { it.weightText == "" }.choosingEffort).isFalse()
    }

    @Test fun effortSavesSetAndStartsRest() = runTest {
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        val state = vm.await { it.sets.size == 1 && it.rest != null }
        assertThat(state.rest).isEqualTo(90)
        assertThat(state.choosingEffort).isFalse()
        assertThat(state.weightText).isEqualTo("20")
        assertThat(state.repsText).isEqualTo("10")
        val set = workouts.observeSession("s1").first()!!.sets.single()
        assertThat(set.weightKg).isEqualTo(20.0)
        assertThat(set.reps).isEqualTo(10)
        assertThat(set.effort).isEqualTo(Effort.GOOD)
    }

    @Test fun manualSessionLogsSetsWithoutRest() = runTest {
        vmScope.db.seed(
            sampleSession(finishedAt = null).copy(
                planDayId = null, manualFinishAt = 3_000L, exercises = listOf(SessionExercise(0, 0, "bench", false)), sets = emptyList(),
            ),
        )
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        vm.await { it.sets.size == 1 }
        assertThat(timer.endsAt.value).isNull()
    }

    @Test fun doubleEffortTapSavesOneSet() = runTest {
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logSet()
        vm.await { it.choosingEffort }
        vm.onEffort(Effort.GOOD)
        vm.onEffort(Effort.HARD)
        vm.await { it.sets.isNotEmpty() && !it.choosingEffort }
        withContext(Dispatchers.Default) { delay(200) }
        assertThat(workouts.observeSession("s1").first()!!.sets.map { it.effort }).containsExactly(Effort.GOOD)
    }

    @Test fun warmupHasNoRest() = runTest {
        seedSession("bike")
        val vm = newViewModel()
        assertThat(vm.loaded().durationText).isEqualTo("300")
        vm.logWith(Effort.GOOD)
        val state = vm.await { it.sets.size == 1 && !it.choosingEffort }
        assertThat(state.rest).isNull()
        assertThat(timer.endsAt.value).isNull()
    }

    @Test fun warmupActivationMoveHasNoRest() = runTest {
        seedEntries(
            SessionExercise(0, 0, "bike", false, targetSets = 1, targetReps = "5min"),
            SessionExercise(1, 1, "plank", false, targetSets = 1, targetReps = "30s"),
            SessionExercise(2, 2, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90),
        )
        val vm = newViewModel(slot = 1)
        vm.loaded()
        vm.logWith(Effort.GOOD)
        val state = vm.await { it.sets.size == 1 && !it.choosingEffort }
        assertThat(state.rest).isNull()
        assertThat(timer.endsAt.value).isNull()
    }

    @Test fun theFinisherWalkIsTimedWithoutWeightRestNorBusyMachine() = runTest {
        seedEntries(
            SessionExercise(0, 0, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90),
            SessionExercise(1, 1, "walk", false, targetSets = 1, targetReps = "15min"),
        )
        val vm = newViewModel(slot = 1)
        val state = vm.loaded()
        assertThat(state.durationText).isEqualTo("900")
        assertThat(state.weightText).isEmpty()
        assertThat(state.canMarkBusy).isFalse()
        assertThat(state.weightHelp).isFalse()
        vm.logWith(Effort.EASY)
        val after = vm.await { it.sets.size == 1 && !it.choosingEffort }
        assertThat(after.rest).isNull()
        assertThat(timer.endsAt.value).isNull()
        // No step up after an EASY walk.
        assertThat(after.durationText).isEqualTo("900")
    }

    @Test fun howToPickTheWeightIsOfferedBeforeTheFirstWeightedSet() = runTest {
        seedEntries(
            SessionExercise(0, 0, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90),
            SessionExercise(1, 1, "plank", false, targetSets = 3, targetReps = "30s", restSec = 45),
        )
        val vm = newViewModel()
        val first = vm.loaded()
        assertThat(first.weightHelp).isTrue()
        assertThat(first.weightHelpOpen).isFalse()
        vm.openWeightHelp()
        assertThat(vm.await { it.weightHelpOpen }.weightHelpOpen).isTrue()
        vm.closeWeightHelp()
        vm.await { !it.weightHelpOpen }
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        // Gone once the first set is logged.
        assertThat(vm.await { it.sets.size == 1 }.weightHelp).isFalse()
        // A move without a weight never shows it.
        assertThat(newViewModel(slot = 1).loaded().weightHelp).isFalse()
    }

    @Test fun freePlankStillRests() = runTest {
        seedSession("plank")
        val vm = newViewModel()
        vm.loaded()
        vm.logWith(Effort.GOOD)
        assertThat(vm.await { it.sets.size == 1 && it.rest != null }.rest).isEqualTo(45)
    }

    @Test fun bodyweightCapableMoveWithoutDumbbellsStartsAtZero() = runTest {
        vmScope.db.profileDao().upsert(sampleProfile().copy(availableEquipment = null).toEntity(SyncState.SYNCED))
        seedSession("reverse_lunge", "db_press")
        val lunge = newViewModel(slot = 0).loaded()
        assertThat(lunge.weightText).isEqualTo("0")
        assertThat(lunge.bodyweightOk).isTrue()
        assertThat(lunge.canLog).isTrue()
        // Other dumbbell exercises keep the dumbbell hint and no weight.
        val press = newViewModel(slot = 1).loaded()
        assertThat(press.weightText).isEmpty()
        assertThat(press.bodyweightOk).isFalse()
    }

    @Test fun bodyweightCapableMoveWithDumbbellsKeepsTheDumbbellHint() = runTest {
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(
                availableEquipment = AvailableEquipment(20, hasMats = true, hasBench = true, hasBands = false),
            ).toEntity(SyncState.SYNCED),
        )
        seedSession("reverse_lunge")
        val lunge = newViewModel().loaded()
        // Never logged: the profile's starting load (60.5 × 0.05 × 0.8 × 0.8 = 1.9 → floor 2 kg).
        assertThat(lunge.weightText).isEqualTo("2")
        assertThat(lunge.bodyweightOk).isFalse()
    }

    private suspend fun seedAt(place: Place, vararg exerciseIds: String) = vmScope.db.seed(
        sampleSession(finishedAt = null).copy(
            exercises = exerciseIds.mapIndexed { i, id -> SessionExercise(i, i, id, false) },
            sets = emptyList(),
            place = place,
        ),
    )

    private val gymWithDumbbells = AvailableEquipment(20, hasMats = true, hasBench = true, hasBands = false)
    private val homeWithoutDumbbells = AvailableEquipment(null, hasMats = true, hasBench = false, hasBands = false)

    @Test fun atHomeWithoutHomeDumbbellsALungeIsBodyWeightEvenWithGymDumbbells() = runTest {
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(availableEquipment = gymWithDumbbells, homeEquipment = homeWithoutDumbbells)
                .toEntity(SyncState.SYNCED),
        )
        seedAt(Place.HOME, "reverse_lunge")
        val lunge = newViewModel().loaded()
        assertThat(lunge.bodyweightOk).isTrue()
        assertThat(lunge.weightText).isEqualTo("0")
        assertThat(lunge.hint?.reason).isNotEqualTo(ProgressionReason.STARTING_LOAD)
    }

    @Test fun atHomeTheStartingLoadIsCappedByTheHomeDumbbells() = runTest {
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(
                availableEquipment = gymWithDumbbells,
                homeEquipment = homeWithoutDumbbells.copy(dumbbellsMaxKg = 1),
            ).toEntity(SyncState.SYNCED),
        )
        seedAt(Place.HOME, "reverse_lunge")
        val lunge = newViewModel().loaded()
        // The gym rack would give 2 kg; the home rack stops at 1 kg.
        assertThat(lunge.bodyweightOk).isFalse()
        assertThat(lunge.weightText).isEqualTo("1")
    }

    @Test fun atTheGymTheGymDumbbellsCountNotTheHomeOnes() = runTest {
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(
                availableEquipment = gymWithDumbbells.copy(dumbbellsMaxKg = null),
                homeEquipment = homeWithoutDumbbells.copy(dumbbellsMaxKg = 10),
            ).toEntity(SyncState.SYNCED),
        )
        seedAt(Place.GYM, "reverse_lunge")
        val lunge = newViewModel().loaded()
        assertThat(lunge.bodyweightOk).isTrue()
        assertThat(lunge.weightText).isEqualTo("0")
    }

    @Test fun neverLoggedExerciseStartsFromTheProfile() = runTest {
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(sex = Sex.MALE, weightKg = 80.0).toEntity(SyncState.SYNCED),
        )
        seedSession("chest_press_machine")
        val state = newViewModel().loaded()
        // Learning weeks: 80 × 0.30 × 0.8 = 19.2 → 17.5 kg.
        assertThat(state.weightText).isEqualTo("17.5")
        assertThat(state.hint).isEqualTo(ProgressionHint(ProgressionReason.STARTING_LOAD, null, null, null))
        assertThat(state.canLog).isTrue()
    }

    @Test fun weightedMoveInAWarmupSlotGetsNoStartingLoad() = runTest {
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(sex = Sex.MALE, weightKg = 80.0).toEntity(SyncState.SYNCED),
        )
        seedEntries(
            SessionExercise(0, 0, "bike", false, targetSets = 1, targetReps = "5min"),
            SessionExercise(1, 1, "chest_press_machine", false, targetSets = 1, targetReps = "10"),
            SessionExercise(2, 2, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90),
        )
        val state = newViewModel(slot = 1).loaded()
        // A warm-up move is not a working set: no working-set weight from the profile.
        assertThat(state.weightText).isEmpty()
        assertThat(state.hint).isNull()
    }

    @Test fun loggedExerciseIgnoresTheProfileLoad() = runTest {
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(sex = Sex.MALE, weightKg = 80.0).toEntity(SyncState.SYNCED),
        )
        seedSession("chest_press_machine")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("10")
        vm.logWith(Effort.GOOD)
        val state = vm.await { it.sets.size == 1 && !it.choosingEffort }
        assertThat(state.weightText).isEqualTo("10")
        assertThat(state.hint).isNull()
    }

    @Test fun painStopsAndShowsCard() = runTest {
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.PAIN)
        val state = vm.await { it.stopped }
        assertThat(state.painCard).isTrue()
        assertThat(state.canLog).isFalse()
        assertThat(state.choosingEffort).isFalse()
        assertThat(state.rest).isNull()
        assertThat(timer.endsAt.value).isNull()
        vm.logSet()
        assertThat(vm.await { it.stopped }.choosingEffort).isFalse()
    }

    @Test fun painOnTheWalkStopsWithoutOfferingASwap() = runTest {
        seedEntries(
            SessionExercise(0, 0, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90),
            SessionExercise(1, 1, "walk", false, targetSets = 1, targetReps = "15min"),
        )
        val vm = newViewModel(slot = 1)
        vm.loaded()
        vm.logWith(Effort.PAIN)
        val state = vm.await { it.stopped }
        assertThat(state.painCard).isTrue()
        assertThat(state.canSwap).isFalse()
        // Even if asked, the list stays empty: no loaded leg work after treadmill pain.
        vm.openSwap()
        assertThat(vm.await { it.swapOptions != null }.swapOptions).isEmpty()
    }

    @Test fun painOnAWorkingExerciseOffersASwap() = runTest {
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.PAIN)
        assertThat(vm.await { it.stopped }.canSwap).isTrue()
    }

    @Test fun swapOptionsExcludeAvoidedAndInSession() = runTest {
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(
                injuries = setOf(Injury.SHOULDER_PAIN),
                availableEquipment = AvailableEquipment(20, hasMats = true, hasBench = true, hasBands = false),
            ).toEntity(SyncState.SYNCED),
        )
        seedSession("bench", "fly", "chest_press_machine")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.PAIN)
        vm.await { it.stopped }
        vm.openSwap()
        val options = vm.await { it.swapOptions != null }.swapOptions!!
        // dips is avoided for shoulder pain, fly and chest_press_machine are already in the session, plank shares no muscle.
        assertThat(options.map { it.id }).containsExactly("db_press")
        vm.closeSwap()
        assertThat(vm.await { it.swapOptions == null }.stopped).isTrue()
    }

    @Test fun pickSwapInsertsAfterAndReportsSlot() = runTest {
        seedSession("bench", "fly")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.PAIN)
        vm.await { it.stopped }
        vm.openSwap()
        vm.await { it.swapOptions != null }
        val opened = mutableListOf<Int>()
        // A double tap: the first pick closes the list, so the second one does nothing.
        vm.pickSwap("db_press") { opened += it }
        vm.pickSwap("db_press") { opened += it }
        vm.await { it.swapOptions == null }
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (opened.isEmpty()) delay(10) } }
        withContext(Dispatchers.Default) { delay(200) }
        assertThat(opened).containsExactly(2)
        val session = workouts.observeSession("s1").first()!!
        assertThat(session.exercises.map { it.exerciseId }).containsExactly("bench", "db_press", "fly").inOrder()
        assertThat(session.exercises.first { it.exerciseId == "db_press" }.slot).isEqualTo(2)
    }

    @Test fun undoRemovesLastSet() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = null))
        val vm = newViewModel()
        assertThat(vm.await { !it.loading && it.sets.size == 1 }.canUndo).isTrue()
        vm.undoLastSet()
        val state = vm.await { it.sets.isEmpty() }
        assertThat(state.canUndo).isFalse()
        assertThat(workouts.observeSession("s1").first()!!.sets).isEmpty()
    }

    @Test fun undoPainReopensExercise() = runTest {
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.PAIN)
        vm.await { it.stopped }
        vm.undoLastSet()
        val state = vm.await { it.sets.isEmpty() }
        assertThat(state.stopped).isFalse()
        assertThat(state.painCard).isFalse()
        assertThat(state.weightText).isEqualTo("20")
        assertThat(state.canLog).isTrue()
    }

    @Test fun stopwatchFillsDuration() = runTest {
        seedSession("plank")
        val vm = newViewModel()
        vm.loaded()
        vm.startStopwatch()
        assertThat(vm.await { it.stopwatchSec != null }.stopwatchSec).isEqualTo(0)
        now += 42_400
        vm.stopStopwatch()
        val state = vm.await { it.stopwatchSec == null && it.durationText == "42" }
        assertThat(state.canLog).isTrue()
        // Too short a hold is clamped to the smallest valid duration.
        vm.startStopwatch()
        now += 2_000
        vm.stopStopwatch()
        assertThat(vm.await { it.durationText == "5" }.stopwatchSec).isNull()
    }

    @Test fun showHowCollapsesAfterFirstSet() = runTest {
        seedSession("bench")
        val vm = newViewModel()
        assertThat(vm.loaded().showHowExpanded).isTrue()
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        // The save finishes after the set appears; toggling before that would be undone by it.
        assertThat(vm.await { it.sets.size == 1 && !it.choosingEffort }.showHowExpanded).isFalse()
        vm.toggleShowHow()
        assertThat(vm.await { it.showHowExpanded }.sets).hasSize(1)
    }

    @Test fun finishedSessionIsGone() = runTest {
        vmScope.db.seed(sampleSession(finishedAt = 2_000))
        assertThat(newViewModel().await { it.gone }.gone).isTrue()
    }

    /** A finished session of "bench" in slot 0 with three sets of [reps] at [kg]. */
    private suspend fun seedPast(id: String, finishedAt: Long, kg: Double, reps: Int, effort: Effort = Effort.GOOD) {
        val base = sampleSession(id = id, finishedAt = finishedAt)
        vmScope.db.seed(
            base.copy(
                exercises = listOf(SessionExercise(0, 0, "bench", false, 3, "8-12", 90)),
                sets = (1..3).map { n ->
                    LoggedSet("${id}_$n", id, "bench", 0, n, kg, reps, null, effort, finishedAt - 10 + n)
                },
            ),
            SyncState.SYNCED,
        )
    }

    /** A finished session of another move at ms 500, then 100 days later: the learning phase is over. */
    private suspend fun afterLearningPhase() {
        seedFirstFinished()
        now = 100L * DAY_MS
    }

    private suspend fun seedFirstFinished() = vmScope.db.seed(
        sampleSession(id = "first", finishedAt = 500).copy(
            exercises = listOf(SessionExercise(0, 0, "other", false)),
            sets = listOf(LoggedSet("first_1", "first", "other", 0, 1, 10.0, 10, null, Effort.GOOD, 400)),
        ),
        SyncState.SYNCED,
    )

    @Test fun easyChainOutsideTheLearningPhaseKeepsStepping() = runTest {
        afterLearningPhase()
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.EASY)
        vm.await { it.sets.size == 1 && it.weightText == "22.5" }
        vm.logWith(Effort.EASY)
        val state = vm.await { it.sets.size == 2 && it.weightText == "25" }
        assertThat(state.hint?.reason).isEqualTo(ProgressionReason.EASY_STEP)
    }

    @Test fun learningPhaseEndsFourteenDaysAfterTheFirstFinishedSession() = runTest {
        seedFirstFinished()
        seedSession("bench")
        // 13 days after: still learning, so a second EASY holds.
        now = 500 + 13 * DAY_MS
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.EASY)
        vm.await { it.sets.size == 1 && it.weightText == "22.5" }
        vm.logWith(Effort.EASY)
        assertThat(vm.await { it.sets.size == 2 && it.hint != null }.weightText).isEqualTo("22.5")
    }

    @Test fun noStartHeavierRightAfterAStepUp() = runTest {
        seedPast("p1", 1_000_000, 20.0, 12)
        seedPast("p2", 2_000_000, 22.5, 12)
        afterLearningPhase()
        seedSession("bench")
        val state = newViewModel().loaded()
        assertThat(state.weightText).isEqualTo("22.5")
        assertThat(state.hint).isNull()
    }

    @Test fun easySetOnAMachineStepsUpTheNextPrefill() = runTest {
        afterLearningPhase()
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.EASY)
        val state = vm.await { it.sets.size == 1 && it.weightText == "22.5" }
        assertThat(state.hint).isEqualTo(ProgressionHint(ProgressionReason.EASY_STEP, 2.5, null, null))
    }

    @Test fun goodSetKeepsTheNumbersWithoutAHint() = runTest {
        afterLearningPhase()
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        // Clearing the effort picker, starting the rest and the pre-fill all happen in one synchronous run
        // of the save job, so this state is the final one.
        val state = vm.await { it.sets.size == 1 && !it.choosingEffort && it.rest != null }
        assertThat(state.weightText).isEqualTo("20")
        assertThat(state.repsText).isEqualTo("10")
        assertThat(state.hint).isNull()
    }

    @Test fun editingAnyFieldClearsTheHint() = runTest {
        afterLearningPhase()
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.EASY)
        vm.await { it.hint != null }
        vm.onWeight("23")
        assertThat(vm.await { it.weightText == "23" }.hint).isNull()
    }

    @Test fun undoWithAReferenceRecomputesThePrefillAndDropsTheHint() = runTest {
        afterLearningPhase()
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        vm.await { it.sets.size == 1 && !it.choosingEffort && it.rest != null }
        vm.logWith(Effort.EASY)
        assertThat(vm.await { it.sets.size == 2 && it.weightText == "22.5" }.hint).isNotNull()
        vm.undoLastSet()
        val state = vm.await { it.sets.size == 1 && it.weightText == "20" }
        assertThat(state.hint).isNull()
    }

    @Test fun undoWithNoReferenceKeepsTheUndoneNumbers() = runTest {
        afterLearningPhase()
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("30")
        vm.onReps("7")
        vm.logWith(Effort.GOOD)
        vm.await { it.sets.size == 1 && !it.choosingEffort && it.rest != null }
        vm.undoLastSet()
        val state = vm.await { it.sets.isEmpty() }
        assertThat(state.weightText).isEqualTo("30")
        assertThat(state.repsText).isEqualTo("7")
        assertThat(state.hint).isNull()
    }

    @Test fun twoAllHitSessionsStartTheNextOneHeavier() = runTest {
        seedPast("p1", 1_000_000, 20.0, 12)
        seedPast("p2", 2_000_000, 20.0, 12)
        afterLearningPhase()
        seedSession("bench")
        val state = newViewModel().loaded()
        assertThat(state.weightText).isEqualTo("22.5")
        assertThat(state.repsText).isEqualTo("8")
        assertThat(state.hint).isEqualTo(ProgressionHint(ProgressionReason.START_HEAVIER, 2.5, null, null))
    }

    @Test fun oneAllHitSessionKeepsTheStart() = runTest {
        seedPast("p1", 1_000_000, 20.0, 12)
        afterLearningPhase()
        seedSession("bench")
        val state = newViewModel().loaded()
        assertThat(state.weightText).isEqualTo("20")
        assertThat(state.hint).isNull()
    }

    @Test fun learningPhaseHoldsAChainOfEasySets() = runTest {
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.EASY)
        assertThat(vm.await { it.sets.size == 1 && it.weightText == "22.5" }.hint?.reason)
            .isEqualTo(ProgressionReason.EASY_STEP)
        vm.logWith(Effort.EASY)
        val state = vm.await { it.sets.size == 2 && it.hint?.reason == ProgressionReason.LEARNING_CAP }
        assertThat(state.weightText).isEqualTo("22.5")
        assertThat(state.hint).isEqualTo(ProgressionHint(ProgressionReason.LEARNING_CAP, null, null, null))
    }

    @Test fun dumbbellEasyStaysAtTheRacksHeaviest() = runTest {
        afterLearningPhase()
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(
                availableEquipment = AvailableEquipment(20, hasMats = true, hasBench = true, hasBands = false),
            ).toEntity(SyncState.SYNCED),
        )
        seedSession("db_press")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.EASY)
        // Clearing the effort picker, starting the rest and the pre-fill all happen in one synchronous run
        // of the save job, so this state is the final one.
        val state = vm.await { it.sets.size == 1 && !it.choosingEffort && it.rest != null }
        assertThat(state.weightText).isEqualTo("20")
        assertThat(state.hint).isNull()
    }

    // Machine busy

    private suspend fun seedBusyProfile() {
        vmScope.db.profileDao().upsert(
            sampleProfile().copy(
                availableEquipment = AvailableEquipment(20, hasMats = true, hasBench = true, hasBands = false),
                homeEquipment = AvailableEquipment(10, hasMats = true, hasBench = false, hasBands = false),
            ).toEntity(SyncState.SYNCED),
        )
    }

    @Test fun theLighterWeekPrefillsTheFirstSetAt65Percent() = runTest {
        val start = java.time.LocalDate.of(2026, 10, 26)
        fun at(d: java.time.LocalDate) = d.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        vmScope.db.planDao().upsert(
            com.company.gymme.testing.samplePlan().copy(stage = 3).toEntity(SyncState.SYNCED),
        )
        val old = sampleSession(id = "old", finishedAt = at(start.plusDays(15)))
        vmScope.db.seed(
            old.copy(planDayId = "p1#0", startedAt = at(start.plusDays(15)) - 3_600_000, sets = old.sets.map { it.copy(weightKg = 40.0) }),
            SyncState.SYNCED,
        )
        now = at(start.plusDays(22))
        vmScope.db.seed(
            sampleSession(finishedAt = null).copy(
                planDayId = "p1#1", startedAt = now, exercises = listOf(SessionExercise(0, 0, "bench", false)), sets = emptyList(),
            ),
        )
        val state = newViewModel().loaded()
        // 40 x 0.65 = 26 -> 25 on the machine's 2.5 kg grid.
        assertThat(state.weightText).isEqualTo("25")
        assertThat(state.hint?.reason).isEqualTo(ProgressionReason.LIGHTER_WEEK)
    }

    @Test fun machineBusyOnlyForAMachineOrCableWithNoSet() = runTest {
        seedEntries(
            SessionExercise(0, 0, "bike", false, targetSets = 1, targetReps = "5min"),
            SessionExercise(1, 1, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90),
            SessionExercise(2, 2, "cable_row", false, targetSets = 3, targetReps = "8-12", restSec = 90),
            SessionExercise(3, 3, "db_press", false, targetSets = 3, targetReps = "8-12", restSec = 90),
        )
        // A warm-up move, even on a machine, never offers it.
        assertThat(newViewModel(0).loaded().canMarkBusy).isFalse()
        assertThat(newViewModel(2).loaded().canMarkBusy).isTrue()
        assertThat(newViewModel(3).loaded().canMarkBusy).isFalse()
        val vm = newViewModel(1)
        assertThat(vm.loaded().canMarkBusy).isTrue()
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        assertThat(vm.await { it.sets.size == 1 }.canMarkBusy).isFalse()
    }

    @Test fun machineBusySheetOpensAndCloses() = runTest {
        seedSession("bench", "fly")
        val vm = newViewModel()
        vm.loaded()
        vm.openBusy()
        assertThat(vm.await { it.busySheet }.busySheet).isTrue()
        vm.closeBusy()
        assertThat(vm.await { !it.busySheet }.busySheet).isFalse()
    }

    @Test fun doLaterMovesTheExerciseToTheEndAndReturns() = runTest {
        seedSession("bench", "fly", "db_press")
        val vm = newViewModel()
        vm.loaded()
        vm.openBusy()
        vm.await { it.busySheet }
        var returned = 0
        // A double tap moves it once.
        vm.doLater { returned++ }
        vm.doLater { returned++ }
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (returned == 0) delay(10) } }
        withContext(Dispatchers.Default) { delay(200) }
        assertThat(returned).isEqualTo(1)
        val session = workouts.observeSession("s1").first()!!
        assertThat(session.exercises.map { it.exerciseId }).containsExactly("fly", "db_press", "bench").inOrder()
        assertThat(vm.await { !it.busySheet }.busySheet).isFalse()
    }

    @Test fun painStopsTheRunningRest() = runTest {
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        vm.await { it.sets.size == 1 && it.rest != null && !it.choosingEffort }
        vm.logWith(Effort.PAIN)
        vm.await { it.stopped && it.rest == null }
        assertThat(timer.endsAt.value).isNull()
    }

    @Test fun doLaterIgnoredOnceASetIsLogged() = runTest {
        seedSession("bench", "fly")
        val vm = newViewModel()
        vm.loaded()
        vm.onWeight("20")
        vm.logWith(Effort.GOOD)
        vm.await { it.sets.size == 1 && !it.choosingEffort }
        var returned = false
        vm.doLater { returned = true }
        withContext(Dispatchers.Default) { delay(200) }
        assertThat(returned).isFalse()
        val session = workouts.observeSession("s1").first()!!
        assertThat(session.exercises.map { it.exerciseId }).containsExactly("bench", "fly").inOrder()
    }

    @Test fun replaceForTodayUsesTheSwapForThisSessionOnly() = runTest {
        seedBusyProfile()
        val plan = samplePlan().copy(
            days = listOf(PlanDay("Full body A", emptyList(), listOf(PlanExercise("bench", 3, "8-12", 90)))),
        )
        vmScope.db.planDao().upsert(plan.toEntity(SyncState.SYNCED))
        seedEntries(SessionExercise(0, 0, "bench", false, targetSets = 3, targetReps = "8-12", restSec = 90))
        val vm = newViewModel()
        vm.loaded()
        vm.openBusy()
        vm.await { it.busySheet }
        vm.replaceForToday()
        val state = vm.await { it.swapOptions != null }
        assertThat(state.busySheet).isFalse()
        assertThat(state.swapOptions!!.map { it.id }).contains("db_press")
        val opened = mutableListOf<Int>()
        vm.pickSwap("db_press") { opened += it }
        // It takes the place of the busy one, in the same slot, and this screen goes on with it.
        val swapped = vm.await { !it.loading && it.exercise?.id == "db_press" }
        assertThat(opened).isEmpty()
        assertThat(swapped.swapOptions).isNull()
        assertThat(swapped.weightText).isEmpty()
        assertThat(swapped.repsText).isEqualTo("8")
        vm.onWeight("6")
        vm.logWith(Effort.GOOD)
        assertThat(vm.await { it.sets.size == 1 }.sets.single().exerciseId).isEqualTo("db_press")
        val session = workouts.observeSession("s1").first()!!
        assertThat(session.exercises).containsExactly(SessionExercise(0, 0, "db_press", false, 3, "8-12", 90))
        // The plan never changes.
        assertThat(plans.observeActive("u1").first()).isEqualTo(plan)
        assertThat(vmScope.db.planDao().get(plan.id)!!.syncState).isEqualTo(SyncState.SYNCED)
    }

    @Test fun replaceOptionsAtTheGymOfferOnlyTheConfirmedMachines() = runTest {
        seedBusyProfile()
        machines.save(sampleMachine(id = "m1").copy(exerciseIds = listOf("fly")))
        seedSession("bench")
        val vm = newViewModel()
        vm.loaded()
        vm.replaceForToday()
        val options = vm.await { it.swapOptions != null }.swapOptions!!.map { it.id }
        assertThat(options).containsExactly("fly", "db_press", "dips")
    }

    @Test fun replaceOptionsAtHomeOfferNoMachine() = runTest {
        seedBusyProfile()
        machines.save(sampleMachine(id = "m1").copy(exerciseIds = listOf("fly", "chest_press_machine")))
        vmScope.db.seed(
            sampleSession(finishedAt = null).copy(
                exercises = listOf(SessionExercise(0, 0, "bench", false)),
                sets = emptyList(),
                place = Place.HOME,
            ),
        )
        val vm = newViewModel()
        vm.loaded()
        vm.replaceForToday()
        val options = vm.await { it.swapOptions != null }.swapOptions!!.map { it.id }
        assertThat(options).containsExactly("db_press", "dips")
    }

    private object NoPhotos : MachinePhotos {
        override fun dirFor(machineId: String) = error("No photos in these tests")
        override fun deleteFor(machineId: String) = Unit
        override fun deleteAll() = Unit
    }

    private companion object {
        const val DAY_MS = 86_400_000L

        fun entry(
            id: String,
            equipment: String,
            muscle: String,
            measure: String = "REPS",
            warmupOnly: Boolean = false,
            avoidIf: String = "",
            finisherOnly: Boolean = false,
        ) = """
            { "id": "$id", "equipment": "$equipment", "primaryMuscles": ["$muscle"], "secondaryMuscles": [],
              "measure": "$measure", "warmupOnly": $warmupOnly, "finisherOnly": $finisherOnly, "beginnerSafe": true,
              "avoidIf": [${if (avoidIf.isEmpty()) "" else "\"$avoidIf\""}], "avoidReason": "",
              "name": {"en": "$id", "fr": "$id", "ar": "$id"},
              "setupSteps": {"en": ["a","b","c"], "fr": ["a","b","c"], "ar": ["a","b","c"]},
              "commonMistakes": {"en": ["a","b"], "fr": ["a","b"], "ar": ["a","b"]},
              "videoIds": {"en": "XXXXXXXXXXX"} }
            """.trimIndent()

        val LIBRARY = """{ "libraryVersion": 1, "exercises": [ ${
            listOf(
                entry("bench", "MACHINE", "chest"),
                entry("fly", "MACHINE", "chest"),
                entry("db_press", "DUMBBELL", "chest"),
                entry("dips", "BODYWEIGHT", "chest", avoidIf = "shoulder_pain"),
                entry("plank", "MAT", "core", measure = "DURATION_SEC"),
                entry("bike", "MACHINE", "quads", measure = "DURATION_SEC", warmupOnly = true),
                entry("reverse_lunge", "DUMBBELL", "glutes", measure = "REPS_PER_SIDE"),
                entry("chest_press_machine", "MACHINE", "chest"),
                entry("cable_row", "CABLE", "upper_back"),
                entry("walk", "MACHINE", "quads", measure = "DURATION_SEC", finisherOnly = true),
            ).joinToString(",")
        } ] }"""
    }
}
