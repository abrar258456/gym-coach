package com.company.gymme.gym.model

enum class MachineSource { AI, MANUAL }

/** A confirmed machine of the user's gym and the library exercises it is for. */
data class GymMachine(
    val id: String,
    val uid: String,
    val name: String,
    val exerciseIds: List<String>,
    val source: MachineSource,
    val confidence: Double?,
    val localPhotoPath: String?,
    val localStickerPath: String?,
    val photoUrl: String?,
    val stickerPhotoUrl: String?,
    val createdAt: Long,
    val updatedAt: Long,
)
