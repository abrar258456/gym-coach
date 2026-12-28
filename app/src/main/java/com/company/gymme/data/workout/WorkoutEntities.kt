package com.company.gymme.data.workout

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.company.gymme.data.local.SyncState
import com.company.gymme.profile.model.Place
import com.company.gymme.workout.model.Effort

@Entity(tableName = "workout_session", indices = [Index("uid")])
data class WorkoutSessionEntity(
    @PrimaryKey val id: String,
    val uid: String,
    val planDayId: String?,
    val startedAt: Long,
    val finishedAt: Long?,
    val updatedAt: Long,
    val syncState: SyncState,
    val manualFinishAt: Long? = null,
    @ColumnInfo(defaultValue = "GYM") val place: Place = Place.GYM,
)

/** A hand-added session deleted locally whose cloud document is still to be removed. */
@Entity(tableName = "session_delete")
data class SessionDeleteEntity(@PrimaryKey val id: String, val uid: String)

@Entity(
    tableName = "session_exercise",
    primaryKeys = ["sessionId", "slot"],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SessionExerciseEntity(
    val sessionId: String,
    val slot: Int,
    val sortOrder: Int,
    val exerciseId: String,
    val stopped: Boolean,
    val targetSets: Int? = null,
    val targetReps: String? = null,
    val restSec: Int? = null,
)

@Entity(
    tableName = "workout_set",
    indices = [Index("sessionId"), Index("exerciseId")],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class WorkoutSetEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val exerciseId: String,
    val slot: Int,
    val setNumber: Int,
    val weightKg: Double?,
    val reps: Int?,
    val durationSec: Int?,
    val effort: Effort,
    val loggedAt: Long,
)

data class SessionWithDetails(
    @Embedded val session: WorkoutSessionEntity,
    @Relation(parentColumn = "id", entityColumn = "sessionId") val exercises: List<SessionExerciseEntity>,
    @Relation(parentColumn = "id", entityColumn = "sessionId") val sets: List<WorkoutSetEntity>,
)
