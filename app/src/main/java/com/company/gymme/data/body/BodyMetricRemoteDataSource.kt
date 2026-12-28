package com.company.gymme.data.body

import java.time.LocalDate

/** A body metric document with the time it was last written. */
data class RemoteBodyMetric(val metric: BodyMetric, val updatedAt: Long)

interface BodyMetricRemoteDataSource {
    /** Writes the whole `users/{uid}/bodyMetrics/{date}` document. */
    suspend fun upload(uid: String, metric: BodyMetric, updatedAt: Long)

    /** Deletes the document; a missing doc is not an error. */
    suspend fun delete(uid: String, date: LocalDate)

    suspend fun fetchAll(uid: String): List<RemoteBodyMetric>
}
