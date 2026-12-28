package com.company.gymme.gym.machines

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.gym.model.GymMachine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.File
import javax.inject.Inject

/** [photo] is a local file path when the file exists, else a URL, else null. */
data class MachineRow(val id: String, val name: String, val exerciseCount: Int, val photo: String?)

data class MyMachinesUiState(val loaded: Boolean = false, val machines: List<MachineRow> = emptyList())

/** The local photo file when it is still on disk, else the downloaded URL, else null. */
internal fun GymMachine.displayPhoto(): String? =
    localPhotoPath?.takeIf { File(it).exists() } ?: photoUrl

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MyMachinesViewModel @Inject constructor(
    auth: AuthRepository,
    machines: GymMachineRepository,
) : ViewModel() {
    val uiState: StateFlow<MyMachinesUiState> = auth.currentUid
        .flatMapLatest { uid -> if (uid == null) flowOf(emptyList<GymMachine>()) else machines.observeAll(uid) }
        .map { list ->
            MyMachinesUiState(
                loaded = true,
                machines = list.map { MachineRow(it.id, it.name, it.exerciseIds.size, it.displayPhoto()) },
            )
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MyMachinesUiState())
}
