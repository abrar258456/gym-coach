package com.company.gymme.progress

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.body.SaveResult
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.di.IoDispatcher
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.profile.model.NumberInput
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.ProfileRules
import com.company.gymme.progress.model.BodyTrend
import com.company.gymme.progress.model.LiftSeries
import com.company.gymme.progress.model.ProgressStats
import com.company.gymme.progress.model.ProgressSummary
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** One exercise of the lifts list; [name] is in the app language. */
data class LiftRow(val exerciseId: String, val name: String, val series: LiftSeries)

/** The add-measurement dialog: the typed texts (empty = not provided) and whether the last save was refused. */
data class MeasurementDraft(
    val date: LocalDate,
    val weight: String,
    val waist: String,
    val error: Boolean = false,
    /** Last known values, shown as hints in the empty fields; never saved. */
    val weightHint: Double? = null,
    val waistHint: Int? = null,
)

data class ProgressUiState(
    val loading: Boolean = true,
    /** Today in the device zone; the dialog offers no later date. */
    val today: LocalDate = LocalDate.ofEpochDay(0),
    val summary: ProgressSummary? = null,
    /** Finished sessions, for the history card. */
    val sessionCount: Int = 0,
    /** Body entries, oldest date first. */
    val metrics: List<BodyMetric> = emptyList(),
    val latestWeight: Double? = null,
    /** Latest weight minus the first one; null with fewer than 2 weights. */
    val weightChange: Double? = null,
    val latestWaist: Int? = null,
    /** Latest waist minus the first one; null with fewer than 2 waists. */
    val waistChange: Int? = null,
    /** Most recently trained first. */
    val lifts: List<LiftRow> = emptyList(),
    val dialog: MeasurementDraft? = null,
    val deleteCandidate: LocalDate? = null,
)

private data class Overlay(val dialog: MeasurementDraft? = null, val deleteCandidate: LocalDate? = null)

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
    private val overlay = MutableStateFlow(Overlay())
    @Volatile private var profile: Profile? = null
    private var saveJob: Job? = null

    private val data: StateFlow<ProgressUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(ProgressUiState(loading = false, today = today()))
            } else {
                combine(
                    workouts.observeFinished(uid), body.observe(uid), profiles.observe(uid), exercises.observeAll(),
                    language,
                ) { sessions, metrics, p, library, lang ->
                    profile = p
                    val byId = library.associateBy { it.id }
                    val today = today()
                    val summary = ProgressStats.summarize(
                        sessions, byId, p?.trainingDays?.size ?: 0, today, ZoneId.systemDefault(),
                    )
                    val trend = BodyTrend.of(metrics)
                    ProgressUiState(
                        loading = false,
                        today = today,
                        summary = summary,
                        sessionCount = sessions.count { it.finishedAt != null },
                        metrics = metrics,
                        latestWeight = trend.latestWeight,
                        weightChange = trend.weightChange,
                        latestWaist = trend.latestWaist,
                        waistChange = trend.waistChange,
                        lifts = summary.lifts.map { LiftRow(it.exerciseId, byId[it.exerciseId]?.name?.forLanguage(lang) ?: it.exerciseId, it) },
                    )
                }.flowOn(computeDispatcher)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProgressUiState())

    val uiState: StateFlow<ProgressUiState> = combine(data, overlay) { state, o ->
        state.copy(dialog = o.dialog, deleteCandidate = o.deleteCandidate)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProgressUiState())

    /** Re-reads the app language; exercise names follow it. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    /** Opens the dialog for today with empty fields; the latest values (else the profile's) are only hints. */
    fun openAddMeasurement() {
        val state = data.value
        if (state.loading || auth.currentUid.value == null) return
        overlay.update {
            it.copy(
                dialog = MeasurementDraft(
                    date = today(),
                    weight = "",
                    waist = "",
                    weightHint = state.latestWeight ?: profile?.weightKg,
                    waistHint = state.latestWaist ?: profile?.waistCm,
                ),
            )
        }
    }

    /** Changes the given fields of the open draft; editing clears the error line. */
    fun updateDraft(date: LocalDate? = null, weight: String? = null, waist: String? = null) {
        overlay.update { o ->
            val d = o.dialog ?: return@update o
            o.copy(dialog = d.copy(date = date ?: d.date, weight = weight ?: d.weight, waist = waist ?: d.waist, error = false))
        }
    }

    /** Saves the draft and closes the dialog; anything invalid keeps it open with the error line. */
    fun saveMeasurement() {
        if (saveJob?.isActive == true) return
        val uid = auth.currentUid.value ?: return
        val draft = overlay.value.dialog ?: return
        val weight = if (draft.weight.isBlank()) null else NumberInput.parseDecimal(draft.weight, ProfileRules.WEIGHT_KG)
        val waist = if (draft.waist.isBlank()) null else NumberInput.parseInt(draft.waist, ProfileRules.WAIST_CM)
        val typedBad = (draft.weight.isNotBlank() && weight == null) || (draft.waist.isNotBlank() && waist == null)
        if (typedBad || (weight == null && waist == null)) {
            showError(draft)
            return
        }
        saveJob = viewModelScope.launch {
            val result = try {
                body.save(uid, BodyMetric(draft.date, weight, waist))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not save a measurement", e)
                SaveResult.INVALID
            }
            if (result == SaveResult.SAVED) {
                overlay.update { if (it.dialog == draft) it.copy(dialog = null) else it }
            } else {
                showError(draft)
            }
        }
    }

    fun dismissDialog() {
        overlay.update { it.copy(dialog = null) }
    }

    fun askDelete(date: LocalDate) {
        overlay.update { it.copy(deleteCandidate = date) }
    }

    fun cancelDelete() {
        overlay.update { it.copy(deleteCandidate = null) }
    }

    fun confirmDelete() {
        val uid = auth.currentUid.value ?: return
        val date = overlay.value.deleteCandidate ?: return
        overlay.update { it.copy(deleteCandidate = null) }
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

    // Only the draft that was saved gets the error; a draft edited meanwhile stays as typed.
    private fun showError(draft: MeasurementDraft) {
        overlay.update { o -> if (o.dialog == draft) o.copy(dialog = draft.copy(error = true)) else o }
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    private companion object {
        const val TAG = "ProgressViewModel"
    }
}
