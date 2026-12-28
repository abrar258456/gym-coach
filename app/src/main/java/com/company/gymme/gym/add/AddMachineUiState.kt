package com.company.gymme.gym.add

enum class AddStep { CAMERA, REVIEW_PHOTO, ASK_STICKER, CAMERA_STICKER, REVIEW_STICKER, IDENTIFYING, FAILED, CONFIRM }

enum class AddMachineError { PHOTO_FAILED, SAVE_FAILED }

data class ExerciseChoice(val id: String, val name: String, val suggested: Boolean, val checked: Boolean)

data class AddMachineUiState(
    val step: AddStep = AddStep.CAMERA,
    /** The camera step cannot use the camera (permission refused or camera unusable): offer gallery and manual/skip. */
    val cameraUnavailable: Boolean = false,
    val photoPath: String? = null,
    val stickerPath: String? = null,
    val photoUrl: String? = null,
    val name: String = "",
    /** The name the AI proposed for a new machine; null otherwise. Kept apart from the editable [name]. */
    val suggestedName: String? = null,
    val confidence: Double? = null,
    val notRecognised: Boolean = false,
    val failure: IdentifyFailure? = null,
    val suggested: List<ExerciseChoice> = emptyList(),
    val others: List<ExerciseChoice> = emptyList(),
    val othersExpanded: Boolean = false,
    val canConfirm: Boolean = false,
    val saving: Boolean = false,
    val done: Boolean = false,
    val language: String = "en",
    /** True when an existing machine is edited: no camera, no retake. */
    val editing: Boolean = false,
    /** One-shot problem to show (snackbar); cleared by `errorShown()`. */
    val error: AddMachineError? = null,
)
