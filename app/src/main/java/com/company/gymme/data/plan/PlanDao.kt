package com.company.gymme.data.plan

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.company.gymme.data.exercise.LibraryMetaEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlanDao {
    @Upsert suspend fun upsert(plan: PlanEntity)
    @Update suspend fun update(plan: PlanEntity)

    // Pulled rows never replace what is already stored locally.
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIfAbsent(list: List<PlanEntity>)

    @Query("SELECT * FROM plan WHERE id = :id") suspend fun get(id: String): PlanEntity?

    @Query("SELECT * FROM plan WHERE uid = :uid AND status = 'ACTIVE' ORDER BY updatedAt DESC, id LIMIT 1")
    fun observeActive(uid: String): Flow<PlanEntity?>

    @Query("SELECT * FROM plan WHERE uid = :uid AND status = 'ACTIVE' ORDER BY updatedAt DESC, id LIMIT 1")
    suspend fun getActive(uid: String): PlanEntity?

    /** Every plan of [uid] the user trained with (the active one and the archived ones). */
    @Query("SELECT * FROM plan WHERE uid = :uid AND status IN ('ACTIVE', 'ARCHIVED')")
    fun observeFollowed(uid: String): Flow<List<PlanEntity>>

    @Query("SELECT * FROM plan WHERE uid = :uid AND status = 'PROPOSED' ORDER BY createdAt DESC LIMIT 1")
    fun observeProposed(uid: String): Flow<PlanEntity?>

    @Query("DELETE FROM plan WHERE uid = :uid AND status = 'PROPOSED'") suspend fun deleteProposed(uid: String)
    @Query("DELETE FROM plan WHERE id = :id AND status = 'PROPOSED'") suspend fun deleteProposedById(id: String)
    @Query("DELETE FROM plan") suspend fun deleteAll()

    @Query("SELECT MAX(blockNumber) FROM plan WHERE uid = :uid AND status IN ('ACTIVE', 'ARCHIVED')")
    suspend fun maxBlockNumber(uid: String): Int?

    @Query("SELECT MIN(startDate) FROM plan WHERE uid = :uid AND status IN ('ACTIVE', 'ARCHIVED')")
    suspend fun firstStartEpochDay(uid: String): Long?

    // PROPOSED plans are never uploaded.
    @Query(
        "SELECT * FROM plan WHERE uid = :uid AND status IN ('ACTIVE', 'ARCHIVED') AND syncState = 'PENDING' " +
            "ORDER BY createdAt, id",
    )
    suspend fun pending(uid: String): List<PlanEntity>

    @Query("UPDATE plan SET syncState = 'SYNCED' WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSynced(id: String, updatedAt: Long)

    // Archives every ACTIVE plan of the uid except [keepId] (pass "" to archive them all).
    @Query(
        "UPDATE plan SET status = 'ARCHIVED', updatedAt = :now, syncState = 'PENDING' " +
            "WHERE uid = :uid AND status = 'ACTIVE' AND id != :keepId",
    )
    suspend fun archiveActiveExcept(uid: String, keepId: String, now: Long)

    @Query(
        "SELECT COUNT(*) > 0 FROM plan WHERE uid = :uid AND status IN ('ACTIVE', 'ARCHIVED') " +
            "AND syncState = 'PENDING'",
    )
    suspend fun hasPending(uid: String): Boolean

    @Query("SELECT COUNT(*) FROM plan WHERE uid = :uid") suspend fun countFor(uid: String): Int

    // The pull marker is a library_meta row keyed "plans_pulled:<uid>".
    @Query("SELECT COUNT(*) > 0 FROM library_meta WHERE `key` = :key") suspend fun hasMarker(key: String): Boolean
    @Query("SELECT COUNT(*) > 0 FROM library_meta WHERE `key` = :key") fun observeMarker(key: String): Flow<Boolean>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setMarker(marker: LibraryMetaEntity)
    @Query("DELETE FROM library_meta WHERE `key` LIKE 'plans_pulled:%'") suspend fun deletePullMarkers()
}
