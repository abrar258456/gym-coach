package com.company.gymme.workout

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.navigation.Route
import com.company.gymme.workout.model.WorkoutDefaults
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WorkoutExerciseRow(
    val slot: Int,
    val exerciseId: String,
    val name: String,
    val equipment: Equipment,
    val sets: Int,
    /** Planned number of sets; null for exercises outside the plan. */
    val targetSets: Int?,
    val stopped: Boolean,
    /** A working exercise with no set yet that is not last: it can wait until the end of the session. */
    val canDoLater: Boolean = false,
    /** A working exercise with no set yet: another one can take its place for today. */
    val canReplace: Boolean = false,
)

data class FinishSummary(val minutes: Int, val exercises: Int, val sets: Int)

data class WorkoutUiState(
    val loading: Boolean = true,
    val elapsed: String = "",
    val rows: List<WorkoutExerciseRow> = emptyList(),
    val rest: Int? = null,
    /** Start time of a hand-added past session; null for a live one. */
    val manualStartedAt: Long? = null,
    val confirmDiscard: Boolean = false,
    val confirmEmptyFinish: Boolean = false,
    val summary: FinishSummary? = null,
    /** Alternatives for the row being replaced; null while the list is closed, empty when nothing fits. */
    val swapOptions: List<Exercise>? = null,
    val language: String = "en",
    /** Offers, once, to show the rest timer as a notification. */
    val askRestNotice: Boolean = false,
    /** The session no longer exists or is finished: the screen leaves. */
    val gone: Boolean = false,
)

/** Dialogs and the summary, which live only in memory. */
private data class Overlay(
    val confirmDiscard: Boolean = false,
    val confirmEmptyFinish: Boolean = false,
    val summary: FinishSummary? = null,
    val swap: Swap? = null,
)

/** The row being replaced and what can take its place. */
private data class Swap(val slot: Int, val options: List<Exercise>)

@HiltViewModel
class WorkoutViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val workouts: WorkoutRepository,
    exercises: ExerciseRepository,
    private val swaps: SwapFinder,
    private val restTimer: RestTimer,
    private val restPermission: RestPermission,
    private val clock: Clock,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
) : ViewModel() {
    private val sessionId = savedStateHandle.toRoute<Route.Workout>().sessionId
    private val overlay = MutableStateFlow(Overlay())
    private val language = MutableStateFlow(currentLanguage())

    // Ticks only while the screen is subscribed (see WhileSubscribed below).
    private val ticker: Flow<Long> = flow {
        while (true) {
            emit(clock.now())
            delay(TICK_MS)
        }
    }

    val uiState: StateFlow<WorkoutUiState> = combine(
        workouts.observeSession(sessionId),
        exercises.observeAll(),
        restTimer.remaining(),
        ticker,
        combine(overlay, language, restPermission.ask, ::Triple),
    ) { session, library, rest, now, (over, lang, askNotice) ->
        if (session == null || session.finishedAt != null) {
            // A finished session keeps the screen while its summary is shown.
            return@combine WorkoutUiState(loading = false, summary = over.summary, gone = over.summary == null)
        }
        val byId = library.associateBy { it.id }
        val lastSlot = session.exercises.lastOrNull()?.slot
        WorkoutUiState(
            loading = false,
            elapsed = WorkoutFormat.elapsed(now - session.startedAt),
            rows = session.exercises.map { e ->
                val exercise = byId[e.exerciseId]
                val sets = session.sets.count { it.slot == e.slot }
                WorkoutExerciseRow(
                    slot = e.slot,
                    exerciseId = e.exerciseId,
                    name = exercise?.name?.forLanguage(lang) ?: e.exerciseId,
                    // Unknown ids only happen with a stale library; the tag is cosmetic there.
                    equipment = exercise?.equipment ?: Equipment.BODYWEIGHT,
                    sets = sets,
                    targetSets = e.targetSets,
                    stopped = e.stopped,
                    canDoLater = sets == 0 && e.slot != lastSlot &&
                        !WorkoutDefaults.isWarmup(session.exercises, e.slot),
                    canReplace = sets == 0 && !e.stopped && exercise != null && !WorkoutDefaults.isCardio(exercise) &&
                        !WorkoutDefaults.isWarmup(session.exercises, e.slot),
                )
            },
            rest = if (session.manual) null else rest,
            manualStartedAt = if (session.manual) session.startedAt else null,
            confirmDiscard = over.confirmDiscard,
            confirmEmptyFinish = over.confirmEmptyFinish,
            summary = over.summary,
            swapOptions = over.swap?.options,
            language = lang,
            askRestNotice = askNotice && !session.manual,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkoutUiState())

    /** Re-reads the app language; exercise names recompute if it changed. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    private var finishJob: Job? = null
    private var laterJob: Job? = null
    private var swapJob: Job? = null

    /** Finishes the workout; calls while finishing or after the summary is shown are ignored. */
    fun finish() {
        if (finishJob?.isActive == true || overlay.value.summary != null) return
        finishJob = viewModelScope.launch {
            val session = workouts.observeSession(sessionId).first() ?: return@launch
            if (session.finishedAt != null) return@launch
            if (session.sets.isEmpty()) {
                overlay.update { it.copy(confirmEmptyFinish = true) }
                return@launch
            }
            // The summary is set first so the screen does not treat the finished session as gone.
            val summary = FinishSummary(
                minutes = WorkoutFormat.minutes(session.startedAt, session.manualFinishAt ?: clock.now()),
                exercises = session.loggedExerciseCount,
                sets = session.sets.size,
            )
            overlay.update { it.copy(summary = summary) }
            val finished = try {
                workouts.finish(sessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not finish the workout", e)
                false
            }
            if (finished) restTimer.skip() else overlay.update { it.copy(summary = null) }
        }
    }

    /** Moves the exercise in [slot] to the end of the session; ignored once it has a set or is a warm-up move. */
    fun doLater(slot: Int) {
        if (laterJob?.isActive == true) return
        laterJob = viewModelScope.launch {
            try {
                workouts.moveToEnd(sessionId, slot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not move the exercise", e)
            }
        }
    }

    /** Lists what can take the place of the exercise in [slot] (its machine is busy). */
    fun openSwap(slot: Int) {
        if (swapJob?.isActive == true) return
        swapJob = viewModelScope.launch {
            try {
                val options = swaps.options(sessionId, slot, language.value) ?: return@launch
                overlay.update { it.copy(swap = Swap(slot, options)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not list alternatives", e)
            }
        }
    }

    fun closeSwap() = overlay.update { it.copy(swap = null) }

    /** Puts [exerciseId] in the row of the open list, for this session only; the list closes at once. */
    fun pickSwap(exerciseId: String) {
        val slot = overlay.value.swap?.slot ?: return
        closeSwap()
        swapJob = viewModelScope.launch {
            try {
                workouts.replaceExercise(sessionId, slot, exerciseId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not swap to $exerciseId", e)
            }
        }
    }

    /** The screen is shown again. */
    fun refreshRestNotice() = restPermission.refresh()

    /** The rest notification card was answered, either way: it never comes back. */
    fun onRestNoticeAnswered() = restPermission.answered()

    fun requestDiscard() = overlay.update { it.copy(confirmDiscard = true) }

    fun dismissDialogs() = overlay.update { it.copy(confirmDiscard = false, confirmEmptyFinish = false) }

    fun confirmDiscard() {
        dismissDialogs()
        viewModelScope.launch {
            try {
                workouts.discard(sessionId)
                restTimer.skip()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not discard the workout", e)
            }
        }
    }

    fun extendRest() = restTimer.extend(WorkoutDefaults.REST_EXTEND_SEC)

    fun skipRest() = restTimer.skip()

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    private companion object {
        const val TAG = "WorkoutViewModel"
        const val TICK_MS = 1_000L
    }
}
