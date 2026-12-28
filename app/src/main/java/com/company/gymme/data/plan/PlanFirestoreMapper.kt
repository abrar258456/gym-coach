package com.company.gymme.data.plan

import com.company.gymme.plan.model.Archetype
import com.company.gymme.plan.model.Plan
import com.company.gymme.plan.model.PlanDay
import com.company.gymme.plan.model.PlanDayVariant
import com.company.gymme.plan.model.PlanExercise
import com.company.gymme.plan.model.PlanSource
import com.company.gymme.plan.model.PlanStatus
import java.time.LocalDate

/** Maps a [Plan] to and from its `users/{uid}/plans/{id}` document (days follow the plan schema). */
object PlanFirestoreMapper {
    fun toMap(p: Plan): Map<String, Any?> = mapOf(
        "blockNumber" to p.blockNumber,
        "stage" to p.stage,
        "startDate" to p.startDate?.toString(),
        "endDate" to p.endDate?.toString(),
        "status" to p.status.name,
        "source" to p.source.name,
        "archetype" to p.archetype.name,
        "inputsSignature" to p.inputsSignature,
        "days" to p.days.map { day ->
            buildMap {
                put("name", day.name)
                put("warmup", day.warmup)
                put("exercises", exercisesList(day.exercises))
                day.home?.let { put("home", mapOf("warmup" to it.warmup, "exercises" to exercisesList(it.exercises))) }
                day.finisher?.let { put("finisher", exerciseMap(it)) }
            }
        },
        "coachNote" to p.coachNote,
        "coachNoteKey" to p.coachNoteKey,
        "createdAt" to p.createdAt,
        "updatedAt" to p.updatedAt,
    )

    private fun exercisesList(exercises: List<PlanExercise>) = exercises.map(::exerciseMap)

    private fun exerciseMap(e: PlanExercise) =
        mapOf("exerciseId" to e.exerciseId, "sets" to e.sets, "reps" to e.reps, "restSec" to e.restSec)

    /**
     * Throws [IllegalArgumentException] on a missing field, wrong type or unknown enum name or date.
     * A missing `stage` reads as 1 and a missing `finisher` as none (documents written before those fields existed).
     */
    fun fromMap(uid: String, id: String, data: Map<String, Any?>): Plan = try {
        Plan(
            id = id,
            uid = uid,
            blockNumber = data.int("blockNumber"),
            stage = (data["stage"] as Number?)?.toInt() ?: 1,
            startDate = (data["startDate"] as String?)?.let(LocalDate::parse),
            endDate = (data["endDate"] as String?)?.let(LocalDate::parse),
            status = PlanStatus.valueOf(data["status"] as String),
            source = PlanSource.valueOf(data["source"] as String),
            archetype = Archetype.valueOf(data["archetype"] as String),
            inputsSignature = data["inputsSignature"] as String,
            days = data.maps("days").map { d ->
                PlanDay(
                    name = d["name"] as String,
                    warmup = d.strings("warmup"),
                    exercises = d.exercises(),
                    home = d.map("home")?.let { h -> PlanDayVariant(h.strings("warmup"), h.exercises()) },
                    finisher = d.map("finisher")?.let(::exercise),
                )
            },
            coachNote = data["coachNote"] as String?,
            coachNoteKey = data["coachNoteKey"] as String?,
            createdAt = data.long("createdAt"),
            updatedAt = data.long("updatedAt"),
        )
    } catch (e: IllegalArgumentException) {
        throw e
    } catch (e: Exception) {
        throw IllegalArgumentException("Malformed plan document $id", e)
    }

    private fun Map<String, Any?>.exercises(): List<PlanExercise> = maps("exercises").map(::exercise)

    private fun exercise(e: Map<String, Any?>) =
        PlanExercise(e["exerciseId"] as String, e.int("sets"), e["reps"] as String, e.int("restSec"))

    private fun Map<String, Any?>.long(key: String): Long = (this[key] as Number).toLong()

    private fun Map<String, Any?>.int(key: String): Int = (this[key] as Number).toInt()

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.map(key: String): Map<String, Any?>? = this[key] as Map<String, Any?>?

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.maps(key: String): List<Map<String, Any?>> = this[key] as List<Map<String, Any?>>

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.strings(key: String): List<String> = this[key] as List<String>
}
