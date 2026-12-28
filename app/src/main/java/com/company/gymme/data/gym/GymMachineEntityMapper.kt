package com.company.gymme.data.gym

import com.company.gymme.data.local.SyncState
import com.company.gymme.gym.model.GymMachine
import com.company.gymme.gym.model.MachineSource
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private val idsSerializer = ListSerializer(String.serializer())

fun GymMachine.toEntity(
    syncState: SyncState,
    deleted: Boolean = false,
    everSynced: Boolean = false,
) = GymMachineEntity(
    id = id,
    uid = uid,
    name = name,
    exerciseIdsJson = Json.encodeToString(idsSerializer, exerciseIds),
    source = source.name,
    confidence = confidence,
    localPhotoPath = localPhotoPath,
    localStickerPath = localStickerPath,
    photoUrl = photoUrl,
    stickerPhotoUrl = stickerPhotoUrl,
    deleted = deleted,
    everSynced = everSynced,
    createdAt = createdAt,
    updatedAt = updatedAt,
    syncState = syncState,
)

fun GymMachineEntity.toDomain() = GymMachine(
    id = id,
    uid = uid,
    name = name,
    exerciseIds = Json.decodeFromString(idsSerializer, exerciseIdsJson),
    source = MachineSource.valueOf(source),
    confidence = confidence,
    localPhotoPath = localPhotoPath,
    localStickerPath = localStickerPath,
    photoUrl = photoUrl,
    stickerPhotoUrl = stickerPhotoUrl,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
