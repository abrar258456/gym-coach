package com.company.gymme.data.body

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import javax.inject.Inject

class FirestoreBodyMetricRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
) : BodyMetricRemoteDataSource {
    override suspend fun upload(uid: String, metric: BodyMetric, updatedAt: Long) {
        // Whole-document set(): idempotent, so a retry after a lost acknowledgement is safe.
        metrics(uid).document(metric.date.toString()).set(BodyMetricFirestoreMapper.toMap(metric, updatedAt)).await()
    }

    override suspend fun delete(uid: String, date: LocalDate) {
        metrics(uid).document(date.toString()).delete().await()
    }

    override suspend fun fetchAll(uid: String): List<RemoteBodyMetric> =
        metrics(uid).get(Source.SERVER).await().documents.mapNotNull { doc ->
            try {
                BodyMetricFirestoreMapper.fromMap(doc.id, doc.data.orEmpty())
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Skipping malformed body metric ${doc.id}", e)
                null
            }
        }

    private fun metrics(uid: String) = firestore.collection("users").document(uid).collection("bodyMetrics")

    private companion object {
        const val TAG = "BodyMetricRemote"
    }
}
