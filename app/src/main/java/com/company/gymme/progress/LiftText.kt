package com.company.gymme.progress

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.company.gymme.R
import com.company.gymme.progress.model.LiftMeasure
import com.company.gymme.progress.model.LiftPoint
import com.company.gymme.workout.WorkoutFormat

/** "22.5 kg × 10", "15 reps" or "45 s"; a weight of 0 shows the reps only. */
@Composable
internal fun bestText(measure: LiftMeasure, point: LiftPoint): String {
    val weight = point.weightKg
    val reps = point.reps ?: 0
    return when {
        measure == LiftMeasure.SECONDS -> stringResource(R.string.seconds_single, number(point.seconds ?: 0))
        measure == LiftMeasure.WEIGHT && weight != null && weight > 0.0 ->
            stringResource(R.string.progress_best_weight, WorkoutFormat.weightText(weight), number(reps))
        else -> pluralStringResource(R.plurals.progress_best_reps, reps, number(reps))
    }
}
