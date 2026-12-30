package com.company.gymme.data.body

import androidx.room.Entity
import androidx.room.Index
import com.company.gymme.data.local.SyncState
import java.time.LocalDate

/** One body measurement per (uid, ISO [date]). [deleted] is a tombstone kept until the removal is uploaded. */
@Entity(tableName = "body_metric", primaryKeys = ["uid", "date"], indices = [Index("uid")])
data class BodyMetricEntity(
    val uid: String,
    val date: String,
    val weightKg: Double?,
    val waistCm: Int?,
    val deleted: Boolean,
    val updatedAt: Long,
    val syncState: SyncState,
    val thighCm: Int? = null,
    val hipsCm: Int? = null,
    val chestCm: Int? = null,
    val armCm: Int? = null,
    val calfCm: Int? = null,
)

fun BodyMetric.toEntity(uid: String, updatedAt: Long, syncState: SyncState, deleted: Boolean = false) =
    BodyMetricEntity(
        uid, date.toString(), weightKg, waistCm, deleted, updatedAt, syncState, thighCm, hipsCm, chestCm, armCm, calfCm,
    )

fun BodyMetricEntity.toDomain() =
    BodyMetric(LocalDate.parse(date), weightKg, waistCm, thighCm, hipsCm, chestCm, armCm, calfCm)
