package com.company.gymme.data.gym

import com.company.gymme.gym.model.GymMachine
import com.company.gymme.gym.model.MachineSource

/** Maps a [GymMachine] to and from its `users/{uid}/gymMachines/{id}` document. Local photo paths never leave the device. */
object GymMachineFirestoreMapper {
    fun toMap(m: GymMachine): Map<String, Any?> = mapOf(
        "identifiedName" to m.name,
        "exerciseIds" to m.exerciseIds,
        "confirmed" to true,
        "confidence" to m.confidence,
        "source" to m.source.name,
        "photoUrl" to m.photoUrl,
        "stickerPhotoUrl" to m.stickerPhotoUrl,
        "createdAt" to m.createdAt,
        "updatedAt" to m.updatedAt,
    )

    /** Throws [IllegalArgumentException] on a missing name, non-list ids, unknown source or wrong type. */
    fun fromMap(uid: String, id: String, data: Map<String, Any?>): GymMachine = try {
        GymMachine(
            id = id,
            uid = uid,
            name = data["identifiedName"] as String,
            exerciseIds = (data["exerciseIds"] as List<*>).map { it as String },
            source = MachineSource.valueOf(data["source"] as String),
            confidence = (data["confidence"] as Number?)?.toDouble(),
            localPhotoPath = null,
            localStickerPath = null,
            photoUrl = data["photoUrl"] as String?,
            stickerPhotoUrl = data["stickerPhotoUrl"] as String?,
            createdAt = (data["createdAt"] as Number).toLong(),
            updatedAt = (data["updatedAt"] as Number).toLong(),
        )
    } catch (e: IllegalArgumentException) {
        throw e
    } catch (e: Exception) {
        throw IllegalArgumentException("Malformed gym machine document $id", e)
    }
}
