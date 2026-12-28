package com.company.gymme.data.gym

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.company.gymme.data.local.SyncState

/**
 * A confirmed gym machine. [exerciseIdsJson] is a JSON list of exercise ids. [deleted] is a tombstone kept until
 * the removal is uploaded; [everSynced] says a Firestore doc exists for it.
 */
@Entity(tableName = "gym_machine", indices = [Index("uid")])
data class GymMachineEntity(
    @PrimaryKey val id: String,
    val uid: String,
    val name: String,
    val exerciseIdsJson: String,
    val source: String,
    val confidence: Double?,
    val localPhotoPath: String?,
    val localStickerPath: String?,
    val photoUrl: String?,
    val stickerPhotoUrl: String?,
    val deleted: Boolean,
    @ColumnInfo(defaultValue = "0") val everSynced: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val syncState: SyncState,
)
