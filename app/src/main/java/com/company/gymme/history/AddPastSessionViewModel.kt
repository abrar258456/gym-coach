package com.company.gymme.history

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.workout.PastStart
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.profile.model.NumberInput
import com.company.gymme.profile.model.Place
import com.company.gymme.workout.model.WorkoutDefaults
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

enum class PastError { DURATION, FUTURE, BUSY, FAILED }

data class AddPastUiState(
    val today: LocalDate,
    val date: LocalDate,
    val hour: Int = 18,
    val minute: Int = 0,
    val durationText: String = WorkoutDefaults.PAST_DEFAULT_MIN.toString(),
    val error: PastError? = null,
    val saving: Boolean = false,
)

/** The small form that starts a hand-added past session. */
@HiltViewModel
class AddPastSessionViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val workouts: WorkoutRepository,
    private val profiles: ProfileRepository,
    private val clock: Clock,
) : ViewModel() {
    private val zone: ZoneId = ZoneId.systemDefault()
    private val today = Instant.ofEpochMilli(clock.now()).atZone(zone).toLocalDate()
    private val state = MutableStateFlow(AddPastUiState(today = today, date = today.minusDays(1)))
    val uiState: StateFlow<AddPastUiState> = state.asStateFlow()

    private var job: Job? = null

    fun onDate(date: LocalDate) = state.update { it.copy(date = date, error = null) }

    fun onTime(hour: Int, minute: Int) = state.update { it.copy(hour = hour, minute = minute, error = null) }

    fun onDuration(text: String) = state.update { it.copy(durationText = text, error = null) }

    /** Starts the session at the profile's usual place; a call while another is saving is ignored. */
    fun submit(onStarted: (String) -> Unit) {
        if (job?.isActive == true) return
        val current = state.value
        val duration = NumberInput.parseInt(current.durationText, WorkoutDefaults.PAST_DURATION_MIN)
        if (duration == null) {
            state.update { it.copy(error = PastError.DURATION) }
            return
        }
        val uid = auth.currentUid.value
        if (uid == null) {
            state.update { it.copy(error = PastError.FAILED) }
            return
        }
        val startedAt = current.date.atTime(LocalTime.of(current.hour, current.minute)).atZone(zone).toInstant().toEpochMilli()
        state.update { it.copy(saving = true, error = null) }
        job = viewModelScope.launch {
            val result = try {
                val place = profiles.getLocal(uid)?.defaultPlace ?: Place.GYM
                workouts.startPastSession(uid, startedAt, duration, place)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not add the past session", e)
                null
            }
            when (result) {
                is PastStart.Started -> {
                    onStarted(result.id)
                    state.update { it.copy(saving = false) }
                }
                is PastStart.Busy -> state.update { it.copy(saving = false, error = PastError.BUSY) }
                PastStart.Invalid -> state.update { it.copy(saving = false, error = PastError.FUTURE) }
                null -> state.update { it.copy(saving = false, error = PastError.FAILED) }
            }
        }
    }

    private companion object {
        const val TAG = "AddPastSessionVM"
    }
}
