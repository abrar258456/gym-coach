package com.company.gymme.progress.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.profile.model.Place
import com.company.gymme.workout.WorkoutFormat
import com.company.gymme.workout.model.WorkoutSession

/**
 * One finished session as a history row. [records] counts the lifts whose personal best was set in it.
 * [planDayName] is the stored name of its plan day; null for a free session or a plan no longer on the device.
 */
data class SessionRecap(
    val id: String,
    val startedAt: Long,
    val minutes: Int,
    val planDayIndex: Int?,
    val manual: Boolean,
    val exercises: Int,
    val sets: Int,
    val records: Int,
    val place: Place = Place.GYM,
    val planDayName: String? = null,
)

object SessionStats {
    /** The number after the last `#` of a plan day id such as `planId#2`; null when there is none. */
    fun planDayIndex(planDayId: String?): Int? {
        val text = planDayId?.substringAfterLast('#', "") ?: return null
        if (text.isEmpty() || !text.all { it in '0'..'9' }) return null
        return text.toIntOrNull()
    }

    /** The plan id of a plan day id such as `planId#2`; null when there is none. */
    fun planId(planDayId: String?): String? =
        planDayId?.takeIf { planDayIndex(it) != null }?.substringBeforeLast('#')

    /** [dayNames]: the day names of each plan by id ([com.company.gymme.data.workout.WorkoutRepository.observePlanDayNames]). */
    fun recaps(
        sessions: List<WorkoutSession>,
        lifts: List<LiftSeries>,
        dayNames: Map<String, List<String>> = emptyMap(),
    ): List<SessionRecap> =
        sessions
            .filter { it.finishedAt != null }
            .sortedWith(compareByDescending<WorkoutSession> { it.startedAt }.thenBy { it.id })
            .map { s ->
                SessionRecap(
                    id = s.id,
                    startedAt = s.startedAt,
                    minutes = WorkoutFormat.minutes(s.startedAt, s.finishedAt!!),
                    planDayIndex = planDayIndex(s.planDayId),
                    manual = s.manual,
                    exercises = s.loggedExerciseCount,
                    sets = s.sets.size,
                    records = lifts.count { series -> series.points.any { it.sessionId == s.id && it.isRecord } },
                    place = s.place,
                    planDayName = planDayName(s.planDayId, dayNames),
                )
            }

    private fun planDayName(planDayId: String?, dayNames: Map<String, List<String>>): String? {
        val index = planDayIndex(planDayId) ?: return null
        return dayNames[planId(planDayId)]?.getOrNull(index)
    }

    fun totalMinutes(recaps: List<SessionRecap>): Int = recaps.sumOf { it.minutes }

    /** The ids of the sets that set a record in [session]: its best working set of each record lift. */
    fun recordSetIds(session: WorkoutSession, exercises: Map<String, Exercise>, lifts: List<LiftSeries>): Set<String> {
        val working = ProgressStats.workingSets(session, exercises).groupBy { it.exerciseId }
        return lifts
            .filter { series -> series.points.any { it.sessionId == session.id && it.isRecord } }
            .mapNotNull { series ->
                val exercise = exercises[series.exerciseId] ?: return@mapNotNull null
                val sets = working[series.exerciseId]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                ProgressStats.bestSet(exercise, sets).id
            }
            .toSet()
    }
}
