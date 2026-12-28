package com.company.gymme.gym.add

import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRemoteDataSource
import com.company.gymme.data.gym.GymMachineRepository
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.di.AppScope
import com.company.gymme.di.IoDispatcher
import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.gym.model.GymMachine
import com.company.gymme.gym.model.MachineSource
import com.company.gymme.locale.AppLocaleManager
import com.company.gymme.locale.SystemLanguageProvider
import com.company.gymme.locale.toProfileLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

/**
 * The add/edit machine flow. Route argument `machineId`: null = new machine, otherwise edit that machine (starts at
 * [AddStep.CONFIRM], no camera). The id of a new machine, the step and the photo paths live in the
 * [SavedStateHandle], so process death resumes the flow; a step after the photos is re-identified on restore.
 */
@HiltViewModel
class AddMachineViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    private val auth: AuthRepository,
    private val machines: GymMachineRepository,
    private val photos: MachinePhotos,
    private val processor: PhotoProcessor,
    private val pickedPhotos: PickedPhotoReader,
    private val identifier: MachineIdentifier,
    private val exercises: ExerciseRepository,
    private val localeManager: AppLocaleManager,
    private val system: SystemLanguageProvider,
    private val remote: GymMachineRemoteDataSource,
    @AppScope private val cleanupScope: CoroutineScope,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private data class Local(
        val step: AddStep,
        val photoPath: String? = null,
        val stickerPath: String? = null,
        val cameraUnavailable: Boolean = false,
        val photoUrls: List<String> = emptyList(),
        val name: String = "",
        val suggestedName: String? = null,
        val confidence: Double? = null,
        val notRecognised: Boolean = false,
        val failure: IdentifyFailure? = null,
        val suggestedIds: List<String> = emptyList(),
        val checked: Set<String> = emptySet(),
        /** null = not touched by the user: expanded only when there are no suggestions. */
        val othersExpanded: Boolean? = null,
        val aiSuggested: Boolean = false,
        val saving: Boolean = false,
        val done: Boolean = false,
        val error: AddMachineError? = null,
    )

    private val editId: String? = handle.get<String>(ROUTE_ID)
    private val editing = editId != null
    private val machineId: String = editId ?: handle.get<String>(NEW_ID) ?: UUID.randomUUID().toString()
    private var existing: GymMachine? = null
    private var captureCount = 0
    private var processJob: Job? = null
    private var identifyJob: Job? = null
    private var saveJob: Job? = null
    private var cancelled = false

    private val language = MutableStateFlow(currentLanguage())
    private val local: MutableStateFlow<Local>

    init {
        if (editId == null) handle[NEW_ID] = machineId
        val restoredStep = if (editing) null else handle.get<String>(STEP)?.let { s -> AddStep.entries.find { it.name == s } }
        val photo = if (editing) null else handle.get<String>(PHOTO_PATH)
        val sticker = if (editing) null else handle.get<String>(STICKER_PATH)
        val restored = if (editing) null else restoreForm()
        local = MutableStateFlow(
            (restored ?: Local(step = AddStep.CAMERA)).copy(
                step = if (editing) AddStep.CONFIRM else restoredStep ?: AddStep.CAMERA,
                photoPath = photo, stickerPath = sticker,
            ),
        )
        // Only an interrupted identify is repeated; every other step comes back exactly as it was.
        if (restoredStep == AddStep.IDENTIFYING && photo != null) identify()
        viewModelScope.launch {
            try {
                exercises.ensureLoaded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not load the exercise library", e)
            }
        }
        if (editId != null) loadExisting(editId)
    }

    val uiState: StateFlow<AddMachineUiState> =
        combine(local, exercises.observeAll().onStart { emit(emptyList()) }, language) { l, all, lang -> buildState(l, all, lang) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, buildState(local.value, emptyList(), language.value))

    /** Where CameraX writes the next photo; [onPhotoCaptured] then processes it. */
    fun captureTarget(): File = File(photos.dirFor(machineId), "capture-${captureCount++}.jpg")

    fun onPhotoCaptured(file: File) {
        val step = local.value.step
        if (!acceptsPhoto(step) || cancelled || processJob?.isActive == true) {
            file.delete()
            return
        }
        process(step, file, copyFrom = null)
    }

    /** A photo chosen from the gallery: copied to a capture file, then handled exactly like a camera capture. */
    fun onPhotoPicked(uri: Uri) {
        val step = local.value.step
        if (!acceptsPhoto(step) || cancelled || processJob?.isActive == true) return
        process(step, captureTarget(), copyFrom = uri)
    }

    private fun acceptsPhoto(step: AddStep) = step == AddStep.CAMERA || step == AddStep.CAMERA_STICKER

    private fun process(step: AddStep, file: File, copyFrom: Uri?) {
        val targetName = if (step == AddStep.CAMERA) {
            GymMachineRemoteDataSource.MACHINE_PHOTO
        } else {
            GymMachineRemoteDataSource.STICKER_PHOTO
        }
        val target = File(photos.dirFor(machineId), targetName)
        processJob = viewModelScope.launch {
            try {
                withContext(ioDispatcher) {
                    if (copyFrom != null) pickedPhotos.copy(copyFrom, file)
                    processor.process(file, target)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not process the photo", e)
                file.delete()
                if (!cancelled) update { it.copy(error = AddMachineError.PHOTO_FAILED) }
                return@launch
            }
            if (cancelled) {
                target.delete()
                return@launch
            }
            update {
                if (it.step != step) it
                else if (step == AddStep.CAMERA) {
                    it.copy(step = AddStep.REVIEW_PHOTO, photoPath = target.absolutePath, cameraUnavailable = false)
                } else {
                    it.copy(step = AddStep.REVIEW_STICKER, stickerPath = target.absolutePath, cameraUnavailable = false)
                }
            }
        }
    }

    /** Back to the camera of the photo being reviewed; from the confirm/failed screen it starts over. */
    fun retake() {
        if (editing) return
        when (local.value.step) {
            AddStep.REVIEW_PHOTO -> {
                deleteFile(local.value.photoPath)
                update { it.copy(step = AddStep.CAMERA, photoPath = null) }
            }
            AddStep.REVIEW_STICKER -> {
                deleteFile(local.value.stickerPath)
                update { it.copy(step = AddStep.CAMERA_STICKER, stickerPath = null) }
            }
            AddStep.CONFIRM, AddStep.FAILED -> {
                identifyJob?.cancel()
                deleteFile(local.value.photoPath)
                deleteFile(local.value.stickerPath)
                update { Local(step = AddStep.CAMERA) }
            }
            else -> Unit
        }
    }

    fun usePhoto() {
        when (local.value.step) {
            AddStep.REVIEW_PHOTO -> update { it.copy(step = AddStep.ASK_STICKER) }
            AddStep.REVIEW_STICKER -> startIdentify()
            else -> Unit
        }
    }

    fun addSticker() {
        if (local.value.step == AddStep.ASK_STICKER) update { it.copy(step = AddStep.CAMERA_STICKER) }
    }

    /** Skips the sticker photo, from the question or from a camera that cannot be used. */
    fun skipSticker() {
        val step = local.value.step
        if (step == AddStep.ASK_STICKER || (step == AddStep.CAMERA_STICKER && local.value.cameraUnavailable)) startIdentify()
    }

    fun retry() {
        if (local.value.step == AddStep.FAILED) startIdentify()
    }

    /** From the failed screen, or from a machine camera step whose camera cannot be used. */
    fun chooseManually() {
        val l = local.value
        if (l.step != AddStep.FAILED && !(l.step == AddStep.CAMERA && l.cameraUnavailable)) return
        identifyJob?.cancel()
        update { it.copy(step = AddStep.CONFIRM, failure = null, photoUrls = emptyList(), cameraUnavailable = false) }
    }

    /**
     * No camera permission: the camera step stays, flagged unavailable, so the screen can offer the gallery plus
     * choosing manually (machine photo) or skipping (sticker photo).
     */
    fun cameraDenied() {
        if (editing) return
        val step = local.value.step
        if (step == AddStep.CAMERA || step == AddStep.CAMERA_STICKER) update { it.copy(cameraUnavailable = true) }
    }

    /**
     * The camera failed. A failed capture only shows the error (the user can press the shutter again); a camera that
     * cannot be bound at all ([unusable]) also leaves the camera step like a denied permission, so nobody is stuck.
     */
    fun cameraFailed(unusable: Boolean) {
        val step = local.value.step
        if (editing || (step != AddStep.CAMERA && step != AddStep.CAMERA_STICKER)) return
        update { it.copy(error = AddMachineError.PHOTO_FAILED) }
        if (unusable) cameraDenied()
    }

    fun onName(text: String) = update { it.copy(name = text.take(MAX_NAME)) }

    fun toggle(id: String) = update { it.copy(checked = if (id in it.checked) it.checked - id else it.checked + id) }

    fun errorShown() = update { it.copy(error = null) }

    fun toggleOthers() = update { it.copy(othersExpanded = !(it.othersExpanded ?: it.suggestedIds.isEmpty())) }

    /** Saves the machine and then sets `done`; a second tap while saving is ignored. */
    fun confirm() {
        if (saveJob?.isActive == true || local.value.done) return
        val uid = auth.currentUid.value ?: return
        val state = uiState.value
        if (!state.canConfirm) return
        val l = local.value
        val choices = state.suggested + state.others
        val checkedChoices = choices.filter { it.checked }
        val name = l.name.trim().ifEmpty { checkedChoices.first().name }
        if (editing && existing == null) return
        update { it.copy(saving = true) }
        saveJob = viewModelScope.launch {
            // Edit: copy the row as it is now, not as it was when opened: sync may have stored photo URLs since.
            val previous = if (editing) {
                try {
                    machines.observe(machineId).first()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Could not read the machine", e)
                    update { it.copy(saving = false, error = AddMachineError.SAVE_FAILED) }
                    return@launch
                } ?: run {
                    update { it.copy(saving = false, done = true) } // removed meanwhile: nothing to edit
                    return@launch
                }
            } else {
                null
            }
            val machine = previous?.copy(name = name, exerciseIds = checkedChoices.map { it.id })
                ?: GymMachine(
                    id = machineId, uid = uid, name = name, exerciseIds = checkedChoices.map { it.id },
                    source = if (l.aiSuggested) MachineSource.AI else MachineSource.MANUAL,
                    confidence = if (l.aiSuggested) l.confidence else null,
                    localPhotoPath = l.photoPath, localStickerPath = l.stickerPath,
                    photoUrl = l.photoUrls.getOrNull(0), stickerPhotoUrl = l.photoUrls.getOrNull(1),
                    createdAt = 0, updatedAt = 0,
                )
            try {
                machines.save(machine)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not save the machine", e)
                update { it.copy(saving = false, error = AddMachineError.SAVE_FAILED) }
                return@launch
            }
            update { it.copy(saving = false, done = true) }
        }
    }

    /** Leaving the flow: a new machine that was not saved loses its photos. Editing touches no files. */
    fun cancel() {
        if (editing || local.value.done || local.value.saving) return
        cancelled = true
        processJob?.cancel()
        identifyJob?.cancel()
        photos.deleteFor(machineId)
        // Identify uploads the photos before the user confirms: remove them if nothing was saved.
        if (local.value.photoUrls.isNotEmpty()) {
            val uid = auth.currentUid.value ?: return
            val id = machineId
            cleanupScope.launch {
                try {
                    remote.delete(uid, id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Could not delete the unsaved machine photos", e)
                }
            }
        }
    }

    /** Re-reads the app language; names are recomputed if it changed. */
    fun refreshLanguage() {
        language.value = currentLanguage()
    }

    private fun startIdentify() {
        update { it.copy(step = AddStep.IDENTIFYING, failure = null, cameraUnavailable = false) }
        identify()
    }

    private fun identify() {
        identifyJob?.cancel()
        val l = local.value
        val files = listOfNotNull(l.photoPath, l.stickerPath).map { File(it) }
        identifyJob = viewModelScope.launch {
            val uid = auth.currentUid.value
            val result = if (uid == null) {
                IdentifyResult.Failed(IdentifyFailure.UNAVAILABLE)
            } else {
                identifier.identify(uid, machineId, files, language.value)
            }
            update {
                when (result) {
                    is IdentifyResult.Suggested -> it.copy(
                        step = AddStep.CONFIRM, name = result.name.take(MAX_NAME), suggestedName = result.name.take(MAX_NAME),
                        confidence = result.confidence,
                        notRecognised = false, failure = null, suggestedIds = result.exerciseIds,
                        checked = result.exerciseIds.toSet(), aiSuggested = true, photoUrls = result.photoUrls,
                    )
                    is IdentifyResult.NotRecognised -> it.copy(
                        step = AddStep.CONFIRM, confidence = null, notRecognised = true, failure = null, suggestedName = null,
                        suggestedIds = emptyList(), checked = emptySet(), aiSuggested = false,
                        photoUrls = result.photoUrls,
                    )
                    is IdentifyResult.Failed -> it.copy(step = AddStep.FAILED, failure = result.reason)
                }
            }
        }
    }

    private fun loadExisting(id: String) {
        viewModelScope.launch {
            val machine = machines.observe(id).first()
            if (machine == null) {
                update { it.copy(done = true) }
                return@launch
            }
            existing = machine
            update {
                it.copy(
                    name = machine.name.take(MAX_NAME), confidence = machine.confidence,
                    suggestedIds = machine.exerciseIds, checked = machine.exerciseIds.toSet(),
                    aiSuggested = machine.source == MachineSource.AI,
                    photoPath = machine.localPhotoPath, stickerPath = machine.localStickerPath,
                    photoUrls = listOfNotNull(machine.photoUrl, machine.stickerPhotoUrl),
                )
            }
        }
    }

    private fun update(change: (Local) -> Local) {
        local.update(change)
        if (!editing) {
            val l = local.value
            handle[STEP] = l.step.name
            handle[PHOTO_PATH] = l.photoPath
            handle[STICKER_PATH] = l.stickerPath
            handle[NAME] = l.name
            handle[SUGGESTED_NAME] = l.suggestedName
            handle[CHECKED] = ArrayList(l.checked)
            handle[SUGGESTED] = ArrayList(l.suggestedIds)
            handle[AI] = l.aiSuggested
            handle[NOT_RECOGNISED] = l.notRecognised
            handle[CONFIDENCE] = l.confidence
            handle[URLS] = ArrayList(l.photoUrls)
            handle[FAILURE] = l.failure?.name
        }
    }

    private fun restoreForm(): Local = Local(
        step = AddStep.CAMERA,
        name = handle.get<String>(NAME).orEmpty(),
        suggestedName = handle.get<String>(SUGGESTED_NAME),
        checked = handle.get<ArrayList<String>>(CHECKED).orEmpty().toSet(),
        suggestedIds = handle.get<ArrayList<String>>(SUGGESTED).orEmpty(),
        aiSuggested = handle.get<Boolean>(AI) ?: false,
        notRecognised = handle.get<Boolean>(NOT_RECOGNISED) ?: false,
        confidence = handle.get<Double>(CONFIDENCE),
        photoUrls = handle.get<ArrayList<String>>(URLS).orEmpty(),
        failure = handle.get<String>(FAILURE)?.let { f -> IdentifyFailure.entries.find { it.name == f } },
    )

    private fun deleteFile(path: String?) {
        if (path != null) File(path).delete()
    }

    private fun buildState(l: Local, all: List<Exercise>, lang: String): AddMachineUiState {
        // The finisher walk needs no confirmed machine, so it is never picked for one.
        val usable = all.filter { (it.equipment == Equipment.MACHINE || it.equipment == Equipment.CABLE) && !it.finisherOnly }
        val byId = usable.associateBy { it.id }
        fun choice(e: Exercise, suggested: Boolean) =
            ExerciseChoice(e.id, e.name.forLanguage(lang), suggested, e.id in l.checked)
        val suggested = l.suggestedIds.mapNotNull { byId[it] }.map { choice(it, true) }
        val suggestedSet = suggested.map { it.id }.toSet()
        val others = usable.filter { it.id !in suggestedSet }.map { choice(it, false) }
            .sortedBy { it.name.lowercase() }
        return AddMachineUiState(
            step = l.step,
            cameraUnavailable = l.cameraUnavailable,
            photoPath = l.photoPath,
            stickerPath = l.stickerPath,
            photoUrl = l.photoUrls.firstOrNull(),
            name = l.name,
            suggestedName = l.suggestedName.takeIf { !editing },
            confidence = l.confidence.takeIf { l.aiSuggested },
            notRecognised = l.notRecognised,
            failure = l.failure,
            suggested = suggested,
            others = others,
            othersExpanded = l.othersExpanded ?: suggested.isEmpty(),
            canConfirm = !l.saving && (suggested + others).any { it.checked },
            saving = l.saving,
            done = l.done,
            language = lang,
            editing = editing,
            error = l.error,
        )
    }

    private fun currentLanguage() = localeManager.current().toProfileLanguage(system)

    companion object {
        const val TAG = "AddMachineViewModel"
        const val MAX_NAME = 60
        private const val ROUTE_ID = "machineId"
        private const val NEW_ID = "newMachineId"
        private const val STEP = "step"
        private const val PHOTO_PATH = "photoPath"
        private const val STICKER_PATH = "stickerPath"
        private const val NAME = "name"
        private const val SUGGESTED_NAME = "suggestedName"
        private const val CHECKED = "checked"
        private const val SUGGESTED = "suggestedIds"
        private const val AI = "aiSuggested"
        private const val NOT_RECOGNISED = "notRecognised"
        private const val CONFIDENCE = "confidence"
        private const val URLS = "photoUrls"
        private const val FAILURE = "failure"
    }
}
