package com.company.gymme.today

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.plan.PlanRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.LearningPhase
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.plan.model.ExpressSession
import com.company.gymme.plan.model.NextBlock
import com.company.gymme.plan.model.Plan
import com.company.gymme.plan.model.PlanConflicts
import com.company.gymme.plan.model.PlanDay
import com.company.gymme.plan.model.PlanDayVariant
import com.company.gymme.plan.model.PlanEstimate
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.plan.model.PlanSource
import com.company.gymme.plan.model.WeekGuide
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile
import com.company.gymme.workout.WorkoutFormat
import com.company.gymme.workout.model.WorkoutSession
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class SessionSummary(val id: String, val startedAt: Long, val minutes: Int, val exercises: Int, val sets: Int)

/** An exercise the express session keeps: its sets in the full day and in the short one. */
data class ExpressItem(val name: String, val fullSets: Int, val sets: Int, val reps: String)

/** What the express session does and leaves out, shown before it starts; [restSec] is its shortened rest, if any. */
data class ExpressPreview(
    val minutes: Int,
    val kept: List<ExpressItem>,
    val removed: List<String>,
    val walkMinutes: Int?,
    val restSec: Int?,
)

enum class TodayMode { TRAIN, REST, DONE }

/**
 * The plan day Today offers: on a training day ([TodayMode.TRAIN]) the one to do now, otherwise the next one.
 * [exerciseIds] are the day's working exercises;
 * [walkTip] suggests a walk to a fat-loss user on a day without training. The counts, duration and focus areas
 * describe the day for the Home hero card ([PlanEstimate]), with this week's sets ([WeekGuide]).
 */
data class TodayPlan(
    val planId: String,
    val dayIndex: Int,
    val exerciseIds: List<String>,
    val mode: TodayMode,
    val walkTip: Boolean,
    val exerciseCount: Int = 0,
    val setCount: Int = 0,
    val estimatedMinutes: Int = 0,
    val focusAreas: List<FocusArea> = emptyList(),
    /** The day's main muscles, for the hero's body map. */
    val muscles: Set<Muscle> = emptySet(),
    val dayName: String = "",
    val walkMinutes: Int? = null,
    /** The 20-minute version of the day; null when the day is already that short. */
    val express: ExpressPreview? = null,
)

data class TodayUiState(
    val loading: Boolean = true,
    val now: Long = 0,
    val active: SessionSummary? = null,
    val recent: List<SessionSummary> = emptyList(),
    val plan: TodayPlan? = null,
    /** The first 14 days after the user's first finished session; also before any. */
    val learningPhase: Boolean = false,
    /** Signed in with a profile but no active plan. */
    val needsStarterPlan: Boolean = false,
    /** No active plan yet, but a plan may still come from the first plans pull (reinstall): wait for it. */
    val checkingPlan: Boolean = false,
    /** The gym equipment questions were answered, so getting a plan goes straight to the review. */
    val equipmentKnown: Boolean = false,
    /** The active plan was built from other inputs than the current profile's. */
    val profileChanged: Boolean = false,
    /** Confirmed machines exist but the active plan is still a starter plan: offer a plan built for the gym. */
    val machinesReady: Boolean = false,
    /**
     * The active plan's days at today's place have exercises to avoid with the profile's injuries or equipment:
     * no planned session starts there until an updated plan is accepted.
     */
    val planConflict: Boolean = false,
    /** Where today's session happens: the place chosen on Home or in the start sheet, else the profile's usual one. */
    val place: Place = Place.GYM,
    /**
     * Today is after the active plan's end date: Home and Programme offer the next block. The plan stays active
     * (training never stops) until the next one is accepted.
     */
    val blockOver: Boolean = false,
    /** This week's note and dose; null without a plan, outside its dates and once the block is over. */
    val weekGuide: WeekGuide? = null,
)

/** An in-progress session counts its minutes up to [now]. */
fun WorkoutSession.toSummary(now: Long) = SessionSummary(
    id = id,
    startedAt = startedAt,
    minutes = WorkoutFormat.minutes(startedAt, finishedAt ?: now),
    exercises = loggedExerciseCount,
    sets = sets.size,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val workouts: WorkoutRepository,
    private val plans: PlanRepository,
    private val machines: GymMachineRepository,
    private val profiles: ProfileRepository,
    private val exercises: ExerciseRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    private val clock: Clock,
    private val learningPhase: LearningPhase,
) : ViewModel() {
    /** What the plan cards need; re-read whenever the profile, the plans or the sessions change. */
    private class PlanInputs(
        val profile: Profile?,
        val plan: Plan?,
        val lastPlanDayId: String?,
        val lastPlannedFinishedAt: Long?,
        val learningStart: LocalDate?,
        val library: Map<String, Exercise>,
        val profileChanged: Boolean,
        val machinesReady: Boolean,
        val conflicts: PlanConflicts,
        val pullSettled: Boolean,
        /** The home version of each plan day ([PlanRepository.homeDays]); empty without a plan or a profile. */
        val homeDays: List<PlanDayVariant>,
        /** The start of the user's first plan, for the first block's learning week ([WeekGuide.isFirstBlock]). */
        val firstPlanStart: LocalDate?,
    )

    private val language = MutableStateFlow(currentLanguage())
    // Null until the user picks a place: the profile's usual place applies. Never stored.
    private val selectedPlace = MutableStateFlow<Place?>(null)
    @Volatile private var startJob: Job? = null

    // The plan id and profile signature last found to need a review, so the plan is not rebuilt on every change.
    private var reviewNeeded: Pair<String, String>? = null

    val uiState: StateFlow<TodayUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(TodayUiState(loading = false, now = clock.now()))
            } else {
                combine(
                    workouts.observeActive(uid), workouts.observeRecent(uid), ticker(), planInputs(uid),
                    combine(language, selectedPlace, ::Pair),
                ) { active, recent, now, inputs, (lang, selected) ->
                    val state = TodayUiState(
                        loading = false,
                        now = now,
                        active = active?.toSummary(now),
                        recent = recent.map { it.toSummary(now) },
                    )
                    withPlan(state, inputs, selected, lang)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    /** Re-reads the app language; exercise names follow it. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    /** Today's place on Home and in the start sheet, for this screen's life only (the profile keeps the usual one). */
    fun selectPlace(place: Place) {
        selectedPlace.value = place
    }

    /**
     * Starts a free workout at today's place (or finds the one in progress) and reports its id; a second tap while
     * starting is ignored.
     */
    fun start(onStarted: (String) -> Unit) = launchStart(onStarted) { uid ->
        workouts.startSession(uid, planDayId = null, exerciseIds = emptyList(), place = placeFor(profiles.observe(uid).first()))
    }

    /**
     * Starts the next day of the active plan (also "Train anyway") at today's place, or finds the session in
     * progress, and reports its id; a second tap while starting is ignored. At home the day is its home version
     * ([PlanRepository.homeDays]: computed for this session when the plan has none; the plan never changes).
     */
    fun startPlanned(onStarted: (String) -> Unit) = startPlanDay(express = false, onStarted)

    /** [startPlanned] with the day's 20-minute version ([TodayPlan.express]); it counts as that plan day. */
    fun startExpress(onStarted: (String) -> Unit) = startPlanDay(express = true, onStarted)

    private fun startPlanDay(express: Boolean, onStarted: (String) -> Unit) = launchStart(onStarted) { uid ->
        val plan = plans.observeActive(uid).first() ?: return@launchStart null
        // Never a planned session with exercises to avoid; the screen offers a review instead.
        val profile = profiles.observe(uid).first()
        val library = exercises.observeAll().first().associateBy { it.id }
        val machineIds = machines.exerciseIds(uid)
        val machinesSettled = machines.observePullSettled(uid).first()
        val judged = if (machinesSettled) machineIds else allMachineIds(library)
        val place = placeFor(profile)
        // Only the chosen place's days count: a home variant that no longer fits never blocks the gym.
        if (profile != null && PlanRules.conflictsByPlace(plan, profile, judged, library).at(place).isNotEmpty()) {
            return@launchStart null
        }
        val dayIndex = plans.nextDayIndex(plan, plans.lastPlanDayId(uid, plan.id))
        val homeDay = if (place == Place.HOME && profile != null) plans.homeDays(plan, profile)[dayIndex] else null
        workouts.startPlannedSession(uid, plan, dayIndex, place = place, homeDay = homeDay, profile = profile, express = express)
    }

    private fun placeFor(profile: Profile?): Place = selectedPlace.value ?: profile?.defaultPlace ?: Place.GYM

    // One start at a time, whichever button was tapped; a null id (nothing to start) reports nothing.
    private fun launchStart(onStarted: (String) -> Unit, block: suspend (uid: String) -> String?) {
        if (startJob?.isActive == true) return
        val uid = auth.currentUid.value ?: return
        // Lazy start: the job is visible to a second tap before any of its code runs.
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val id = try {
                block(uid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not start a workout", e)
                null
            } ?: return@launch
            onStarted(id)
        }
        startJob = job
        job.start()
    }

    // Recent sessions only serve as the signal that sessions changed.
    private fun planInputs(uid: String): Flow<PlanInputs> = combine(
        profiles.observe(uid), plans.observeActive(uid), workouts.observeRecent(uid), exercises.observeAll(),
        combine(
            plans.observePullSettled(uid), machines.observeExerciseIds(uid), machines.observePullSettled(uid),
        ) { settled, ids, machinesSettled -> Triple(settled, ids, machinesSettled) },
    ) { profile, plan, _, library, (pullSettled, machineIds, machinesSettled) ->
        val byId = library.associateBy { it.id }
        // Until the machines are pulled the list may be incomplete: judge as if every machine were there, so only
        // machine-caused conflicts (and a changed signature) are unknown; injuries and other equipment still count.
        val conflicts = if (plan != null && profile != null) {
            PlanRules.conflictsByPlace(plan, profile, if (machinesSettled) machineIds else allMachineIds(byId), byId)
        } else {
            PlanConflicts()
        }
        val profileChanged = when {
            !machinesSettled -> false
            plan == null || profile == null || plan.inputsSignature == PlanRules.signature(profile, machineIds) -> false
            // Exercises to avoid always mean another plan; otherwise the rebuilt plan may be the same one.
            conflicts.all.isNotEmpty() -> true
            else -> !adoptedSignature(plan, profile, machineIds)
        }
        val machinesReady = profileChanged && machineIds.isNotEmpty() && plan?.source == PlanSource.TEMPLATE
        PlanInputs(
            profile = profile,
            plan = plan,
            lastPlanDayId = plan?.let { plans.lastPlanDayId(uid, it.id) },
            lastPlannedFinishedAt = plans.lastPlannedFinishedAt(uid),
            learningStart = learningPhase.learningPhaseStart(uid),
            library = byId,
            profileChanged = profileChanged,
            machinesReady = machinesReady,
            conflicts = conflicts,
            pullSettled = pullSettled,
            homeDays = if (plan != null && profile != null) plans.homeDays(plan, profile) else emptyList(),
            firstPlanStart = plans.firstPlanStart(uid),
        )
    }

    private fun allMachineIds(library: Map<String, Exercise>): Set<String> =
        library.values.filter { it.equipment == Equipment.MACHINE || it.equipment == Equipment.CABLE }.mapTo(mutableSetOf()) { it.id }

    /**
     * Whether the active plan just took [profile]'s signature because a plan rebuilt from it is the same
     * ([PlanRepository.adoptSignatureIfUnchanged]); the stored plan then changes and is read again.
     */
    private suspend fun adoptedSignature(plan: Plan, profile: Profile, machineIds: Set<String>): Boolean {
        val key = plan.id to PlanRules.signature(profile, machineIds)
        if (reviewNeeded == key) return false
        val adopted = try {
            plans.adoptSignatureIfUnchanged(profile, machineIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not compare the plan with a rebuilt one", e)
            false
        }
        if (!adopted) reviewNeeded = key
        return adopted
    }

    private fun withPlan(state: TodayUiState, inputs: PlanInputs, selected: Place?, lang: String): TodayUiState {
        val profile = inputs.profile ?: return state
        val zone = ZoneId.systemDefault()
        val today = localDate(state.now, zone)
        val plan = inputs.plan
        val place = selected ?: profile.defaultPlace
        val guide = plan?.let { WeekGuide.forPlan(it, today, inputs.firstPlanStart) }
        return state.copy(
            place = place,
            plan = plan?.let { todayPlan(it, profile, inputs, today, zone, place, guide, lang) },
            learningPhase = LearningPhase.isLearning(inputs.learningStart, today),
            needsStarterPlan = plan == null,
            checkingPlan = plan == null && !inputs.pullSettled,
            equipmentKnown = profile.availableEquipment != null,
            profileChanged = inputs.profileChanged,
            machinesReady = inputs.machinesReady,
            planConflict = inputs.conflicts.at(place).isNotEmpty(),
            blockOver = plan != null && NextBlock.isOver(plan, today),
            weekGuide = guide,
        )
    }

    // Rotation, not weekday: the next day follows the last one done, so a missed session never doubles up.
    private fun todayPlan(
        plan: Plan,
        profile: Profile,
        inputs: PlanInputs,
        today: LocalDate,
        zone: ZoneId,
        place: Place,
        guide: WeekGuide?,
        lang: String,
    ): TodayPlan? {
        val dayIndex = plans.nextDayIndex(plan, inputs.lastPlanDayId)
        val gymDay = plan.days.getOrNull(dayIndex) ?: return null
        // The hero describes the session at today's place.
        val placeDay = inputs.homeDays.getOrNull(dayIndex)?.takeIf { place == Place.HOME }
            ?.let { gymDay.copy(warmup = it.warmup, exercises = it.exercises, finisher = null) }
            ?: gymDay
        // This week's sets, as the session will start with them.
        val day = guide?.let { placeDay.copy(exercises = it.dose.applyTo(placeDay.exercises)) } ?: placeDay
        // The latest planned session of any plan is the one to check: if any finished today, it did.
        val doneToday = inputs.lastPlannedFinishedAt?.let { localDate(it, zone) == today } == true
        val mode = when {
            doneToday -> TodayMode.DONE
            today.dayOfWeek in profile.trainingDays -> TodayMode.TRAIN
            else -> TodayMode.REST
        }
        val ids = day.exercises.map { it.exerciseId }
        return TodayPlan(
            planId = plan.id,
            dayIndex = dayIndex,
            exerciseIds = ids,
            mode = mode,
            walkTip = Goal.LOSE_FAT in profile.goals && mode != TodayMode.TRAIN,
            exerciseCount = day.exercises.size,
            setCount = PlanEstimate.setCount(day),
            estimatedMinutes = PlanEstimate.minutes(day, inputs.library),
            focusAreas = PlanEstimate.focusAreas(day, inputs.library),
            muscles = PlanEstimate.muscles(day, inputs.library),
            dayName = gymDay.name,
            walkMinutes = PlanEstimate.finisherMinutes(day),
            express = express(day, profile, inputs.library, lang),
        )
    }

    private fun express(day: PlanDay, profile: Profile, library: Map<String, Exercise>, lang: String): ExpressPreview? {
        val short = ExpressSession.of(PlanDayVariant(day.warmup, day.exercises), library, profile) ?: return null
        fun name(id: String) = library[id]?.name?.forLanguage(lang) ?: id
        // The short day keeps the full day's order, and an exercise is there once.
        val full = day.exercises.associateBy { it.exerciseId }
        val keptIds = short.exercises.map { it.exerciseId }.toSet()
        return ExpressPreview(
            minutes = ExpressSession.minutes(short, library),
            kept = short.exercises.map { ExpressItem(name(it.exerciseId), full.getValue(it.exerciseId).sets, it.sets, it.reps) },
            removed = day.exercises.map { it.exerciseId }.filter { it !in keptIds }.map(::name),
            walkMinutes = PlanEstimate.finisherMinutes(day),
            restSec = short.exercises.filter { it.restSec < full.getValue(it.exerciseId).restSec }.maxOfOrNull { it.restSec },
        )
    }

    private fun localDate(epochMs: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    // Refreshes the minutes of the active card while someone is looking at the screen.
    private fun ticker(): Flow<Long> = flow {
        while (true) {
            emit(clock.now())
            delay(TICK_MS)
        }
    }

    private companion object {
        const val TAG = "TodayViewModel"
        const val TICK_MS = 30_000L
    }
}
