package com.company.gymme.data.body

import java.time.LocalDate

/** Maps a [BodyMetric] to and from its `users/{uid}/bodyMetrics/{date}` document (the id is the ISO date). */
object BodyMetricFirestoreMapper {
    fun toMap(m: BodyMetric, updatedAt: Long): Map<String, Any?> = mapOf(
        "date" to m.date.toString(),
        "weightKg" to m.weightKg,
        "waistCm" to m.waistCm,
        "thighCm" to m.thighCm,
        "hipsCm" to m.hipsCm,
        "chestCm" to m.chestCm,
        "armCm" to m.armCm,
        "calfCm" to m.calfCm,
        "updatedAt" to updatedAt,
    )

    /** Throws [IllegalArgumentException] on a bad date, out-of-range or missing values, or a wrong type. */
    fun fromMap(id: String, data: Map<String, Any?>): RemoteBodyMetric = try {
        val date = LocalDate.parse(id)
        fun cm(field: String) = (data[field] as Number?)?.toInt()
        val metric = BodyMetric(
            date, (data["weightKg"] as Number?)?.toDouble(), cm("waistCm"), cm("thighCm"), cm("hipsCm"), cm("chestCm"),
            cm("armCm"), cm("calfCm"),
        )
        require(metric.isValid) { "No value or a value out of range in body metric $id" }
        RemoteBodyMetric(metric, (data["updatedAt"] as Number).toLong())
    } catch (e: IllegalArgumentException) {
        throw e
    } catch (e: Exception) {
        throw IllegalArgumentException("Malformed body metric document $id", e)
    }
}
