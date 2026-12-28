package com.company.gymme.gym.add

import com.company.gymme.R
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AddMachineDisplayTest {
    private val base = AddMachineUiState(step = AddStep.CONFIRM, photoPath = "/p.jpg")

    @Test fun notRecognisedWins() {
        assertThat(confirmNote(base.copy(notRecognised = true))).isEqualTo(ConfirmNote.NOT_RECOGNISED)
    }

    @Test fun confidenceAtThresholdIsLooksLike() {
        assertThat(confirmNote(base.copy(confidence = 0.6))).isEqualTo(ConfirmNote.LOOKS_LIKE)
        assertThat(confirmNote(base.copy(confidence = 0.59))).isEqualTo(ConfirmNote.NOT_SURE)
    }

    @Test fun editModeNeverShowsTheAiNote() {
        assertThat(confirmNote(base.copy(editing = true, confidence = 0.9))).isEqualTo(ConfirmNote.NONE)
        assertThat(confirmNote(base.copy(editing = true, confidence = 0.3))).isEqualTo(ConfirmNote.NONE)
    }

    @Test fun noPhotoOnNewMachineMeansCameraDenied() {
        assertThat(confirmNote(AddMachineUiState(step = AddStep.CONFIRM))).isEqualTo(ConfirmNote.CAMERA_DENIED)
        assertThat(confirmNote(AddMachineUiState(step = AddStep.CONFIRM, editing = true))).isEqualTo(ConfirmNote.NONE)
        assertThat(confirmNote(base)).isEqualTo(ConfirmNote.NONE)
    }

    @Test fun retakePhotoOnlyForNewMachineOnConfirmOrFailed() {
        assertThat(showRetakePhoto(base)).isTrue()
        assertThat(showRetakePhoto(base.copy(step = AddStep.FAILED))).isTrue()
        assertThat(showRetakePhoto(base.copy(editing = true))).isFalse()
        assertThat(showRetakePhoto(base.copy(step = AddStep.CAMERA))).isFalse()
    }

    @Test fun failedMessageDependsOnFailure() {
        assertThat(failedMessage(IdentifyFailure.LIMIT_REACHED)).isEqualTo(R.string.add_machine_failed_limit)
        assertThat(failedMessage(IdentifyFailure.OFFLINE)).isEqualTo(R.string.add_machine_failed_connection)
        assertThat(failedMessage(IdentifyFailure.UNAVAILABLE)).isEqualTo(R.string.add_machine_failed_connection)
        assertThat(failedMessage(null)).isEqualTo(R.string.add_machine_failed_connection)
    }
}
