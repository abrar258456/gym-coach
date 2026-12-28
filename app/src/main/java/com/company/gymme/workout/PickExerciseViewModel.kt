package com.company.gymme.workout

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.company.gymme.data.workout.WorkoutRepository
import com.company.gymme.exercise.ExerciseRow
import com.company.gymme.navigation.Route
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PickExerciseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val workouts: WorkoutRepository,
) : ViewModel() {
    private val sessionId = savedStateHandle.toRoute<Route.WorkoutPick>().sessionId
    @Volatile private var addJob: Job? = null
    private val _pendingAvoid = MutableStateFlow<ExerciseRow?>(null)

    /** The tapped exercise that is marked to avoid for the user, waiting for confirmation. */
    val pendingAvoid: StateFlow<ExerciseRow?> = _pendingAvoid.asStateFlow()

    /** Adds the exercise and calls [onAdded]; an exercise marked to avoid asks first. */
    fun onPick(row: ExerciseRow, onAdded: () -> Unit) {
        if (row.avoidFor.isNotEmpty()) {
            _pendingAvoid.value = row
        } else {
            add(row, onAdded)
        }
    }

    fun confirmAvoid(onAdded: () -> Unit) {
        val row = _pendingAvoid.value ?: return
        _pendingAvoid.value = null
        add(row, onAdded)
    }

    fun dismissAvoid() {
        _pendingAvoid.value = null
    }

    private fun add(row: ExerciseRow, onAdded: () -> Unit) {
        if (addJob?.isActive == true) return
        // Lazy start: the job is visible to a second tap before any of its code runs.
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                workouts.addExercise(sessionId, row.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The session is gone or finished; the overview leaves on its own.
                Log.w(TAG, "Could not add ${row.id}", e)
                return@launch
            }
            onAdded()
        }
        addJob = job
        job.start()
    }

    private companion object {
        const val TAG = "PickExerciseViewModel"
    }
}
