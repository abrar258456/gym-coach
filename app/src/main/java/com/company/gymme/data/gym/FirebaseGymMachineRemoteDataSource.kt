package com.company.gymme.data.gym

import android.net.Uri
import android.util.Log
import com.company.gymme.gym.model.GymMachine
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.tasks.await
import java.io.File
import javax.inject.Inject

class FirebaseGymMachineRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val storage: FirebaseStorage,
) : GymMachineRemoteDataSource {
    override suspend fun uploadPhoto(uid: String, machineId: String, file: File, fileName: String): String {
        val ref = storage.reference.child(path(uid, machineId, fileName))
        val metadata = StorageMetadata.Builder().setContentType("image/jpeg").build()
        ref.putFile(Uri.fromFile(file), metadata).await()
        return ref.downloadUrl.await().toString()
    }

    override suspend fun upload(m: GymMachine) {
        // Whole-document set(): idempotent, so a retry after a lost acknowledgement is safe.
        machines(m.uid).document(m.id).set(GymMachineFirestoreMapper.toMap(m)).await()
    }

    override suspend fun delete(uid: String, machineId: String) {
        machines(uid).document(machineId).delete().await()
        for (name in listOf(GymMachineRemoteDataSource.MACHINE_PHOTO, GymMachineRemoteDataSource.STICKER_PHOTO)) {
            try {
                storage.reference.child(path(uid, machineId, name)).delete().await()
            } catch (e: StorageException) {
                if (e.errorCode != StorageException.ERROR_OBJECT_NOT_FOUND) throw e
            }
        }
    }

    override suspend fun fetchAll(uid: String): List<GymMachine> =
        machines(uid).get(Source.SERVER).await().documents.mapNotNull { doc ->
            try {
                GymMachineFirestoreMapper.fromMap(uid, doc.id, doc.data.orEmpty())
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Skipping malformed gym machine ${doc.id}", e)
                null
            }
        }

    private fun machines(uid: String) = firestore.collection("users").document(uid).collection("gymMachines")

    private fun path(uid: String, machineId: String, fileName: String) = "users/$uid/gymMachines/$machineId/$fileName"

    private companion object {
        const val TAG = "GymMachineRemote"
    }
}
