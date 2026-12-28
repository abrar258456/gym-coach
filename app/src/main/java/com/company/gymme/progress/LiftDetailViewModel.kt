package com.company.gymme.progress

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.di.IoDispatcher
import com.company.gymme.navigation.Route
import com.company.gymme.progress.model.LiftMeasure
import com.company.gymme.progress.model.LiftPoint
import com.company.gymme.progress.model.ProgressStats
import dagger.hilt.android.lifecycle.HiltViewModel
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
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class LiftDetailUiState(
    val loading: Boolean = true,
    /** The exercise name in the app language; empty for an unknown id. */
    val name: String = "",
    val measure: LiftMeasure = LiftMeasure.WEIGHT,
    /** Best set of each session, newest first. */
    val points: List<LiftPoint> = emptyList(),
    /** The same points, oldest first, for the chart. */
    val chartPoints: List<LiftPoint> = emptyList(),
    val records: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LiftDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    auth: AuthRepository,
    workouts: WorkoutRepository,
    exercises: ExerciseRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    @IoDispatcher private val computeDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val exerciseId = savedStateHandle.toRoute<Route.LiftDetail>().exerciseId
    private val language = MutableStateFlow(currentLanguage())

    val uiState: StateFlow<LiftDetailUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(LiftDetailUiState(loading = false))
            } else {
                combine(workouts.observeFinished(uid), exercises.observeAll(), language) { sessions, library, lang ->
                    val byId = library.associateBy { it.id }
                    // Streak and month figures are unused here; only the per-exercise series matters.
                    val series = ProgressStats.summarize(sessions, byId, 0, LocalDate.ofEpochDay(0), ZoneId.systemDefault())
                        .lifts.firstOrNull { it.exerciseId == exerciseId }
                    LiftDetailUiState(
                        loading = false,
                        name = byId[exerciseId]?.name?.forLanguage(lang).orEmpty(),
                        measure = series?.measure ?: LiftMeasure.WEIGHT,
                        points = series?.points?.asReversed().orEmpty(),
                        chartPoints = series?.points.orEmpty(),
                        records = series?.records ?: 0,
                    )
                }.flowOn(computeDispatcher)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiftDetailUiState())

    /** Re-reads the app language; the exercise name follows it. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)
}
