package com.company.gymme.data.body

import androidx.room.withTransaction
import com.company.gymme.data.exercise.LibraryMetaEntity
import com.company.gymme.data.local.GymDatabase
import com.company.gymme.data.local.SyncState
import com.company.gymme.data.profile.Clock
import com.company.gymme.data.profile.ProfileRepository
import com.company.gymme.data.sync.SyncScheduler
import com.company.gymme.profile.model.ProfileRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import java.math.BigDecimal
import java.math.RoundingMode

@Singleton
class BodyMetricRepository @Inject constructor(
    private val dao: BodyMetricDao,
    private val db: GymDatabase,
    private val remote: BodyMetricRemoteDataSource,
    private val profiles: ProfileRepository,
    private val syncScheduler: SyncScheduler,
    private val clock: Clock,
) {
    /** Live entries, oldest date first. */
    fun observe(uid: String): Flow<List<BodyMetric>> = dao.observeLive(uid).map { rows -> rows.map { it.toDomain() } }

    /**
     * Stores [metric] (replacing any entry of the same date, reviving a deleted one). Invalid entries (out-of-range
     * values, no value, future date) store nothing. Saving the latest-dated entry copies its values into the profile.
     */
    suspend fun save(uid: String, metric: BodyMetric): SaveResult {
        val weight = metric.weightKg?.let { BigDecimal.valueOf(it).setScale(1, RoundingMode.HALF_UP).toDouble() }
        val valid = (weight != null || metric.waistCm != null) &&
            (weight == null || weight in ProfileRules.WEIGHT_KG) &&
            (metric.waistCm == null || metric.waistCm in ProfileRules.WAIST_CM) &&
            !metric.date.isAfter(today())
        if (!valid) return SaveResult.INVALID
        val clean = metric.copy(weightKg = weight)
        val isLatest = db.withTransaction {
            dao.upsert(clean.toEntity(uid, clock.now(), SyncState.PENDING))
            !dao.hasLiveAfter(uid, clean.date.toString())
        }
        if (isLatest) {
            profiles.getLocal(uid)?.let { p ->
                profiles.save(p.copy(weightKg = clean.weightKg ?: p.weightKg, waistCm = clean.waistCm ?: p.waistCm))
            }
        }
        syncScheduler.syncNow()
        return SaveResult.SAVED
    }

    /** Hides the entry until its removal is uploaded. Unknown or already deleted dates are ignored. */
    suspend fun delete(uid: String, date: LocalDate) {
        val changed = db.withTransaction {
            val row = dao.get(uid, date.toString())
            if (row == null || row.deleted) {
                false
            } else {
                dao.upsert(row.copy(deleted = true, updatedAt = clock.now(), syncState = SyncState.PENDING))
                true
            }
        }
        if (changed) syncScheduler.syncNow()
    }

    /** Restores the entries from the cloud once per uid; pulled rows never overwrite local rows or tombstones. */
    suspend fun pullOnce(uid: String) {
        val marker = pullMarkerKey(uid)
        if (dao.hasMarker(marker)) return
        val rows = remote.fetchAll(uid)
        db.withTransaction {
            dao.insertIfAbsent(rows.map { it.metric.toEntity(uid, it.updatedAt, SyncState.SYNCED) })
            dao.setMarker(LibraryMetaEntity(key = marker, version = 1))
        }
    }

    /** True while an entry (or a removal) of [uid] has not been uploaded yet. */
    suspend fun hasUnsent(uid: String): Boolean = dao.hasPending(uid)

    /** Removes all entries and pull markers, so the next sign-in pulls again. */
    suspend fun clearLocal() {
        db.withTransaction {
            dao.deleteAll()
            dao.deletePullMarkers()
        }
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock.now()).atZone(ZoneId.systemDefault()).toLocalDate()

    companion object {
        fun pullMarkerKey(uid: String) = "body_metrics_pulled:$uid"
    }
}
