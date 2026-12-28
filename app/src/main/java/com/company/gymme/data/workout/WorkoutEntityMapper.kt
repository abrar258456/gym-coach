package com.company.gymme.data.workout

import com.company.gymme.data.local.SyncState
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutSession

fun SessionWithDetails.toDomain(): WorkoutSession = WorkoutSession(
    id = session.id,
    uid = session.uid,
    planDayId = session.planDayId,
    startedAt = session.startedAt,
    finishedAt = session.finishedAt,
    updatedAt = session.updatedAt,
    manualFinishAt = session.manualFinishAt,
    place = session.place,
    exercises = exercises.sortedBy { it.sortOrder }
        .map { SessionExercise(it.slot, it.sortOrder, it.exerciseId, it.stopped, it.targetSets, it.targetReps, it.restSec) },
    sets = sets.sortedBy { it.loggedAt }.map { it.toDomain() },
)

fun WorkoutSetEntity.toDomain(): LoggedSet =
    LoggedSet(id, sessionId, exerciseId, slot, setNumber, weightKg, reps, durationSec, effort, loggedAt)

fun WorkoutSession.toEntities(
    syncState: SyncState,
): Triple<WorkoutSessionEntity, List<SessionExerciseEntity>, List<WorkoutSetEntity>> = Triple(
    WorkoutSessionEntity(id, uid, planDayId, startedAt, finishedAt, updatedAt, syncState, manualFinishAt, place),
    exercises.map { SessionExerciseEntity(
            id, it.slot, it.sortOrder, it.exerciseId, it.stopped, it.targetSets, it.targetReps, it.restSec,
        ) },
    sets.map {
        WorkoutSetEntity(
            it.id, id, it.exerciseId, it.slot, it.setNumber, it.weightKg, it.reps, it.durationSec, it.effort, it.loggedAt,
        )
    },
)
