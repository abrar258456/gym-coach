package com.company.gymme.progress.model

import com.company.gymme.data.body.BodyMeasure
import com.company.gymme.data.body.BodyMetric
import kotlin.math.round

/**
 * The latest weight and waist with their change since the first entry (latest minus first); a change is null
 * with fewer than 2 values. The weight change is rounded to 1 decimal.
 */
data class BodyTrend(val latestWeight: Double?, val weightChange: Double?, val latestWaist: Int?, val waistChange: Int?) {
    companion object {
        /** [metrics] oldest first. */
        fun of(metrics: List<BodyMetric>): BodyTrend {
            val weights = metrics.mapNotNull { it.weightKg }
            val waists = metrics.mapNotNull { it.waistCm }
            return BodyTrend(
                latestWeight = weights.lastOrNull(),
                weightChange = if (weights.size < 2) null else round((weights.last() - weights.first()) * 10) / 10,
                latestWaist = waists.lastOrNull(),
                waistChange = if (waists.size < 2) null else waists.last() - waists.first(),
            )
        }
    }
}

/** The latest value of one measure and its change since the first one (null with fewer than 2 values). */
data class MeasureTrend(val measure: BodyMeasure, val latest: Double, val change: Double?) {
    companion object {
        /** The measures with at least one value, in the check-in order; [metrics] oldest first. */
        fun all(metrics: List<BodyMetric>): List<MeasureTrend> = BodyMeasure.entries.mapNotNull { measure ->
            val values = metrics.mapNotNull { it.value(measure) }
            values.lastOrNull()?.let { latest ->
                MeasureTrend(measure, latest, if (values.size < 2) null else round((latest - values.first()) * 10) / 10)
            }
        }
    }
}
