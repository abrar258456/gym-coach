package com.company.gymme.programme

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
import com.company.gymme.data.local.toEntity as profileEntity
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.plan.planDayId
import com.company.gymme.data.plan.toEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.plan.model.PlanDay
import com.company.gymme.plan.model.PlanBuilder
import com.company.gymme.plan.model.PlanDayVariant
import com.company.gymme.plan.model.PlanTestData
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.Place
import com.company.gymme.plan.model.PlanExercise
import com.company.gymme.plan.model.PlanExplanation
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.plan.model.PlanSource
import com.company.gymme.plan.model.WhyLine
import com.company.gymme.plan.model.WeekNote
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.sampleMachine
import com.company.gymme.testing.sampleProfile
import com.company.gymme.testing.FakeAiPlanGenerator
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakePlanRemote
import com.company.gymme.testing.FakeSessionRemote
import com.company.gymme.testing.FakeUidAuth
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.samplePlan
import com.company.gymme.testing.sampleSession
import com.company.gymme.testing.seed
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
class ProgrammeViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var workouts: WorkoutRepository
    private lateinit var plans: PlanRepository
    private lateinit var exercises: ExerciseRepository
    private lateinit var profiles: ProfileRepository
    private lateinit var machines: GymMachineRepository
    private val dispatcher = UnconfinedTestDispatcher()
    private var idCounter = 0
    private var now = LocalDate.of(2026, 11, 11).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val clock = Clock { now }
    private val locale = FakeLocaleManager(AppLanguage.FRENCH)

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
            db.gymMachineDao(), db,
            object : MachinePhotos {
                override fun dirFor(machineId: String) = java.io.File("machines/$machineId")
                override fun deleteFor(machineId: String) = Unit
                override fun deleteAll() = Unit
            },
            FakeGymMachineRemote(), sync, clock,
        )
        plans = PlanRepository(
            db.planDao(), db.workoutDao(), db, FakePlanRemote(), sync, clock,
            IdGenerator { "plan${++idCounter}" }, exercises, FakeAiPlanGenerator(),
        ) { repoFile("library/templates.json").readText() }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private fun newViewModel(auth: AuthRepository = FakeUidAuth("u1")) = vmScope.create {
        ProgrammeViewModel(auth, plans, exercises, workouts, profiles, machines, locale, SystemLanguageProvider { "en" }, clock)
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun ProgrammeViewModel.await(condition: (ProgrammeUiState) -> Boolean): ProgrammeUiState =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private suspend fun seedActivePlan() {
        exercises.ensureLoaded()
        vmScope.db.planDao().upsert(samplePlan().toEntity(SyncState.SYNCED))
    }

    private suspend fun frenchName(id: String) = exercises.get(id)!!.name.fr

    @Test fun noUserHasNoPlan() = runTest {
        val state = newViewModel(FakeUidAuth(null)).await { !it.loading }
        assertThat(state.hasPlan).isFalse()
        assertThat(state.days).isEmpty()
    }

    @Test fun noActivePlan() = runTest {
        exercises.ensureLoaded()
        val state = newViewModel().await { !it.loading }
        assertThat(state.hasPlan).isFalse()
        assertThat(state.days).isEmpty()
    }

    @Test fun showsTheActivePlanDays() = runTest {
        seedActivePlan()
        val state = newViewModel().await { it.hasPlan }
        assertThat(state.loading).isFalse()
        assertThat(state.days).hasSize(2)
        val day = state.days[0]
        assertThat(day.index).isEqualTo(0)
        assertThat(day.isNext).isTrue()
        assertThat(state.days[1].isNext).isFalse()
        assertThat(day.exerciseCount).isEqualTo(1)
        assertThat(day.setCount).isEqualTo(3)
        assertThat(day.minutes).isEqualTo(10)
        assertThat(day.muscles)
            .containsExactly(com.company.gymme.exercise.model.Muscle.GLUTES, com.company.gymme.exercise.model.Muscle.HIP_ABDUCTORS)
        assertThat(day.focusAreas).containsExactly(FocusArea.GLUTES)
        assertThat(day.warmupNames).containsExactly(frenchName("bike_5min"), frenchName("glute_bridge")).inOrder()
        assertThat(day.exercises).containsExactly(ProgrammeExercise("clamshell", frenchName("clamshell"), 3, "15/side"))
        assertThat(state.coachNote).isNull()
        assertThat(state.coachNoteKey).isEqualTo("GLUTES_BACK")
    }

    @Test fun weekOfTheBlock() = runTest {
        seedActivePlan()
        val state = newViewModel().await { it.hasPlan }
        assertThat(state.week).isEqualTo(3)
        assertThat(state.weeks).isEqualTo(4)
    }

    private fun on(date: LocalDate) {
        now = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    @Test fun theWeekNoteFollowsTheWeekOfTheFirstBlock() = runTest {
        seedActivePlan()
        val state = newViewModel().await { it.hasPlan }
        assertThat(state.weekNote).isEqualTo(WeekNote.FIRST_3)
        assertThat(state.days[0].setCount).isEqualTo(3)
    }

    @Test fun theLearningWeekShowsTwoSetsOfEachExercise() = runTest {
        seedActivePlan()
        on(LocalDate.of(2026, 10, 27))
        val state = newViewModel().await { it.hasPlan }
        assertThat(state.weekNote).isEqualTo(WeekNote.FIRST_1)
        assertThat(state.days.map { it.setCount }).containsExactly(2, 2).inOrder()
        assertThat(state.days[0].exercises.single().sets).isEqualTo(2)
        assertThat(state.days[0].minutes).isAtMost(10)
    }

    @Test fun theLighterWeekShowsOneSetLessAndItsNote() = runTest {
        exercises.ensureLoaded()
        vmScope.db.planDao().upsert(samplePlan().copy(stage = 3).toEntity(SyncState.SYNCED))
        on(LocalDate.of(2026, 11, 18))
        val state = newViewModel().await { it.hasPlan }
        assertThat(state.weekNote).isEqualTo(WeekNote.LIGHTER)
        assertThat(state.days[0].exercises.single().sets).isEqualTo(2)
        assertThat(state.days[1].setCount).isEqualTo(2)
        // The stored plan never changes.
        assertThat(plans.observeActive("u1").first()!!.days[0].exercises.single().sets).isEqualTo(3)
    }

    @Test fun noWeekNoteOnceTheBlockIsOver() = runTest {
        exercises.ensureLoaded()
        vmScope.db.planDao().upsert(samplePlan().copy(stage = 3).toEntity(SyncState.SYNCED))
        on(LocalDate.of(2026, 11, 24))
        val state = newViewModel().await { it.hasPlan }
        assertThat(state.weekNote).isNull()
        assertThat(state.days[0].setCount).isEqualTo(3)
    }

    @Test fun nextDayFollowsTheLastPlannedSession() = runTest {
        seedActivePlan()
        val vm = newViewModel()
        vm.await { it.hasPlan }
        vmScope.db.seed(sampleSession(id = "done").copy(planDayId = planDayId("p1", 0)))
        val state = vm.await { it.days.getOrNull(1)?.isNext == true }
        assertThat(state.days[0].isNext).isFalse()
    }

    @Test fun refreshLanguageRenamesTheExercises() = runTest {
        seedActivePlan()
        val vm = newViewModel()
        val french = frenchName("clamshell")
        vm.await { it.hasPlan && it.days[0].exercises[0].name == french }
        locale.current = AppLanguage.ENGLISH
        vm.refreshLanguage()
        val english = exercises.get("clamshell")!!.name.en
        val state = vm.await { it.days.firstOrNull()?.exercises?.firstOrNull()?.name == english }
        assertThat(state.days[0].warmupNames[1]).isEqualTo(exercises.get("glute_bridge")!!.name.en)
    }

    @Test fun whyLinesFollowTheProfileAndTheConfirmedMachines() = runTest {
        exercises.ensureLoaded()
        val profile = sampleProfile().copy(age = 55)
        vmScope.db.profileDao().upsert(profile.profileEntity(SyncState.SYNCED))
        vmScope.db.gymMachineDao().upsert(
            sampleMachine(id = "m1").copy(exerciseIds = listOf("lat_pulldown", "leg_press")).machineEntity(SyncState.SYNCED),
        )
        val plan = samplePlan().let { p ->
            p.copy(
                days = p.days + PlanDay("Full body C", listOf("bike_5min"), listOf(PlanExercise("lat_pulldown", 3, "8-12", 90))),
                inputsSignature = PlanRules.signature(profile, setOf("lat_pulldown", "leg_press")),
            )
        }
        vmScope.db.planDao().upsert(plan.toEntity(SyncState.SYNCED))
        val state = newViewModel().await { it.hasPlan && it.whyLines.isNotEmpty() }
        assertThat(state.whyLines).isEqualTo(PlanExplanation.lines(profile, machinesUsed = 1))
        assertThat(state.whyLines).contains(WhyLine.Age(16))
    }

    @Test fun foodAndSleepTipsFollowTheGoalsEachOnce() = runTest {
        seedActivePlan()
        val profile = sampleProfile().copy(goals = setOf(com.company.gymme.profile.model.Goal.BUILD_MUSCLE, com.company.gymme.profile.model.Goal.LOSE_FAT))
        vmScope.db.profileDao().upsert(profile.profileEntity(SyncState.SYNCED))
        val state = newViewModel().await { it.hasPlan && it.foodTips.isNotEmpty() }
        assertThat(state.foodTips).isEqualTo(com.company.gymme.plan.model.FoodTips.forGoals(profile.goals))
        assertThat(state.foodTips).containsNoDuplicates()
        assertThat(state.foodTips.count { it == com.company.gymme.plan.model.FoodTip.SLEEP }).isEqualTo(1)
    }

    @Test fun noProfileNoFoodTips() = runTest {
        seedActivePlan()
        assertThat(newViewModel().await { it.hasPlan }.foodTips).isEmpty()
    }

    @Test fun noWhyLinesWhenThePlanWasBuiltFromOtherInputs() = runTest {
        exercises.ensureLoaded()
        val profile = sampleProfile()
        vmScope.db.profileDao().upsert(profile.profileEntity(SyncState.SYNCED))
        // A proposal is pending: the active plan still has the old inputs, so the lines would describe another plan.
        vmScope.db.planDao().upsert(samplePlan().copy(inputsSignature = "old").toEntity(SyncState.SYNCED))
        assertThat(newViewModel().await { it.hasPlan }.whyLines).isEmpty()
    }

    @Test fun noWhyLinesForAnAiPlan() = runTest {
        exercises.ensureLoaded()
        val profile = sampleProfile()
        vmScope.db.profileDao().upsert(profile.profileEntity(SyncState.SYNCED))
        val ai = samplePlan().copy(source = PlanSource.AI, inputsSignature = PlanRules.signature(profile, emptySet()))
        vmScope.db.planDao().upsert(ai.toEntity(SyncState.SYNCED))
        assertThat(newViewModel().await { it.hasPlan }.whyLines).isEmpty()
    }

    @Test fun noProfileNoWhyLines() = runTest {
        seedActivePlan()
        val state = newViewModel().await { it.hasPlan }
        assertThat(state.whyLines).isEmpty()
    }

    @Test fun toggleWhyExpandsAndCollapses() = runTest {
        seedActivePlan()
        val vm = newViewModel()
        assertThat(vm.await { it.hasPlan }.whyExpanded).isFalse()
        vm.toggleWhy()
        vm.await { it.whyExpanded }
        vm.toggleWhy()
        vm.await { !it.whyExpanded }
    }

    @Test fun theGymHomeSwitchShowsThatPlacesDays() = runTest {
        exercises.ensureLoaded()
        val profile = sampleProfile()
        vmScope.db.profileDao().upsert(profile.profileEntity(SyncState.SYNCED))
        val home = PlanDayVariant(listOf("march_in_place_5min"), listOf(PlanExercise("superman", 2, "10", 30)))
        // Day A has its home variant; day B was made before home variants.
        val plan = samplePlan().let { p -> p.copy(days = listOf(p.days[0].copy(home = home), p.days[1])) }
        vmScope.db.planDao().upsert(plan.toEntity(SyncState.SYNCED))
        val vm = newViewModel()
        val gym = vm.await { it.hasPlan && it.profileLoaded }
        assertThat(gym.place).isEqualTo(Place.GYM)
        assertThat(gym.sex).isEqualTo(profile.sex)
        assertThat(gym.days[0].exercises.map { it.id }).containsExactly("clamshell")
        assertThat(gym.homeEquipment).isNull()
        vm.selectPlace(Place.HOME)
        val atHome = vm.await { it.place == Place.HOME }
        // The body map follows the exercises on screen.
        val homeMuscles = atHome.days[0].exercises.flatMap { exercises.get(it.id)!!.primaryMuscles }
        assertThat(atHome.days[0].muscles).containsExactlyElementsIn(homeMuscles.toSet())
        assertThat(atHome.days[0].exercises.map { it.id }).containsExactly("superman")
        assertThat(atHome.days[0].warmupNames).containsExactly(frenchName("march_in_place_5min"))
        assertThat(atHome.days[0].isNext).isTrue()
        // The missing one is the builder's, computed for display only.
        val built = PlanBuilder.homeVariants(profile, exercises.observeAll().first(), PlanTestData.templates)[1]
        assertThat(atHome.days[1].exercises.map { it.id }).isEqualTo(built.exercises.map { it.exerciseId })
        assertThat(plans.observeActive("u1").first()!!.days[1].home).isNull()
        vm.selectPlace(Place.GYM)
        assertThat(vm.await { it.place == Place.GYM }.days[0].exercises.map { it.id }).containsExactly("clamshell")
    }

    @Test fun startsOnTheUsualPlaceWithTheHomeEquipment() = runTest {
        exercises.ensureLoaded()
        val kit = AvailableEquipment(null, hasMats = true, hasBench = false, hasBands = true)
        val profile = sampleProfile().copy(defaultPlace = Place.HOME, homeEquipment = kit)
        vmScope.db.profileDao().upsert(profile.profileEntity(SyncState.SYNCED))
        seedActivePlan()
        val state = newViewModel().await { it.hasPlan && it.profileLoaded }
        assertThat(state.place).isEqualTo(Place.HOME)
        assertThat(state.homeEquipment).isEqualTo(kit)
    }
}
