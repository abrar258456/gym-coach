package com.company.gymme.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Upsert
    suspend fun upsert(profile: ProfileEntity)

    @Query("SELECT * FROM profile WHERE uid = :uid")
    fun observe(uid: String): Flow<ProfileEntity?>

    @Query("SELECT * FROM profile WHERE uid = :uid")
    suspend fun get(uid: String): ProfileEntity?

    @Query("DELETE FROM profile")
    suspend fun deleteAll()

    @Query("SELECT * FROM profile WHERE syncState = 'PENDING'")
    suspend fun pending(): List<ProfileEntity>

    // Matches on updatedAt so a row edited while an upload was in flight stays PENDING.
    @Query("UPDATE profile SET syncState = 'SYNCED' WHERE uid = :uid AND updatedAt = :updatedAt")
    suspend fun markSynced(uid: String, updatedAt: Long)
}
