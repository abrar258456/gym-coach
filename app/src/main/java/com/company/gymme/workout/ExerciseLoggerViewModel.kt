package com.company.gymme.workout

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.LearningPhase
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.exercise.VideoChoice
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.navigation.Route
import com.company.gymme.plan.PlanLabels
import com.company.gymme.plan.StringLabel
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.plan.model.RepsToken
import com.company.gymme.plan.model.RepsTokens
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.profile.model.NumberInput
import com.company.gymme.profile.model.Place
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.PastSession
import com.company.gymme.workout.model.ProgressionEngine
import com.company.gymme.workout.model.ProgressionReason
import com.company.gymme.workout.model.SetInput
import com.company.gymme.workout.model.StartingLoad
import com.company.gymme.workout.model.SwapCandidates
import com.company.gymme.workout.model.WorkoutDefaults
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.Collator
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The plan's goal for this exercise: [sets] sets of [reps] (already localized text). */
data class LoggerTarget(val sets: Int, val reps: StringLabel)

/** Why the pre-filled numbers went up (or were held back), with the amount; null fields are not part of it. */
data class ProgressionHint(val reason: ProgressionReason, val weightKg: Double?, val reps: Int?, val seconds: Int?)

data class LoggerUiState(
    val loading: Boolean = true,
    val exercise: Exercise? = null,
    val language: String = "en",
    val videoId: String? = null,
    /** Video and setup steps; open until the first set unless the user toggles it. */
    val showHowExpanded: Boolean = true,
    val sets: List<LoggedSet> = emptyList(),
    /** Null for exercises without a plan target (free workouts, added exercises). */
    val target: LoggerTarget? = null,
    /** A body-weight-capable dumbbell move for a user without dumbbells: 0 kg is fine. */
    val bodyweightOk: Boolean = false,
    /** Number of the next set to log while it is within the target; null otherwise. */
    val nextSet: Int? = null,
    val weightText: String = "",
    val repsText: String = "",
    val durationText: String = "",
    /** Explains the latest pre-fill; cleared as soon as the user edits a field. */
    val hint: ProgressionHint? = null,
    val canLog: Boolean = false,
    val choosingEffort: Boolean = false,
    /** Stopped because of pain: no more sets in this session. */
    val stopped: Boolean = false,
    val painCard: Boolean = false,
    /** Stopped for pain and alternatives may be offered: never for cardio (warm-up cardio or the finisher walk). */
    val canSwap: Boolean = false,
    /** Alternatives after pain or for a busy machine; null while the list is closed, empty when nothing fits. */
    val swapOptions: List<Exercise>? = null,
    /** A working MACHINE or CABLE exercise (not the finisher walk) with no set yet: its machine may be busy. */
    val canMarkBusy: Boolean = false,
    /** The "machine busy" choices (do it later, replace for today) are open. */
    val busySheet: Boolean = false,
    /** Seconds counted by the running hold timer; null when it is not running. */
    val stopwatchSec: Int? = null,
    val rest: Int? = null,
    val canUndo: Boolean = false,
    /** The "How to pick the weight?" link: an exercise with a weight, before its first set. */
    val weightHelp: Boolean = false,
    /** The "How to pick the weight" card is open over the logger. */
    val weightHelpOpen: Boolean = false,
    /** The session's exercise is missing from the library: nothing to log. */
    val notFound: Boolean = false,
    /** The session no longer exists or is finished: the screen leaves. */
    val gone: Boolean = false,
)

/** What the user typed and the panels they opened; lives only in memory. */
private data class Local(
    val prefilled: Boolean = false,
    /** Read with the exercise: see [LoggerUiState.bodyweightOk]. */
    val bodyweightOk: Boolean = false,
    val weightText: String = "",
    val repsText: String = "",
    val durationText: String = "",
    val hint: ProgressionHint? = null,
    val choosingEffort: Boolean = false,
    /** null follows the default (open until the first set). */
    val showHow: Boolean? = null,
    val painCardClosed: Boolean = false,
    val swapOptions: List<Exercise>? = null,
    val busyOpen: Boolean = false,
    val weightHelpOpen: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ExerciseLoggerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val workouts: WorkoutRepository,
    private val exercises: ExerciseRepository,
    private val profiles: ProfileRepository,
    private val machines: GymMachineRepository,
    private val learningPhase: LearningPhase,
    private val restTimer: RestTimer,
    private val clock: Clock,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<Route.WorkoutExercise>()
    private val sessionId = route.sessionId
    private val slot = route.slot
    private val local = MutableStateFlow(Local())
    private val language = MutableStateFlow(currentLanguage())
    private val stopwatchStartedAt = MutableStateFlow<Long?>(null)
    private val notFound = MutableStateFlow(false)

    // Set once the exercise and its history are read; actions before that are ignored.
    private var exercise: Exercise? = null
    private var history: List<PastSession> = emptyList()
    private var targetSets: Int? = null
    private var warmup = false
    private var dumbbellsMaxKg: Int? = null
    private var learning = false
    /** The session is a planned one in its plan's lighter week: the first set starts lighter. */
    private var lighterWeek = false
    private var targetToken: RepsToken? = null
    private var bodyweight = false
    /** The profile's first weight, used only while the exercise has never been logged. */
    private var startingKg: Double? = null
    private var saveJob: Job? = null
    private var undoJob: Job? = null
    private var swapJob: Job? = null
    private var laterJob: Job? = null

    private val stopwatch = stopwatchStartedAt.flatMapLatest { start ->
        if (start == null) {
            flowOf(null)
        } else {
            flow<Int?> {
                while (true) {
                    emit(((clock.now() - start) / 1000).toInt().coerceAtLeast(0))
                    delay(TICK_MS)
                }
            }
        }
    }

    val uiState: StateFlow<LoggerUiState> = combine(
        workouts.observeSession(sessionId),
        exercises.observeAll(),
        restTimer.remaining(),
        stopwatch,
        combine(local, language, notFound, ::Triple),
    ) { session, library, rest, watch, (l, lang, missing) ->
        val entry = session?.exercises?.firstOrNull { it.slot == slot }
        if (session == null || session.finishedAt != null || entry == null) {
            return@combine LoggerUiState(loading = false, gone = true)
        }
        if (missing) return@combine LoggerUiState(loading = false, language = lang, notFound = true)
        val exercise = library.firstOrNull { it.id == entry.exerciseId }
        val sets = session.sets.filter { it.slot == slot }
        val stopped = entry.stopped
        val canMarkBusy = exercise != null && exercise.equipment in BUSY_EQUIPMENT && sets.isEmpty() && !stopped &&
            !WorkoutDefaults.isCardio(exercise) && !WorkoutDefaults.isWarmup(session.exercises, slot)
        val weightHelp = exercise != null && WorkoutDefaults.hasWeight(exercise) && sets.isEmpty() && !stopped
        LoggerUiState(
            loading = !l.prefilled || exercise == null,
            exercise = exercise,
            language = lang,
            videoId = exercise?.let { VideoChoice.pick(it.videoIds, lang) },
            showHowExpanded = l.showHow ?: sets.isEmpty(),
            sets = sets,
            target = target(entry),
            bodyweightOk = l.bodyweightOk,
            nextSet = target(entry)?.let { (sets.size + 1).takeIf { n -> n <= it.sets } },
            weightText = l.weightText,
            repsText = l.repsText,
            durationText = l.durationText,
            hint = l.hint,
            canLog = exercise != null && !stopped &&
                parse(exercise, l)?.let { WorkoutDefaults.isValid(exercise, it) } == true,
            choosingEffort = l.choosingEffort && !stopped,
            stopped = stopped,
            painCard = stopped && !l.painCardClosed,
            canSwap = stopped && exercise != null && !WorkoutDefaults.isCardio(exercise),
            swapOptions = l.swapOptions,
            canMarkBusy = canMarkBusy,
            busySheet = l.busyOpen && canMarkBusy,
            stopwatchSec = watch,
            rest = rest,
            canUndo = sets.isNotEmpty(),
            weightHelp = weightHelp,
            weightHelpOpen = l.weightHelpOpen && weightHelp,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LoggerUiState(language = language.value))

    init {
        viewModelScope.launch {
            try {
                val session = workouts.observeSession(sessionId).first() ?: return@launch
                val entry = session.exercises.firstOrNull { it.slot == slot } ?: return@launch
                val found = exercises.get(entry.exerciseId)
                if (found == null) {
                    notFound.value = true
                    return@launch
                }
                warmup = WorkoutDefaults.isWarmup(session.exercises, slot)
                history = workouts.progressionHistory(session.uid, found.id, sessionId, warmup)
                targetToken = entry.targetReps?.let(RepsTokens::parse)
                targetSets = entry.targetSets
                val profile = profiles.observe(session.uid).first()
                // The equipment of the session's place: at home the home dumbbells, never the gym's.
                val equipment = profile?.let { PlanRules.equipmentAt(it, session.place) }
                dumbbellsMaxKg = equipment?.dumbbellsMaxKg
                bodyweight = PlanRules.isBodyweightCapable(found.id) && dumbbellsMaxKg == null
                val today = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()
                learning = LearningPhase.isLearning(learningPhase.learningPhaseStart(session.uid), today)
                lighterWeek = workouts.isLighterWeek(session)
                // A warm-up slot is not a working set: no working-set starting load there.
                startingKg = profile?.takeIf { !warmup && history.none { it.sets.isNotEmpty() } }
                    ?.let { StartingLoad.suggest(found, it.copy(availableEquipment = equipment), learning) }
                exercise = found
                prefill(found, session.sets.filter { it.slot == slot })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not load the exercise", e)
            }
        }
    }

    /** Re-reads the app language; names, steps and video recompute if it changed. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    fun onWeight(text: String) = local.update { it.copy(weightText = text, hint = null) }

    fun onReps(text: String) = local.update { it.copy(repsText = text, hint = null) }

    fun onDuration(text: String) = local.update { it.copy(durationText = text, hint = null) }

    /** First tap of logging: asks for the effort when the inputs are valid. */
    fun logSet() {
        val e = exercise ?: return
        if (validInput(e) == null || uiState.value.stopped) return
        local.update { it.copy(choosingEffort = true) }
    }

    fun cancelEffort() = local.update { it.copy(choosingEffort = false) }

    /** Saves the set with [effort]; a second tap while saving is ignored. */
    fun onEffort(effort: Effort) {
        val e = exercise ?: return
        if (saveJob?.isActive == true || !local.value.choosingEffort) return
        val input = validInput(e) ?: return
        saveJob = viewModelScope.launch {
            try {
                val saved = workouts.logSet(sessionId, slot, input, effort)
                val session = workouts.observeSession(sessionId).first()
                val sets = session?.sets.orEmpty().filter { it.slot == slot }
                val entries = session?.exercises.orEmpty()
                // Warm-up moves start no rest; otherwise the plan's rest wins over the default.
                val restSec = if (WorkoutDefaults.isWarmup(entries, slot)) {
                    null
                } else {
                    entries.firstOrNull { it.slot == slot }?.restSec ?: WorkoutDefaults.restSec(e)
                }
                local.update {
                    // The first set collapses "Show how" again, even if the user opened it before.
                    it.copy(choosingEffort = false, showHow = if (saved.setNumber == 1) null else it.showHow)
                }
                if (effort == Effort.PAIN) {
                    local.update { it.copy(painCardClosed = false) }
                } else {
                    if (session?.manual != true) restSec?.let(restTimer::start)
                }
                prefill(e, sets)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                // The session is gone, finished or the exercise is stopped; the state shows why.
                Log.w(TAG, "Could not log the set", ex)
                local.update { it.copy(choosingEffort = false) }
            }
        }
    }

    fun undoLastSet() {
        if (undoJob?.isActive == true) return
        undoJob = viewModelScope.launch {
            try {
                // A set still being saved is the one to undo.
                saveJob?.join()
                val e = exercise ?: return@launch
                val before = workouts.observeSession(sessionId).first()?.sets.orEmpty().filter { it.slot == slot }
                workouts.undoLastSet(sessionId, slot)
                val sets = workouts.observeSession(sessionId).first()?.sets.orEmpty().filter { it.slot == slot }
                val undone = before.lastOrNull()
                if (sets.isEmpty() && undone != null && history.none { it.sets.isNotEmpty() }) {
                    // Nothing else is known: keep the undone set's own numbers instead of emptying the fields.
                    local.update {
                        it.copy(
                            weightText = undone.weightKg?.let(WorkoutFormat::weightText).orEmpty(),
                            repsText = undone.reps?.let(::number).orEmpty(),
                            durationText = undone.durationSec?.let(::number).orEmpty(),
                            hint = null,
                        )
                    }
                } else {
                    prefill(e, sets)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not undo the set", e)
            }
        }
    }

    fun openWeightHelp() {
        if (uiState.value.weightHelp) local.update { it.copy(weightHelpOpen = true) }
    }

    fun closeWeightHelp() = local.update { it.copy(weightHelpOpen = false) }

    fun toggleShowHow() = local.update { it.copy(showHow = !uiState.value.showHowExpanded) }

    fun startStopwatch() {
        stopwatchStartedAt.value = clock.now()
    }

    /** Stops the hold timer and puts the elapsed seconds, within the valid range, in the field. */
    fun stopStopwatch() {
        val start = stopwatchStartedAt.value ?: return
        stopwatchStartedAt.value = null
        val seconds = ((clock.now() - start) / 1000).toInt()
            .coerceIn(WorkoutDefaults.DURATION_RANGE.first, WorkoutDefaults.DURATION_RANGE.last)
        local.update { it.copy(durationText = number(seconds), hint = null) }
    }

    /**
     * Lists alternatives for this exercise (stopped for pain, or its machine is busy): only what the session's
     * place offers (at the gym the confirmed machines, at home no machine at all) and its equipment allows.
     */
    fun openSwap() {
        val stopped = exercise ?: return
        if (swapJob?.isActive == true) return
        swapJob = viewModelScope.launch {
            try {
                val session = workouts.observeSession(sessionId).first() ?: return@launch
                val profile = profiles.observe(session.uid).first()
                val machineIds = if (session.place == Place.GYM) machines.exerciseIds(session.uid) else emptySet()
                val available = exercises.observeAll().first().filter {
                    if (profile != null) {
                        PlanRules.suits(it, profile, machineIds, session.place)
                    } else {
                        PlanRules.isAvailable(it, null, machineIds, session.place)
                    }
                }
                val lang = language.value
                val options = SwapCandidates.pick(
                    stopped = stopped,
                    all = available,
                    injuries = profile?.injuries.orEmpty(),
                    inSession = session.exercises.map { it.exerciseId }.toSet(),
                    nameOf = { it.name.forLanguage(lang) },
                    collator = Collator.getInstance(Locale.forLanguageTag(lang)),
                )
                local.update { it.copy(swapOptions = options) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not list alternatives", e)
            }
        }
    }

    fun closeSwap() = local.update { it.copy(swapOptions = null) }

    /**
     * Inserts [exerciseId] right after this exercise and reports its slot. Only from the open list, which
     * closes at once, so a second tap is ignored.
     */
    fun pickSwap(exerciseId: String, onOpened: (slot: Int) -> Unit) {
        if (swapJob?.isActive == true || local.value.swapOptions == null) return
        local.update { it.copy(swapOptions = null) }
        swapJob = viewModelScope.launch {
            val newSlot = try {
                workouts.insertAfter(sessionId, slot, exerciseId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The session is gone or finished; the screen leaves on its own.
                Log.w(TAG, "Could not swap to $exerciseId", e)
                return@launch
            }
            onOpened(newSlot)
        }
    }

    fun openBusy() {
        if (uiState.value.canMarkBusy) local.update { it.copy(busyOpen = true) }
    }

    fun closeBusy() = local.update { it.copy(busyOpen = false) }

    /**
     * The machine is busy: moves this exercise to the end of today's session, then [onDone] (back to the
     * overview). Ignored once a set is logged, and while a move is running.
     */
    fun doLater(onDone: () -> Unit) {
        if (laterJob?.isActive == true) return
        local.update { it.copy(busyOpen = false) }
        laterJob = viewModelScope.launch {
            try {
                if (!workouts.moveToEnd(sessionId, slot)) return@launch
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The session is gone or finished; the screen leaves on its own.
                Log.w(TAG, "Could not move the exercise", e)
                return@launch
            }
            onDone()
        }
    }

    /** The machine is busy: lists alternatives; the one picked is added to today's session only. */
    fun replaceForToday() {
        local.update { it.copy(busyOpen = false) }
        openSwap()
    }

    fun closePainCard() = local.update { it.copy(painCardClosed = true, swapOptions = null) }

    fun extendRest() = restTimer.extend(WorkoutDefaults.REST_EXTEND_SEC)

    fun skipRest() = restTimer.skip()

    private fun prefill(e: Exercise, setsOfSlot: List<LoggedSet>) {
        val suggestion = ProgressionEngine.next(
            e, setsOfSlot, history, targetToken, targetSets, warmup, bodyweight, dumbbellsMaxKg, learning, startingKg,
            lighterWeek,
        )
        val input = suggestion.input
        // A learning-phase hold has a reason but no amount.
        val hint = suggestion.reason?.let { ProgressionHint(it, suggestion.step?.weightKg, suggestion.step?.reps, suggestion.step?.durationSec) }
        local.update {
            it.copy(
                prefilled = true,
                bodyweightOk = bodyweight,
                weightText = input.weightKg?.let(WorkoutFormat::weightText).orEmpty(),
                repsText = input.reps?.let(::number).orEmpty(),
                durationText = input.durationSec?.let(::number).orEmpty(),
                hint = hint,
            )
        }
    }

    private fun validInput(e: Exercise): SetInput? =
        parse(e, local.value)?.takeIf { WorkoutDefaults.isValid(e, it) }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    private companion object {
        const val TAG = "ExerciseLoggerViewModel"
        const val TICK_MS = 1_000L
        val BUSY_EQUIPMENT = setOf(Equipment.MACHINE, Equipment.CABLE)

        /** Reads only the fields that fit the exercise; null when one of them is unreadable. */
        fun parse(e: Exercise, l: Local): SetInput? {
            val weight = if (WorkoutDefaults.hasWeight(e)) {
                NumberInput.parseDecimal(l.weightText, WorkoutDefaults.WEIGHT_RANGE) ?: return null
            } else {
                null
            }
            return if (WorkoutDefaults.isDuration(e)) {
                val seconds = NumberInput.parseInt(l.durationText, WorkoutDefaults.DURATION_RANGE) ?: return null
                SetInput(weight, null, seconds)
            } else {
                val reps = NumberInput.parseInt(l.repsText, WorkoutDefaults.REPS_RANGE) ?: return null
                SetInput(weight, reps, null)
            }
        }

        /** Both parts are needed to show a target; an unreadable reps token is shown as typed. */
        fun target(entry: SessionExercise): LoggerTarget? {
            val sets = entry.targetSets ?: return null
            val reps = entry.targetReps ?: return null
            return LoggerTarget(sets, PlanLabels.reps(reps))
        }

        fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)
    }
}
