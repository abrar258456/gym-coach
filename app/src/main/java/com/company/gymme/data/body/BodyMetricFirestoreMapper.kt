package com.company.gymme.data.body

import com.company.gymme.profile.model.ProfileRules
import java.time.LocalDate

/** Maps a [BodyMetric] to and from its `users/{uid}/bodyMetrics/{date}` document (the id is the ISO date). */
object BodyMetricFirestoreMapper {
    fun toMap(m: BodyMetric, updatedAt: Long): Map<String, Any?> = mapOf(
        "date" to m.date.toString(),
        "weightKg" to m.weightKg,
        "waistCm" to m.waistCm,
        "updatedAt" to updatedAt,
    )

    /** Throws [IllegalArgumentException] on a bad date, out-of-range or missing values, or a wrong type. */
    fun fromMap(id: String, data: Map<String, Any?>): RemoteBodyMetric = try {
        val date = LocalDate.parse(id)
        val weight = (data["weightKg"] as Number?)?.toDouble()
        val waist = (data["waistCm"] as Number?)?.toInt()
        require(weight != null || waist != null) { "No values in body metric $id" }
        require(weight == null || weight in ProfileRules.WEIGHT_KG) { "Weight out of range in $id" }
        require(waist == null || waist in ProfileRules.WAIST_CM) { "Waist out of range in $id" }
        RemoteBodyMetric(BodyMetric(date, weight, waist), (data["updatedAt"] as Number).toLong())
    } catch (e: IllegalArgumentException) {
        throw e
    } catch (e: Exception) {
        throw IllegalArgumentException("Malformed body metric document $id", e)
    }
}
