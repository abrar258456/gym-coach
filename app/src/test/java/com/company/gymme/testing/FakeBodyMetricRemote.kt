package com.company.gymme.testing

import com.company.gymme.data.body.BodyMetric
import com.company.gymme.data.body.BodyMetricRemoteDataSource
import com.company.gymme.data.body.RemoteBodyMetric
import java.time.LocalDate

class FakeBodyMetricRemote : BodyMetricRemoteDataSource {
    var fetchResult: List<RemoteBodyMetric> = emptyList()
    var fetchError: Exception? = null
    var uploadError: Exception? = null
    var deleteError: Exception? = null
    var onUpload: suspend () -> Unit = {}
    val uploaded = mutableListOf<RemoteBodyMetric>()
    val deleted = mutableListOf<LocalDate>()
    var fetchCalls = 0

    override suspend fun upload(uid: String, metric: BodyMetric, updatedAt: Long) {
        uploadError?.let { throw it }
        onUpload()
        uploaded += RemoteBodyMetric(metric, updatedAt)
    }

    override suspend fun delete(uid: String, date: LocalDate) {
        deleteError?.let { throw it }
        deleted += date
    }

    override suspend fun fetchAll(uid: String): List<RemoteBodyMetric> {
        fetchCalls++
        fetchError?.let { throw it }
        return fetchResult
    }
}
