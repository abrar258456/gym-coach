package com.company.gymme.data.body

import com.company.gymme.profile.model.ProfileRules
import java.time.LocalDate

/** What a check-in can record, in the order it is asked. Weight is in kg with one decimal, the others in whole cm. */
enum class BodyMeasure(
    val range: ClosedFloatingPointRange<Double>,
    /** Where the -/+ buttons start when nothing is known yet. */
    val start: Double,
    val optional: Boolean = false,
) {
    WEIGHT(ProfileRules.WEIGHT_KG, 70.0),
    WAIST(ProfileRules.WAIST_CM.first.toDouble()..ProfileRules.WAIST_CM.last.toDouble(), 80.0),
    THIGH(25.0..120.0, 55.0),
    HIPS(50.0..200.0, 95.0, optional = true),
    CHEST(50.0..200.0, 95.0, optional = true),
    ARM(15.0..80.0, 30.0, optional = true),
    CALF(15.0..80.0, 36.0, optional = true),
}

/** One day's body measurements; at least one value is set. */
data class BodyMetric(
    val date: LocalDate,
    val weightKg: Double?,
    val waistCm: Int?,
    val thighCm: Int? = null,
    val hipsCm: Int? = null,
    val chestCm: Int? = null,
    val armCm: Int? = null,
    val calfCm: Int? = null,
) {
    fun value(measure: BodyMeasure): Double? = when (measure) {
        BodyMeasure.WEIGHT -> weightKg
        BodyMeasure.WAIST -> waistCm?.toDouble()
        BodyMeasure.THIGH -> thighCm?.toDouble()
        BodyMeasure.HIPS -> hipsCm?.toDouble()
        BodyMeasure.CHEST -> chestCm?.toDouble()
        BodyMeasure.ARM -> armCm?.toDouble()
        BodyMeasure.CALF -> calfCm?.toDouble()
    }

    /** At least one value, and every value in the range of its measure. */
    val isValid: Boolean
        get() {
            val values = BodyMeasure.entries.mapNotNull { m -> value(m)?.let { m to it } }
            return values.isNotEmpty() && values.all { (measure, value) -> value in measure.range }
        }

    companion object {
        fun of(date: LocalDate, values: Map<BodyMeasure, Double>): BodyMetric {
            fun cm(measure: BodyMeasure) = values[measure]?.toInt()
            return BodyMetric(
                date, values[BodyMeasure.WEIGHT], cm(BodyMeasure.WAIST), cm(BodyMeasure.THIGH), cm(BodyMeasure.HIPS),
                cm(BodyMeasure.CHEST), cm(BodyMeasure.ARM), cm(BodyMeasure.CALF),
            )
        }
    }
}

enum class SaveResult { SAVED, INVALID }
