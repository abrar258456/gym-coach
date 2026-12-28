package com.company.gymme.data.workout

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.company.gymme.data.exercise.LibraryMetaEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutDao {
    @Insert suspend fun insertSession(s: WorkoutSessionEntity)
    @Update suspend fun updateSession(s: WorkoutSessionEntity)
    @Upsert suspend fun upsertExercises(list: List<SessionExerciseEntity>)
    @Insert suspend fun insertSet(set: WorkoutSetEntity)

    // Pulled rows never replace what is already stored locally.
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertSessionsIfAbsent(list: List<WorkoutSessionEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertExercisesIfAbsent(list: List<SessionExerciseEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertSetsIfAbsent(list: List<WorkoutSetEntity>)

    // The history pull marker is a library_meta row keyed "sessions_pulled:<uid>".
    @Query("SELECT COUNT(*) > 0 FROM library_meta WHERE `key` = :key") suspend fun hasMarker(key: String): Boolean
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setMarker(marker: LibraryMetaEntity)
    @Query("DELETE FROM library_meta WHERE `key` LIKE 'sessions_pulled:%'") suspend fun deletePullMarkers()

    @Query("DELETE FROM workout_set WHERE id = :id") suspend fun deleteSet(id: String)
    @Query("DELETE FROM workout_session WHERE id = :id") suspend fun deleteSession(id: String)
    @Query("DELETE FROM workout_session") suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun queueDelete(row: SessionDeleteEntity)
    @Query("SELECT * FROM session_delete WHERE uid = :uid") suspend fun pendingDeletes(uid: String): List<SessionDeleteEntity>
    @Query("DELETE FROM session_delete WHERE id = :id") suspend fun removeDelete(id: String)
    @Query("SELECT COUNT(*) FROM session_delete WHERE uid = :uid") suspend fun pendingDeleteCount(uid: String): Int
    @Query("DELETE FROM session_delete") suspend fun deleteAllDeletes()

    @Transaction @Query("SELECT * FROM workout_session WHERE id = :id")
    fun observe(id: String): Flow<SessionWithDetails?>

    @Transaction @Query("SELECT * FROM workout_session WHERE id = :id")
    suspend fun get(id: String): SessionWithDetails?

    @Transaction @Query(
        "SELECT * FROM workout_session WHERE uid = :uid AND finishedAt IS NULL ORDER BY startedAt DESC LIMIT 1",
    )
    fun observeActive(uid: String): Flow<SessionWithDetails?>

    @Query("SELECT * FROM workout_session WHERE uid = :uid AND finishedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    suspend fun getActive(uid: String): WorkoutSessionEntity?

    @Transaction @Query(
        "SELECT * FROM workout_session WHERE uid = :uid AND finishedAt IS NOT NULL ORDER BY finishedAt DESC LIMIT :limit",
    )
    fun observeRecent(uid: String, limit: Int): Flow<List<SessionWithDetails>>

    @Transaction @Query(
        "SELECT * FROM workout_session WHERE uid = :uid AND finishedAt IS NOT NULL ORDER BY startedAt ASC, id",
    )
    fun observeFinished(uid: String): Flow<List<SessionWithDetails>>

    @Transaction @Query(
        "SELECT * FROM workout_session WHERE uid = :uid AND finishedAt IS NOT NULL AND syncState = 'PENDING'",
    )
    suspend fun pendingFinished(uid: String): List<SessionWithDetails>

    @Query("UPDATE workout_session SET syncState = 'SYNCED' WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSynced(id: String, updatedAt: Long)

    @Query(
        "SELECT w.id FROM workout_session w WHERE w.uid = :uid AND w.finishedAt IS NOT NULL AND w.id != :excludeId " +
            "AND EXISTS (SELECT 1 FROM workout_set s WHERE s.sessionId = w.id AND s.exerciseId = :exerciseId) " +
            "ORDER BY w.finishedAt DESC, w.startedAt DESC, w.id LIMIT :limit",
    )
    suspend fun recentSessionIdsWith(uid: String, exerciseId: String, excludeId: String, limit: Int): List<String>

    @Query("SELECT * FROM workout_set WHERE sessionId = :sessionId AND slot = :slot ORDER BY setNumber, loggedAt")
    suspend fun setsInSlot(sessionId: String, slot: Int): List<WorkoutSetEntity>

    /** Epoch ms when [uid]'s earliest finished session ended, if any. */
    @Query("SELECT MIN(finishedAt) FROM workout_session WHERE uid = :uid AND finishedAt IS NOT NULL")
    suspend fun firstFinishedAt(uid: String): Long?

    // Plan ids are UUIDs, so the prefix "<planId>#" contains no LIKE wildcard.
    @Query(
        "SELECT planDayId FROM workout_session WHERE uid = :uid AND finishedAt IS NOT NULL " +
            "AND planDayId LIKE :prefix || '%' ORDER BY finishedAt DESC LIMIT 1",
    )
    suspend fun lastPlanDayId(uid: String, prefix: String): String?

    /** Finished sessions that followed a day of the plan with id prefix [prefix] ("<planId>#") and started before [before] (epoch ms). */
    @Query(
        "SELECT COUNT(*) FROM workout_session WHERE uid = :uid AND finishedAt IS NOT NULL " +
            "AND planDayId LIKE :prefix || '%' AND startedAt < :before",
    )
    suspend fun finishedPlannedCount(uid: String, prefix: String, before: Long): Int

    // Any plan: accepting a new plan must not offer a second planned session the same day.
    @Query("SELECT MAX(finishedAt) FROM workout_session WHERE uid = :uid AND planDayId IS NOT NULL")
    suspend fun lastPlannedFinishedAt(uid: String): Long?

    /** Distinct exercises with a PAIN set in finished sessions started at or after [since] (epoch ms). */
    @Query(
        "SELECT DISTINCT s.exerciseId FROM workout_set s JOIN workout_session w ON w.id = s.sessionId " +
            "WHERE w.uid = :uid AND w.finishedAt IS NOT NULL AND w.startedAt >= :since AND s.effort = 'PAIN'",
    )
    suspend fun painExerciseIdsSince(uid: String, since: Long): List<String>

    @Query("SELECT COUNT(*) FROM workout_session WHERE uid = :uid") suspend fun countFor(uid: String): Int

    @Query("SELECT COUNT(*) FROM workout_session WHERE uid = :uid AND (finishedAt IS NULL OR syncState = 'PENDING')")
    suspend fun unsentCount(uid: String): Int

    @Query("UPDATE session_exercise SET sortOrder = sortOrder + 1 WHERE sessionId = :sessionId AND sortOrder > :after")
    suspend fun shiftAfter(sessionId: String, after: Int)

    @Query("UPDATE session_exercise SET sortOrder = :sortOrder WHERE sessionId = :sessionId AND slot = :slot")
    suspend fun setSortOrder(sessionId: String, slot: Int, sortOrder: Int)

    @Query("UPDATE session_exercise SET stopped = :stopped WHERE sessionId = :sessionId AND slot = :slot")
    suspend fun setStopped(sessionId: String, slot: Int, stopped: Boolean)
}
