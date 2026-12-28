package com.company.gymme.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.di.IoDispatcher
import com.company.gymme.progress.model.ProgressStats
import com.company.gymme.progress.model.SessionRecap
import com.company.gymme.progress.model.SessionStats
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

/** The finished sessions started in [month], newest first. */
data class HistoryMonth(val month: YearMonth, val sessions: List<SessionRecap>)

data class HistoryUiState(
    val loading: Boolean = true,
    val count: Int = 0,
    val totalMinutes: Int = 0,
    /** Newest month first. */
    val months: List<HistoryMonth> = emptyList(),
    /** A session is in progress, so no past session can be added. */
    val sessionInProgress: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    auth: AuthRepository,
    workouts: WorkoutRepository,
    exercises: ExerciseRepository,
    profiles: ProfileRepository,
    private val clock: Clock,
    @IoDispatcher computeDispatcher: CoroutineDispatcher,
) : ViewModel() {
    val uiState: StateFlow<HistoryUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(HistoryUiState(loading = false))
            } else {
                combine(
                    workouts.observeFinished(uid), workouts.observeActive(uid), exercises.observeAll(), profiles.observe(uid),
                    workouts.observePlanDayNames(uid),
                ) { sessions, active, library, profile, dayNames ->
                    val zone = ZoneId.systemDefault()
                    val today = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate()
                    val lifts = ProgressStats.summarize(
                        sessions, library.associateBy { it.id }, profile?.trainingDays?.size ?: 0, today, zone,
                    ).lifts
                    val recaps = SessionStats.recaps(sessions, lifts, dayNames)
                    HistoryUiState(
                        loading = false,
                        count = recaps.size,
                        totalMinutes = SessionStats.totalMinutes(recaps),
                        // Recaps are newest first, so the months and the sessions inside them are too.
                        months = recaps
                            .groupBy { YearMonth.from(Instant.ofEpochMilli(it.startedAt).atZone(zone)) }
                            .map { (month, list) -> HistoryMonth(month, list) },
                        sessionInProgress = active != null,
                    )
                }.flowOn(computeDispatcher)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())
}
