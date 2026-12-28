package com.company.gymme.data.gym

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.company.gymme.data.exercise.LibraryMetaEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GymMachineDao {
    @Query("SELECT * FROM gym_machine WHERE uid = :uid AND deleted = 0 ORDER BY createdAt DESC, id")
    fun observeAll(uid: String): Flow<List<GymMachineEntity>>

    @Query("SELECT exerciseIdsJson FROM gym_machine WHERE uid = :uid AND deleted = 0")
    fun observeExerciseIdsJson(uid: String): Flow<List<String>>

    @Query("SELECT exerciseIdsJson FROM gym_machine WHERE uid = :uid AND deleted = 0")
    suspend fun exerciseIdsJson(uid: String): List<String>

    @Query("SELECT * FROM gym_machine WHERE id = :id AND deleted = 0")
    fun observe(id: String): Flow<GymMachineEntity?>

    @Query("SELECT * FROM gym_machine WHERE id = :id") suspend fun get(id: String): GymMachineEntity?

    @Upsert suspend fun upsert(machine: GymMachineEntity)

    // Pulled rows never replace what is already stored locally.
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIfAbsent(list: List<GymMachineEntity>)

    // Includes tombstones: their removal still has to be uploaded.
    @Query("SELECT * FROM gym_machine WHERE uid = :uid AND syncState = 'PENDING' ORDER BY createdAt, id")
    suspend fun pending(uid: String): List<GymMachineEntity>

    @Query(
        "UPDATE gym_machine SET syncState = 'SYNCED', everSynced = 1 WHERE id = :id AND updatedAt = :updatedAt",
    )
    suspend fun markSynced(id: String, updatedAt: Long)

    // Saves the Storage URLs without touching updatedAt or syncState: the row is still being uploaded.
    @Query("UPDATE gym_machine SET photoUrl = :photoUrl, stickerPhotoUrl = :stickerUrl WHERE id = :id")
    suspend fun setPhotoUrls(id: String, photoUrl: String?, stickerUrl: String?)

    // Only the unchanged tombstone: a save after the removal started un-deletes the row.
    @Query("DELETE FROM gym_machine WHERE id = :id AND deleted = 1 AND updatedAt = :updatedAt")
    suspend fun deleteTombstone(id: String, updatedAt: Long)

    @Query("DELETE FROM gym_machine WHERE id = :id") suspend fun deleteRow(id: String)

    @Query("SELECT COUNT(*) > 0 FROM gym_machine WHERE uid = :uid AND syncState = 'PENDING'")
    suspend fun hasPending(uid: String): Boolean

    @Query("DELETE FROM gym_machine") suspend fun deleteAll()

    // The pull marker is a library_meta row keyed "machines_pulled:<uid>".
    @Query("SELECT COUNT(*) > 0 FROM library_meta WHERE `key` = :key") suspend fun hasMarker(key: String): Boolean
    @Query("SELECT COUNT(*) > 0 FROM library_meta WHERE `key` = :key") fun observeMarker(key: String): Flow<Boolean>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setMarker(marker: LibraryMetaEntity)
    @Query("DELETE FROM library_meta WHERE `key` LIKE 'machines_pulled:%'") suspend fun deletePullMarkers()
}
