package com.company.gymme.today

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.gym.toEntity as machineEntity
import com.company.gymme.data.plan.toEntity as planEntity
import com.company.gymme.plan.model.PlanSource
import com.company.gymme.plan.model.PlanExercise
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.sampleMachine
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.plan.model.Plan
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.plan.model.PlanTestData
import com.company.gymme.plan.model.PlanBuilder
import com.company.gymme.plan.model.PlanDayVariant
import com.company.gymme.plan.model.WeekDose
import com.company.gymme.plan.model.WeekGuide
import com.company.gymme.plan.model.WeekNote
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Profile
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakePlanRemote
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.sampleSession
import com.company.gymme.testing.seed
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class TodayViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var plans: PlanRepository
    private lateinit var machines: GymMachineRepository
    private lateinit var profiles: ProfileRepository
    private lateinit var exercises: ExerciseRepository
    private val dispatcher = UnconfinedTestDispatcher()
    @Volatile private var idCounter = 0
    private var planIds = 0
    private var now = 1_000L + 5 * 60_000L
    private val planRemote = FakePlanRemote()
    private val clock = Clock { now }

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
        workouts = WorkoutRepository(
            db.workoutDao(), db, FakeSessionRemote(), sync, clock, IdGenerator { "id${++idCounter}" },
        )
        exercises = ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }
        profiles = ProfileRepository(db.profileDao(), db.onboardingDraftDao(), FakeProfileRemote(), sync, clock)
        machines = GymMachineRepository(
            vmScope.db.gymMachineDao(), db,
            object : MachinePhotos {
                override fun dirFor(machineId: String) = java.io.File("machines/$machineId")
                override fun deleteFor(machineId: String) = Unit
                override fun deleteAll() = Unit
            },
            FakeGymMachineRemote(), sync, clock,
        )
        // The machines pull has settled (nothing in the cloud), as after a normal start.
        kotlinx.coroutines.runBlocking { machines.pullOnce("u1") }
        plans = PlanRepository(
            db.planDao(), db.workoutDao(), db, planRemote, sync, clock,
            IdGenerator { "p${++planIds}" }, exercises, com.company.gymme.testing.FakeAiPlanGenerator(),
        ) { repoFile("library/templates.json").readText() }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(auth: AuthRepository = FakeUidAuth("u1")) = vmScope.create {
        TodayViewModel(
            auth, workouts, plans, machines, profiles, exercises, FakeLocaleManager(AppLanguage.ENGLISH),
            SystemLanguageProvider { "en" }, clock,
            com.company.gymme.data.workout.LearningPhase(vmScope.db.workoutDao()),
        )
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun TodayViewModel.await(condition: (TodayUiState) -> Boolean): TodayUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private suspend fun seedProfile(p: Profile) = vmScope.db.profileDao().upsert(p.toEntity(SyncState.SYNCED))

    /** Seeds [p] and makes a starter plan built from it the active one, started on Monday 2026-10-26. */
    private suspend fun activate(p: Profile = PlanTestData.profile()): Plan {
        seedProfile(p)
        val proposed = plans.propose(p, emptySet())
        plans.accept(proposed.id, MONDAY)
        return plans.observeActive("u1").first()!!
    }

    private suspend fun seedFinished(id: String, planDayId: String?, finishedAt: Long) = vmScope.db.seed(
        sampleSession(id = id).copy(
            planDayId = planDayId, startedAt = finishedAt - 3_600_000, finishedAt = finishedAt, updatedAt = finishedAt,
        ),
    )

    private fun at(date: LocalDate, hour: Int = 12): Long =
        date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun showsActiveAndRecent() = runTest {
        vmScope.db.seed(sampleSession(id = "done"))
        vmScope.db.seed(sampleSession(id = "live", finishedAt = null))
        val state = newViewModel().await { it.active != null && it.recent.isNotEmpty() }
        assertThat(state.loading).isFalse()
        assertThat(state.active).isEqualTo(SessionSummary("live", 1_000, 5, 1, 1))
        assertThat(state.recent).containsExactly(SessionSummary("done", 1_000, 1, 1, 1))
    }

    @Test fun startCreatesSessionAndReportsId() = runTest {
        val vm = newViewModel()
        vm.await { !it.loading }
        var started: String? = null
        vm.start { started = it }
        val state = vm.await { it.active != null }
        assertThat(started).isEqualTo("id1")
        assertThat(state.active!!.id).isEqualTo("id1")
    }

    @Test fun doubleStartCreatesOne() = runTest {
        val vm = newViewModel()
        val started = mutableListOf<String>()
        vm.start { started += it }
        vm.start { started += it }
        vm.await { it.active != null }
        assertThat(idCounter).isEqualTo(1)
        assertThat(started).containsExactly("id1")
    }

    @Test fun noUserShowsEmpty() = runTest {
        val vm = newViewModel(FakeUidAuth(null))
        val state = vm.await { !it.loading }
        assertThat(state.active).isNull()
        assertThat(state.recent).isEmpty()
        assertThat(state.plan).isNull()
        assertThat(state.needsStarterPlan).isFalse()
        var called = false
        vm.start { called = true }
        vm.startPlanned { called = true }
        assertThat(called).isFalse()
    }

    @Test fun noPlanShowsGetStarterPlan() = runTest {
        now = at(WEDNESDAY)
        seedProfile(PlanTestData.profile(equipment = null))
        val vm = newViewModel()
        var state = vm.await { it.needsStarterPlan }
        assertThat(state.plan).isNull()
        assertThat(state.equipmentKnown).isFalse()
        // No finished session yet: still learning.
        assertThat(state.learningPhase).isTrue()
        assertThat(state.profileChanged).isFalse()

        seedProfile(PlanTestData.profile())
        state = vm.await { it.equipmentKnown }
        assertThat(state.needsStarterPlan).isTrue()
    }

    @Test fun trainingDayShowsNextDay() = runTest {
        val plan = activate()
        seedFinished("mon", "${plan.id}#0", at(MONDAY, 18))
        now = at(WEDNESDAY)
        val state = newViewModel().await { it.plan != null }
        val today = state.plan!!
        assertThat(today.planId).isEqualTo(plan.id)
        assertThat(today.mode).isEqualTo(TodayMode.TRAIN)
        assertThat(today.dayIndex).isEqualTo(1)
        assertThat(today.exerciseIds).isEqualTo(plan.days[1].exercises.map { it.exerciseId })
        assertThat(today.walkTip).isFalse()
        assertThat(state.needsStarterPlan).isFalse()
    }

    @Test fun trainingDayCountsTheSessionForTheHero() = runTest {
        exercises.ensureLoaded()
        seedProfile(com.company.gymme.testing.sampleProfile())
        vmScope.db.planDao().upsert(com.company.gymme.testing.samplePlan().planEntity(SyncState.SYNCED))
        // Week 2: past the learning week, the plan's own sets.
        now = at(WEDNESDAY.plusDays(7))
        val plan = newViewModel().await { it.plan != null }.plan!!
        assertThat(plan.mode).isEqualTo(TodayMode.TRAIN)
        assertThat(plan.exerciseCount).isEqualTo(1)
        assertThat(plan.setCount).isEqualTo(3)
        assertThat(plan.estimatedMinutes).isEqualTo(10)
        assertThat(plan.muscles)
            .containsExactly(com.company.gymme.exercise.model.Muscle.GLUTES, com.company.gymme.exercise.model.Muscle.HIP_ABDUCTORS)
        assertThat(plan.focusAreas).containsExactly(com.company.gymme.profile.model.FocusArea.GLUTES)
    }

    @Test fun missedSessionDoesNotDoubleUp() = runTest {
        val plan = activate()
        seedFinished("mon", "${plan.id}#0", at(MONDAY, 18))
        // Wednesday was missed; free workouts and other plans do not move the rotation.
        seedFinished("free", null, at(WEDNESDAY, 18))
        seedFinished("other", "old#2", at(WEDNESDAY, 19))
        now = at(FRIDAY)
        val today = newViewModel().await { it.plan != null }.plan!!
        assertThat(today.mode).isEqualTo(TodayMode.TRAIN)
        assertThat(today.dayIndex).isEqualTo(1)
    }

    @Test fun restDayShowsNextAndWalkForFatLoss() = runTest {
        val profile = PlanTestData.profile().copy(goals = setOf(Goal.LOSE_FAT, Goal.BUILD_MUSCLE))
        val plan = activate(profile)
        seedFinished("wed", "${plan.id}#1", at(WEDNESDAY, 18))
        now = at(THURSDAY)
        var today = newViewModel().await { it.plan != null }.plan!!
        assertThat(today.mode).isEqualTo(TodayMode.REST)
        assertThat(today.dayIndex).isEqualTo(2)
        assertThat(today.walkTip).isTrue()

        seedProfile(profile.copy(goals = setOf(Goal.TONE)))
        today = newViewModel().await { it.plan != null }.plan!!
        assertThat(today.mode).isEqualTo(TodayMode.REST)
        assertThat(today.walkTip).isFalse()
    }

    @Test fun doneForTodayHidesTrainAnyway() = runTest {
        val plan = activate(PlanTestData.profile().copy(goals = setOf(Goal.LOSE_FAT)))
        seedFinished("wed", "${plan.id}#0", at(WEDNESDAY, 9))
        now = at(WEDNESDAY, 20)
        val today = newViewModel().await { it.plan != null }.plan!!
        assertThat(today.mode).isEqualTo(TodayMode.DONE)
        assertThat(today.dayIndex).isEqualTo(1)
        assertThat(today.walkTip).isTrue()
    }

    @Test fun learningPhaseFirst14DaysFromTheFirstFinishedSession() = runTest {
        activate()
        // The plan started on MONDAY, but only a finished session starts the clock.
        now = at(MONDAY.plusDays(30), 12)
        assertThat(newViewModel().await { it.plan != null }.learningPhase).isTrue()
        seedFinished("first", null, at(MONDAY.plusDays(20), 18))
        now = at(MONDAY.plusDays(33), 23)
        assertThat(newViewModel().await { it.plan != null }.learningPhase).isTrue()
        now = at(MONDAY.plusDays(34), 19)
        assertThat(newViewModel().await { it.plan != null }.learningPhase).isFalse()
    }

    @Test fun theBlockOverCardShowsOnlyAfterTheEndDate() = runTest {
        val plan = activate()
        // The last day of the block: not over yet.
        now = at(plan.endDate!!, 20)
        val vm = newViewModel()
        assertThat(vm.await { it.plan != null }.blockOver).isFalse()
        // The day after: over, and the plan stays active so training goes on.
        now = at(plan.endDate!!.plusDays(1), 8)
        val after = newViewModel().await { it.plan != null }
        assertThat(after.blockOver).isTrue()
        assertThat(after.plan!!.planId).isEqualTo(plan.id)
    }

    @Test fun noPlanIsNeverABlockOver() = runTest {
        seedProfile(PlanTestData.profile())
        now = at(WEDNESDAY)
        assertThat(newViewModel().await { it.needsStarterPlan }.blockOver).isFalse()
    }

    @Test fun profileChangeOffersUpdatedPlan() = runTest {
        val profile = PlanTestData.profile()
        activate(profile)
        now = at(WEDNESDAY)
        val vm = newViewModel()
        assertThat(vm.await { it.plan != null }.profileChanged).isFalse()
        // Weekdays alone do not count.
        seedProfile(profile.copy(trainingDays = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY)))
        vm.await { it.plan?.mode == TodayMode.REST }
        assertThat(vm.uiState.value.profileChanged).isFalse()
        // Two training days instead of three: another plan, nothing to avoid in the current one.
        seedProfile(profile.copy(trainingDays = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)))
        val state = vm.await { it.profileChanged }
        assertThat(state.planConflict).isFalse()
        assertThat(state.plan).isNotNull()
    }

    private suspend fun seedMachine(id: String, vararg exerciseIds: String) = vmScope.db.gymMachineDao().upsert(
        sampleMachine(id = id).copy(exerciseIds = exerciseIds.toList()).machineEntity(SyncState.SYNCED),
    )

    /** An ACTIVE AI plan whose first day uses the given [exerciseId]; its signature matches [p] with [machineIds]. */
    private suspend fun activateAiPlan(p: Profile, machineIds: Set<String>, exerciseId: String) {
        seedProfile(p)
        val base = plans.propose(p, machineIds)
        val ai = base.copy(
            id = "ai1", status = com.company.gymme.plan.model.PlanStatus.ACTIVE, source = PlanSource.AI,
            startDate = MONDAY, endDate = MONDAY.plusDays(27), coachNote = "Note", coachNoteKey = null,
            days = base.days.mapIndexed { i, d ->
                if (i == 0) d.copy(exercises = d.exercises + PlanExercise(exerciseId, 3, "8-12", 90)) else d
            },
        )
        vmScope.db.planDao().deleteProposed(p.uid)
        vmScope.db.planDao().upsert(ai.planEntity(SyncState.SYNCED))
    }

    @Test fun firstConfirmedMachineOffersAPlanBuiltForTheGym() = runTest {
        val profile = PlanTestData.profile()
        activate(profile)
        now = at(WEDNESDAY)
        val vm = newViewModel()
        val watching = launch(Dispatchers.Default) { vm.uiState.collect {} }
        val before = vm.await { it.plan != null }
        assertThat(before.profileChanged).isFalse()
        assertThat(before.machinesReady).isFalse()
        seedMachine("m1", "lat_pulldown")
        val state = vm.await { it.machinesReady }
        assertThat(state.profileChanged).isTrue()
        assertThat(state.planConflict).isFalse()
        watching.cancel()
    }

    @Test fun injuryChangeAloneIsNotMachinesReady() = runTest {
        val profile = PlanTestData.profile()
        activate(profile)
        now = at(WEDNESDAY)
        val vm = newViewModel()
        vm.await { it.plan != null }
        seedProfile(profile.copy(injuries = setOf(Injury.KNEE_PAIN)))
        val state = vm.await { it.profileChanged }
        assertThat(state.machinesReady).isFalse()
    }

    @Test fun userWithoutMachinesKeepsTheSameSignatureAndNoCard() = runTest {
        val profile = PlanTestData.profile()
        val plan = activate(profile)
        assertThat(plan.inputsSignature).isEqualTo(PlanRules.signature(profile, emptySet()))
        now = at(WEDNESDAY)
        val state = newViewModel().await { it.plan != null }
        assertThat(state.profileChanged).isFalse()
        assertThat(state.machinesReady).isFalse()
    }

    @Test fun removingTheOnlyMachineOfAnAiPlanIsAConflict() = runTest {
        val profile = PlanTestData.profile()
        activateAiPlan(profile, setOf("lat_pulldown"), "lat_pulldown")
        seedMachine("m1", "lat_pulldown")
        now = at(WEDNESDAY)
        val vm = newViewModel()
        val ok = vm.await { it.plan != null }
        assertThat(ok.planConflict).isFalse()
        assertThat(ok.profileChanged).isFalse()
        machines.remove("m1")
        val state = vm.await { it.planConflict }
        assertThat(state.profileChanged).isTrue()
        assertThat(state.machinesReady).isFalse()
        var planned: String? = null
        vm.startPlanned { planned = it }
        withContext(Dispatchers.Default) { kotlinx.coroutines.delay(200) }
        assertThat(planned).isNull()
    }

    @Test fun nothingIsAConflictUntilTheMachinesPullSettled() = runTest {
        val profile = PlanTestData.profile()
        activateAiPlan(profile, setOf("lat_pulldown"), "lat_pulldown")
        vmScope.db.gymMachineDao().deletePullMarkers()
        now = at(WEDNESDAY)
        val vm = newViewModel()
        val watching = launch(Dispatchers.Default) { vm.uiState.collect {} }
        val unknown = vm.await { it.plan != null }
        assertThat(unknown.planConflict).isFalse()
        assertThat(unknown.profileChanged).isFalse()
        assertThat(unknown.machinesReady).isFalse()
        var planned: String? = null
        vm.startPlanned { planned = it }
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (planned == null) kotlinx.coroutines.delay(20) } }
        assertThat(planned).isNotNull()
        // Once the pull settles (empty cloud), the missing machine is a real conflict.
        machines.pullOnce("u1")
        val settled = vm.await { it.planConflict }
        assertThat(settled.profileChanged).isTrue()
        watching.cancel()
    }

    @Test fun identicalRebuiltPlanTakesTheNewSignatureSilently() = runTest {
        val profile = PlanTestData.profile()
        val plan = activate(profile)
        now = at(WEDNESDAY)
        val vm = newViewModel()
        vm.await { it.plan != null }
        // No starter exercise is avoided for neck pain, so the rebuilt plan is the same.
        val changed = profile.copy(injuries = setOf(Injury.NECK_PAIN))
        // Today compares the plans while someone looks at it, so keep the screen subscribed meanwhile.
        val watching = launch(Dispatchers.Default) { vm.uiState.collect {} }
        seedProfile(changed)
        val active = withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                plans.observeActive("u1").first { it!!.inputsSignature == PlanRules.signature(changed, emptySet()) }!!
            }
        }
        assertThat(active.id).isEqualTo(plan.id)
        assertThat(active.days).isEqualTo(plan.days)
        assertThat(plans.observeProposed("u1").first()).isNull()
        val state = vm.await { it.plan != null && !it.profileChanged }
        assertThat(state.planConflict).isFalse()
        watching.cancel()
    }

    @Test fun existingUserAfterTheUpdateGetsExactlyOneProposal() = runTest {
        // A plan accepted by an older version: old signature (no tuning parts) and the old "10-12" main reps.
        val profile = PlanTestData.profile()
        val current = activate(profile)
        val old = current.copy(
            inputsSignature = "GLUTES_BACK|3||dumbbells|bench",
            days = current.days.map { d -> d.copy(exercises = d.exercises.map { if (it.reps == "10-15") it.copy(reps = "10-12") else it }) },
        )
        assertThat(old.days).isNotEqualTo(current.days)
        vmScope.db.planDao().upsert(old.planEntity(SyncState.SYNCED))
        now = at(WEDNESDAY)
        val vm = newViewModel()
        val watching = launch(Dispatchers.Default) { vm.uiState.collect {} }
        assertThat(vm.await { it.profileChanged }.machinesReady).isFalse()
        // More inputs arrive (a finished session): still the same banner, nothing written, nothing proposed.
        seedFinished("s9", null, at(WEDNESDAY, 8))
        vm.await { it.recent.isNotEmpty() }
        assertThat(vm.uiState.value.profileChanged).isTrue()
        val stored = plans.observeActive("u1").first()!!
        assertThat(stored.inputsSignature).isEqualTo(old.inputsSignature)
        assertThat(stored.days).isEqualTo(old.days)
        assertThat(plans.observeProposed("u1").first()).isNull()
        // The user reviews the one proposal and accepts it: the banner goes away for good.
        val proposed = plans.propose(profile, emptySet())
        plans.accept(proposed.id, WEDNESDAY)
        val state = vm.await { it.plan?.planId == proposed.id }
        assertThat(state.profileChanged).isFalse()
        watching.cancel()
    }

    @Test fun injuryConflictStillBlocksBeforeTheMachinesPullSettled() = runTest {
        val profile = PlanTestData.profile()
        activate(profile)
        vmScope.db.gymMachineDao().deletePullMarkers()
        now = at(WEDNESDAY)
        val vm = newViewModel()
        assertThat(vm.await { it.plan != null }.planConflict).isFalse()
        seedProfile(profile.copy(injuries = setOf(Injury.KNEE_PAIN)))
        vm.await { it.planConflict }
        var planned: String? = null
        vm.startPlanned { planned = it }
        withContext(Dispatchers.Default) { kotlinx.coroutines.delay(200) }
        assertThat(planned).isNull()
    }

    @Test fun newInjuryConflictBlocksThePlannedSession() = runTest {
        val profile = PlanTestData.profile()
        activate(profile)
        now = at(WEDNESDAY)
        val vm = newViewModel()
        assertThat(vm.await { it.plan != null }.planConflict).isFalse()
        seedProfile(profile.copy(injuries = setOf(Injury.KNEE_PAIN)))
        val state = vm.await { it.planConflict }
        assertThat(state.profileChanged).isTrue()
        // The planned session cannot start; a free workout still can.
        var planned: String? = null
        vm.startPlanned { planned = it }
        withContext(Dispatchers.Default) { kotlinx.coroutines.delay(200) }
        assertThat(planned).isNull()
        assertThat(idCounter).isEqualTo(0)
        vm.start {}
        assertThat(vm.await { it.active != null }.active!!.id).isEqualTo("id1")
    }

    @Test fun acceptingAnUpdatedPlanKeepsTodayDone() = runTest {
        val profile = PlanTestData.profile()
        val plan = activate(profile)
        seedFinished("wed", "${plan.id}#0", at(WEDNESDAY, 9))
        now = at(WEDNESDAY, 20)
        // An updated plan accepted later the same day: no second planned session today.
        val changed = profile.copy(injuries = setOf(Injury.KNEE_PAIN))
        seedProfile(changed)
        plans.accept(plans.propose(changed, emptySet()).id, WEDNESDAY)
        val updated = plans.observeActive("u1").first()!!
        assertThat(updated.id).isNotEqualTo(plan.id)
        val today = newViewModel().await { it.plan?.planId == updated.id }.plan!!
        assertThat(today.mode).isEqualTo(TodayMode.DONE)
        assertThat(today.dayIndex).isEqualTo(0)
    }

    @Test fun starterPlanWaitsForThePlansPull() = runTest {
        now = at(WEDNESDAY)
        seedProfile(PlanTestData.profile())
        val vm = newViewModel()
        assertThat(vm.await { it.needsStarterPlan }.checkingPlan).isTrue()
        plans.pullOnce("u1")
        val state = vm.await { !it.checkingPlan }
        assertThat(state.needsStarterPlan).isTrue()
    }

    @Test fun starterPlanShownAfterAFailedPull() = runTest {
        now = at(WEDNESDAY)
        seedProfile(PlanTestData.profile())
        val vm = newViewModel()
        assertThat(vm.await { it.needsStarterPlan }.checkingPlan).isTrue()
        planRemote.fetchError = java.io.IOException("offline")
        assertThat(runCatching { plans.pullOnce("u1") }.isFailure).isTrue()
        val state = vm.await { !it.checkingPlan }
        assertThat(state.needsStarterPlan).isTrue()
    }

    @Test fun startPlannedCreatesSessionWithTargets() = runTest {
        val plan = activate()
        now = at(WEDNESDAY)
        val vm = newViewModel()
        vm.await { it.plan != null }
        // The callbacks run on Room's threads: a synchronized list, and a poll until the first one arrived.
        val started = java.util.Collections.synchronizedList(mutableListOf<String>())
        vm.startPlanned { started += it }
        vm.startPlanned { started += it }
        vm.await { it.active != null }
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (started.isEmpty()) kotlinx.coroutines.delay(10) } }
        // One session; a second tap either was ignored or resumed the same session.
        assertThat(started.toSet()).containsExactly("id1")
        assertThat(idCounter).isEqualTo(1)
        val session = workouts.observeSession("id1").first()!!
        assertThat(session.planDayId).isEqualTo("${plan.id}#0")
        val day = plan.days[0]
        assertThat(session.exercises.map { it.exerciseId })
            .containsExactlyElementsIn(day.warmup + day.exercises.map { it.exerciseId }).inOrder()
        val warmup = session.exercises.take(day.warmup.size)
        assertThat(warmup.map { it.targetSets }.toSet()).containsExactly(1)
        assertThat(warmup.map { it.restSec }.toSet()).containsExactly(null)
        assertThat(warmup.first().targetReps).isEqualTo("5min")
        val working = session.exercises.drop(day.warmup.size)
        // The user's first week is the learning week: 2 sets of every working exercise.
        assertThat(working.map { Triple(it.targetSets, it.targetReps, it.restSec) })
            .isEqualTo(day.exercises.map { Triple(minOf(it.sets, 2), it.reps, it.restSec) })

        // A second start while it runs resumes it. The first start may still be finishing, and a tap is then ignored:
        // tap until one is taken.
        val again = AtomicReference<String?>()
        withContext(Dispatchers.Default) {
            withTimeout(5_000) {
                while (again.get() == null) {
                    vm.startPlanned { again.set(it) }
                    kotlinx.coroutines.delay(10)
                }
            }
        }
        assertThat(again.get()).isEqualTo("id1")
        assertThat(idCounter).isEqualTo(1)
    }

    @Test fun startExpressDoesWhatThePreviewShowedAndCountsAsThePlanDay() = checkExpress(Place.GYM)

    @Test fun startExpressAtHomeUsesTheHomeDay() = checkExpress(Place.HOME)

    private fun checkExpress(place: Place) = runTest {
        val plan = activate()
        // After the learning weeks, so the full day has its 3 sets.
        now = at(plan.startDate!!.plusDays(16))
        val vm = newViewModel()
        vm.selectPlace(place)
        val today = vm.await { it.plan?.express != null && it.place == place }.plan!!
        val preview = today.express!!
        assertThat(preview.minutes).isAtMost(20)
        assertThat(preview.kept.size + preview.removed.size).isEqualTo(today.exerciseCount)
        assertThat(preview.removed).isNotEmpty()
        val started = AtomicReference<String?>()
        vm.startExpress { started.set(it) }
        val session = workouts.observeSession(awaitStarted(started::get)).first()!!
        assertThat(session.planDayId).isEqualTo("${plan.id}#0")
        val names = exercises.observeAll().first().associate { it.id to it.name.forLanguage("en") }
        val warmup = if (place == Place.HOME) plan.days[0].home!!.warmup else plan.days[0].warmup
        assertThat(session.place).isEqualTo(place)
        assertThat(session.exercises.take(warmup.size).map { it.exerciseId }).containsExactlyElementsIn(warmup).inOrder()
        assertThat(session.exercises.drop(warmup.size).map { Triple(names[it.exerciseId], it.targetSets, it.targetReps) })
            .isEqualTo(preview.kept.map { Triple(it.name, it.sets, it.reps) })
        // The plan itself is untouched.
        assertThat(plans.observeActive("u1").first()!!.days).isEqualTo(plan.days)
    }

    private suspend fun awaitStarted(started: () -> String?): String =
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (started() == null) kotlinx.coroutines.delay(10); started()!! } }

    private fun PlanDayVariant.ids() = warmup + exercises.map { it.exerciseId }

    private val homeKit = AvailableEquipment(dumbbellsMaxKg = null, hasMats = true, hasBench = false, hasBands = true)

    @Test fun startPlannedAtHomeUsesTheHomeVariant() = runTest {
        val plan = activate(PlanTestData.profile().copy(homeEquipment = homeKit))
        now = at(WEDNESDAY)
        val vm = newViewModel()
        assertThat(vm.await { it.plan != null }.place).isEqualTo(Place.GYM)
        vm.selectPlace(Place.HOME)
        val state = vm.await { it.place == Place.HOME }
        val home = plan.days[0].home!!
        // The hero describes the home session.
        assertThat(state.plan!!.exerciseIds).isEqualTo(home.exercises.map { it.exerciseId })
        val started = AtomicReference<String?>()
        vm.startPlanned { started.set(it) }
        val session = workouts.observeSession(awaitStarted { started.get() }).first()!!
        assertThat(session.place).isEqualTo(Place.HOME)
        assertThat(session.planDayId).isEqualTo("${plan.id}#0")
        assertThat(session.exercises.map { it.exerciseId }).isEqualTo(home.ids())
    }

    @Test fun startPlannedAtHomeWithoutAStoredVariantUsesTheBuildersOneForThisSessionOnly() = runTest {
        val profile = PlanTestData.profile(days = 2)
        seedProfile(profile)
        exercises.ensureLoaded()
        // A plan made before home variants: no day has one.
        vmScope.db.planDao().upsert(com.company.gymme.testing.samplePlan().planEntity(SyncState.SYNCED))
        now = at(WEDNESDAY)
        val vm = newViewModel()
        vm.await { it.plan != null }
        vm.selectPlace(Place.HOME)
        vm.await { it.place == Place.HOME }
        val started = AtomicReference<String?>()
        vm.startPlanned { started.set(it) }
        val session = workouts.observeSession(awaitStarted { started.get() }).first()!!
        val built = PlanBuilder.homeVariants(profile, PlanTestData.library, PlanTestData.templates)[0]
        assertThat(session.place).isEqualTo(Place.HOME)
        assertThat(session.exercises.map { it.exerciseId }).isEqualTo(built.ids())
        val onMachines = session.exercises.map { PlanTestData.byId.getValue(it.exerciseId).equipment }
            .filter { it == com.company.gymme.exercise.model.Equipment.MACHINE || it == com.company.gymme.exercise.model.Equipment.CABLE }
        assertThat(onMachines).isEmpty()
        // The stored plan never changes.
        assertThat(plans.observeActive("u1").first()!!.days.map { it.home }).containsExactly(null, null)
    }

    @Test fun startPlannedAtTheGymKeepsTheGymDay() = runTest {
        val plan = activate(PlanTestData.profile().copy(homeEquipment = homeKit, defaultPlace = Place.HOME))
        now = at(WEDNESDAY)
        val vm = newViewModel()
        assertThat(vm.await { it.plan != null }.place).isEqualTo(Place.HOME)
        vm.selectPlace(Place.GYM)
        vm.await { it.place == Place.GYM }
        val started = AtomicReference<String?>()
        vm.startPlanned { started.set(it) }
        val session = workouts.observeSession(awaitStarted { started.get() }).first()!!
        assertThat(session.place).isEqualTo(Place.GYM)
        val day = plan.days[0]
        assertThat(session.exercises.map { it.exerciseId }).isEqualTo(day.warmup + day.exercises.map { it.exerciseId })
    }

    @Test fun aHomeConflictBlocksOnlyTheHomeSession() = runTest {
        val profile = PlanTestData.profile().copy(homeEquipment = homeKit)
        val plan = activate(profile)
        assertThat(plan.days.flatMap { d -> d.home!!.exercises.map { it.exerciseId } }).contains("band_row")
        now = at(WEDNESDAY)
        val vm = newViewModel()
        assertThat(vm.await { it.plan != null }.planConflict).isFalse()
        // The bands are gone at home: the stored home days no longer fit, the gym days still do.
        seedProfile(profile.copy(homeEquipment = homeKit.copy(hasBands = false)))
        val gym = vm.await { it.profileChanged }
        assertThat(gym.place).isEqualTo(Place.GYM)
        assertThat(gym.planConflict).isFalse()
        vm.selectPlace(Place.HOME)
        assertThat(vm.await { it.place == Place.HOME }.planConflict).isTrue()
        var planned: String? = null
        vm.startPlanned { planned = it }
        withContext(Dispatchers.Default) { kotlinx.coroutines.delay(200) }
        assertThat(planned).isNull()
        assertThat(idCounter).isEqualTo(0)
        // At the gym the planned session starts.
        vm.selectPlace(Place.GYM)
        assertThat(vm.await { it.place == Place.GYM }.planConflict).isFalse()
        val started = AtomicReference<String?>()
        vm.startPlanned { started.set(it) }
        val session = workouts.observeSession(awaitStarted { started.get() }).first()!!
        assertThat(session.place).isEqualTo(Place.GYM)
    }

    @Test fun theLearningWeekShowsOnTheHeroWithItsSets() = runTest {
        val plan = activate()
        now = at(WEDNESDAY)
        val state = newViewModel().await { it.plan != null }
        assertThat(state.weekGuide).isEqualTo(WeekGuide(WeekNote.FIRST_1, WeekDose.LEARNING))
        val day = plan.days[0]
        assertThat(state.plan!!.setCount).isEqualTo(day.exercises.sumOf { minOf(it.sets, 2) })
        // The stored plan never changes.
        assertThat(plans.observeActive("u1").first()!!.days).isEqualTo(plan.days)
    }

    @Test fun theLighterWeekLowersTheHeroSetsAndTheSessionAtHome() = runTest {
        val plan = activate(PlanTestData.profile().copy(homeEquipment = homeKit))
        vmScope.db.planDao().upsert(plan.copy(stage = 3).planEntity(SyncState.SYNCED))
        now = at(MONDAY.plusDays(23))
        val vm = newViewModel()
        val gym = vm.await { it.plan != null && it.weekGuide != null }
        assertThat(gym.weekGuide).isEqualTo(WeekGuide(WeekNote.LIGHTER, WeekDose.LIGHTER))
        assertThat(gym.plan!!.setCount).isEqualTo(plan.days[0].exercises.sumOf { maxOf(1, it.sets - 1) })
        vm.selectPlace(Place.HOME)
        vm.await { it.place == Place.HOME }
        val started = AtomicReference<String?>()
        vm.startPlanned { started.set(it) }
        val session = workouts.observeSession(awaitStarted { started.get() }).first()!!
        val home = plan.days[0].home!!
        assertThat(session.exercises.drop(home.warmup.size).map { it.targetSets })
            .isEqualTo(home.exercises.map { maxOf(1, it.sets - 1) })
        assertThat(plans.observeActive("u1").first()!!.days).isEqualTo(plan.days)
    }

    @Test fun aGymPlannedSessionEndsWithTheWalkAndAHomeOneHasNone() = runTest {
        val plan = activate(PlanTestData.profile().copy(goals = setOf(Goal.LOSE_FAT), homeEquipment = homeKit))
        assertThat(plan.days[0].finisher!!.exerciseId).isEqualTo("incline_treadmill_walk")
        now = at(WEDNESDAY)
        val vm = newViewModel()
        vm.await { it.plan != null }
        val started = AtomicReference<String?>()
        vm.startPlanned { started.set(it) }
        val gym = workouts.observeSession(awaitStarted { started.get() }).first()!!
        assertThat(gym.exercises.last().exerciseId).isEqualTo("incline_treadmill_walk")
        assertThat(gym.exercises.last().targetReps).isEqualTo(plan.days[0].finisher!!.reps)
        workouts.discard(gym.id)
        vm.selectPlace(Place.HOME)
        vm.await { it.place == Place.HOME }
        val home = AtomicReference<String?>()
        vm.startPlanned { home.set(it) }
        val atHome = workouts.observeSession(awaitStarted { home.get() }).first()!!
        assertThat(atHome.exercises.map { it.exerciseId }).doesNotContain("incline_treadmill_walk")
    }

    @Test fun noWeekGuideOnceTheBlockIsOver() = runTest {
        val plan = activate()
        vmScope.db.planDao().upsert(plan.copy(stage = 3).planEntity(SyncState.SYNCED))
        now = at(MONDAY.plusDays(29))
        val state = newViewModel().await { it.blockOver }
        assertThat(state.weekGuide).isNull()
        assertThat(state.plan!!.setCount).isEqualTo(plan.days[state.plan!!.dayIndex].exercises.sumOf { it.sets })
    }

    @Test fun summaryCountsOnlyExercisesWithASet() {
        val s = sampleSession()
        val withUnlogged = s.copy(
            exercises = s.exercises + com.company.gymme.workout.model.SessionExercise(9, 9, "leg_press", false, 3, "8-12", 90),
        )
        val summary = withUnlogged.toSummary(now)
        assertThat(summary.exercises).isEqualTo(s.sets.map { it.slot }.toSet().size)
        assertThat(summary.sets).isEqualTo(s.sets.size)
    }

    @Test fun theUsualPlaceIsTheDefaultAndFreeSessionsRecordThePlace() = runTest {
        seedProfile(PlanTestData.profile().copy(defaultPlace = Place.HOME))
        val vm = newViewModel()
        assertThat(vm.await { !it.loading && it.needsStarterPlan }.place).isEqualTo(Place.HOME)
        val started = AtomicReference<String?>()
        vm.start { started.set(it) }
        assertThat(workouts.observeSession(awaitStarted { started.get() }).first()!!.place).isEqualTo(Place.HOME)
    }

    private companion object {
        val MONDAY: LocalDate = LocalDate.of(2026, 10, 26)
        val WEDNESDAY: LocalDate = MONDAY.plusDays(2)
        val THURSDAY: LocalDate = MONDAY.plusDays(3)
        val FRIDAY: LocalDate = MONDAY.plusDays(4)
    }
}
