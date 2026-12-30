package com.company.gymme.progress

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.company.gymme.R
import com.company.gymme.data.body.BodyMeasure
import com.company.gymme.workout.WorkoutFormat
import kotlin.math.abs

@StringRes
fun BodyMeasure.labelRes(): Int = when (this) {
    BodyMeasure.WEIGHT -> R.string.progress_weight_title
    BodyMeasure.WAIST -> R.string.progress_waist_title
    BodyMeasure.THIGH -> R.string.measure_thigh
    BodyMeasure.HIPS -> R.string.measure_hips
    BodyMeasure.CHEST -> R.string.measure_chest
    BodyMeasure.ARM -> R.string.measure_arm
    BodyMeasure.CALF -> R.string.measure_calf
}

/** "72.5 kg" or "80 cm". */
@Composable
internal fun measureValue(measure: BodyMeasure, value: Double): String = stringResource(
    if (measure == BodyMeasure.WEIGHT) R.string.progress_value_kg else R.string.progress_value_cm,
    WorkoutFormat.weightText(value),
)

/** "+1 cm" or "−0.5 kg", or "No change". */
@Composable
internal fun measureChange(measure: BodyMeasure, change: Double): String =
    if (change == 0.0) {
        stringResource(R.string.measure_no_change)
    } else {
        stringResource(
            if (measure == BodyMeasure.WEIGHT) R.string.progress_value_kg else R.string.progress_value_cm,
            ProgressFormat.signed(change, WorkoutFormat.weightText(abs(change))),
        )
    }

/** "−1.5 kg since you started". */
@Composable
internal fun measureChangeSinceStart(measure: BodyMeasure, change: Double): String =
    if (change == 0.0) {
        stringResource(R.string.progress_no_change)
    } else {
        stringResource(
            if (measure == BodyMeasure.WEIGHT) R.string.progress_change_kg else R.string.progress_change_cm,
            ProgressFormat.signed(change, WorkoutFormat.weightText(abs(change))),
        )
    }
