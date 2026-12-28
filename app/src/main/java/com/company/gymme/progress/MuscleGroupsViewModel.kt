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
import com.company.gymme.navigation.Route
import com.company.gymme.progress.model.GroupCount
import com.company.gymme.progress.model.GroupPeriod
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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

data class MuscleGroupsUiState(
    val loading: Boolean = true,
    val period: GroupPeriod = GroupPeriod.DAYS_30,
    /** The seven groups in radar order; empty without a user. */
    val counts: List<GroupCount> = emptyList(),
    /** No working set exists at all (not only none in the period). */
    val empty: Boolean = true,
)

/** Working sets per muscle group over the chosen period, with the period before it. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MuscleGroupsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    auth: AuthRepository,
    workouts: WorkoutRepository,
    exercises: ExerciseRepository,
    private val clock: Clock,
    @IoDispatcher computeDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val period = MutableStateFlow(savedStateHandle.toRoute<Route.MuscleGroups>().period)

    val uiState: StateFlow<MuscleGroupsUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                period.map { MuscleGroupsUiState(loading = false, period = it) }
            } else {
                combine(workouts.observeFinished(uid), exercises.observeAll(), period) { sessions, library, p ->
                    val zone = ZoneId.systemDefault()
                    val today = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate()
                    val byId = library.associateBy { it.id }
                    val counts = MuscleGroupStats.counts(sessions, byId, p, today, zone)
                    MuscleGroupsUiState(
                        loading = false,
                        period = p,
                        counts = counts,
                        empty = sessions.none { ProgressStats.workingSets(it, byId).isNotEmpty() },
                    )
                }.flowOn(computeDispatcher)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MuscleGroupsUiState())

    fun onPeriod(period: GroupPeriod) {
        this.period.value = period
    }
}
