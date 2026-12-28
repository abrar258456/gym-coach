package com.company.gymme.history

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.di.IoDispatcher
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Measure
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.navigation.Route
import com.company.gymme.progress.model.ProgressStats
import com.company.gymme.progress.model.SessionRecap
import com.company.gymme.progress.model.SessionStats
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.WorkoutDefaults
import com.company.gymme.workout.model.WorkoutSession
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/** One logged set; [record] marks the set that set a personal best in this session. */
data class DetailSet(
    val number: Int,
    val weightKg: Double?,
    val reps: Int?,
    val durationSec: Int?,
    val perSide: Boolean,
    val effort: Effort,
    val record: Boolean,
)

/** One exercise of the session in display order; [name] is in the app language (the id when unknown). */
data class DetailExercise(
    val slot: Int,
    val exerciseId: String,
    val name: String,
    /** The exercise exists in the library, so its detail page can be opened. */
    val known: Boolean,
    val warmup: Boolean,
    val stopped: Boolean,
    val targetSets: Int?,
    val targetReps: String?,
    val sets: List<DetailSet>,
)

data class SessionDetailUiState(
    val loading: Boolean = true,
    /** The session does not exist (any more) or is not finished: the screen leaves. */
    val gone: Boolean = false,
    val recap: SessionRecap? = null,
    val exercises: List<DetailExercise> = emptyList(),
    val confirmDelete: Boolean = false,
    /** The last delete attempt failed; the session is still there. */
    val deleteFailed: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SessionDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    auth: AuthRepository,
    private val workouts: WorkoutRepository,
    exercises: ExerciseRepository,
    profiles: ProfileRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    private val clock: Clock,
    @IoDispatcher computeDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val sessionId = savedStateHandle.toRoute<Route.SessionDetail>().sessionId
    private val language = MutableStateFlow(currentLanguage())
    private val confirming = MutableStateFlow(false)
    private val failed = MutableStateFlow(false)
    private var deleteJob: Job? = null

    private val data: StateFlow<SessionDetailUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(SessionDetailUiState(loading = false, gone = true))
            } else {
                combine(
                    workouts.observeSession(sessionId), workouts.observeFinished(uid), exercises.observeAll(),
                    combine(profiles.observe(uid), workouts.observePlanDayNames(uid), ::Pair), language,
                ) { session, finished, library, (profile, dayNames), lang ->
                    if (session == null || session.uid != uid || session.finishedAt == null) {
                        return@combine SessionDetailUiState(loading = false, gone = true)
                    }
                    val byId = library.associateBy { it.id }
                    val zone = ZoneId.systemDefault()
                    val today = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate()
                    // The observed session replaces its copy in the list, so both flows agree on its sets.
                    val all = finished.filter { it.id != session.id } + session
                    val lifts = ProgressStats.summarize(all, byId, profile?.trainingDays?.size ?: 0, today, zone).lifts
                    SessionDetailUiState(
                        loading = false,
                        recap = SessionStats.recaps(listOf(session), lifts, dayNames).first(),
                        exercises = details(session, byId, SessionStats.recordSetIds(session, byId, lifts), lang),
                    )
                }.flowOn(computeDispatcher)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionDetailUiState())

    val uiState: StateFlow<SessionDetailUiState> = combine(data, confirming, failed) { state, confirm, deleteFailed ->
        state.copy(confirmDelete = confirm && state.recap?.manual == true, deleteFailed = deleteFailed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionDetailUiState())

    /** Re-reads the app language; exercise names follow it. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    /** Only a hand-added session can be deleted. */
    fun askDelete() {
        if (data.value.recap?.manual == true) {
            failed.value = false
            confirming.value = true
        }
    }

    fun cancelDelete() {
        confirming.value = false
    }

    /** Deletes the hand-added session; the state then becomes [SessionDetailUiState.gone]. */
    fun confirmDelete() {
        confirming.value = false
        if (data.value.recap?.manual != true || deleteJob?.isActive == true) return
        failed.value = false
        deleteJob = viewModelScope.launch {
            try {
                workouts.deleteManual(sessionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not delete a session", e)
                failed.value = true
            }
        }
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    private companion object {
        const val TAG = "SessionDetailViewModel"

        fun details(
            session: WorkoutSession,
            library: Map<String, Exercise>,
            recordSetIds: Set<String>,
            lang: String,
        ): List<DetailExercise> = session.exercises.map { entry ->
            val exercise = library[entry.exerciseId]
            val perSide = exercise?.measure == Measure.REPS_PER_SIDE || exercise?.measure == Measure.DURATION_PER_SIDE_SEC
            DetailExercise(
                slot = entry.slot,
                exerciseId = entry.exerciseId,
                name = exercise?.name?.forLanguage(lang) ?: entry.exerciseId,
                known = exercise != null,
                warmup = WorkoutDefaults.isWarmup(session.exercises, entry.slot),
                stopped = entry.stopped,
                targetSets = entry.targetSets,
                targetReps = entry.targetReps,
                sets = session.sets
                    .filter { it.slot == entry.slot }
                    .sortedBy { it.setNumber }
                    .map { s ->
                        DetailSet(s.setNumber, s.weightKg, s.reps, s.durationSec, perSide, s.effort, s.id in recordSetIds)
                    },
            )
        }
    }
}
