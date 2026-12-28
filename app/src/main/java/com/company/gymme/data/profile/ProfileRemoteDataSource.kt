package com.company.gymme.data.profile

import com.company.gymme.profile.model.Profile
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

sealed interface RemoteFetch {
    data class Found(val remote: RemoteProfile) : RemoteFetch
    data object NotFound : RemoteFetch
    data object NetworkError : RemoteFetch
}

interface ProfileRemoteDataSource {
    suspend fun fetch(uid: String): RemoteFetch

    /** Throws on failure. */
    suspend fun upload(profile: Profile)
}

class FirestoreProfileRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
) : ProfileRemoteDataSource {
    override suspend fun fetch(uid: String): RemoteFetch = try {
        val doc = firestore.collection(USERS).document(uid).get(Source.SERVER).await()
        val data = doc.data
        if (!doc.exists() || data == null) {
            RemoteFetch.NotFound
        } else {
            RemoteFetch.Found(ProfileFirestoreMapper.fromMap(uid, data))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: FirebaseFirestoreException) {
        if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) RemoteFetch.NetworkError else throw e
    } catch (e: FirebaseNetworkException) {
        RemoteFetch.NetworkError
    }

    override suspend fun upload(profile: Profile) {
        val data: MutableMap<String, Any> = ProfileFirestoreMapper.toMap(profile).toMutableMap()
        ProfileFirestoreMapper.clearedOptionalKeys(profile).forEach { data[it] = FieldValue.delete() }
        firestore.collection(USERS).document(profile.uid).set(data, SetOptions.merge()).await()
    }

    private companion object {
        const val USERS = "users"
    }
}
