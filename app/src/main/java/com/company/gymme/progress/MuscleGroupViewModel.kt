package com.company.gymme.progress

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.di.IoDispatcher
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.navigation.Route
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.progress.model.GroupPeriod
import com.company.gymme.progress.model.LiftMeasure
import com.company.gymme.progress.model.LiftPoint
import com.company.gymme.progress.model.MuscleGroupStats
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
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/** One exercise of the group; [name] is in the app language (the id when unknown). */
data class GroupExerciseRow(
    val exerciseId: String,
    val name: String,
    val sets: Int,
    val measure: LiftMeasure,
    val first: LiftPoint,
    val latest: LiftPoint,
)

data class MuscleGroupUiState(
    val loading: Boolean = true,
    val area: FocusArea,
    val period: GroupPeriod,
    /** Most sets first. */
    val rows: List<GroupExerciseRow> = emptyList(),
)

/** The exercises that trained one muscle group in a period. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MuscleGroupViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    auth: AuthRepository,
    workouts: WorkoutRepository,
    exercises: ExerciseRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    private val clock: Clock,
    @IoDispatcher computeDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<Route.MuscleGroup>()
    private val language = MutableStateFlow(currentLanguage())

    val uiState: StateFlow<MuscleGroupUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(MuscleGroupUiState(loading = false, area = route.area, period = route.period))
            } else {
                combine(workouts.observeFinished(uid), exercises.observeAll(), language) { sessions, library, lang ->
                    val byId = library.associateBy { it.id }
                    val zone = ZoneId.systemDefault()
                    val today = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate()
                    // Only the per-exercise series are used; the training-day count does not matter here.
                    val lifts = ProgressStats.summarize(sessions, byId, 0, today, zone).lifts
                    val rows = MuscleGroupStats.exercisesOf(route.area, sessions, byId, lifts, route.period, today, zone)
                        .map {
                            GroupExerciseRow(
                                it.exerciseId, byId[it.exerciseId]?.name?.forLanguage(lang) ?: it.exerciseId,
                                it.sets, it.measure, it.first, it.latest,
                            )
                        }
                    MuscleGroupUiState(loading = false, area = route.area, period = route.period, rows = rows)
                }.flowOn(computeDispatcher)
            }
        }
        .stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5_000),
            MuscleGroupUiState(area = route.area, period = route.period),
        )

    /** Re-reads the app language; exercise names follow it. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)
}
