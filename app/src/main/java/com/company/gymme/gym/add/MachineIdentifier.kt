package com.company.gymme.gym.add

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.company.gymme.data.exercise.ExerciseRepository
import com.company.gymme.data.gym.GymMachineRemoteDataSource
import com.company.gymme.exercise.model.Equipment
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

interface MachineIdentifier {
    /** Uploads [photos] (machine photo first, optional sticker second) and asks the cloud function. Never throws except on cancellation. */
    suspend fun identify(uid: String, machineId: String, photos: List<File>, language: String): IdentifyResult
}

fun interface NetworkStatus {
    fun hasValidatedNetwork(): Boolean
}

class AndroidNetworkStatus @Inject constructor(
    @ApplicationContext private val context: Context,
) : NetworkStatus {
    override fun hasValidatedNetwork(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

/** Without a validated network there is nothing to wait for: fail at once instead of after the upload timeout. */
internal suspend fun identifyIfOnline(network: NetworkStatus, block: suspend () -> IdentifyResult): IdentifyResult =
    if (network.hasValidatedNetwork()) block() else IdentifyResult.Failed(IdentifyFailure.OFFLINE)

object IdentifyErrors {
    fun map(e: Throwable, hasNetwork: Boolean): IdentifyResult.Failed = IdentifyResult.Failed(failure(e, hasNetwork))

    /** The failure kind for a callable error; shared with the plan generator. */
    fun failure(e: Throwable, hasNetwork: Boolean): IdentifyFailure {
        val offline = IdentifyFailure.OFFLINE
        val unavailable = IdentifyFailure.UNAVAILABLE
        return when {
            e is TimeoutCancellationException -> if (hasNetwork) unavailable else offline
            e is FirebaseFunctionsException -> when (e.code) {
                FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED -> IdentifyFailure.LIMIT_REACHED
                FirebaseFunctionsException.Code.UNAVAILABLE,
                FirebaseFunctionsException.Code.DEADLINE_EXCEEDED -> if (hasNetwork) unavailable else offline
                else -> unavailable // NOT_FOUND (not deployed), INTERNAL, ...
            }
            e is IOException || e is FirebaseNetworkException -> if (hasNetwork) unavailable else offline
            else -> unavailable
        }
    }
}

class FirebaseMachineIdentifier @Inject constructor(
    private val functions: FirebaseFunctions,
    private val remote: GymMachineRemoteDataSource,
    private val exercises: ExerciseRepository,
    private val network: NetworkStatus,
) : MachineIdentifier {
    override suspend fun identify(uid: String, machineId: String, photos: List<File>, language: String): IdentifyResult =
        identifyIfOnline(network) { upload(uid, machineId, photos, language) }

    private suspend fun upload(uid: String, machineId: String, photos: List<File>, language: String): IdentifyResult =
        try {
            withTimeout(TIMEOUT_MS) {
                val names = listOf(GymMachineRemoteDataSource.MACHINE_PHOTO, GymMachineRemoteDataSource.STICKER_PHOTO)
                val urls = photos.take(names.size).mapIndexed { i, f -> remote.uploadPhoto(uid, machineId, f, names[i]) }
                val paths = urls.indices.map { "users/$uid/gymMachines/$machineId/${names[it]}" }
                exercises.ensureLoaded()
                val known = exercises.observeAll().first()
                    .filter { it.equipment == Equipment.MACHINE || it.equipment == Equipment.CABLE }
                    .map { it.id }.toSet()
                val callable = functions.getHttpsCallable("identifyMachine").withTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
                val data = callable.call(mapOf("photoPaths" to paths, "language" to language)).await().getData()
                IdentifyResultParser.parse(data, known, urls)
            }
        } catch (e: TimeoutCancellationException) {
            IdentifyErrors.map(e, network.hasValidatedNetwork())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            IdentifyErrors.map(e, network.hasValidatedNetwork())
        }

    private companion object {
        const val TIMEOUT_MS = 60_000L
    }
}
