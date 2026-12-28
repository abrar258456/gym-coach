package com.company.gymme.data.exercise

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.ExerciseLibraryJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExerciseRepository @Inject constructor(
    private val dao: ExerciseDao,
    private val source: BundledLibrarySource,
) {
    /** Loads the bundled library into Room when none is stored or the bundled version is newer. */
    suspend fun ensureLoaded() {
        val library = ExerciseLibraryJson.parse(source.read())
        val stored = dao.version()
        if (stored == null || stored < library.libraryVersion) {
            dao.replaceAll(library.exercises.map { it.toEntity() }, library.libraryVersion)
        }
    }

    fun observeAll(): Flow<List<Exercise>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun get(id: String): Exercise? = dao.get(id)?.toDomain()
}
