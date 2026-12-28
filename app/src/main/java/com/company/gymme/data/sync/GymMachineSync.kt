package com.company.gymme.data.sync

import android.util.Log
import androidx.work.ListenableWorker
import com.company.gymme.auth.AuthRepository
import com.company.gymme.data.gym.GymMachineDao
import com.company.gymme.data.gym.GymMachineEntity
import com.company.gymme.data.gym.GymMachineRemoteDataSource
import com.company.gymme.data.gym.MachinePhotos
import com.company.gymme.data.gym.toDomain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.io.File
import javax.inject.Inject

class GymMachineSync @Inject constructor(
    private val dao: GymMachineDao,
    private val remote: GymMachineRemoteDataSource,
    private val photos: MachinePhotos,
    private val auth: AuthRepository,
) {
    suspend fun uploadPending(): ListenableWorker.Result {
        val uid = auth.currentUid.value ?: return ListenableWorker.Result.success()
        var failed = false
        for (row in dao.pending(uid)) {
            try {
                if (row.deleted) removeRemote(uid, row) else uploadRow(uid, row)
            } catch (e: TimeoutCancellationException) {
                failed = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                // A row that cannot be decoded will never upload: skip it instead of retrying forever.
                Log.w(TAG, "Skipping undecodable gym machine ${row.id}", e)
            } catch (e: Exception) {
                failed = true
            }
        }
        return if (failed) ListenableWorker.Result.retry() else ListenableWorker.Result.success()
    }

    private suspend fun removeRemote(uid: String, row: GymMachineEntity) {
        withTimeout(UPLOAD_TIMEOUT_MS) { remote.delete(uid, row.id) }
        // Only if it is still the same tombstone: a save in between undeleted it.
        dao.deleteTombstone(row.id, row.updatedAt)
        if (dao.get(row.id) == null) photos.deleteFor(row.id)
    }

    private suspend fun uploadRow(uid: String, row: GymMachineEntity) {
        val machine = row.toDomain()
        val photoUrl = machine.photoUrl ?: existing(machine.localPhotoPath)?.let {
            withTimeout(UPLOAD_TIMEOUT_MS) {
                remote.uploadPhoto(uid, row.id, it, GymMachineRemoteDataSource.MACHINE_PHOTO)
            }
        }
        val stickerUrl = machine.stickerPhotoUrl ?: existing(machine.localStickerPath)?.let {
            withTimeout(UPLOAD_TIMEOUT_MS) {
                remote.uploadPhoto(uid, row.id, it, GymMachineRemoteDataSource.STICKER_PHOTO)
            }
        }
        if (photoUrl != machine.photoUrl || stickerUrl != machine.stickerPhotoUrl) {
            dao.setPhotoUrls(row.id, photoUrl, stickerUrl)
        }
        withTimeout(UPLOAD_TIMEOUT_MS) {
            remote.upload(machine.copy(photoUrl = photoUrl, stickerPhotoUrl = stickerUrl))
        }
        dao.markSynced(row.id, row.updatedAt)
        if (dao.get(row.id) == null) {
            // Removed while uploading: the doc would stay orphaned (and a later pull would resurrect it).
            try {
                withTimeout(UPLOAD_TIMEOUT_MS) { remote.delete(uid, row.id) }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Could not delete orphaned gym machine ${row.id}", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No row is left to retry from.
                Log.w(TAG, "Could not delete orphaned gym machine ${row.id}", e)
            }
        }
    }

    private fun existing(path: String?): File? = path?.let(::File)?.takeIf { it.isFile }

    private companion object {
        const val TAG = "GymMachineSync"
        const val UPLOAD_TIMEOUT_MS = 30_000L
    }
}
