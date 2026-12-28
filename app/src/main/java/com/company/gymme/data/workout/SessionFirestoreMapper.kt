package com.company.gymme.data.workout

import com.company.gymme.profile.model.Place
import com.company.gymme.workout.model.Effort
import com.company.gymme.workout.model.LoggedSet
import com.company.gymme.workout.model.SessionExercise
import com.company.gymme.workout.model.WorkoutSession
import java.time.Instant
import java.time.ZoneId

/** Maps a finished [WorkoutSession] to and from its `users/{uid}/sessions/{id}` document. */
object SessionFirestoreMapper {
    fun toMap(s: WorkoutSession, zone: ZoneId): Map<String, Any?> {
        val finishedAt = requireNotNull(s.finishedAt) { "Only finished sessions are uploaded" }
        val document = mapOf(
            "date" to Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate().toString(),
            "startedAt" to s.startedAt,
            "finishedAt" to finishedAt,
            "planDayId" to s.planDayId,
            "place" to s.place.token,
            "exercises" to s.exercises.sortedBy { it.sortOrder }.map {
                buildMap {
                    put("slot", it.slot)
                    put("exerciseId", it.exerciseId)
                    put("stopped", it.stopped)
                    it.targetSets?.let { v -> put("targetSets", v) }
                    it.targetReps?.let { v -> put("targetReps", v) }
                    it.restSec?.let { v -> put("restSec", v) }
                }
            },
            "sets" to s.sets.map {
                mapOf(
                    "exerciseId" to it.exerciseId,
                    "slot" to it.slot,
                    "setNumber" to it.setNumber,
                    "weightKg" to it.weightKg,
                    "reps" to it.reps,
                    "durationSec" to it.durationSec,
                    "effort" to it.effort.name,
                    "loggedAt" to it.loggedAt,
                )
            },
        )
        return if (s.manual) document + ("manual" to true) else document
    }

    /**
     * Set documents carry no id, so ids are derived from the stable (slot, setNumber) pair.
     * A finished session never changes, so its `updatedAt` is its `finishedAt`.
     * Throws [IllegalArgumentException] on a missing field, wrong type or unknown effort.
     */
    fun fromMap(uid: String, id: String, data: Map<String, Any?>): WorkoutSession = try {
        val finishedAt = data.long("finishedAt")
        WorkoutSession(
            id = id,
            uid = uid,
            planDayId = data["planDayId"] as String?,
            startedAt = data.long("startedAt"),
            finishedAt = finishedAt,
            updatedAt = finishedAt,
            exercises = data.maps("exercises").mapIndexed { i, e ->
                SessionExercise(
                    slot = e.int("slot"),
                    sortOrder = i,
                    exerciseId = e["exerciseId"] as String,
                    stopped = e["stopped"] as Boolean,
                    targetSets = (e["targetSets"] as Number?)?.toInt(),
                    targetReps = e["targetReps"] as String?,
                    restSec = (e["restSec"] as Number?)?.toInt(),
                )
            },
            manualFinishAt = if (data["manual"] == true) finishedAt else null,
            place = Place.fromToken(data["place"]),
            sets = data.maps("sets").map { s ->
                val slot = s.int("slot")
                val setNumber = s.int("setNumber")
                LoggedSet(
                    id = "${id}_${slot}_$setNumber",
                    sessionId = id,
                    exerciseId = s["exerciseId"] as String,
                    slot = slot,
                    setNumber = setNumber,
                    weightKg = (s["weightKg"] as Number?)?.toDouble(),
                    reps = (s["reps"] as Number?)?.toInt(),
                    durationSec = (s["durationSec"] as Number?)?.toInt(),
                    effort = Effort.valueOf(s["effort"] as String),
                    loggedAt = s.long("loggedAt"),
                )
            },
        )
    } catch (e: IllegalArgumentException) {
        throw e
    } catch (e: Exception) {
        throw IllegalArgumentException("Malformed session document $id", e)
    }

    private fun Map<String, Any?>.long(key: String): Long = (this[key] as Number).toLong()

    private fun Map<String, Any?>.int(key: String): Int = (this[key] as Number).toInt()

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.maps(key: String): List<Map<String, Any?>> = this[key] as List<Map<String, Any?>>
}
