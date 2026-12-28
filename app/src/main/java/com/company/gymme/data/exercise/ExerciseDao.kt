package com.company.gymme.data.exercise

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ExerciseDao {
    @Query("SELECT * FROM exercise")
    fun observeAll(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercise WHERE id = :id")
    suspend fun get(id: String): ExerciseEntity?

    @Query("SELECT version FROM library_meta WHERE `key` = 'exercises'")
    suspend fun version(): Int?

    @Query("DELETE FROM exercise")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ExerciseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeta(meta: LibraryMetaEntity)

    @Transaction
    suspend fun replaceAll(items: List<ExerciseEntity>, version: Int) {
        deleteAll()
        insertAll(items)
        upsertMeta(LibraryMetaEntity(version = version))
    }
}
