package com.company.gymme.progress

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.body.BodyMetricRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.di.IoDispatcher
import com.company.gymme.navigation.Route
import com.company.gymme.progress.model.MonthRecap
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

data class MonthRecapUiState(
    val loading: Boolean = true,
    val recap: MonthRecap? = null,
    /** The month is not over yet. */
    val current: Boolean = false,
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
)

/** The figures of one month, from the month of the first session or measure to the current one. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MonthRecapViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    auth: AuthRepository,
    workouts: WorkoutRepository,
    body: BodyMetricRepository,
    exercises: ExerciseRepository,
    private val clock: Clock,
    @IoDispatcher computeDispatcher: CoroutineDispatcher,
) : ViewModel() {
    // Months as "2026-12"; empty means the current one.
    private val month = saved.getStateFlow(MONTH, saved.toRoute<Route.MonthRecap>().month)

    val uiState: StateFlow<MonthRecapUiState> = auth.currentUid
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(MonthRecapUiState(loading = false))
            } else {
                combine(workouts.observeFinished(uid), body.observe(uid), exercises.observeAll(), month) { sessions, metrics, library, text ->
                    val zone = ZoneId.systemDefault()
                    val now = thisMonth()
                    val shown = monthOf(text)
                    val first = (sessions.map { YearMonth.from(Instant.ofEpochMilli(it.startedAt).atZone(zone)) } +
                        metrics.map { YearMonth.from(it.date) }).minOrNull() ?: now
                    MonthRecapUiState(
                        loading = false,
                        recap = MonthRecap.of(sessions, library.associateBy { it.id }, metrics, shown, zone),
                        current = shown == now,
                        hasPrevious = shown > first,
                        hasNext = shown < now,
                    )
                }.flowOn(computeDispatcher)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonthRecapUiState())

    fun previous() {
        if (uiState.value.hasPrevious) move(-1)
    }

    fun next() {
        if (uiState.value.hasNext) move(1)
    }

    // From the month on screen, so a double tap before the new figures arrive moves only once.
    private fun move(months: Long) {
        val shown = uiState.value.recap?.month ?: return
        saved[MONTH] = shown.plusMonths(months).toString()
    }

    private fun monthOf(text: String) = if (text.isEmpty()) thisMonth() else YearMonth.parse(text)

    private fun thisMonth() = YearMonth.from(Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()))

    private companion object {
        const val MONTH = "shownMonth"
    }
}
