package com.company.gymme.plan

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.plan.ai.AiPlanFailure
import com.company.gymme.plan.ai.AiPlanUnavailableException
import com.company.gymme.plan.model.BlockOutcome
import com.company.gymme.plan.model.COACH_NOTE_AI_FALLBACK
import com.company.gymme.plan.model.DayDiff
import com.company.gymme.plan.model.Plan
import com.company.gymme.plan.model.PlanDiff
import com.company.gymme.plan.model.PlanEstimate
import com.company.gymme.plan.model.PlanExercise
import com.company.gymme.plan.model.NextBlock
import com.company.gymme.plan.model.Phase
import com.company.gymme.plan.model.PlanExplanation
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.plan.model.PlanSource
import com.company.gymme.plan.model.WhyLine
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.ProfileRules
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class PlanReviewPhase { LOADING, ERROR, READY }

/** [reps] is the plan's reps token; the screen turns it into text with [PlanLabels.reps]. */
data class PlanItemUi(val exerciseId: String, val name: String, val sets: Int, val reps: String, val restSec: Int)

/**
 * One proposed day at the gym; [home]: the same day at home (its own [home] is null), when the plan has one.
 * [name] is the stored English day name; [walkMinutes] the gym-only finisher walk.
 */
data class PlanDayUi(
    val index: Int,
    val warmup: List<String>,
    val items: List<PlanItemUi>,
    val home: PlanDayUi? = null,
    val name: String = "",
    val walkMinutes: Int? = null,
)

/** One day's changes against the active plan; warm-up lists hold exercise names; [home]: the "At home" ones. */
data class DayChangesUi(
    val dayIndex: Int,
    val dayName: String = "",
    val added: List<PlanItemUi>,
    val removed: List<PlanItemUi>,
    val modified: List<Pair<PlanItemUi, PlanItemUi>>,
    val warmupAdded: List<String>,
    val warmupRemoved: List<String>,
    val home: DayChangesUi? = null,
    /** The gym-only finisher walk changed: its minutes before and after (null: no walk). */
    val walkChanged: Boolean = false,
    val walkBefore: Int? = null,
    val walkAfter: Int? = null,
)

/**
 * "Ready for [count] sessions a week?": [extra] when the user takes the [count] days on [picked], else they keep
 * their [currentCount] days. The plan shown follows the choice.
 */
data class DaysOfferUi(val count: Int, val currentCount: Int, val extra: Boolean, val picked: Set<DayOfWeek>) {
    /** Only a valid week of exactly [count] days can be accepted. */
    val pickedValid: Boolean get() = picked.size == count && ProfileRules.isValidTrainingDays(picked)
}

/**
 * The review of the next block: the [nextStage] (raised when [stageRaised], else the same one again after [done] of
 * [planned] sessions) and the extra-days [offer], if any.
 */
data class NextBlockUi(
    val nextStage: Int,
    val stageRaised: Boolean,
    val done: Int,
    val planned: Int,
    val offer: DaysOfferUi? = null,
) {
    val nextPhase: Phase get() = Phase.of(nextStage)
}

data class PlanReviewUiState(
    val phase: PlanReviewPhase = PlanReviewPhase.LOADING,
    /** LOADING on the AI path (the user has machines): the screen says the coach is building the plan. */
    val aiBuilding: Boolean = false,
    /** ERROR because the AI could not be reached: the screen offers "Use the starter plan". */
    val aiFailure: AiPlanFailure? = null,
    /** READY with an AI plan: the title is "Your plan", not "Your starter plan". */
    val aiPlan: Boolean = false,
    /** True when an active plan exists: the screen shows a replacement with its changes. */
    val update: Boolean = false,
    /** The active plan has exercises to avoid with the current profile: keeping it is not offered. */
    val conflict: Boolean = false,
    /** Stored AI text; when null the screen shows [coachNoteRes]. */
    val coachNote: String? = null,
    @StringRes val coachNoteRes: Int? = null,
    val days: List<PlanDayUi> = emptyList(),
    val changes: List<DayChangesUi> = emptyList(),
    /** "Why this plan?" lines for the proposal. */
    val whyLines: List<WhyLine> = emptyList(),
    /** True while a button's action runs, so the buttons can be disabled. */
    val busy: Boolean = false,
    /** True once an action succeeded; the screen leaves as soon as it is resumed. */
    val done: Boolean = false,
    /** True after an action failed; the screen shows a message and calls [PlanReviewViewModel.errorShown]. */
    val actionFailed: Boolean = false,
    /** The active block is over: this is the next block, with its stage line and the extra-days offer. */
    val nextBlock: NextBlockUi? = null,
) {
    /** Accepting waits for a valid set of days when the extra days are chosen. */
    val canAccept: Boolean get() = !busy && nextBlock?.offer?.let { !it.extra || it.pickedValid } != false
}

@HiltViewModel
class PlanReviewViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val plans: PlanRepository,
    private val machines: GymMachineRepository,
    private val exercises: ExerciseRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    private val clock: Clock,
) : ViewModel() {
    private class Loaded(
        val proposed: Plan,
        val active: Plan?,
        val profile: Profile,
        val library: List<Exercise>,
        val machineIds: Set<String>,
        /** Set when the active block is over and [proposed] is the next block. */
        val outcome: BlockOutcome? = null,
    ) {
        val conflict: Boolean =
            active != null && PlanRules.conflicts(active, profile, machineIds, library.associateBy { it.id }).isNotEmpty()
    }

    /** The extra-days choice of a next-block review: [extra] days on [picked], or keep the current days. */
    private data class DayChoice(val extra: Boolean, val picked: Set<DayOfWeek>)

    private sealed interface Load {
        class Loading(val aiBuilding: Boolean = false) : Load
        class Failed(val aiFailure: AiPlanFailure? = null) : Load
        class Ready(val value: Loaded) : Load
    }

    private val load = MutableStateFlow<Load>(Load.Loading())
    private val language = MutableStateFlow(currentLanguage())
    private val busy = MutableStateFlow(false)
    private val done = MutableStateFlow(false)
    private val actionFailed = MutableStateFlow(false)
    // Null until a next-block review with an extra-days offer is loaded.
    private val dayChoice = MutableStateFlow<DayChoice?>(null)
    private var loadJob: Job? = null
    private var actionJob: Job? = null

    private val flags = combine(busy, done, actionFailed) { isBusy, isDone, failed -> Triple(isBusy, isDone, failed) }

    val uiState: StateFlow<PlanReviewUiState> = combine(load, language, flags, dayChoice) { l, lang, (isBusy, isDone, failed), choice ->
        when (l) {
            is Load.Loading -> PlanReviewUiState(aiBuilding = l.aiBuilding)
            is Load.Failed -> PlanReviewUiState(phase = PlanReviewPhase.ERROR, aiFailure = l.aiFailure)
            is Load.Ready -> buildState(l.value, lang, isBusy, choice).copy(done = isDone, actionFailed = failed)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanReviewUiState())

    init {
        retry()
    }

    /** Re-reads the app language; exercise names follow it. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    /** Loads the existing proposal or builds a new one; also the "Retry" after a failure. */
    fun retry() {
        if (loadJob?.isActive == true) return
        startLoad(starter = false)
    }

    /** "Use the starter plan" after the AI failed; a second tap is ignored. */
    fun useStarterPlan() {
        if (loadJob?.isActive == true) return
        if ((load.value as? Load.Failed)?.aiFailure == null) return
        startLoad(starter = true)
    }

    private fun startLoad(starter: Boolean) {
        load.value = Load.Loading()
        loadJob = viewModelScope.launch {
            load.value = try {
                Load.Ready(loadPlans(starter))
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiPlanUnavailableException) {
                Log.w(TAG, "The AI plan is unavailable: ${e.reason}")
                Load.Failed(e.reason)
            } catch (e: Exception) {
                Log.w(TAG, "Could not build the plan", e)
                Load.Failed()
            }
        }
    }

    /**
     * Makes the proposal the active plan, then sets `done`; a second tap is ignored. With the extra days chosen the
     * picked days are saved in the profile with the plan, and only a valid set of them is accepted.
     */
    fun accept() = act(allowed = ::acceptable) { loaded ->
        val days = dayChoice.value?.takeIf { loaded.outcome?.offeredDays != null && it.extra }?.picked
        plans.accept(loaded.proposed.id, today(), days)
    }

    private fun acceptable(loaded: Loaded): Boolean {
        val offered = loaded.outcome?.offeredDays ?: return true
        val choice = dayChoice.value ?: return false
        return !choice.extra || DaysOfferUi(offered, 0, true, choice.picked).pickedValid
    }

    /** "Ready for N sessions a week?": the next block on the offered days (the plan is built again). */
    fun chooseExtraDays() = changeDayChoice(extra = true)

    /** "Keep D days": the next block on the current days (the plan is built again). */
    fun keepDays() = changeDayChoice(extra = false)

    /**
     * Adds or removes [day] in the picker; a day is added only while fewer than the offered days are picked. The
     * plan does not change: only the number of days shapes it.
     */
    fun toggleDay(day: DayOfWeek) {
        val count = (load.value as? Load.Ready)?.value?.outcome?.offeredDays ?: return
        val choice = dayChoice.value?.takeIf { it.extra } ?: return
        val picked = when {
            day in choice.picked -> choice.picked - day
            choice.picked.size < count -> choice.picked + day
            else -> return
        }
        dayChoice.value = choice.copy(picked = picked)
    }

    private fun changeDayChoice(extra: Boolean) {
        if (actionJob?.isActive == true || loadJob?.isActive == true) return
        val loaded = (load.value as? Load.Ready)?.value ?: return
        if (loaded.outcome?.offeredDays == null) return
        val previous = dayChoice.value ?: return
        if (previous.extra == extra) return
        dayChoice.value = previous.copy(extra = extra)
        busy.value = true
        actionFailed.value = false
        actionJob = viewModelScope.launch {
            try {
                load.value = Load.Ready(loadPlans(starter = false))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not build the next block", e)
                dayChoice.value = previous
                actionFailed.value = true
            }
            busy.value = false
        }
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    /** "Not now": drops the proposal. */
    fun notNow() = act { loaded -> plans.dismissProposal(loaded.proposed.id) }

    /**
     * "Keep my current plan": the active plan takes the current inputs and the proposal is dropped. Ignored
     * when the active plan has exercises to avoid (the button is hidden then).
     */
    fun keepCurrent() = act(allowed = { !it.conflict }) { loaded ->
        plans.keepCurrent(loaded.profile.uid, PlanRules.signature(loaded.profile, loaded.machineIds))
    }

    private fun act(allowed: (Loaded) -> Boolean = { true }, block: suspend (Loaded) -> Unit) {
        if (actionJob?.isActive == true) return
        val loaded = (load.value as? Load.Ready)?.value?.takeIf(allowed) ?: return
        busy.value = true
        actionFailed.value = false
        actionJob = viewModelScope.launch {
            try {
                block(loaded)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not update the plan", e)
                busy.value = false
                actionFailed.value = true
                return@launch
            }
            done.value = true
        }
    }

    fun errorShown() {
        actionFailed.value = false
    }

    private suspend fun loadPlans(starter: Boolean): Loaded {
        val uid = auth.currentUid.value ?: error("Not signed in")
        val profile = profiles.getLocal(uid) ?: error("No profile for $uid")
        exercises.ensureLoaded()
        val machineIds = machines.exerciseIds(uid)
        val active = plans.observeActive(uid).first()
        if (active != null && NextBlock.isOver(active, today())) return loadNextBlock(profile, machineIds, active)
        // A proposal built from older inputs would ignore what changed since, so it is rebuilt.
        val reusable = if (starter) null else {
            plans.observeProposed(uid).first()?.takeIf {
                it.inputsSignature == PlanRules.signature(profile, machineIds) &&
                    // A starter fallback proposal never stands in for the AI plan: this load asks the AI again.
                    !(machineIds.isNotEmpty() && it.coachNoteKey == COACH_NOTE_AI_FALLBACK)
            }
        }
        val proposed = reusable ?: if (starter) {
            plans.proposeTemplate(profile, machineIds)
        } else {
            // With machines the slow AI call follows: say so before it starts.
            if (machineIds.isNotEmpty()) load.value = Load.Loading(aiBuilding = true)
            plans.propose(profile, machineIds)
        }
        return Loaded(proposed, active, profile, exercises.observeAll().first(), machineIds)
    }

    /**
     * The block is over: the next block is always built again on device (never an older proposal, never the AI),
     * on the chosen days. The extra-days choice starts on the offered days with a suggested week.
     */
    private suspend fun loadNextBlock(profile: Profile, machineIds: Set<String>, active: Plan): Loaded {
        val outcome = plans.blockOutcome(profile) ?: error("No block outcome for ${profile.uid}")
        val offered = outcome.offeredDays
        var days = profile.trainingDays
        if (offered == null) {
            dayChoice.value = null
        } else {
            val suggested = NextBlock.suggestedDays(PlanRules.archetypeFor(profile.focusAreas), offered, profile.trainingDays)
            val choice = dayChoice.value ?: DayChoice(extra = true, picked = suggested)
            dayChoice.value = choice
            // Only the number of days shapes the plan: an unfinished pick builds on the suggested week.
            if (choice.extra) {
                days = choice.picked.takeIf { DaysOfferUi(offered, 0, true, it).pickedValid } ?: suggested
            }
        }
        val proposed = plans.proposeNextBlock(profile, machineIds, days, today())
        return Loaded(proposed, active, profile, exercises.observeAll().first(), machineIds, outcome)
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    private fun buildState(l: Loaded, lang: String, isBusy: Boolean, choice: DayChoice?): PlanReviewUiState {
        val byId = l.library.associateBy { it.id }
        fun name(id: String) = byId[id]?.name?.forLanguage(lang) ?: id
        fun PlanExercise.toUi() = PlanItemUi(exerciseId, name(exerciseId), sets, reps, restSec)
        val days = l.proposed.days.mapIndexed { i, d ->
            PlanDayUi(
                i, d.warmup.map(::name), d.exercises.map { it.toUi() },
                home = d.home?.let { h -> PlanDayUi(i, h.warmup.map(::name), h.exercises.map { it.toUi() }, name = d.name) },
                name = d.name,
                walkMinutes = PlanEstimate.finisherMinutes(d),
            )
        }
        fun DayDiff.toUi(): DayChangesUi = DayChangesUi(
            dayIndex = dayIndex,
            dayName = l.proposed.days.getOrNull(dayIndex)?.name.orEmpty(),
            added = added.map { it.toUi() },
            removed = removed.map { it.toUi() },
            modified = modified.map { (old, new) -> old.toUi() to new.toUi() },
            warmupAdded = warmupAdded.map(::name),
            warmupRemoved = warmupRemoved.map(::name),
            home = home?.toUi(),
            walkChanged = finisherBefore != finisherAfter,
            walkBefore = PlanEstimate.finisherMinutes(finisherBefore),
            walkAfter = PlanEstimate.finisherMinutes(finisherAfter),
        )
        val changes = l.active?.let { active -> PlanDiff.between(active, l.proposed).map { it.toUi() } }.orEmpty()
        return PlanReviewUiState(
            phase = PlanReviewPhase.READY,
            update = l.active != null,
            aiPlan = l.proposed.source == PlanSource.AI,
            conflict = l.conflict,
            coachNote = l.proposed.coachNote,
            coachNoteRes = PlanLabels.coachNote(l.proposed.coachNoteKey),
            days = days,
            changes = changes,
            whyLines = PlanExplanation.lines(
                l.profile, PlanExplanation.machinesUsed(l.proposed, byId, l.machineIds), l.proposed.stage, l.proposed.days.size,
            ),
            busy = isBusy,
            nextBlock = l.outcome?.let { o ->
                NextBlockUi(
                    nextStage = o.nextStage,
                    stageRaised = o.stageRaised,
                    done = o.done,
                    planned = o.planned,
                    offer = o.offeredDays?.let { n ->
                        choice?.let { DaysOfferUi(n, l.profile.trainingDays.size, it.extra, it.picked) }
                    },
                )
            },
        )
    }

    private companion object {
        const val TAG = "PlanReviewViewModel"
    }
}
