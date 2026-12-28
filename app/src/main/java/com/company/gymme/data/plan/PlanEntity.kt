package com.company.gymme.data.plan

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.company.gymme.data.local.SyncState

/** A training plan; [daysJson] holds the plan days, dates are epoch days. */
@Entity(tableName = "plan", indices = [Index("uid")])
data class PlanEntity(
    @PrimaryKey val id: String,
    val uid: String,
    val blockNumber: Int,
    val startDate: Long?,
    val endDate: Long?,
    val status: String,
    val source: String,
    val archetype: String,
    val inputsSignature: String,
    val daysJson: String,
    val coachNote: String?,
    val coachNoteKey: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val syncState: SyncState,
    @ColumnInfo(defaultValue = "1") val stage: Int = 1,
)
