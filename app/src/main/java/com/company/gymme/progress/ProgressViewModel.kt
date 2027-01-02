package com.company.gymme.progress

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.di.IoDispatcher
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.progress.model.BadgeRow
import com.company.gymme.progress.model.Badges
import com.company.gymme.progress.model.LiftSeries
import com.company.gymme.progress.model.MeasureTrend
import com.company.gymme.progress.model.ProgressStats
import com.company.gymme.progress.model.ProgressSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** One exercise of the lifts list; [name] is in the app language. */
data class LiftRow(val exerciseId: String, val name: String, val series: LiftSeries)

data class ProgressUiState(
    val loading: Boolean = true,
    /** Today in the device zone. */
    val today: LocalDate = LocalDate.ofEpochDay(0),
    val summary: ProgressSummary? = null,
    /** Finished sessions, for the history card. */
    val sessionCount: Int = 0,
    /** Body entries, oldest date first. */
    val metrics: List<BodyMetric> = emptyList(),
    /** Every measure taken at least once, with its latest value and its change since the first one. */
    val trends: List<MeasureTrend> = emptyList(),
    /** Most recently trained first. */
    val lifts: List<LiftRow> = emptyList(),
    val badges: List<BadgeRow> = emptyList(),
    val deleteCandidate: LocalDate? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProgressViewModel @Inject constructor(
    private val auth: AuthRepository,
    workouts: WorkoutRepository,
    private val body: BodyMetricRepository,
    profiles: ProfileRepository,
    exercises: ExerciseRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    private val clock: Clock,
    @IoDispatcher private val computeDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val language = MutableStateFlow(currentLanguage())
    private val deleteCandidate = MutableStateFlow<LocalDate?>(null)

    private val data: StateFlow<ProgressUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(ProgressUiState(loading = false, today = today()))
            } else {
                combine(
                    workouts.observeFinished(uid), body.observe(uid), profiles.observe(uid), exercises.observeAll(),
                    language,
                ) { sessions, metrics, p, library, lang ->
                    val byId = library.associateBy { it.id }
                    val today = today()
                    val summary = ProgressStats.summarize(
                        sessions, byId, p?.trainingDays?.size ?: 0, today, ZoneId.systemDefault(),
                    )
                    ProgressUiState(
                        loading = false,
                        today = today,
                        summary = summary,
                        sessionCount = sessions.count { it.finishedAt != null },
                        metrics = metrics,
                        trends = MeasureTrend.all(metrics),
                        badges = Badges.of(sessions, metrics.map { it.date }, p?.trainingDays?.size ?: 0, today, ZoneId.systemDefault()),
                        lifts = summary.lifts.map { LiftRow(it.exerciseId, byId[it.exerciseId]?.name?.forLanguage(lang) ?: it.exerciseId, it) },
                    )
                }.flowOn(computeDispatcher)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProgressUiState())

    val uiState: StateFlow<ProgressUiState> = combine(data, deleteCandidate) { state, candidate ->
        state.copy(deleteCandidate = candidate)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProgressUiState())

    /** Re-reads the app language; exercise names follow it. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    fun askDelete(date: LocalDate) {
        deleteCandidate.value = date
    }

    fun cancelDelete() {
        deleteCandidate.value = null
    }

    fun confirmDelete() {
        val uid = auth.currentUid.value ?: return
        val date = deleteCandidate.value ?: return
        deleteCandidate.value = null
        viewModelScope.launch {
            try {
                body.delete(uid, date)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not delete a measurement", e)
            }
        }
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    private companion object {
        const val TAG = "ProgressViewModel"
    }
}
