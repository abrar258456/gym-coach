package com.company.gymme.progress.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.workout.model.WorkoutSession
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class GroupPeriod(val days: Int?) { DAYS_30(30), DAYS_90(90), ALL(null) }

/** Working sets of one muscle group in the period, and in the period before it (null for all time). */
data class GroupCount(val area: FocusArea, val sets: Int, val previous: Int?)

data class GroupExercise(
    val exerciseId: String,
    val sets: Int,
    val measure: LiftMeasure,
    val first: LiftPoint,
    val latest: LiftPoint,
)

/** Volume per muscle group from finished sessions. A set counts once for each distinct group of its exercise's primary muscles. */
object MuscleGroupStats {
    /** Chest on top, then clockwise; never mirrored. */
    val RADAR_ORDER: List<FocusArea> = listOf(
        FocusArea.CHEST, FocusArea.SHOULDERS, FocusArea.ARMS, FocusArea.CORE,
        FocusArea.LEGS, FocusArea.GLUTES, FocusArea.BACK,
    )

    fun counts(
        sessions: List<WorkoutSession>,
        exercises: Map<String, Exercise>,
        period: GroupPeriod,
        today: LocalDate,
        zone: ZoneId,
    ): List<GroupCount> {
        val current = tally(sessions, exercises, window(period, today, 0), zone)
        val previous = period.days?.let { tally(sessions, exercises, window(period, today, 1), zone) }
        return RADAR_ORDER.map { GroupCount(it, current[it] ?: 0, previous?.let { p -> p[it] ?: 0 }) }
    }

    fun exercisesOf(
        area: FocusArea,
        sessions: List<WorkoutSession>,
        exercises: Map<String, Exercise>,
        lifts: List<LiftSeries>,
        period: GroupPeriod,
        today: LocalDate,
        zone: ZoneId,
    ): List<GroupExercise> {
        val range = window(period, today, 0)
        val perExercise = HashMap<String, Int>()
        for (session in inWindow(sessions, range, zone)) {
            for (set in ProgressStats.workingSets(session, exercises)) {
                if (area in areasOf(exercises.getValue(set.exerciseId))) perExercise.merge(set.exerciseId, 1, Int::plus)
            }
        }
        return perExercise.mapNotNull { (id, count) ->
            val series = lifts.firstOrNull { it.exerciseId == id } ?: return@mapNotNull null
            val points = series.points.filter { range.contains(date(it.startedAt, zone)) }
            if (points.isEmpty()) null else GroupExercise(id, count, series.measure, points.first(), points.last())
        }.sortedWith(compareByDescending<GroupExercise> { it.sets }.thenBy { it.exerciseId })
    }

    /** Working sets per group of the sessions started in [range]. */
    fun setsBetween(
        sessions: List<WorkoutSession>,
        exercises: Map<String, Exercise>,
        range: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): Map<FocusArea, Int> = tally(sessions, exercises, range, zone)

    fun scaleMax(max: Int): Int = maxOf(4, ((max + 3) / 4) * 4)

    private fun areasOf(exercise: Exercise): Set<FocusArea> = exercise.primaryMuscles.map { it.focusArea }.toSet()

    private fun tally(
        sessions: List<WorkoutSession>,
        exercises: Map<String, Exercise>,
        range: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): Map<FocusArea, Int> {
        val out = HashMap<FocusArea, Int>()
        for (session in inWindow(sessions, range, zone)) {
            for (set in ProgressStats.workingSets(session, exercises)) {
                for (area in areasOf(exercises.getValue(set.exerciseId))) out.merge(area, 1, Int::plus)
            }
        }
        return out
    }

    private fun inWindow(sessions: List<WorkoutSession>, range: ClosedRange<LocalDate>, zone: ZoneId) =
        sessions.filter { it.finishedAt != null && range.contains(date(it.startedAt, zone)) }

    private fun date(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /** Window number [back] periods before the current one; the current one ends [today]. All time is unbounded. */
    private fun window(period: GroupPeriod, today: LocalDate, back: Int): ClosedRange<LocalDate> {
        val days = period.days ?: return LocalDate.MIN..LocalDate.MAX
        val end = today.minusDays((days * back).toLong())
        return end.minusDays((days - 1).toLong())..end
    }
}
