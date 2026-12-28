package com.company.gymme.data.plan

import androidx.room.withTransaction
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.exercise.LibraryMetaEntity
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.local.toProfile
import com.company.gymme.data.local.toEntity as toProfileEntity
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.data.workout.IdGenerator
import com.company.gymme.data.workout.WorkoutDao
import android.util.Log
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.plan.ai.AiPlanGenerator
import com.company.gymme.plan.ai.AiPlanInputs
import com.company.gymme.plan.ai.AiPlanResult
import com.company.gymme.plan.ai.AiPlanUnavailableException
import com.company.gymme.plan.model.BlockOutcome
import com.company.gymme.plan.model.COACH_NOTE_AI_FALLBACK
import com.company.gymme.plan.model.HomeDays
import com.company.gymme.plan.model.NextBlock
import com.company.gymme.plan.model.Plan
import com.company.gymme.plan.model.PlanBuilder
import com.company.gymme.plan.model.PlanDayVariant
import com.company.gymme.plan.model.PlanDiff
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.plan.model.PlanSource
import com.company.gymme.plan.model.PlanStatus
import com.company.gymme.plan.model.PlanValidator
import com.company.gymme.plan.model.TemplatesJson
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.ProfileRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** The stable id of a session's plan day: the plan id and the day's index in [Plan.days]. */
fun planDayId(planId: String, dayIndex: Int): String = "$planId#$dayIndex"

@Singleton
class PlanRepository @Inject constructor(
    private val dao: PlanDao,
    private val workoutDao: WorkoutDao,
    private val db: GymDatabase,
    private val remote: PlanRemoteDataSource,
    private val syncScheduler: SyncScheduler,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
    private val exercises: ExerciseRepository,
    private val ai: AiPlanGenerator,
    templatesSource: BundledTemplatesSource,
) {
    // Parsed on first use and kept: the bundled file never changes while the app runs.
    private val templates by lazy { TemplatesJson.parse(templatesSource.read()) }

    // Uids whose plans pull failed since the app started (offline): Today stops waiting for it.
    private val pullFailed = MutableStateFlow(emptySet<String>())

    fun observeActive(uid: String): Flow<Plan?> = dao.observeActive(uid).map { it?.toDomain() }

    fun observeProposed(uid: String): Flow<Plan?> = dao.observeProposed(uid).map { it?.toDomain() }

    /**
     * Stores a PROPOSED plan for [profile], replacing any earlier proposal; it is never uploaded. Without
     * [machineIds] this is the starter plan, and so it is with more than 3 training days or an active plan past
     * stage 1 (the function plans neither). Otherwise the `generatePlan` function is asked first; an AI
     * plan the app validator rejects, or a function fallback, becomes the starter plan with an explaining note.
     * An invalid plan is never stored. When only the home equipment changed since the active plan, its gym days
     * are kept as they are (no AI call) and only the home variants are built again.
     * @throws AiPlanUnavailableException if the AI could not be reached (nothing is stored).
     * @throws IllegalStateException if the builder fails or the validator rejects its plan (a template bug).
     */
    suspend fun propose(profile: Profile, machineIds: Set<String>): Plan {
        exercises.ensureLoaded()
        val library = exercises.observeAll().first()
        homeOnlyUpdate(profile, machineIds, library)?.let { return store(it) }
        val stage = activeStage(profile.uid)
        // generatePlan plans 2–3 full-body days at stage 1 only: more days or a later stage stay on device.
        val deviceOnly = machineIds.isEmpty() || profile.trainingDays.size > AI_MAX_TRAINING_DAYS || stage > 1
        if (deviceOnly) return store(starterPlan(profile, machineIds, library, null, stage))
        return store(aiOrFallback(profile, machineIds, library, stage))
    }

    /** "Use the starter plan": the starter plan for [profile]'s machines, noting that the AI plan was skipped. */
    suspend fun proposeTemplate(profile: Profile, machineIds: Set<String>): Plan {
        exercises.ensureLoaded()
        val library = exercises.observeAll().first()
        return store(starterPlan(profile, machineIds, library, COACH_NOTE_AI_FALLBACK, activeStage(profile.uid)))
    }

    /**
     * How [profile]'s active block went ([NextBlock.outcome]): its finished planned sessions that started by the end
     * date (in [zone]). Null without an active plan with dates.
     */
    suspend fun blockOutcome(profile: Profile, zone: ZoneId = ZoneId.systemDefault()): BlockOutcome? {
        val active = dao.getActive(profile.uid)?.toDomain() ?: return null
        val end = active.endDate ?: return null
        val before = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val finished = workoutDao.finishedPlannedCount(profile.uid, "${active.id}#", before)
        return NextBlock.outcome(active, profile, finished)
    }

    /**
     * Once the active block is over on [today], stores the next block as a PROPOSED plan, built on device from the
     * templates at the outcome's next stage (also after an AI plan), for [profile] training on [days]: its current
     * days, or a valid set of the offered number of days ([BlockOutcome.offeredDays]). It replaces any earlier
     * proposal, so a review never competes with another one. Nothing about the profile changes here: [accept] saves
     * the days with the plan.
     * @throws IllegalStateException without an active block that is over, or for days that were not offered.
     */
    suspend fun proposeNextBlock(
        profile: Profile,
        machineIds: Set<String>,
        days: Set<DayOfWeek>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Plan {
        val active = dao.getActive(profile.uid)?.toDomain()
        check(active != null && NextBlock.isOver(active, today)) { "No finished block for ${profile.uid}" }
        val outcome = checkNotNull(blockOutcome(profile, zone))
        val offered = outcome.offeredDays
        check(days == profile.trainingDays || (days.size == offered && ProfileRules.isValidTrainingDays(days))) {
            "Days $days were not offered"
        }
        exercises.ensureLoaded()
        val library = exercises.observeAll().first()
        return store(starterPlan(profile.copy(trainingDays = days), machineIds, library, null, outcome.nextStage))
    }

    /** The stage of [uid]'s active plan, 1 when none: a proposal keeps the stage of the block in progress. */
    private suspend fun activeStage(uid: String): Int = dao.getActive(uid)?.toDomain()?.stage ?: 1

    /**
     * The active plan with fresh home variants, as a new proposal, when [profile]'s inputs differ from the
     * active plan's only at home; null otherwise, and also when the result fails [PlanValidator] (the normal path
     * then runs). The gym days, source and coach note stay the active plan's; the block number and dates too:
     * a proposal with a start date continues that block ([accept]).
     */
    private suspend fun homeOnlyUpdate(profile: Profile, machineIds: Set<String>, library: List<Exercise>): Plan? {
        val active = dao.getActive(profile.uid)?.toDomain() ?: return null
        val signature = PlanRules.signature(profile, machineIds)
        if (active.inputsSignature == signature) return null
        if (PlanRules.gymSignature(active.inputsSignature) != PlanRules.gymSignature(signature)) return null
        val home = PlanBuilder.homeVariants(profile, library, templates, active.stage) { errors ->
            Log.w(TAG, "Home days fell back to the floor (${errors.size} errors)")
        }
        val now = clock.now()
        val plan = active.copy(
            id = idGenerator.newId(),
            status = PlanStatus.PROPOSED,
            inputsSignature = signature,
            days = active.days.mapIndexed { i, day -> day.copy(home = home.getOrNull(i)) },
            createdAt = now,
            updatedAt = now,
        )
        val errors = PlanValidator.validate(plan, profile, machineIds, library, templates)
        if (errors.isNotEmpty()) {
            Log.w(TAG, "Home-only update rejected by the validator (${errors.size} errors): building a new plan")
            return null
        }
        return plan
    }

    private suspend fun aiOrFallback(profile: Profile, machineIds: Set<String>, library: List<Exercise>, stage: Int): Plan {
        val now = clock.now()
        val known = library.mapTo(mutableSetOf()) { it.id }
        val pain = workoutDao.painExerciseIdsSince(profile.uid, now - PAIN_LOOKBACK_MS).filter { it in known }.toSet()
        val inputs = AiPlanInputs.from(profile, machineIds.filterTo(mutableSetOf()) { it in known }, pain)
        return when (val result = ai.generate(profile.language, inputs)) {
            is AiPlanResult.Failed -> throw AiPlanUnavailableException(result.reason)
            AiPlanResult.Fallback -> starterPlan(profile, machineIds, library, COACH_NOTE_AI_FALLBACK, stage)
            is AiPlanResult.Plan -> {
                // The AI plan keeps the stage of the active plan (always 1 here, see propose) and gets the device finisher walk.
                val finisher = PlanBuilder.finisher(profile, library, stage)
                // The AI plans the gym; each day's home variant is built on device from the same template day.
                val home = PlanBuilder.homeVariants(profile, library, templates, stage) { errors ->
                    Log.w(TAG, "Home days of the AI plan fell back to the floor (${errors.size} errors)")
                }
                val plan = Plan(
                    id = idGenerator.newId(),
                    uid = profile.uid,
                    blockNumber = 1,
                    startDate = null,
                    endDate = null,
                    status = PlanStatus.PROPOSED,
                    source = PlanSource.AI,
                    archetype = PlanRules.archetypeFor(profile.focusAreas),
                    inputsSignature = PlanRules.signature(profile, machineIds),
                    days = result.days.mapIndexed { i, day -> day.copy(home = home.getOrNull(i), finisher = finisher) },
                    coachNote = result.coachNote,
                    coachNoteKey = null,
                    createdAt = now,
                    updatedAt = now,
                    stage = stage,
                )
                val errors = PlanValidator.validate(plan, profile, machineIds, library, templates, pain)
                if (errors.isEmpty()) {
                    plan
                } else {
                    Log.w(TAG, "AI plan rejected by the app validator (${errors.size} errors)")
                    starterPlan(profile, machineIds, library, COACH_NOTE_AI_FALLBACK, stage)
                }
            }
        }
    }

    private fun starterPlan(profile: Profile, machineIds: Set<String>, library: List<Exercise>, coachNoteKey: String?, stage: Int): Plan {
        val built = PlanBuilder.buildValid(
            profile, library, templates, idGenerator.newId(), clock.now(), machineIds, stage,
            onFallback = { errors -> Log.w(TAG, "Starter plan with the machines is invalid (${errors.size} errors): built without them") },
            onHomeFallback = { errors -> Log.w(TAG, "Home days fell back to the floor (${errors.size} errors)") },
        )
        return if (coachNoteKey == null) built else built.copy(coachNoteKey = coachNoteKey)
    }

    private suspend fun store(plan: Plan): Plan {
        db.withTransaction {
            dao.deleteProposed(plan.uid)
            dao.upsert(plan.toEntity(SyncState.PENDING))
        }
        return plan
    }

    /**
     * Makes the PROPOSED plan [planId] the ACTIVE one, starting [today] for 4 weeks, and
     * archives every other ACTIVE plan. A no-op for any plan that is not PROPOSED (so accepting twice is safe).
     * A proposal that continues the active block (a home-only update: same start date) updates the active plan
     * in place instead, so its id, block, dates and day rotation stay as they were.
     * With [trainingDays] (the next block's extra days) the profile takes them in the same transaction, so the plan
     * and the days it was built for are saved together.
     * @throws IllegalStateException if [planId] is unknown, or [trainingDays] do not fit the plan or the profile is missing.
     */
    suspend fun accept(planId: String, today: LocalDate, trainingDays: Set<DayOfWeek>? = null) {
        val accepted = db.withTransaction {
            val plan = dao.get(planId) ?: error("Unknown plan $planId")
            if (plan.status != PlanStatus.PROPOSED.name) return@withTransaction false
            val now = clock.now()
            if (trainingDays != null) saveTrainingDays(plan, trainingDays, now)
            val active = dao.getActive(plan.uid)
            if (plan.startDate != null && active != null && active.startDate == plan.startDate) {
                dao.update(
                    active.copy(
                        daysJson = plan.daysJson,
                        inputsSignature = plan.inputsSignature,
                        updatedAt = now,
                        syncState = SyncState.PENDING,
                    ),
                )
                dao.deleteProposedById(plan.id)
                return@withTransaction true
            }
            dao.archiveActiveExcept(plan.uid, plan.id, now)
            dao.update(
                plan.copy(
                    status = PlanStatus.ACTIVE.name,
                    blockNumber = (dao.maxBlockNumber(plan.uid) ?: 0) + 1,
                    startDate = today.toEpochDay(),
                    endDate = today.plusDays(BLOCK_DAYS - 1).toEpochDay(),
                    updatedAt = now,
                    syncState = SyncState.PENDING,
                ),
            )
            true
        }
        if (accepted) syncScheduler.syncNow()
    }

    private suspend fun saveTrainingDays(plan: PlanEntity, days: Set<DayOfWeek>, now: Long) {
        check(ProfileRules.isValidTrainingDays(days) && days.size == plan.toDomain().days.size) {
            "Days $days do not fit plan ${plan.id}"
        }
        val profile = db.profileDao().get(plan.uid)?.toProfile() ?: error("No profile for ${plan.uid}")
        db.profileDao().upsert(profile.copy(trainingDays = days, updatedAt = now).toProfileEntity(SyncState.PENDING))
    }

    suspend fun dismissProposal(planId: String) = dao.deleteProposedById(planId)

    /** "Keep my current plan": the active plan takes the new [signature] and the proposal is dropped. */
    suspend fun keepCurrent(uid: String, signature: String) {
        val changed = db.withTransaction {
            dao.deleteProposed(uid)
            val active = dao.getActive(uid) ?: return@withTransaction false
            dao.update(active.copy(inputsSignature = signature, updatedAt = clock.now(), syncState = SyncState.PENDING))
            true
        }
        if (changed) syncScheduler.syncNow()
    }

    /**
     * When [profile]'s plan inputs changed but a plan rebuilt from them has the same days as the active one
     * (warm-up included), the active plan takes the new signature like "Keep my current plan": nothing about
     * the plan changes, so there is nothing to review. Returns true if it did. Never with confirmed machines
     * ([machineIds] not empty: a starter rebuild cannot judge a plan built for the gym) or an AI plan.
     */
    suspend fun adoptSignatureIfUnchanged(profile: Profile, machineIds: Set<String>): Boolean {
        if (machineIds.isNotEmpty()) return false
        val active = dao.getActive(profile.uid)?.toDomain() ?: return false
        if (active.source == PlanSource.AI) return false
        val signature = PlanRules.signature(profile, machineIds)
        if (active.inputsSignature == signature) return false
        exercises.ensureLoaded()
        val rebuilt = PlanBuilder.build(profile, exercises.observeAll().first(), templates, active.id, clock.now(), machineIds, active.stage)
        if (PlanDiff.between(active, rebuilt).isNotEmpty()) return false
        keepCurrent(profile.uid, signature)
        return true
    }

    /**
     * The home version of each of [plan]'s days for [profile] ([HomeDays.of]): computed for showing or starting a
     * session only, never stored.
     */
    suspend fun homeDays(plan: Plan, profile: Profile): List<PlanDayVariant> {
        if (plan.days.all { it.home != null }) return plan.days.map { it.home!! }
        exercises.ensureLoaded()
        return HomeDays.of(plan, profile, exercises.observeAll().first(), templates)
    }

    suspend fun firstPlanStart(uid: String): LocalDate? = dao.firstStartEpochDay(uid)?.let(LocalDate::ofEpochDay)

    /** The plan day id of [uid]'s most recent finished session that followed plan [planId], if any. */
    suspend fun lastPlanDayId(uid: String, planId: String): String? =
        workoutDao.lastPlanDayId(uid, "$planId#")

    /** When [uid]'s most recent finished session that followed any plan ended (epoch ms), if any. */
    suspend fun lastPlannedFinishedAt(uid: String): Long? = workoutDao.lastPlannedFinishedAt(uid)

    /** True while an ACTIVE or ARCHIVED plan of [uid] has not been uploaded yet. */
    suspend fun hasUnsent(uid: String): Boolean = dao.hasPending(uid)

    fun nextDayIndex(plan: Plan, lastPlanDayId: String?): Int = Companion.nextDayIndex(plan, lastPlanDayId)

    /** True once a plans pull succeeded for [uid] or one failed since the app started. */
    fun observePullSettled(uid: String): Flow<Boolean> =
        combine(dao.observeMarker(pullMarkerKey(uid)), pullFailed) { pulled, failed -> pulled || uid in failed }

    /**
     * First login or reinstall: restores plans from the cloud. Runs until one pull succeeds for [uid]; pulled
     * rows never overwrite local ones.
     */
    suspend fun pullOnce(uid: String) {
        val marker = pullMarkerKey(uid)
        if (dao.hasMarker(marker)) return
        val plans = try {
            remote.fetchAll(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            pullFailed.update { it + uid }
            throw e
        }
        db.withTransaction {
            dao.insertIfAbsent(plans.map { it.toEntity(SyncState.SYNCED) })
            // A pulled ACTIVE plan may sit beside a local one (accepted offline): keep the newest only.
            dao.getActive(uid)?.let { dao.archiveActiveExcept(uid, it.id, clock.now()) }
            dao.setMarker(LibraryMetaEntity(key = marker, version = 1))
        }
    }

    /** Removes all plans and pull markers, so the next sign-in pulls again. */
    suspend fun clearLocal() {
        db.withTransaction {
            dao.deleteAll()
            dao.deletePullMarkers()
        }
        pullFailed.value = emptySet()
    }

    companion object {
        /** A block lasts 4 weeks: the end date is the start date plus 27 days. */
        private const val BLOCK_DAYS = 28L
        private const val PAIN_LOOKBACK_MS = 28L * 24 * 60 * 60 * 1000
        private const val TAG = "PlanRepository"

        /** The most training days `generatePlan` accepts (functions/src/generatePlan/request.ts). */
        private const val AI_MAX_TRAINING_DAYS = 3

        fun pullMarkerKey(uid: String) = "plans_pulled:$uid"

        /** The day after [lastPlanDayId], wrapping; 0 when there is none or it belongs to another plan. */
        fun nextDayIndex(plan: Plan, lastPlanDayId: String?): Int {
            if (lastPlanDayId == null || !lastPlanDayId.startsWith("${plan.id}#")) return 0
            val last = lastPlanDayId.substringAfter('#').toIntOrNull() ?: return 0
            if (last !in plan.days.indices) return 0
            return (last + 1) % plan.days.size
        }
    }
}
