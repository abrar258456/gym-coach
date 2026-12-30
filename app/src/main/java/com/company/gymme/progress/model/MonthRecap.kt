package com.company.gymme.progress.model

import com.company.gymme.data.body.BodyMeasure
import com.company.gymme.data.body.BodyMetric
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.workout.WorkoutFormat
import com.company.gymme.workout.model.WorkoutSession
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.round

/** One month of training and measures. Sessions and records count in the month their session started. */
data class MonthRecap(
    val month: YearMonth,
    val sessions: Int,
    val minutes: Int,
    /** Every logged set, as the session history counts them. */
    val sets: Int,
    val records: Int,
    /** The most worked muscle groups, most sets first. */
    val topAreas: List<FocusArea>,
    val previousSessions: Int,
    /** Change of each measure taken this month, against the last value before it, else the month's first. */
    val bodyChanges: Map<BodyMeasure, Double>,
) {
    companion object {
        private const val TOP_AREAS = 3

        fun of(
            sessions: List<WorkoutSession>,
            exercises: Map<String, Exercise>,
            metrics: List<BodyMetric>,
            month: YearMonth,
            zone: ZoneId,
        ): MonthRecap {
            fun monthOf(epochMs: Long) = YearMonth.from(Instant.ofEpochMilli(epochMs).atZone(zone))
            val finished = sessions.filter { it.finishedAt != null }
            val inMonth = finished.filter { monthOf(it.startedAt) == month }
            // Records need the whole past: a best is a best against every earlier session.
            val records = exercises.values.filter { e -> inMonth.any { s -> s.sets.any { it.exerciseId == e.id } } }
                .mapNotNull { ProgressStats.liftOf(it, finished) }
                .sumOf { lift -> lift.points.count { it.isRecord && monthOf(it.startedAt) == month } }
            val areas = MuscleGroupStats.setsBetween(inMonth, exercises, month.atDay(1)..month.atEndOfMonth(), zone)
            return MonthRecap(
                month = month,
                sessions = inMonth.size,
                minutes = inMonth.sumOf { WorkoutFormat.minutes(it.startedAt, it.finishedAt!!) },
                sets = inMonth.sumOf { it.sets.size },
                records = records,
                topAreas = MuscleGroupStats.RADAR_ORDER.filter { (areas[it] ?: 0) > 0 }
                    .sortedByDescending { areas[it] }.take(TOP_AREAS),
                previousSessions = finished.count { monthOf(it.startedAt) == month.minusMonths(1) },
                bodyChanges = bodyChanges(metrics, month),
            )
        }

        private fun bodyChanges(metrics: List<BodyMetric>, month: YearMonth): Map<BodyMeasure, Double> {
            val sorted = metrics.sortedBy { it.date }
            return BodyMeasure.entries.mapNotNull { measure ->
                fun values(keep: (LocalDate) -> Boolean) = sorted.filter { keep(it.date) }.mapNotNull { it.value(measure) }
                val during = values { YearMonth.from(it) == month }
                val before = values { it < month.atDay(1) }.lastOrNull() ?: during.takeIf { it.size >= 2 }?.first()
                if (during.isEmpty() || before == null) null else measure to round((during.last() - before) * 10) / 10
            }.toMap()
        }
    }
}
