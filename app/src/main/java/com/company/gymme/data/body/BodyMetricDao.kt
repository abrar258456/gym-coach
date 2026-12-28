package com.company.gymme.data.body

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.company.gymme.data.exercise.LibraryMetaEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BodyMetricDao {
    @Query("SELECT * FROM body_metric WHERE uid = :uid AND deleted = 0 ORDER BY date")
    fun observeLive(uid: String): Flow<List<BodyMetricEntity>>

    @Query("SELECT * FROM body_metric WHERE uid = :uid AND date = :date")
    suspend fun get(uid: String, date: String): BodyMetricEntity?

    @Upsert suspend fun upsert(row: BodyMetricEntity)

    // Pulled rows never replace what is already stored locally (including tombstones).
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIfAbsent(rows: List<BodyMetricEntity>)

    // ISO dates compare correctly as text.
    @Query("SELECT COUNT(*) > 0 FROM body_metric WHERE uid = :uid AND deleted = 0 AND date > :date")
    suspend fun hasLiveAfter(uid: String, date: String): Boolean

    // Includes tombstones: their removal still has to be uploaded.
    @Query("SELECT * FROM body_metric WHERE uid = :uid AND syncState = 'PENDING' ORDER BY date")
    suspend fun pending(uid: String): List<BodyMetricEntity>

    @Query("UPDATE body_metric SET syncState = 'SYNCED' WHERE uid = :uid AND date = :date AND updatedAt = :updatedAt")
    suspend fun markSynced(uid: String, date: String, updatedAt: Long)

    // Only the unchanged tombstone: a save after the removal started revives the row.
    @Query("DELETE FROM body_metric WHERE uid = :uid AND date = :date AND deleted = 1 AND updatedAt = :updatedAt")
    suspend fun deleteTombstone(uid: String, date: String, updatedAt: Long)

    @Query("SELECT COUNT(*) > 0 FROM body_metric WHERE uid = :uid AND syncState = 'PENDING'")
    suspend fun hasPending(uid: String): Boolean

    @Query("DELETE FROM body_metric") suspend fun deleteAll()

    @Query("SELECT COUNT(*) > 0 FROM library_meta WHERE `key` = :key") suspend fun hasMarker(key: String): Boolean
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setMarker(marker: LibraryMetaEntity)
    @Query("DELETE FROM library_meta WHERE `key` LIKE 'body_metrics_pulled:%'") suspend fun deletePullMarkers()
}
