package com.company.gymme.workout.model

import com.company.gymme.profile.model.Place

enum class Effort { EASY, GOOD, HARD, PAIN }

/** One exercise slot in a session; [slot] is stable, [sortOrder] is the display order. */
data class SessionExercise(
    val slot: Int,
    val sortOrder: Int,
    val exerciseId: String,
    val stopped: Boolean,
    val targetSets: Int? = null,
    val targetReps: String? = null,
    val restSec: Int? = null,
)

data class LoggedSet(
    val id: String,
    val sessionId: String,
    val exerciseId: String,
    val slot: Int,
    val setNumber: Int,
    val weightKg: Double?,
    val reps: Int?,
    val durationSec: Int?,
    val effort: Effort,
    val loggedAt: Long,
)

data class WorkoutSession(
    val id: String,
    val uid: String,
    val planDayId: String?,
    val startedAt: Long,
    val finishedAt: Long?,
    val updatedAt: Long,
    val exercises: List<SessionExercise>, // by sortOrder
    val sets: List<LoggedSet>, // by loggedAt
    val manualFinishAt: Long? = null, // set for a hand-added past session
    val place: Place = Place.GYM,
) {
    val manual: Boolean get() = manualFinishAt != null

    /** The exercises with at least one set: a row never logged (e.g. replaced, machine busy) does not count. */
    val loggedExerciseCount: Int get() = sets.mapTo(HashSet()) { it.slot }.size
}

/** Values typed or pre-filled for the next set; only the fields that fit the exercise are set. */
data class SetInput(val weightKg: Double?, val reps: Int?, val durationSec: Int?)
