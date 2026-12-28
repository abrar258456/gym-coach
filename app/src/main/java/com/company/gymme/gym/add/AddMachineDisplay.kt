package com.company.gymme.gym.add

import androidx.annotation.StringRes
import com.company.gymme.R

/** Confidence below this reads "Not sure"; a client-side display choice (the server returns the confidence unfiltered). */
const val CONFIDENT_AT = 0.6

/** The note shown above the name field on the confirm step. */
enum class ConfirmNote { LOOKS_LIKE, NOT_SURE, NOT_RECOGNISED, CAMERA_DENIED, NONE }

fun confirmNote(state: AddMachineUiState): ConfirmNote = when {
    state.notRecognised -> ConfirmNote.NOT_RECOGNISED
    state.editing -> ConfirmNote.NONE
    state.confidence != null -> if (state.confidence >= CONFIDENT_AT) ConfirmNote.LOOKS_LIKE else ConfirmNote.NOT_SURE
    state.photoPath == null && state.photoUrl == null -> ConfirmNote.CAMERA_DENIED
    else -> ConfirmNote.NONE
}

/** "Retake photo" starts over, so it exists only for a new machine on the confirm and failed steps. */
fun showRetakePhoto(state: AddMachineUiState): Boolean =
    !state.editing && (state.step == AddStep.CONFIRM || state.step == AddStep.FAILED)

@StringRes
fun failedMessage(failure: IdentifyFailure?): Int =
    if (failure == IdentifyFailure.LIMIT_REACHED) R.string.add_machine_failed_limit else R.string.add_machine_failed_connection
