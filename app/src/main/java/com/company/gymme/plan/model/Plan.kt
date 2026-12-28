package com.company.gymme.plan.model

import kotlinx.serialization.Serializable
import java.time.LocalDate

/** [Plan.coachNoteKey] of a starter plan shown because the AI plan was not available. */
const val COACH_NOTE_AI_FALLBACK = "AI_FALLBACK"

enum class PlanStatus { PROPOSED, ACTIVE, ARCHIVED }

enum class PlanSource { TEMPLATE, AI }

/** Template family picked from the profile's focus areas; the token is the enum name in templates.json. */
enum class Archetype { GLUTES_BACK, UPPER_MUSCLE, GENERAL }

/** One working exercise of a plan day; [reps] is a [RepsToken] string such as "8-12" or "20-30s/side". */
@Serializable
data class PlanExercise(val exerciseId: String, val sets: Int, val reps: String, val restSec: Int)

/** The home version of a plan day: same muscle focus, only what the home offers (never MACHINE/CABLE). */
@Serializable
data class PlanDayVariant(val warmup: List<String>, val exercises: List<PlanExercise>)

/**
 * [name] is stored in English ("Full body A") and shown localized from its letter. [warmup] and [exercises]
 * are for the gym; [home] is null on plans made before home variants (and on AI plans until a rebuild).
 * [finisher] is the gym-only walk after the last exercise, null when the day has none.
 */
@Serializable
data class PlanDay(
    val name: String,
    val warmup: List<String>,
    val exercises: List<PlanExercise>,
    val home: PlanDayVariant? = null,
    val finisher: PlanExercise? = null,
)

/**
 * A training plan (the plan JSON schema plus bookkeeping). Template plans keep [coachNote] null and
 * set [coachNoteKey] to the archetype so the app shows a localized note instead of stored text.
 * [stage] (>= 1) is the step of the guided progression the plan was built for; older plans are stage 1.
 */
data class Plan(
    val id: String,
    val uid: String,
    val blockNumber: Int,
    val startDate: LocalDate?,
    val endDate: LocalDate?,
    val status: PlanStatus,
    val source: PlanSource,
    val archetype: Archetype,
    val inputsSignature: String,
    val days: List<PlanDay>,
    val coachNote: String?,
    val coachNoteKey: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val stage: Int = 1,
) {
    init {
        require(stage >= 1) { "Plan stage must be at least 1, was $stage" }
    }
}
