package com.company.gymme.data.workout

import com.company.gymme.workout.model.WorkoutSession

interface SessionRemoteDataSource {
    /** Uploads one finished session; throws on failure. */
    suspend fun upload(session: WorkoutSession)

    /** Removes the document of session [id]; succeeds when it is already gone, throws on failure. */
    suspend fun delete(uid: String, id: String)

    /** Fetches every finished session of [uid]; throws on failure. */
    suspend fun fetchAll(uid: String): List<WorkoutSession>
}
