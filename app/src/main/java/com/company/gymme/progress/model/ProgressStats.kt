package com.company.gymme.progress.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.WorkoutDefaults
import com.company.gymme.workout.model.WorkoutSession
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class LiftMeasure { WEIGHT, REPS, SECONDS }

data class LiftPoint(
    val sessionId: String,
    val startedAt: Long,
    val weightKg: Double?,
    val reps: Int?,
    val seconds: Int?,
    val isRecord: Boolean,
) {
    /** Charted value: weight, reps or seconds, whichever the series measures (the others are null for it). */
    val value: Double
        get() = weightKg ?: reps?.toDouble() ?: seconds?.toDouble() ?: 0.0
}

data class LiftSeries(val exerciseId: String, val measure: LiftMeasure, val points: List<LiftPoint>) {
    val records: Int get() = points.count { it.isRecord }
    val latest: LiftPoint get() = points.last()
}

data class ProgressSummary(
    val workoutsThisMonth: Int,
    val streakWeeks: Int,
    val prCount: Int,
    val lifts: List<LiftSeries>,
)

/** Records and regularity from finished sessions, computed on device. Weeks and months use each session's start date. */
object ProgressStats {
    private data class Best(val sessionId: String, val startedAt: Long, val weight: Double, val reps: Int, val seconds: Int)

    fun summarize(
        sessions: List<WorkoutSession>,
        exercises: Map<String, Exercise>,
        trainingDays: Int,
        today: LocalDate,
        zone: ZoneId,
    ): ProgressSummary {
        val finished = sessions.filter { it.finishedAt != null }.sortedWith(compareBy({ it.startedAt }, { it.id }))
        val dates = finished.map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
        val lifts = buildLifts(finished, exercises)
        return ProgressSummary(
            workoutsThisMonth = dates.count { YearMonth.from(it) == YearMonth.from(today) },
            streakWeeks = streak(dates, trainingDays, today),
            prCount = lifts.sumOf { it.records },
            lifts = lifts.sortedWith(compareByDescending<LiftSeries> { it.latest.startedAt }.thenBy { it.exerciseId }),
        )
    }

    /** The results of one [exercise], oldest first; null without a working set of it. */
    fun liftOf(exercise: Exercise, sessions: List<WorkoutSession>): LiftSeries? {
        val finished = sessions.filter { it.finishedAt != null }.sortedWith(compareBy({ it.startedAt }, { it.id }))
        return buildLifts(finished, mapOf(exercise.id to exercise)).firstOrNull()
    }

    private fun buildLifts(finished: List<WorkoutSession>, exercises: Map<String, Exercise>): List<LiftSeries> {
        // Eligible sets per exercise per session, oldest session first.
        val perExercise = LinkedHashMap<String, MutableList<Pair<WorkoutSession, List<LoggedSet>>>>()
        for (session in finished) {
            val eligible = workingSets(session, exercises)
            for ((id, sets) in eligible.groupBy { it.exerciseId }) {
                perExercise.getOrPut(id) { mutableListOf() }.add(session to sets)
            }
        }
        return perExercise.map { (id, entries) ->
            val exercise = exercises.getValue(id)
            val duration = WorkoutDefaults.isDuration(exercise)
            val weighted = WorkoutDefaults.hasWeight(exercise) && !duration
            val bests = entries.map { (session, sets) ->
                val best = bestSet(exercise, sets)
                Best(session.id, session.startedAt, best.weightKg ?: 0.0, best.reps ?: 0, best.durationSec ?: 0)
            }
            val measure = when {
                duration -> LiftMeasure.SECONDS
                weighted && bests.any { it.weight > 0.0 } -> LiftMeasure.WEIGHT
                else -> LiftMeasure.REPS
            }
            var top: Best? = null
            val points = bests.map { b ->
                val previous = top
                val record = previous != null && isBetter(measure, b, previous)
                if (previous == null || record) top = b
                when (measure) {
                    LiftMeasure.WEIGHT -> LiftPoint(b.sessionId, b.startedAt, b.weight, b.reps, null, record)
                    LiftMeasure.REPS -> LiftPoint(b.sessionId, b.startedAt, null, b.reps, null, record)
                    LiftMeasure.SECONDS -> LiftPoint(b.sessionId, b.startedAt, null, null, b.seconds, record)
                }
            }
            LiftSeries(id, measure, points)
        }
    }

    /**
     * The sets that count in every statistic: no warm-up slot, no warm-up cardio, finisher walk or unknown exercise,
     * no PAIN set.
     */
    fun workingSets(session: WorkoutSession, exercises: Map<String, Exercise>): List<LoggedSet> =
        session.sets.filter { set ->
            val ex = exercises[set.exerciseId]
            ex != null && !WorkoutDefaults.isCardio(ex) && set.effort != Effort.PAIN &&
                !WorkoutDefaults.isWarmup(session.exercises, set.slot)
        }

    /** The set a session is judged by: heaviest then more reps, most reps, or longest hold. [sets] must not be empty. */
    fun bestSet(exercise: Exercise, sets: List<LoggedSet>): LoggedSet {
        val duration = WorkoutDefaults.isDuration(exercise)
        val weighted = WorkoutDefaults.hasWeight(exercise) && !duration
        return when {
            weighted -> sets.maxWith(compareBy<LoggedSet>({ it.weightKg ?: 0.0 }, { it.reps ?: 0 }))
            duration -> sets.maxBy { it.durationSec ?: 0 }
            else -> sets.maxBy { it.reps ?: 0 }
        }
    }

    private fun isBetter(measure: LiftMeasure, a: Best, than: Best): Boolean = when (measure) {
        LiftMeasure.WEIGHT -> a.weight > than.weight || (a.weight == than.weight && a.reps > than.reps)
        LiftMeasure.REPS -> a.reps > than.reps
        LiftMeasure.SECONDS -> a.seconds > than.seconds
    }

    /** The sessions a week needs to count in a streak. */
    fun weekBar(trainingDays: Int): Int = if (trainingDays <= 0) 1 else minOf(2, trainingDays)

    /** Consecutive Monday-start weeks meeting the bar; the current week counts only once it meets it. */
    fun streak(dates: List<LocalDate>, trainingDays: Int, today: LocalDate): Int {
        val bar = weekBar(trainingDays)
        val perWeek = dates.groupingBy { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }.eachCount()
        var week = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        if ((perWeek[week] ?: 0) < bar) week = week.minusWeeks(1)
        var weeks = 0
        while ((perWeek[week] ?: 0) >= bar) {
            weeks++
            week = week.minusWeeks(1)
        }
        return weeks
    }
}
