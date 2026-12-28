package com.company.gymme.data.workout

import android.util.Log
import com.company.gymme.workout.model.WorkoutSession
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import java.time.ZoneId
import javax.inject.Inject

class FirestoreSessionRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
) : SessionRemoteDataSource {
    override suspend fun upload(session: WorkoutSession) {
        // Whole-document set(): idempotent, so a retry after a lost acknowledgement is safe.
        val data = SessionFirestoreMapper.toMap(session, ZoneId.systemDefault())
        sessions(session.uid).document(session.id).set(data).await()
    }

    override suspend fun delete(uid: String, id: String) {
        sessions(uid).document(id).delete().await()
    }

    override suspend fun fetchAll(uid: String): List<WorkoutSession> =
        sessions(uid).get(Source.SERVER).await().documents.mapNotNull { doc ->
            try {
                SessionFirestoreMapper.fromMap(uid, doc.id, doc.data.orEmpty())
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Skipping malformed session ${doc.id}", e)
                null
            }
        }

    private fun sessions(uid: String) = firestore.collection("users").document(uid).collection("sessions")

    private companion object {
        const val TAG = "SessionRemote"
    }
}
