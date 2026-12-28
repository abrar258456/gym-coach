package com.company.gymme.gym.machines

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import com.company.gymme.navigation.Route
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** [exercises] are (id, localized name) pairs; [gone] is true once the machine does not exist (any more). */
data class MachineDetailUiState(
    val loaded: Boolean = false,
    val gone: Boolean = false,
    val name: String = "",
    val photo: String? = null,
    val exercises: List<Pair<String, String>> = emptyList(),
    val confirmRemove: Boolean = false,
    val removeFailed: Boolean = false,
)

@HiltViewModel
class MachineDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val machines: GymMachineRepository,
    exercises: ExerciseRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
) : ViewModel() {
    private val id = savedStateHandle.toRoute<Route.MachineDetail>().id
    private val language = MutableStateFlow(currentLanguage())
    private data class Flags(val confirming: Boolean = false, val removed: Boolean = false, val failed: Boolean = false)

    private val flags = MutableStateFlow(Flags())
    private var removeJob: Job? = null

    val uiState: StateFlow<MachineDetailUiState> = combine(
        machines.observe(id), exercises.observeAll(), language, flags,
    ) { machine, library, lang, f ->
        if (machine == null || f.removed) {
            MachineDetailUiState(loaded = true, gone = true)
        } else {
            val byId = library.associateBy { it.id }
            MachineDetailUiState(
                loaded = true,
                name = machine.name,
                photo = machine.displayPhoto(),
                // Ids that left the library are not shown.
                exercises = machine.exerciseIds.mapNotNull { eid -> byId[eid]?.let { eid to it.name.forLanguage(lang) } },
                confirmRemove = f.confirming,
                removeFailed = f.failed,
            )
        }
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MachineDetailUiState())

    fun requestRemove() = flags.update { it.copy(confirming = true) }

    fun dismissRemove() = flags.update { it.copy(confirming = false) }

    fun errorShown() = flags.update { it.copy(failed = false) }

    /** Removes the machine after [requestRemove]; a second tap while removing is ignored. A failure can be retried. */
    fun confirmRemove() {
        if (!flags.value.confirming || removeJob?.isActive == true || flags.value.removed) return
        removeJob = viewModelScope.launch {
            try {
                machines.remove(id)
                flags.update { it.copy(removed = true, confirming = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not remove the machine", e)
                flags.update { it.copy(confirming = false, failed = true) }
            }
        }
    }

    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    companion object {
        const val TAG = "MachineDetailViewModel"
    }
}
