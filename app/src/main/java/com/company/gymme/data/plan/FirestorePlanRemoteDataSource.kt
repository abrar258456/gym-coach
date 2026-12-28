package com.company.gymme.data.plan

import android.util.Log
import com.company.gymme.plan.model.Plan
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

class FirestorePlanRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
) : PlanRemoteDataSource {
    override suspend fun upload(plan: Plan) {
        // Whole-document set(): idempotent, so a retry after a lost acknowledgement is safe.
        plans(plan.uid).document(plan.id).set(PlanFirestoreMapper.toMap(plan)).await()
    }

    override suspend fun fetchAll(uid: String): List<Plan> =
        plans(uid).get(Source.SERVER).await().documents.mapNotNull { doc ->
            try {
                PlanFirestoreMapper.fromMap(uid, doc.id, doc.data.orEmpty())
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Skipping malformed plan ${doc.id}", e)
                null
            }
        }

    private fun plans(uid: String) = firestore.collection("users").document(uid).collection("plans")

    private companion object {
        const val TAG = "PlanRemote"
    }
}
