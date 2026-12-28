package com.company.gymme.data.plan

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toProfile
import com.company.gymme.data.local.toEntity as toProfileEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutSessionEntity
import com.company.gymme.data.workout.WorkoutSetEntity
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.plan.ai.AiPlanFailure
import com.company.gymme.plan.ai.AiPlanResult
import com.company.gymme.plan.ai.AiPlanUnavailableException
import com.company.gymme.plan.model.Archetype
import com.company.gymme.plan.model.Plan
import com.company.gymme.plan.model.PlanBuilder
import com.company.gymme.plan.model.PlanExercise
import com.company.gymme.workout.model.Effort
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.plan.model.PlanSource
import com.company.gymme.plan.model.PlanStatus
import com.company.gymme.plan.model.PlanTestData
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Profile
import com.company.gymme.testing.FakeAiPlanGenerator
import com.company.gymme.testing.FakePlanRemote
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.samplePlan
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class PlanRepositoryTest {
    private lateinit var db: GymDatabase
    private lateinit var workManager: WorkManager
    private lateinit var remote: FakePlanRemote
    private lateinit var repo: PlanRepository
    private var now = 9_000L
    private var idCounter = 0
    private val profile = PlanTestData.profile()
    private val ai = FakeAiPlanGenerator()

    @Before fun setUp() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        workManager = WorkManager.getInstance(context)
        db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).allowMainThreadQueries().build()
        remote = FakePlanRemote()
        val exercises = ExerciseRepository(db.exerciseDao()) { repoFile("library/exercises.json").readText() }
        exercises.ensureLoaded()
        repo = PlanRepository(
            db.planDao(), db.workoutDao(), db, remote, SyncScheduler(workManager), Clock { now },
            IdGenerator { "x${++idCounter}" }, exercises, ai,
        ) { repoFile("library/templates.json").readText() }
    }

    @After fun tearDown() {
        db.close()
    }

    private suspend fun seed(plan: Plan, state: SyncState = SyncState.SYNCED) =
        db.planDao().upsert(plan.toEntity(state))

    private fun syncWork() = workManager.getWorkInfosForUniqueWork(SyncScheduler.ONE_TIME_WORK).get()

    @Test fun proposeBuildsAndStoresAProposedPlan() = runTest {
        val plan = repo.propose(profile, emptySet())
        assertThat(plan.id).isEqualTo("x1")
        assertThat(plan.status).isEqualTo(PlanStatus.PROPOSED)
        assertThat(plan.createdAt).isEqualTo(9_000L)
        assertThat(plan.inputsSignature).isEqualTo(PlanRules.signature(profile, emptySet()))
        assertThat(repo.observeProposed("u1").first()).isEqualTo(plan)
        assertThat(repo.observeActive("u1").first()).isNull()
    }

    private val machines = PlanTestData.library.filter { it.equipment == Equipment.MACHINE || it.equipment == Equipment.CABLE }.map { it.id }
    private val confirmed = machines.take(2).toSet()

    private fun validAi(): AiPlanResult.Plan {
        val p = PlanBuilder.build(profile, PlanTestData.library, PlanTestData.templates, "t", 1, confirmed)
        // The AI never sends home variants.
        return AiPlanResult.Plan(p.days.map { it.copy(home = null) }, "Built for your machines.")
    }

    @Test fun aiPlanGetsADeviceBuiltHomeVariant() = runTest {
        ai.result = validAi()
        val withBands = profile.copy(homeEquipment = PlanTestData.equipment(dumbbells = false, bench = false).copy(hasBands = true))
        val plan = repo.propose(withBands, confirmed)
        assertThat(plan.source).isEqualTo(PlanSource.AI)
        // The gym days are the AI's; each day gets the home variant of the template day with the same index.
        assertThat(plan.days.map { it.copy(home = null) }).isEqualTo(ai.result.let { (it as AiPlanResult.Plan).days })
        val home = PlanBuilder.homeVariants(withBands, PlanTestData.library, PlanTestData.templates)
        assertThat(plan.days.map { it.home }).isEqualTo(home)
        assertThat(home.flatMap { it.exercises }.map { it.exerciseId }).contains("band_row")
        assertThat(repo.observeProposed("u1").first()).isEqualTo(plan)
    }

    @Test fun proposeWithoutMachinesNeverCallsTheGenerator() = runTest {
        val plan = repo.propose(profile, emptySet())
        assertThat(ai.calls).isEmpty()
        assertThat(plan.source).isEqualTo(PlanSource.TEMPLATE)
        assertThat(plan.coachNoteKey).isEqualTo("GLUTES_BACK")
    }

    @Test fun aiPlanIsStoredAsProposed() = runTest {
        ai.result = validAi()
        val plan = repo.propose(profile, confirmed)
        assertThat(plan.source).isEqualTo(PlanSource.AI)
        assertThat(plan.status).isEqualTo(PlanStatus.PROPOSED)
        assertThat(plan.coachNote).isEqualTo("Built for your machines.")
        assertThat(plan.coachNoteKey).isNull()
        assertThat(plan.blockNumber).isEqualTo(1)
        assertThat(plan.inputsSignature).isEqualTo(PlanRules.signature(profile, confirmed))
        assertThat(repo.observeProposed("u1").first()).isEqualTo(plan)
        assertThat(remote.uploaded).isEmpty()
    }

    @Test fun aHomeOnlyChangeKeepsTheGymDaysWithoutAskingTheAi() = runTest {
        ai.result = validAi()
        val active = repo.propose(profile, confirmed)
        repo.accept(active.id, LocalDate.of(2026, 10, 26))
        val callsBefore = ai.calls.size
        // The AI would now answer something else: it must not be asked.
        ai.result = AiPlanResult.Fallback
        val withBands = profile.copy(homeEquipment = PlanTestData.equipment(dumbbells = false, bench = false).copy(hasBands = true))
        val proposed = repo.propose(withBands, confirmed)
        assertThat(ai.calls).hasSize(callsBefore)
        assertThat(proposed.id).isNotEqualTo(active.id)
        assertThat(proposed.status).isEqualTo(PlanStatus.PROPOSED)
        assertThat(proposed.source).isEqualTo(PlanSource.AI)
        assertThat(proposed.coachNote).isEqualTo(active.coachNote)
        assertThat(proposed.inputsSignature).isEqualTo(PlanRules.signature(withBands, confirmed))
        // Every gym day is the active plan's; only the home variants change.
        assertThat(proposed.days.map { it.copy(home = null) }).isEqualTo(active.days.map { it.copy(home = null) })
        val home = PlanBuilder.homeVariants(withBands, PlanTestData.library, PlanTestData.templates)
        assertThat(proposed.days.map { it.home }).isEqualTo(home)
        assertThat(proposed.days.map { it.home }).isNotEqualTo(active.days.map { it.home })
        assertThat(repo.observeProposed("u1").first()).isEqualTo(proposed)
        assertThat(repo.observeActive("u1").first()!!.id).isEqualTo(active.id)
    }

    @Test fun aChangeBeyondTheHomeStillAsksTheAi() = runTest {
        ai.result = validAi()
        val active = repo.propose(profile, confirmed)
        repo.accept(active.id, LocalDate.of(2026, 10, 26))
        val callsBefore = ai.calls.size
        val changed = profile.copy(
            injuries = setOf(Injury.NECK_PAIN),
            homeEquipment = PlanTestData.equipment(dumbbells = false, bench = false).copy(hasBands = true),
        )
        repo.propose(changed, confirmed)
        assertThat(ai.calls).hasSize(callsBefore + 1)
    }

    @Test fun aHomeOnlyChangeKeepsATemplatePlansGymDays() = runTest {
        val active = repo.propose(profile, emptySet())
        repo.accept(active.id, LocalDate.of(2026, 10, 26))
        val withDumbbells = profile.copy(homeEquipment = PlanTestData.equipment(bench = false))
        val proposed = repo.propose(withDumbbells, emptySet())
        assertThat(proposed.source).isEqualTo(PlanSource.TEMPLATE)
        assertThat(proposed.days.map { it.copy(home = null) }).isEqualTo(active.days.map { it.copy(home = null) })
        assertThat(proposed.days.map { it.home }).isEqualTo(PlanBuilder.homeVariants(withDumbbells, PlanTestData.library, PlanTestData.templates))
    }

    @Test fun acceptingAHomeOnlyProposalKeepsTheBlockAndTheRotation() = runTest {
        ai.result = validAi()
        val first = repo.propose(profile, confirmed)
        repo.accept(first.id, LocalDate.of(2026, 10, 26))
        val active = repo.observeActive("u1").first()!!
        // Day A done: day B comes next.
        db.workoutDao().insertSession(
            WorkoutSessionEntity("s1", "u1", planDayId(active.id, 0), 100, 200, 200, SyncState.SYNCED),
        )
        val withBands = profile.copy(homeEquipment = PlanTestData.equipment(dumbbells = false, bench = false).copy(hasBands = true))
        val proposed = repo.propose(withBands, confirmed)
        // The proposal carries the block it continues.
        assertThat(proposed.blockNumber).isEqualTo(active.blockNumber)
        assertThat(proposed.startDate).isEqualTo(active.startDate)
        assertThat(proposed.endDate).isEqualTo(active.endDate)
        now = 9_700L
        // Accepted in week 3: the block, its dates, the plan id and the rotation stay as they were.
        repo.accept(proposed.id, LocalDate.of(2026, 11, 12))
        val updated = repo.observeActive("u1").first()!!
        assertThat(updated.id).isEqualTo(active.id)
        assertThat(updated.blockNumber).isEqualTo(active.blockNumber)
        assertThat(updated.startDate).isEqualTo(LocalDate.of(2026, 10, 26))
        assertThat(updated.endDate).isEqualTo(active.endDate)
        assertThat(updated.inputsSignature).isEqualTo(PlanRules.signature(withBands, confirmed))
        assertThat(updated.days).isEqualTo(proposed.days)
        assertThat(updated.updatedAt).isEqualTo(9_700L)
        assertThat(db.planDao().get(active.id)!!.syncState).isEqualTo(SyncState.PENDING)
        assertThat(repo.observeProposed("u1").first()).isNull()
        assertThat(db.planDao().get(proposed.id)).isNull()
        assertThat(syncWork()).isNotEmpty()
        assertThat(repo.nextDayIndex(updated, repo.lastPlanDayId("u1", updated.id))).isEqualTo(1)
    }

    @Test fun aHomeOnlyProposalForAnOlderBlockStartsANewOne() = runTest {
        val first = repo.propose(profile, emptySet())
        repo.accept(first.id, LocalDate.of(2026, 10, 26))
        val withDumbbells = profile.copy(homeEquipment = PlanTestData.equipment(bench = false))
        val proposed = repo.propose(withDumbbells, emptySet())
        // Another block was accepted meanwhile (here: the same plan accepted again on another day).
        val active = db.planDao().getActive("u1")!!
        db.planDao().update(active.copy(startDate = LocalDate.of(2026, 11, 23).toEpochDay()))
        repo.accept(proposed.id, LocalDate.of(2026, 11, 24))
        val current = repo.observeActive("u1").first()!!
        assertThat(current.id).isEqualTo(proposed.id)
        assertThat(current.blockNumber).isEqualTo(2)
        assertThat(current.startDate).isEqualTo(LocalDate.of(2026, 11, 24))
        assertThat(db.planDao().get(first.id)!!.status).isEqualTo("ARCHIVED")
    }

    @Test fun anInvalidActivePlanIsNotReusedForAHomeOnlyProposal() = runTest {
        ai.result = validAi()
        val first = repo.propose(profile, confirmed)
        repo.accept(first.id, LocalDate.of(2026, 10, 26))
        // The library no longer has one of the active plan's gym exercises.
        val stored = db.planDao().getActive("u1")!!.toDomain()
        val broken = stored.days.mapIndexed { i, d ->
            if (i == 0) d.copy(exercises = d.exercises.toMutableList().also { it[0] = it[0].copy(exerciseId = "ghost_exercise") }) else d
        }
        seed(stored.copy(days = broken))
        val callsBefore = ai.calls.size
        val withBands = profile.copy(homeEquipment = PlanTestData.equipment(dumbbells = false, bench = false).copy(hasBands = true))
        val proposed = repo.propose(withBands, confirmed)
        // The normal path ran: the AI was asked and the proposal starts a new block.
        assertThat(ai.calls).hasSize(callsBefore + 1)
        assertThat(proposed.startDate).isNull()
        assertThat(proposed.days.flatMap { d -> d.exercises.map { it.exerciseId } }).doesNotContain("ghost_exercise")
    }

    @Test fun invalidAiPlanBecomesTheFallbackTemplate() = runTest {
        val good = validAi()
        val bad = machines.first { it !in confirmed }
        val days = good.days.mapIndexed { i, d ->
            if (i == 0) d.copy(exercises = d.exercises.toMutableList().also { it[0] = it[0].copy(exerciseId = bad) }) else d
        }
        ai.result = AiPlanResult.Plan(days, "x")
        val plan = repo.propose(profile, confirmed)
        assertThat(plan.source).isEqualTo(PlanSource.TEMPLATE)
        assertThat(plan.coachNoteKey).isEqualTo("AI_FALLBACK")
        assertThat(repo.observeProposed("u1").first()).isEqualTo(plan)
    }

    @Test fun fallbackResultBecomesTheFallbackTemplate() = runTest {
        ai.result = AiPlanResult.Fallback
        val plan = repo.propose(profile, confirmed)
        assertThat(plan.source).isEqualTo(PlanSource.TEMPLATE)
        assertThat(plan.coachNoteKey).isEqualTo("AI_FALLBACK")
        assertThat(plan.inputsSignature).isEqualTo(PlanRules.signature(profile, confirmed))
    }

    @Test fun failedResultThrowsAndStoresNothing() = runTest {
        repo.propose(profile, emptySet())
        val before = repo.observeProposed("u1").first()
        ai.result = AiPlanResult.Failed(AiPlanFailure.LIMIT_REACHED)
        val e = runCatching { repo.propose(profile, confirmed) }.exceptionOrNull()
        assertThat(e).isInstanceOf(AiPlanUnavailableException::class.java)
        assertThat((e as AiPlanUnavailableException).reason).isEqualTo(AiPlanFailure.LIMIT_REACHED)
        assertThat(repo.observeProposed("u1").first()).isEqualTo(before)
    }

    @Test fun inputsCarryMachinesAndRecentPainOnly() = runTest {
        val dao = db.workoutDao()
        val day = 24L * 60 * 60 * 1000
        fun session(id: String, startedAt: Long, finished: Boolean = true) =
            WorkoutSessionEntity(id, "u1", null, startedAt, if (finished) startedAt + 1 else null, 1, SyncState.PENDING)
        fun set(id: String, session: String, ex: String, effort: Effort) =
            WorkoutSetEntity(id, session, ex, 0, 1, 20.0, 10, null, effort, 1)
        now = 100 * day
        dao.insertSession(session("recent", now - 27 * day))
        dao.insertSession(session("old", now - 29 * day))
        dao.insertSession(session("live", now - day, finished = false))
        dao.insertSet(set("a", "recent", "clamshell", Effort.PAIN))
        dao.insertSet(set("b", "recent", "glute_bridge", Effort.GOOD))
        dao.insertSet(set("c", "old", "dead_bug", Effort.PAIN))
        dao.insertSet(set("d", "live", "cat_cow", Effort.PAIN))
        ai.result = AiPlanResult.Fallback
        repo.propose(profile.copy(language = "fr"), confirmed)
        val (language, inputs) = ai.calls.single()
        assertThat(language).isEqualTo("fr")
        assertThat(inputs.avoidExerciseIds).containsExactly("clamshell")
        assertThat(inputs.machineExerciseIds).containsExactlyElementsIn(confirmed)
        assertThat(inputs.trainingDays).isEqualTo(3)
        assertThat(inputs.focusAreas).containsExactly("BACK", "GLUTES")
    }

    @Test fun unknownMachineIdsAreNotSentToTheGenerator() = runTest {
        ai.result = AiPlanResult.Fallback
        repo.propose(profile, confirmed + "ghost_machine")
        assertThat(ai.calls.single().second.machineExerciseIds).containsExactlyElementsIn(confirmed)
    }

    @Test fun proposeTemplateStoresTheFallbackTemplateWithoutAsking() = runTest {
        val plan = repo.proposeTemplate(profile, confirmed)
        assertThat(ai.calls).isEmpty()
        assertThat(plan.source).isEqualTo(PlanSource.TEMPLATE)
        assertThat(plan.coachNoteKey).isEqualTo("AI_FALLBACK")
        assertThat(repo.observeProposed("u1").first()).isEqualTo(plan)
    }

    @Test fun proposeReplacesPreviousProposal() = runTest {
        val first = repo.propose(profile, emptySet())
        val second = repo.propose(profile, emptySet())
        assertThat(second.id).isNotEqualTo(first.id)
        assertThat(db.planDao().get(first.id)).isNull()
        assertThat(repo.observeProposed("u1").first()!!.id).isEqualTo(second.id)
    }

    @Test fun proposeKeepsTheActivePlan() = runTest {
        seed(samplePlan("act"))
        repo.propose(profile, emptySet())
        assertThat(repo.observeActive("u1").first()!!.id).isEqualTo("act")
    }

    @Test fun proposedNeverUploaded() = runTest {
        repo.propose(profile, emptySet())
        assertThat(remote.uploaded).isEmpty()
        assertThat(syncWork()).isEmpty()
    }

    @Test fun acceptSetsDatesAndBlockNumber() = runTest {
        val plan = repo.propose(profile, emptySet())
        repo.accept(plan.id, LocalDate.of(2026, 10, 28))
        val active = repo.observeActive("u1").first()!!
        assertThat(active.status).isEqualTo(PlanStatus.ACTIVE)
        assertThat(active.startDate).isEqualTo(LocalDate.of(2026, 10, 28))
        assertThat(active.endDate).isEqualTo(LocalDate.of(2026, 11, 24)) // start + 27 days
        assertThat(active.blockNumber).isEqualTo(1)
        assertThat(active.updatedAt).isEqualTo(9_000L)
        assertThat(db.planDao().get(plan.id)!!.syncState).isEqualTo(SyncState.PENDING)
        assertThat(syncWork()).isNotEmpty()
    }

    @Test fun acceptArchivesPreviousAndIsIdempotent() = runTest {
        seed(samplePlan("old", blockNumber = 2))
        val plan = repo.propose(profile, emptySet())
        now = 9_500L
        repo.accept(plan.id, LocalDate.of(2026, 11, 24))
        val old = db.planDao().get("old")!!
        assertThat(old.status).isEqualTo("ARCHIVED")
        assertThat(old.syncState).isEqualTo(SyncState.PENDING)
        assertThat(old.updatedAt).isEqualTo(9_500L)
        val active = repo.observeActive("u1").first()!!
        assertThat(active.id).isEqualTo(plan.id)
        assertThat(active.blockNumber).isEqualTo(3)

        now = 9_900L
        repo.accept(plan.id, LocalDate.of(2027, 1, 1))
        assertThat(repo.observeActive("u1").first()).isEqualTo(active)
        assertThat(db.planDao().get("old")!!.updatedAt).isEqualTo(9_500L)
    }

    @Test fun acceptArchivesAllOtherActive() = runTest {
        seed(samplePlan("a1", blockNumber = 1, updatedAt = 100))
        seed(samplePlan("a2", blockNumber = 4, updatedAt = 200))
        val plan = repo.propose(profile, emptySet())
        repo.accept(plan.id, LocalDate.of(2026, 11, 24))
        assertThat(db.planDao().get("a1")!!.status).isEqualTo("ARCHIVED")
        assertThat(db.planDao().get("a2")!!.status).isEqualTo("ARCHIVED")
        assertThat(db.planDao().get("a1")!!.syncState).isEqualTo(SyncState.PENDING)
        assertThat(repo.observeActive("u1").first()!!.blockNumber).isEqualTo(5)
        assertThat(db.planDao().pending("u1").map { it.status }).doesNotContain("PROPOSED")
    }

    @Test fun pullReconcilesTwoActivePlans() = runTest {
        // Accepted offline (newer), then a remote ACTIVE plan from the older install is pulled.
        seed(samplePlan("local", updatedAt = 8_000), SyncState.PENDING)
        remote.fetchResult = listOf(samplePlan("remote", updatedAt = 3_000))
        repo.pullOnce("u1")
        assertThat(repo.observeActive("u1").first()!!.id).isEqualTo("local")
        val archived = db.planDao().get("remote")!!
        assertThat(archived.status).isEqualTo("ARCHIVED")
        assertThat(archived.syncState).isEqualTo(SyncState.PENDING)
        assertThat(db.planDao().get("local")!!.status).isEqualTo("ACTIVE")
    }

    @Test fun pullKeepsTheNewestWhenTheRemotePlanIsNewer() = runTest {
        seed(samplePlan("local", updatedAt = 1_000))
        remote.fetchResult = listOf(samplePlan("remote", updatedAt = 3_000))
        repo.pullOnce("u1")
        assertThat(repo.observeActive("u1").first()!!.id).isEqualTo("remote")
        assertThat(db.planDao().get("local")!!.status).isEqualTo("ARCHIVED")
    }

    @Test fun hasUnsentIsTrueForPendingActiveOrArchivedOnly() = runTest {
        assertThat(repo.hasUnsent("u1")).isFalse()
        repo.propose(profile, emptySet())
        assertThat(repo.hasUnsent("u1")).isFalse()
        seed(samplePlan("act"), SyncState.PENDING)
        assertThat(repo.hasUnsent("u1")).isTrue()
    }

    @Test fun dismissProposalDeletesOnlyProposed() = runTest {
        seed(samplePlan("act"))
        val plan = repo.propose(profile, emptySet())
        repo.dismissProposal("act")
        assertThat(db.planDao().get("act")).isNotNull()
        repo.dismissProposal(plan.id)
        assertThat(repo.observeProposed("u1").first()).isNull()
    }

    @Test fun keepCurrentUpdatesSignatureAndDropsProposal() = runTest {
        seed(samplePlan("act"))
        repo.propose(profile, emptySet())
        repo.keepCurrent("u1", "new-sig")
        val active = db.planDao().get("act")!!
        assertThat(active.inputsSignature).isEqualTo("new-sig")
        assertThat(active.syncState).isEqualTo(SyncState.PENDING)
        assertThat(active.updatedAt).isEqualTo(9_000L)
        assertThat(repo.observeProposed("u1").first()).isNull()
    }

    @Test fun firstPlanStartIsTheEarliestActiveOrArchivedStart() = runTest {
        assertThat(repo.firstPlanStart("u1")).isNull()
        seed(samplePlan("a", status = PlanStatus.ARCHIVED, startDate = LocalDate.of(2026, 9, 1)))
        seed(samplePlan("b", startDate = LocalDate.of(2026, 9, 29)))
        seed(samplePlan("c", status = PlanStatus.PROPOSED, startDate = null))
        assertThat(repo.firstPlanStart("u1")).isEqualTo(LocalDate.of(2026, 9, 1))
    }

    @Test fun nextDayFollowsLastFinishedPlannedSession() {
        val plan = samplePlan("p1").let { it.copy(days = it.days + it.days[0].copy(name = "Full body C")) }
        assertThat(PlanRepository.nextDayIndex(plan, null)).isEqualTo(0)
        assertThat(PlanRepository.nextDayIndex(plan, planDayId("p1", 0))).isEqualTo(1)
        assertThat(PlanRepository.nextDayIndex(plan, planDayId("p1", 1))).isEqualTo(2)
        assertThat(PlanRepository.nextDayIndex(plan, planDayId("p1", 2))).isEqualTo(0) // wraps C -> A
        assertThat(PlanRepository.nextDayIndex(plan, planDayId("other", 1))).isEqualTo(0)
        assertThat(PlanRepository.nextDayIndex(plan, "p1#x")).isEqualTo(0)
        assertThat(PlanRepository.nextDayIndex(plan, "p1#7")).isEqualTo(0)
    }

    @Test fun lastPlanDayIdIsTheMostRecentFinishedSessionOfThePlan() = runTest {
        val workouts = db.workoutDao()
        fun session(id: String, planDayId: String?, finishedAt: Long?, uid: String = "u1") =
            WorkoutSessionEntity(id, uid, planDayId, 100, finishedAt, 100, SyncState.PENDING)
        workouts.insertSession(session("s1", "p1#0", 1_000))
        workouts.insertSession(session("s2", "p1#1", 2_000))
        workouts.insertSession(session("s3", "p1#0", null)) // unfinished
        workouts.insertSession(session("s4", "p2#0", 3_000)) // other plan
        workouts.insertSession(session("s5", "p1#1", 4_000, uid = "u2")) // other user
        assertThat(repo.lastPlanDayId("u1", "p1")).isEqualTo("p1#1")
        assertThat(repo.lastPlanDayId("u1", "p3")).isNull()
    }

    @Test fun pullOnceStoresSyncedAndSetsMarker() = runTest {
        remote.fetchResult = listOf(samplePlan("r1"))
        repo.pullOnce("u1")
        assertThat(db.planDao().get("r1")!!.syncState).isEqualTo(SyncState.SYNCED)
        assertThat(repo.observeActive("u1").first()).isEqualTo(samplePlan("r1"))
        assertThat(db.planDao().hasMarker(PlanRepository.pullMarkerKey("u1"))).isTrue()
        repo.pullOnce("u1")
        assertThat(remote.fetchCalls).isEqualTo(1)
    }

    @Test fun failedPullSetsNoMarkerAndNeverOverwritesLocalRows() = runTest {
        seed(samplePlan("r1", updatedAt = 7_777), SyncState.PENDING)
        remote.fetchError = IOException("offline")
        runCatching { repo.pullOnce("u1") }
        assertThat(db.planDao().hasMarker(PlanRepository.pullMarkerKey("u1"))).isFalse()
        remote.fetchError = null
        remote.fetchResult = listOf(samplePlan("r1", updatedAt = 1))
        repo.pullOnce("u1")
        assertThat(db.planDao().get("r1")!!.updatedAt).isEqualTo(7_777)
        assertThat(db.planDao().get("r1")!!.syncState).isEqualTo(SyncState.PENDING)
    }

    @Test fun proposeWithMachinesUsesThemAndStoresTheirSignature() = runTest {
        val machineIds = setOf("lat_pulldown", "seated_row_machine")
        val plan = repo.propose(profile, machineIds)
        assertThat(plan.inputsSignature).isEqualTo(PlanRules.signature(profile, machineIds))
        assertThat(plan.inputsSignature).isNotEqualTo(PlanRules.signature(profile, emptySet()))
    }

    @Test fun starterPlanFallsBackToNoMachinesWhenTheMachinesBreakARule() = runTest {
        // Final review F1: with only the pec deck this profile's plan breaks the priority rule.
        val p = PlanTestData.profile(
            com.company.gymme.plan.model.Archetype.UPPER_MUSCLE, days = 2, injuries = setOf(Injury.WRIST_PAIN),
            equipment = PlanTestData.equipment(dumbbells = false),
        ).copy(sessionMinutes = 60, goals = setOf(com.company.gymme.profile.model.Goal.BUILD_MUSCLE))
        val machineIds = setOf("pec_deck")
        val plan = repo.proposeTemplate(p, machineIds)
        assertThat(plan.days.flatMap { d -> d.exercises.map { it.exerciseId } }).doesNotContain("pec_deck")
        assertThat(plan.inputsSignature).isEqualTo(PlanRules.signature(p, machineIds))
        assertThat(repo.observeProposed(p.uid).first()!!.id).isEqualTo(plan.id)
    }

    @Test fun adoptSignatureIsRefusedWithMachines() = runTest {
        val first = repo.propose(profile, emptySet())
        repo.accept(first.id, LocalDate.of(2026, 10, 26))
        val before = db.planDao().getActive("u1")!!.inputsSignature
        assertThat(repo.adoptSignatureIfUnchanged(profile, setOf("lat_pulldown"))).isFalse()
        assertThat(db.planDao().getActive("u1")!!.inputsSignature).isEqualTo(before)
    }

    @Test fun adoptSignatureIsRefusedForAnAiPlan() = runTest {
        val ai = samplePlan("ai1").copy(source = PlanSource.AI, inputsSignature = "old")
        seed(ai)
        assertThat(repo.adoptSignatureIfUnchanged(profile, emptySet())).isFalse()
        assertThat(db.planDao().getActive("u1")!!.inputsSignature).isEqualTo("old")
    }

    @Test fun adoptSignatureStillWorksForAnUnchangedStarterPlan() = runTest {
        val first = repo.propose(profile, emptySet())
        repo.accept(first.id, LocalDate.of(2026, 10, 26))
        val changed = profile.copy(injuries = setOf(Injury.NECK_PAIN))
        assertThat(repo.adoptSignatureIfUnchanged(changed, emptySet())).isTrue()
        assertThat(db.planDao().getActive("u1")!!.inputsSignature).isEqualTo(PlanRules.signature(changed, emptySet()))
    }

    // --- The stage of the block in progress ---

    /** An active stage-3 starter plan for [p] (her 3-day split), as accepted on 2026-10-26. */
    private suspend fun seedStage3(p: Profile = profile): Plan {
        val plan = PlanBuilder.build(p, PlanTestData.library, PlanTestData.templates, "s3", 1, emptySet(), stage = 3).copy(
            status = PlanStatus.ACTIVE,
            startDate = LocalDate.of(2026, 10, 26),
            endDate = LocalDate.of(2026, 11, 22),
        )
        seed(plan)
        return plan
    }

    @Test fun aProfileChangeKeepsTheActiveStage() = runTest {
        seedStage3()
        val changed = profile.copy(injuries = setOf(Injury.KNEE_PAIN))
        val proposed = repo.propose(changed, emptySet())
        assertThat(proposed.stage).isEqualTo(3)
        assertThat(proposed.days.map { it.name }).containsExactly("Glutes and legs", "Upper body and core", "Glutes and hamstrings").inOrder()
        val home = PlanBuilder.homeVariants(changed, PlanTestData.library, PlanTestData.templates, stage = 3)
        assertThat(proposed.days.map { it.home }).isEqualTo(home)
        // The starter plan offered instead of the AI keeps it too.
        assertThat(repo.proposeTemplate(changed, emptySet()).stage).isEqualTo(3)
    }

    @Test fun aHomeOnlyChangeBuildsTheHomeDaysOfTheActiveStage() = runTest {
        val active = seedStage3()
        val withDumbbells = profile.copy(homeEquipment = PlanTestData.equipment(bench = false))
        val proposed = repo.propose(withDumbbells, emptySet())
        assertThat(proposed.stage).isEqualTo(3)
        assertThat(proposed.days.map { it.copy(home = null) }).isEqualTo(active.days.map { it.copy(home = null) })
        assertThat(proposed.days.map { it.home })
            .isEqualTo(PlanBuilder.homeVariants(withDumbbells, PlanTestData.library, PlanTestData.templates, stage = 3))
    }

    @Test fun adoptSignatureComparesWithTheActiveStage() = runTest {
        // The active stage-3 plan with an older signature: rebuilt at stage 3 the days are the same, so the new
        // signature is adopted (a stage-1 rebuild would differ and ask for a review).
        val active = seedStage3()
        seed(active.copy(inputsSignature = "old"))
        assertThat(repo.adoptSignatureIfUnchanged(profile, emptySet())).isTrue()
        assertThat(db.planDao().getActive("u1")!!.inputsSignature).isEqualTo(PlanRules.signature(profile, emptySet()))
    }

    @Test fun anAiPlanGetsTheFinisher() = runTest {
        val fatLoss = profile.copy(goals = setOf(Goal.LOSE_FAT))
        val built = PlanBuilder.build(fatLoss, PlanTestData.library, PlanTestData.templates, "t", 1, confirmed)
        ai.result = AiPlanResult.Plan(built.days.map { it.copy(home = null, finisher = null) }, "Built for your machines.")
        val plan = repo.propose(fatLoss, confirmed)
        assertThat(plan.source).isEqualTo(PlanSource.AI)
        assertThat(plan.stage).isEqualTo(1)
        plan.days.forEach { assertThat(it.finisher).isEqualTo(PlanExercise("incline_treadmill_walk", 1, "15min", 0)) }
    }

    @Test fun aLaterStageNeverAsksTheAi() = runTest {
        // The AI plans stage-1 full-body weeks only: a block in progress at stage 3 keeps its stage on device.
        val fatLoss = profile.copy(goals = setOf(Goal.LOSE_FAT))
        seedStage3(fatLoss)
        ai.result = validAi()
        val plan = repo.propose(fatLoss, confirmed)
        assertThat(ai.calls).isEmpty()
        assertThat(plan.source).isEqualTo(PlanSource.TEMPLATE)
        assertThat(plan.stage).isEqualTo(3)
        assertThat(plan.coachNoteKey).isEqualTo("GLUTES_BACK")
        plan.days.forEach { assertThat(it.finisher).isEqualTo(PlanExercise("incline_treadmill_walk", 1, "20min", 0)) }
    }

    @Test fun fourOrFiveTrainingDaysNeverAskTheAi() = runTest {
        // generatePlan accepts 2 or 3 days only: more days are planned on device instead of failing as "unavailable".
        ai.result = validAi()
        listOf(4, 5).forEach { n ->
            val p = him.copy(trainingDays = PlanTestData.trainingDays(n))
            val plan = repo.propose(p, confirmed)
            assertThat(plan.source).isEqualTo(PlanSource.TEMPLATE)
            assertThat(plan.days).hasSize(n)
        }
        assertThat(ai.calls).isEmpty()
        // Three days still ask the AI.
        repo.propose(profile, confirmed)
        assertThat(ai.calls).hasSize(1)
    }

    // --- The next block ---

    private val blockStart = LocalDate.of(2026, 10, 26)
    private val afterBlock = LocalDate.of(2026, 11, 25)

    private fun dayMs(date: LocalDate, hour: Int = 10): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() + hour * 3_600_000L

    /** An active starter plan for [p] at [stage] (and its days), as accepted on 2026-10-26 (block over 2026-11-22). */
    private suspend fun seedBlock(p: Profile, stage: Int = 1, source: PlanSource = PlanSource.TEMPLATE): Plan {
        val plan = PlanBuilder.build(p, PlanTestData.library, PlanTestData.templates, "blk", 1, emptySet(), stage = stage).copy(
            status = PlanStatus.ACTIVE,
            source = source,
            startDate = blockStart,
            endDate = blockStart.plusDays(27),
        )
        seed(plan)
        db.profileDao().upsert(p.toProfileEntity(SyncState.SYNCED))
        return plan
    }

    /** [count] finished sessions of [plan], one a day from the block start. */
    private suspend fun finishSessions(plan: Plan, count: Int, from: LocalDate = blockStart, prefix: String = "f") {
        repeat(count) { i ->
            val start = dayMs(from.plusDays(i.toLong()))
            db.workoutDao().insertSession(
                WorkoutSessionEntity("$prefix$i", plan.uid, planDayId(plan.id, i % plan.days.size), start, start + 1, start, SyncState.SYNCED),
            )
        }
    }

    private val him = PlanTestData.profile(Archetype.UPPER_MUSCLE)

    @Test fun blockOutcomeCountsFinishedSessionsOfTheBlockOnly() = runTest {
        val active = seedBlock(profile)
        finishSessions(active, 5)
        // Not counted: after the end date, another plan, unfinished, free.
        finishSessions(active, 2, from = afterBlock, prefix = "late")
        finishSessions(active.copy(id = "other"), 3, prefix = "o")
        val start = dayMs(blockStart.plusDays(10))
        db.workoutDao().insertSession(WorkoutSessionEntity("open", "u1", planDayId(active.id, 0), start, null, start, SyncState.PENDING))
        db.workoutDao().insertSession(WorkoutSessionEntity("free", "u1", null, start, start + 1, start, SyncState.PENDING))
        val outcome = repo.blockOutcome(profile, ZoneOffset.UTC)!!
        assertThat(outcome.done).isEqualTo(5)
        assertThat(outcome.planned).isEqualTo(12)
        assertThat(outcome.nextStage).isEqualTo(1)
    }

    @Test fun nextBlockKeepsTheStageUnderHalf() = runTest {
        val active = seedBlock(profile, stage = 2)
        finishSessions(active, 5)
        val next = repo.proposeNextBlock(profile, emptySet(), profile.trainingDays, afterBlock, ZoneOffset.UTC)
        assertThat(next.stage).isEqualTo(2)
        assertThat(next.status).isEqualTo(PlanStatus.PROPOSED)
        assertThat(next.startDate).isNull()
        assertThat(repo.observeProposed("u1").first()).isEqualTo(next)
        // The old plan stays active until the user accepts.
        assertThat(repo.observeActive("u1").first()!!.id).isEqualTo(active.id)
    }

    @Test fun nextBlockRaisesTheStageFromHalf() = runTest {
        val active = seedBlock(profile)
        finishSessions(active, 6)
        val next = repo.proposeNextBlock(profile, emptySet(), profile.trainingDays, afterBlock, ZoneOffset.UTC)
        assertThat(next.stage).isEqualTo(2)
        assertThat(next.days.map { it.name }).containsExactly("Glutes and legs", "Upper body and core", "Glutes and hamstrings").inOrder()
        assertThat(next.inputsSignature).isEqualTo(PlanRules.signature(profile, emptySet()))
    }

    @Test fun extraDaysAreOfferedOnlyFromThreeQuartersAndWhenTheTargetIsHigher() = runTest {
        val active = seedBlock(him)
        finishSessions(active, 8)
        assertThat(repo.blockOutcome(him, ZoneOffset.UTC)!!.offeredDays).isNull()
        finishSessions(active, 1, from = blockStart.plusDays(20), prefix = "g")
        assertThat(repo.blockOutcome(him, ZoneOffset.UTC)!!.offeredDays).isEqualTo(4)
        // Her stage 2 still aims for 3 days: nothing to offer even at 100 %.
        db.planDao().deleteAll()
        val hers = seedBlock(profile)
        finishSessions(hers, 12, prefix = "h")
        assertThat(repo.blockOutcome(profile, ZoneOffset.UTC)!!.offeredDays).isNull()
    }

    @Test fun nextBlockOnTheOfferedDaysOnly() = runTest {
        val active = seedBlock(him)
        finishSessions(active, 9)
        val four = PlanTestData.trainingDays(4)
        val next = repo.proposeNextBlock(him, emptySet(), four, afterBlock, ZoneOffset.UTC)
        assertThat(next.days).hasSize(4)
        assertThat(next.stage).isEqualTo(2)
        assertThat(next.inputsSignature).isEqualTo(PlanRules.signature(him.copy(trainingDays = four), emptySet()))
        // "Keep 3 days" builds on the current days.
        assertThat(repo.proposeNextBlock(him, emptySet(), him.trainingDays, afterBlock, ZoneOffset.UTC).days).hasSize(3)
        // Never days that were not offered, nor an invalid week.
        val five = PlanTestData.trainingDays(5)
        assertThat(runCatching { repo.proposeNextBlock(him, emptySet(), five, afterBlock, ZoneOffset.UTC) }.isFailure).isTrue()
        val threeInARow = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        assertThat(runCatching { repo.proposeNextBlock(him, emptySet(), threeInARow, afterBlock, ZoneOffset.UTC) }.isFailure).isTrue()
    }

    @Test fun nextBlockOnlyOnceTheBlockIsOver() = runTest {
        seedBlock(profile)
        val lastDay = blockStart.plusDays(27)
        assertThat(runCatching { repo.proposeNextBlock(profile, emptySet(), profile.trainingDays, lastDay, ZoneOffset.UTC) }.isFailure)
            .isTrue()
        assertThat(repo.observeProposed("u1").first()).isNull()
    }

    @Test fun nextBlockAfterAnAiPlanIsBuiltOnDevice() = runTest {
        seedBlock(profile, source = PlanSource.AI)
        val next = repo.proposeNextBlock(profile, confirmed, profile.trainingDays, afterBlock, ZoneOffset.UTC)
        assertThat(next.source).isEqualTo(PlanSource.TEMPLATE)
        assertThat(ai.calls).isEmpty()
    }

    @Test fun acceptingTheNextBlockSavesTheDaysAndArchivesTheOldPlan() = runTest {
        val active = seedBlock(him)
        finishSessions(active, 9)
        val four = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY)
        val next = repo.proposeNextBlock(him, emptySet(), four, afterBlock, ZoneOffset.UTC)
        now = 12_000L
        repo.accept(next.id, afterBlock, four)
        val accepted = repo.observeActive("u1").first()!!
        assertThat(accepted.id).isEqualTo(next.id)
        assertThat(accepted.blockNumber).isEqualTo(2)
        assertThat(accepted.stage).isEqualTo(2)
        assertThat(accepted.startDate).isEqualTo(afterBlock)
        assertThat(accepted.endDate).isEqualTo(afterBlock.plusDays(27))
        assertThat(db.planDao().get(active.id)!!.status).isEqualTo("ARCHIVED")
        val saved = db.profileDao().get("u1")!!
        assertThat(saved.toProfile().trainingDays).isEqualTo(four)
        assertThat(saved.syncState).isEqualTo(SyncState.PENDING)
        assertThat(saved.updatedAt).isEqualTo(12_000L)
        // The plan was built for these days: no profile-changed review follows.
        assertThat(accepted.inputsSignature).isEqualTo(PlanRules.signature(saved.toProfile(), emptySet()))
    }

    @Test fun acceptingWithDaysThatDoNotFitThePlanChangesNothing() = runTest {
        val active = seedBlock(him)
        finishSessions(active, 9)
        val next = repo.proposeNextBlock(him, emptySet(), him.trainingDays, afterBlock, ZoneOffset.UTC)
        assertThat(runCatching { repo.accept(next.id, afterBlock, PlanTestData.trainingDays(4)) }.isFailure).isTrue()
        assertThat(repo.observeActive("u1").first()!!.id).isEqualTo(active.id)
        assertThat(db.profileDao().get("u1")!!.toProfile().trainingDays).isEqualTo(him.trainingDays)
    }

    @Test fun clearLocalRemovesPlansAndMarker() = runTest {
        remote.fetchResult = listOf(samplePlan("r1"))
        repo.pullOnce("u1")
        repo.propose(profile, emptySet())
        repo.clearLocal()
        assertThat(db.planDao().countFor("u1")).isEqualTo(0)
        assertThat(db.planDao().hasMarker(PlanRepository.pullMarkerKey("u1"))).isFalse()
    }
}
