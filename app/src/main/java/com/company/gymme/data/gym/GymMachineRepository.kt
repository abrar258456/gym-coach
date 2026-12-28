package com.company.gymme.data.gym

import androidx.room.withTransaction
import com.company.gymme.data.exercise.LibraryMetaEntity
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.gym.model.GymMachine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GymMachineRepository @Inject constructor(
    private val dao: GymMachineDao,
    private val db: GymDatabase,
    private val photos: MachinePhotos,
    private val remote: GymMachineRemoteDataSource,
    private val syncScheduler: SyncScheduler,
    private val clock: Clock,
) {
    // Uids whose machines pull failed since the app started (offline): the app stops waiting for it.
    private val pullFailed = MutableStateFlow(emptySet<String>())

    fun observeAll(uid: String): Flow<List<GymMachine>> =
        dao.observeAll(uid).map { list -> list.map { it.toDomain() } }

    /** The union of the exercise ids of [uid]'s machines (removed ones excluded); plans are checked against it. */
    fun observeExerciseIds(uid: String): Flow<Set<String>> =
        dao.observeExerciseIdsJson(uid).map(::union).distinctUntilChanged()

    suspend fun exerciseIds(uid: String): Set<String> = union(dao.exerciseIdsJson(uid))

    private fun union(rows: List<String>): Set<String> =
        rows.flatMapTo(mutableSetOf()) { Json.decodeFromString(idsSerializer, it) }

    /** Null once the machine is removed. */
    fun observe(id: String): Flow<GymMachine?> = dao.observe(id).map { it?.toDomain() }

    /** Inserts or updates [machine]; stamps [GymMachine.updatedAt] and keeps an existing row's createdAt. */
    suspend fun save(machine: GymMachine) {
        db.withTransaction {
            val now = clock.now()
            val existing = dao.get(machine.id)
            dao.upsert(
                machine.copy(createdAt = existing?.createdAt ?: now, updatedAt = now)
                    .toEntity(SyncState.PENDING, deleted = false, everSynced = existing?.everSynced ?: false),
            )
        }
        syncScheduler.syncNow()
    }

    /**
     * Removes the machine. A machine never uploaded and without uploaded photos is deleted outright with its local
     * photos; otherwise it becomes a tombstone until the removal is uploaded (which also deletes its Storage photos). Unknown or already removed ids are ignored.
     */
    suspend fun remove(id: String) {
        val outcome = db.withTransaction {
            val row = dao.get(id) ?: return@withTransaction Removal.NONE
            if (row.deleted) return@withTransaction Removal.NONE
            if (!row.everSynced && row.photoUrl == null && row.stickerPhotoUrl == null) {
                dao.deleteRow(id)
                return@withTransaction Removal.DELETED
            }
            dao.upsert(row.copy(deleted = true, updatedAt = clock.now(), syncState = SyncState.PENDING))
            Removal.TOMBSTONED
        }
        when (outcome) {
            Removal.DELETED -> photos.deleteFor(id)
            Removal.TOMBSTONED -> syncScheduler.syncNow()
            Removal.NONE -> Unit
        }
    }

    /**
     * First login or reinstall: restores the machines from the cloud. Runs until one pull succeeds for [uid]; pulled
     * rows never overwrite local ones (a local tombstone stays a tombstone).
     */
    suspend fun pullOnce(uid: String) {
        val marker = pullMarkerKey(uid)
        if (dao.hasMarker(marker)) return
        val machines = try {
            remote.fetchAll(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            pullFailed.update { it + uid }
            throw e
        }
        db.withTransaction {
            dao.insertIfAbsent(
                machines.map {
                    it.copy(localPhotoPath = null, localStickerPath = null)
                        .toEntity(SyncState.SYNCED, deleted = false, everSynced = true)
                },
            )
            dao.setMarker(LibraryMetaEntity(key = marker, version = 1))
        }
    }

    /**
     * True once a machines pull succeeded for [uid] or one failed since the app started. Until then the machine
     * list may be incomplete (reinstall), so anything judged against it is unknown.
     */
    fun observePullSettled(uid: String): Flow<Boolean> =
        combine(dao.observeMarker(pullMarkerKey(uid)), pullFailed) { pulled, failed -> pulled || uid in failed }

    /** True while a machine (or a removal) of [uid] has not been uploaded yet. */
    suspend fun hasUnsent(uid: String): Boolean = dao.hasPending(uid)

    /** Removes all machines, pull markers and photo files, so the next sign-in pulls again. */
    suspend fun clearLocal() {
        db.withTransaction {
            dao.deleteAll()
            dao.deletePullMarkers()
        }
        photos.deleteAll()
        pullFailed.value = emptySet()
    }

    private enum class Removal { NONE, DELETED, TOMBSTONED }

    companion object {
        fun pullMarkerKey(uid: String) = "machines_pulled:$uid"

        private val idsSerializer = ListSerializer(String.serializer())
    }
}
