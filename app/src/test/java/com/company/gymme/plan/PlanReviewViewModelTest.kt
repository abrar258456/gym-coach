package com.company.gymme.plan

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.gym.toEntity as machineEntity
import com.company.gymme.testing.FakeGymMachineRemote
import com.company.gymme.testing.sampleMachine
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toEntity
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.plan.model.PlanDiff
import com.company.gymme.plan.model.PlanExplanation
import com.company.gymme.plan.model.WhyLine
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.plan.model.PlanStatus
import com.company.gymme.plan.model.PlanTestData
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Profile
import com.company.gymme.testing.FakeAuthRepository
import com.company.gymme.testing.FakeLocaleManager
import com.company.gymme.testing.FakePlanRemote
import com.company.gymme.testing.FakeProfileRemote
import com.company.gymme.testing.ViewModelTestScope
import com.company.gymme.testing.repoFile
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
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class PlanReviewViewModelTest {
    private lateinit var vmScope: ViewModelTestScope
    private lateinit var db: GymDatabase
    private lateinit var plans: PlanRepository
    private lateinit var machines: GymMachineRepository
    private lateinit var profiles: ProfileRepository
    private lateinit var exercises: ExerciseRepository
    private val auth = FakeAuthRepository().apply { currentUid.value = "u1" }
    private val locale = FakeLocaleManager(AppLanguage.ENGLISH)
    private var now = 1_800_000_000_000L
    private var idCounter = 0
    private val profile = PlanTestData.profile()
    private val ai = com.company.gymme.testing.FakeAiPlanGenerator()

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        vmScope = ViewModelTestScope(context)
        db = vmScope.db
        val sync = SyncScheduler(WorkManager.getInstance(context))
        val clock = Clock { now }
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
            IdGenerator { "x${++idCounter}" }, exercises, ai,
        ) { repoFile("library/templates.json").readText() }
    }

    @After fun tearDown() {
        vmScope.close()
        Dispatchers.resetMain()
    }

    private suspend fun seedProfile(p: Profile = profile) = db.profileDao().upsert(p.toEntity(SyncState.SYNCED))

    private fun newViewModel() = vmScope.create {
        PlanReviewViewModel(
            auth, profiles, plans, machines, exercises, locale, SystemLanguageProvider { "en" }, Clock { now },
        )
    }

    // Room answers on its own threads, so wait in real time.
    private suspend fun PlanReviewViewModel.await(condition: (PlanReviewUiState) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(5_000) { uiState.first(condition) } }

    private fun today(): LocalDate = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()

    // Accepted today, so the block is in progress (a block accepted 4 weeks ago would be over).
    private suspend fun activate() {
        val plan = plans.propose(profile, emptySet())
        plans.accept(plan.id, today())
    }

    @Test fun proposesWhenNone() = runTest {
        seedProfile()
        val state = newViewModel().await { it.phase == PlanReviewPhase.READY }
        assertThat(state.update).isFalse()
        assertThat(state.days).hasSize(3)
        assertThat(state.days[0].items).isNotEmpty()
        assertThat(state.changes).isEmpty()
        assertThat(state.coachNoteRes).isNotNull()
        val proposed = plans.observeProposed("u1").first()
        assertThat(proposed).isNotNull()
        assertThat(proposed!!.status).isEqualTo(PlanStatus.PROPOSED)
    }

    @Test fun eachDayListsItsHomeExercisesToo() = runTest {
        seedProfile()
        val state = newViewModel().await { it.phase == PlanReviewPhase.READY }
        val proposed = plans.observeProposed("u1").first()!!
        state.days.forEachIndexed { i, day ->
            val home = proposed.days[i].home!!
            assertThat(day.home).isNotNull()
            assertThat(day.home!!.items.map { it.exerciseId }).isEqualTo(home.exercises.map { it.exerciseId })
            assertThat(day.home!!.warmup).hasSize(home.warmup.size)
            assertThat(day.home!!.home).isNull()
        }
    }

    @Test fun reusesAnExistingProposal() = runTest {
        seedProfile()
        val existing = plans.propose(profile, emptySet())
        newViewModel().await { it.phase == PlanReviewPhase.READY }
        assertThat(plans.observeProposed("u1").first()!!.id).isEqualTo(existing.id)
    }

    @Test fun aStarterFallbackProposalIsNotReusedWhenMachinesExist() = runTest {
        seedProfile()
        seedMachine("m1", "lat_pulldown")
        plans.proposeTemplate(profile, setOf("lat_pulldown"))
        ai.result = com.company.gymme.plan.ai.AiPlanResult.Fallback
        newViewModel().await { it.phase == PlanReviewPhase.READY }
        assertThat(ai.calls).hasSize(1)
    }

    @Test fun anAiProposalSetsAiPlan() = runTest {
        seedProfile()
        seedMachine("m1", "lat_pulldown", "seated_row_machine")
        val built = com.company.gymme.plan.model.PlanBuilder.build(
            profile, PlanTestData.library, PlanTestData.templates, "t", 1, setOf("lat_pulldown", "seated_row_machine"),
        )
        ai.result = com.company.gymme.plan.ai.AiPlanResult.Plan(built.days, "Note")
        assertThat(newViewModel().await { it.phase == PlanReviewPhase.READY }.aiPlan).isTrue()
    }

    @Test fun titleIsYourPlanOnlyForAnAiProposal() = runTest {
        seedProfile()
        assertThat(newViewModel().await { it.phase == PlanReviewPhase.READY }.aiPlan).isFalse()
    }

    @Test fun showsDiffAgainstActive() = runTest {
        seedProfile()
        activate()
        seedProfile(profile.copy(availableEquipment = PlanTestData.equipment(dumbbells = false)))
        val state = newViewModel().await { it.phase == PlanReviewPhase.READY }
        assertThat(state.update).isTrue()
        val active = plans.observeActive("u1").first()!!
        val proposed = plans.observeProposed("u1").first()!!
        val removedIds = PlanDiff.between(active, proposed).flatMap { d -> d.removed.map { it.exerciseId } }.toSet()
        assertThat(removedIds).isNotEmpty()
        val shown = state.changes.flatMap { d -> d.removed.map { it.exerciseId } }.toSet()
        assertThat(shown).isEqualTo(removedIds)
    }

    @Test fun showsHomeChangesUnderTheirDay() = runTest {
        seedProfile()
        activate()
        // Bands at home: the home days change, the gym days do not.
        seedProfile(profile.copy(homeEquipment = PlanTestData.equipment(dumbbells = false, bench = false).copy(hasBands = true)))
        val state = newViewModel().await { it.phase == PlanReviewPhase.READY }
        val active = plans.observeActive("u1").first()!!
        val proposed = plans.observeProposed("u1").first()!!
        val diff = PlanDiff.between(active, proposed)
        assertThat(diff.all { it.added.isEmpty() && it.removed.isEmpty() && it.modified.isEmpty() }).isTrue()
        val homeAdded = diff.flatMap { d -> d.home?.added.orEmpty().map { it.exerciseId } }
        assertThat(homeAdded).contains("band_row")
        assertThat(state.changes.map { it.dayIndex }).isEqualTo(diff.map { it.dayIndex })
        assertThat(state.changes.flatMap { d -> d.home?.added.orEmpty().map { it.exerciseId } }).isEqualTo(homeAdded)
        assertThat(state.changes.flatMap { d -> d.home?.added.orEmpty().map { it.name } }).contains("Seated band row")
        assertThat(state.changes.all { it.added.isEmpty() && it.removed.isEmpty() }).isTrue()
    }

    @Test fun acceptActivatesAndLeaves() = runTest {
        seedProfile()
        val vm = newViewModel()
        vm.await { it.phase == PlanReviewPhase.READY }
        vm.accept()
        vm.await { it.done }
        val active = plans.observeActive("u1").first()!!
        assertThat(active.status).isEqualTo(PlanStatus.ACTIVE)
        assertThat(active.startDate).isEqualTo(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate())
        assertThat(plans.observeProposed("u1").first()).isNull()
    }

    @Test fun doubleAcceptOnce() = runTest {
        seedProfile()
        val vm = newViewModel()
        vm.await { it.phase == PlanReviewPhase.READY }
        vm.accept()
        vm.accept()
        vm.await { it.done }
        withContext(Dispatchers.Default) { delay(100) }
        // The second tap did nothing: one block, one active plan, nothing archived.
        assertThat(plans.observeActive("u1").first()!!.blockNumber).isEqualTo(1)
    }

    @Test fun notNowDismisses() = runTest {
        seedProfile()
        val vm = newViewModel()
        vm.await { it.phase == PlanReviewPhase.READY }
        vm.notNow()
        vm.await { it.done }
        assertThat(plans.observeProposed("u1").first()).isNull()
        assertThat(plans.observeActive("u1").first()).isNull()
    }

    @Test fun keepCurrentStoresSignature() = runTest {
        seedProfile()
        activate()
        // Two training days: another plan, but nothing in the current one to avoid.
        val changed = profile.copy(trainingDays = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))
        seedProfile(changed)
        val vm = newViewModel()
        val state = vm.await { it.phase == PlanReviewPhase.READY }
        assertThat(state.update).isTrue()
        assertThat(state.conflict).isFalse()
        vm.keepCurrent()
        vm.await { it.done }
        val active = plans.observeActive("u1").first()!!
        assertThat(active.inputsSignature).isEqualTo(PlanRules.signature(changed, emptySet()))
        assertThat(plans.observeProposed("u1").first()).isNull()
    }

    @Test fun conflictOffersNoKeepCurrent() = runTest {
        seedProfile()
        activate()
        val before = plans.observeActive("u1").first()!!
        // The current plan has knee-unsafe exercises: only the updated plan is offered.
        seedProfile(profile.copy(injuries = setOf(Injury.KNEE_PAIN)))
        val vm = newViewModel()
        val state = vm.await { it.phase == PlanReviewPhase.READY }
        assertThat(state.update).isTrue()
        assertThat(state.conflict).isTrue()
        vm.keepCurrent()
        withContext(Dispatchers.Default) { delay(200) }
        assertThat(vm.uiState.value.done).isFalse()
        assertThat(vm.uiState.value.busy).isFalse()
        assertThat(plans.observeActive("u1").first()!!.inputsSignature).isEqualTo(before.inputsSignature)
        assertThat(plans.observeProposed("u1").first()).isNotNull()
        vm.accept()
        vm.await { it.done }
        assertThat(plans.observeActive("u1").first()!!.id).isNotEqualTo(before.id)
    }

    @Test fun staleProposalIsRebuiltAfterProfileChange() = runTest {
        seedProfile()
        val old = plans.propose(profile, emptySet())
        val changed = profile.copy(availableEquipment = PlanTestData.equipment(dumbbells = false))
        seedProfile(changed)
        newViewModel().await { it.phase == PlanReviewPhase.READY }
        val proposed = plans.observeProposed("u1").first()!!
        assertThat(proposed.id).isNotEqualTo(old.id)
        assertThat(proposed.inputsSignature).isEqualTo(PlanRules.signature(changed, emptySet()))
    }

    private suspend fun seedMachine(id: String, vararg exerciseIds: String) = db.gymMachineDao().upsert(
        sampleMachine(id = id).copy(exerciseIds = exerciseIds.toList()).machineEntity(SyncState.SYNCED),
    )

    @Test fun proposalIsBuiltWithTheConfirmedMachines() = runTest {
        seedProfile()
        seedMachine("m1", "lat_pulldown", "seated_row_machine")
        newViewModel().await { it.phase == PlanReviewPhase.READY }
        val proposed = plans.observeProposed("u1").first()!!
        assertThat(proposed.inputsSignature)
            .isEqualTo(PlanRules.signature(profile, setOf("lat_pulldown", "seated_row_machine")))
    }

    @Test fun proposalBuiltWithoutMachinesIsRebuiltOnceMachinesExist() = runTest {
        seedProfile()
        val old = plans.propose(profile, emptySet())
        seedMachine("m1", "lat_pulldown")
        newViewModel().await { it.phase == PlanReviewPhase.READY }
        val proposed = plans.observeProposed("u1").first()!!
        assertThat(proposed.id).isNotEqualTo(old.id)
        assertThat(proposed.inputsSignature).isEqualTo(PlanRules.signature(profile, setOf("lat_pulldown")))
    }

    @Test fun keepCurrentStoresTheSignatureWithMachines() = runTest {
        seedProfile()
        activate()
        seedMachine("m1", "lat_pulldown")
        val vm = newViewModel()
        vm.await { it.phase == PlanReviewPhase.READY }
        vm.keepCurrent()
        vm.await { it.done }
        assertThat(plans.observeActive("u1").first()!!.inputsSignature)
            .isEqualTo(PlanRules.signature(profile, setOf("lat_pulldown")))
    }

    @Test fun failedActionShowsErrorAndReenablesButtons() = runTest {
        seedProfile()
        val vm = newViewModel()
        vm.await { it.phase == PlanReviewPhase.READY }
        // Removing the proposal makes accept fail with "Unknown plan".
        db.planDao().deleteProposed("u1")
        vm.accept()
        val failed = vm.await { it.actionFailed }
        assertThat(failed.busy).isFalse()
        assertThat(failed.done).isFalse()
        vm.errorShown()
        assertThat(vm.await { !it.actionFailed }.actionFailed).isFalse()
    }

    @Test fun failureShowsErrorAndRetryRecovers() = runTest {
        val vm = newViewModel()
        assertThat(vm.await { it.phase != PlanReviewPhase.LOADING }.phase).isEqualTo(PlanReviewPhase.ERROR)
        seedProfile()
        vm.retry()
        vm.await { it.phase == PlanReviewPhase.READY }
    }

    @Test fun aiPathShowsBuildingWhileTheCoachWorks() = runTest {
        seedProfile()
        seedMachine("m1", "lat_pulldown")
        val gate = kotlinx.coroutines.CompletableDeferred<com.company.gymme.plan.ai.AiPlanResult>()
        val slow = object : com.company.gymme.plan.ai.AiPlanGenerator {
            override suspend fun generate(language: String, inputs: com.company.gymme.plan.ai.AiPlanInputs) = gate.await()
        }
        plans = PlanRepository(
            db.planDao(), db.workoutDao(), db, FakePlanRemote(), SyncScheduler(WorkManager.getInstance(ApplicationProvider.getApplicationContext())),
            Clock { now }, IdGenerator { "x${++idCounter}" }, exercises, slow,
        ) { repoFile("library/templates.json").readText() }
        val vm = newViewModel()
        val loading = vm.await { it.aiBuilding }
        assertThat(loading.phase).isEqualTo(PlanReviewPhase.LOADING)
        gate.complete(com.company.gymme.plan.ai.AiPlanResult.Fallback)
        assertThat(vm.await { it.phase == PlanReviewPhase.READY }.aiBuilding).isFalse()
    }

    @Test fun noMachinesNeverShowsBuilding() = runTest {
        seedProfile()
        val vm = newViewModel()
        assertThat(vm.await { it.phase == PlanReviewPhase.READY }.aiBuilding).isFalse()
    }

    @Test fun offlineAiShowsErrorWithTheReason() = runTest {
        seedProfile()
        seedMachine("m1", "lat_pulldown")
        ai.result = com.company.gymme.plan.ai.AiPlanResult.Failed(com.company.gymme.plan.ai.AiPlanFailure.OFFLINE)
        val state = newViewModel().await { it.phase == PlanReviewPhase.ERROR }
        assertThat(state.aiFailure).isEqualTo(com.company.gymme.plan.ai.AiPlanFailure.OFFLINE)
        assertThat(state.aiBuilding).isFalse()
        assertThat(plans.observeProposed("u1").first()).isNull()
    }

    @Test fun useStarterPlanProposesTheFallbackOnceEvenOnDoubleTap() = runTest {
        seedProfile()
        seedMachine("m1", "lat_pulldown")
        ai.result = com.company.gymme.plan.ai.AiPlanResult.Failed(com.company.gymme.plan.ai.AiPlanFailure.UNAVAILABLE)
        val vm = newViewModel()
        vm.await { it.phase == PlanReviewPhase.ERROR }
        val callsBefore = ai.calls.size
        val idsBefore = idCounter
        vm.useStarterPlan()
        vm.useStarterPlan()
        val state = vm.await { it.phase == PlanReviewPhase.READY }
        assertThat(state.aiFailure).isNull()
        assertThat(plans.observeProposed("u1").first()!!.coachNoteKey)
            .isEqualTo(com.company.gymme.plan.model.COACH_NOTE_AI_FALLBACK)
        // One starter plan takes exactly one id: a second proposal would have taken the next one.
        assertThat(plans.observeProposed("u1").first()!!.id).isEqualTo("x${idsBefore + 1}")
        assertThat(ai.calls).hasSize(callsBefore)
    }

    @Test fun retryAfterAFailureAsksTheAiAgain() = runTest {
        seedProfile()
        seedMachine("m1", "lat_pulldown")
        ai.result = com.company.gymme.plan.ai.AiPlanResult.Failed(com.company.gymme.plan.ai.AiPlanFailure.LIMIT_REACHED)
        val vm = newViewModel()
        vm.await { it.phase == PlanReviewPhase.ERROR }
        assertThat(ai.calls).hasSize(1)
        ai.result = com.company.gymme.plan.ai.AiPlanResult.Fallback
        vm.retry()
        vm.await { it.phase == PlanReviewPhase.READY }
        assertThat(ai.calls).hasSize(2)
    }

    @Test fun whyLinesExplainTheProposal() = runTest {
        seedProfile()
        val state = newViewModel().await { it.phase == PlanReviewPhase.READY }
        assertThat(state.whyLines).isEqualTo(PlanExplanation.lines(profile, machinesUsed = 0))
    }

    @Test fun whyLinesCountTheConfirmedMachinesOfTheProposal() = runTest {
        seedProfile()
        val ids = setOf("lat_pulldown", "seated_row_machine")
        seedMachine("m1", *ids.toTypedArray())
        val state = newViewModel().await { it.phase == PlanReviewPhase.READY }
        val proposed = plans.observeProposed("u1").first()!!
        val used = PlanExplanation.machinesUsed(proposed, PlanTestData.byId, ids)
        assertThat(used).isGreaterThan(0)
        assertThat(state.whyLines).isEqualTo(PlanExplanation.lines(profile, used))
        assertThat(state.whyLines.filterIsInstance<WhyLine.Equipment>().single().machines).isEqualTo(used)
    }
    // --- The next block ---

    private val him = PlanTestData.profile(com.company.gymme.plan.model.Archetype.UPPER_MUSCLE)

    /** [p]'s plan accepted 28 days ago, so its block ended yesterday, with [finished] sessions done in it. */
    private suspend fun endedBlock(p: Profile, finished: Int = 0): com.company.gymme.plan.model.Plan {
        seedProfile(p)
        val start = today().minusDays(28)
        plans.accept(plans.propose(p, emptySet()).id, start)
        val active = plans.observeActive("u1").first()!!
        repeat(finished) { i ->
            val at = start.plusDays(i.toLong()).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            db.workoutDao().insertSession(
                com.company.gymme.data.workout.WorkoutSessionEntity(
                    "s$i", "u1", com.company.gymme.data.plan.planDayId(active.id, i % active.days.size), at, at + 1, at,
                    SyncState.SYNCED,
                ),
            )
        }
        return active
    }

    @Test fun anEndedBlockShowsTheNextBlockWithTheSameStageLine() = runTest {
        val active = endedBlock(profile, finished = 5)
        val state = newViewModel().await { it.phase == PlanReviewPhase.READY }
        assertThat(planReviewTitleRes(state)).isEqualTo(com.company.gymme.R.string.plan_review_next_title)
        val next = state.nextBlock!!
        assertThat(next.stageRaised).isFalse()
        assertThat(next.nextStage).isEqualTo(1)
        assertThat(next.done).isEqualTo(5)
        assertThat(next.planned).isEqualTo(12)
        assertThat(next.offer).isNull()
        assertThat(state.update).isTrue()
        assertThat(state.canAccept).isTrue()
        // The old plan stays active while the review is open.
        assertThat(plans.observeActive("u1").first()!!.id).isEqualTo(active.id)
    }

    @Test fun anEndedBlockReplacesAnOlderProposal() = runTest {
        endedBlock(profile, finished = 6)
        // A proposal from the profile-change flow: the review never shows it beside the next block.
        val older = plans.propose(profile, emptySet())
        val state = newViewModel().await { it.phase == PlanReviewPhase.READY }
        val proposed = plans.observeProposed("u1").first()!!
        assertThat(proposed.id).isNotEqualTo(older.id)
        assertThat(proposed.stage).isEqualTo(2)
        assertThat(state.nextBlock!!.stageRaised).isTrue()
        assertThat(state.nextBlock!!.nextPhase).isEqualTo(com.company.gymme.plan.model.Phase.BUILD)
    }

    @Test fun theExtraDaysOfferStartsOnAValidSuggestedWeek() = runTest {
        endedBlock(him, finished = 9)
        val state = newViewModel().await { it.phase == PlanReviewPhase.READY }
        val offer = state.nextBlock!!.offer!!
        assertThat(offer.count).isEqualTo(4)
        assertThat(offer.currentCount).isEqualTo(3)
        assertThat(offer.extra).isTrue()
        assertThat(offer.pickedValid).isTrue()
        assertThat(offer.picked).isEqualTo(
            com.company.gymme.plan.model.NextBlock.suggestedDays(com.company.gymme.plan.model.Archetype.UPPER_MUSCLE, 4, him.trainingDays),
        )
        assertThat(state.days).hasSize(4)
        assertThat(state.canAccept).isTrue()
        // "Why this plan?" gives the plan's days, not the profile's current 3.
        assertThat(state.whyLines.filterIsInstance<WhyLine.Schedule>().single().days).isEqualTo(4)
    }

    @Test fun keepDaysShowsThePlanOnTheCurrentDaysAndBack() = runTest {
        endedBlock(him, finished = 9)
        val vm = newViewModel()
        vm.await { it.phase == PlanReviewPhase.READY }
        vm.keepDays()
        val kept = vm.await { it.nextBlock?.offer?.extra == false && it.days.size == 3 && !it.busy }
        assertThat(kept.canAccept).isTrue()
        assertThat(plans.observeProposed("u1").first()!!.days).hasSize(3)
        vm.chooseExtraDays()
        vm.await { it.nextBlock?.offer?.extra == true && it.days.size == 4 && !it.busy }
        assertThat(plans.observeProposed("u1").first()!!.days).hasSize(4)
    }

    @Test fun thePickerOnlyAcceptsAValidWeekOfTheOfferedDays() = runTest {
        endedBlock(him, finished = 9)
        val vm = newViewModel()
        val offer = vm.await { it.phase == PlanReviewPhase.READY }.nextBlock!!.offer!!
        // Suggested from his Mon Wed Fri: the first valid week keeping them.
        assertThat(offer.picked).containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
        // A fifth day is never added; then three days are not enough.
        vm.toggleDay(DayOfWeek.TUESDAY)
        vm.toggleDay(DayOfWeek.SATURDAY)
        var state = vm.await { it.nextBlock!!.offer!!.picked == setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY) }
        assertThat(state.canAccept).isFalse()
        vm.accept()
        withContext(Dispatchers.Default) { delay(200) }
        assertThat(vm.uiState.value.done).isFalse()
        // Mon Tue Wed Fri: three in a row is not a valid 4-day week.
        vm.toggleDay(DayOfWeek.TUESDAY)
        state = vm.await { it.nextBlock!!.offer!!.picked.size == 4 }
        assertThat(state.nextBlock!!.offer!!.pickedValid).isFalse()
        assertThat(state.canAccept).isFalse()
        // Mon Tue Thu Fri is valid: accepted with the plan, the days are saved in the profile.
        vm.toggleDay(DayOfWeek.WEDNESDAY)
        vm.toggleDay(DayOfWeek.THURSDAY)
        val chosen = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        state = vm.await { it.nextBlock!!.offer!!.picked == chosen }
        assertThat(state.canAccept).isTrue()
        vm.accept()
        vm.await { it.done }
        assertThat(profiles.getLocal("u1")!!.trainingDays).isEqualTo(chosen)
        val active = plans.observeActive("u1").first()!!
        assertThat(active.days).hasSize(4)
        assertThat(active.stage).isEqualTo(2)
        assertThat(active.blockNumber).isEqualTo(2)
        assertThat(active.startDate).isEqualTo(today())
    }

    @Test fun keepDaysAcceptsWithoutChangingTheProfile() = runTest {
        endedBlock(him, finished = 9)
        val vm = newViewModel()
        vm.await { it.phase == PlanReviewPhase.READY }
        vm.keepDays()
        vm.await { it.nextBlock?.offer?.extra == false && !it.busy }
        vm.accept()
        vm.await { it.done }
        assertThat(profiles.getLocal("u1")!!.trainingDays).isEqualTo(him.trainingDays)
        val active = plans.observeActive("u1").first()!!
        assertThat(active.days).hasSize(3)
        assertThat(active.stage).isEqualTo(2)
    }

    @Test fun notNowKeepsTheEndedBlockActive() = runTest {
        val active = endedBlock(profile)
        val vm = newViewModel()
        vm.await { it.phase == PlanReviewPhase.READY }
        vm.notNow()
        vm.await { it.done }
        assertThat(plans.observeProposed("u1").first()).isNull()
        assertThat(plans.observeActive("u1").first()!!.id).isEqualTo(active.id)
    }

    @Test fun walkChangesAreListed() = runTest {
        // A fat-loss user: stage 1 walks 15 min, the next stage 20 min.
        val fatLoss = profile.copy(goals = setOf(com.company.gymme.profile.model.Goal.LOSE_FAT))
        endedBlock(fatLoss, finished = 6)
        val state = newViewModel().await { it.phase == PlanReviewPhase.READY }
        val walks = state.changes.filter { it.walkChanged }
        assertThat(walks).isNotEmpty()
        walks.forEach {
            assertThat(it.walkBefore).isEqualTo(15)
            assertThat(it.walkAfter).isEqualTo(20)
        }
    }
}
