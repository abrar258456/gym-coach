package com.company.gymme.data.gym

import com.company.gymme.gym.model.GymMachine
import java.io.File

interface GymMachineRemoteDataSource {
    /** Uploads [file] to `users/<uid>/gymMachines/<machineId>/<fileName>` and returns its download URL. */
    suspend fun uploadPhoto(uid: String, machineId: String, file: File, fileName: String): String

    /** Writes the whole machine document. */
    suspend fun upload(m: GymMachine)

    /** Deletes the document and both photos; a missing doc or file is not an error. */
    suspend fun delete(uid: String, machineId: String)

    suspend fun fetchAll(uid: String): List<GymMachine>

    companion object {
        const val MACHINE_PHOTO = "machine.jpg"
        const val STICKER_PHOTO = "sticker.jpg"
    }
}
