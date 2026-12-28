package com.company.gymme.gym

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.navigation.Route
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.NumberInput
import com.company.gymme.profile.model.Place
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Where to go after the answers are saved. */
enum class EquipmentNext { BACK, PLAN_REVIEW }

/** Null answers are questions the user has not answered yet; [maxKg] is the raw stepper text. */
data class GymEquipmentUiState(
    val loaded: Boolean = false,
    val dumbbells: Boolean? = null,
    val maxKg: String = "",
    val mats: Boolean? = null,
    val bench: Boolean? = null,
    val bands: Boolean? = null,
    val canSave: Boolean = false,
    /** What the profile stores right now for [place]; null until the questions were answered. */
    val saved: AvailableEquipment? = null,
    /** Whose equipment this is: the gym's or the home's. */
    val place: Place = Place.GYM,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GymEquipmentViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
) : ViewModel() {
    private data class Form(
        val dumbbells: Boolean?, val maxKg: String, val mats: Boolean?, val bench: Boolean?, val bands: Boolean?,
    )

    // The questions screen passes its place; elsewhere (the Programme card) this is the gym's equipment.
    private val place: Place =
        if (savedStateHandle.contains(NEXT_ARG)) savedStateHandle.toRoute<Route.GymEquipment>().place else Place.GYM

    // Null until the user changes something; then the form no longer follows the stored profile.
    private val edits = MutableStateFlow<Form?>(null)
    private var saveJob: Job? = null

    val uiState: StateFlow<GymEquipmentUiState> = combine(
        auth.currentUid
            .flatMapLatest { uid -> if (uid == null) flowOf(null) else profiles.observe(uid) }
            .onStart { emit(null) },
        edits,
    ) { profile, edited ->
        val saved = profile?.let { PlanRules.equipmentAt(it, place) }
        val form = edited ?: prefill(saved)
        GymEquipmentUiState(
            loaded = profile != null,
            dumbbells = form.dumbbells,
            maxKg = form.maxKg,
            mats = form.mats,
            bench = form.bench,
            bands = form.bands,
            canSave = profile != null && form.toEquipment() != null,
            saved = saved,
            place = place,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, GymEquipmentUiState(place = place))

    fun onDumbbells(has: Boolean) = update {
        // First time Yes is chosen the stepper starts at a common rack size.
        copy(dumbbells = has, maxKg = if (has && maxKg.isBlank()) DEFAULT_MAX_KG.toString() else maxKg)
    }

    fun onMaxKg(text: String) = update { copy(maxKg = text) }
    fun onMats(has: Boolean) = update { copy(mats = has) }
    fun onBench(has: Boolean) = update { copy(bench = has) }
    fun onBands(has: Boolean) = update { copy(bands = has) }

    /** Stores the answers in the profile (as [place]'s equipment) and then calls [onSaved]; a second tap while saving is ignored. */
    fun save(onSaved: () -> Unit) {
        if (saveJob?.isActive == true) return
        val uid = auth.currentUid.value ?: return
        val equipment = currentForm().toEquipment() ?: return
        saveJob = viewModelScope.launch {
            try {
                val profile = profiles.getLocal(uid) ?: return@launch
                profiles.save(
                    when (place) {
                        Place.GYM -> profile.copy(availableEquipment = equipment)
                        Place.HOME -> profile.copy(homeEquipment = equipment)
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not save the equipment", e)
                return@launch
            }
            onSaved()
        }
    }

    private fun currentForm(): Form = edits.value ?: prefill(uiState.value.saved)

    private fun update(change: Form.() -> Form) {
        edits.value = currentForm().change()
    }

    private fun prefill(saved: AvailableEquipment?) = if (saved == null) {
        Form(null, "", null, null, null)
    } else {
        Form(
            dumbbells = saved.dumbbellsMaxKg != null,
            maxKg = saved.dumbbellsMaxKg?.toString().orEmpty(),
            mats = saved.hasMats, bench = saved.hasBench, bands = saved.hasBands,
        )
    }

    // Null while any answer is missing or the dumbbell weight is out of range; no dumbbells drops the weight.
    private fun Form.toEquipment(): AvailableEquipment? {
        val dumbbellsAnswer = dumbbells ?: return null
        val maxKgValue = if (dumbbellsAnswer) NumberInput.parseInt(maxKg, MAX_KG_RANGE) ?: return null else null
        return AvailableEquipment(
            dumbbellsMaxKg = maxKgValue,
            hasMats = mats ?: return null,
            hasBench = bench ?: return null,
            hasBands = bands ?: return null,
        )
    }

    companion object {
        const val TAG = "GymEquipmentViewModel"
        private const val NEXT_ARG = "next"
        const val DEFAULT_MAX_KG = 20
        val MAX_KG_RANGE = 1..60
    }
}
