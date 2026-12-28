package com.company.gymme.plan.ai

import com.company.gymme.plan.model.PlanDay
import com.company.gymme.plan.model.PlanExercise

enum class AiPlanFailure { OFFLINE, LIMIT_REACHED, UNAVAILABLE }

sealed interface AiPlanResult {
    data class Plan(val days: List<PlanDay>, val coachNote: String) : AiPlanResult

    /** The function could not build a valid plan: use the starter plan. */
    data object Fallback : AiPlanResult

    data class Failed(val reason: AiPlanFailure) : AiPlanResult
}

/** Thrown by `PlanRepository.propose` when the AI is unreachable; nothing was stored. */
class AiPlanUnavailableException(val reason: AiPlanFailure) : Exception("AI plan unavailable: $reason")

object AiPlanResultParser {
    /** Turns the callable's `data` into a result; anything malformed is `Failed(UNAVAILABLE)`. Unknown fields are ignored. */
    fun parse(data: Any?): AiPlanResult {
        val failed = AiPlanResult.Failed(AiPlanFailure.UNAVAILABLE)
        val map = data as? Map<*, *> ?: return failed
        when (map["fallback"]) {
            true -> return AiPlanResult.Fallback
            false -> Unit
            else -> return failed
        }
        val note = (map["coachNote"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return failed
        val rawDays = map["days"] as? List<*> ?: return failed
        if (rawDays.isEmpty()) return failed
        val days = rawDays.map { parseDay(it) ?: return failed }
        return AiPlanResult.Plan(days, note)
    }

    private fun parseDay(raw: Any?): PlanDay? {
        val m = raw as? Map<*, *> ?: return null
        val name = m["name"] as? String ?: return null
        val warmup = (m["warmup"] as? List<*>)?.map { it as? String ?: return null } ?: return null
        val exercises = (m["exercises"] as? List<*>)?.map { parseExercise(it) ?: return null } ?: return null
        return PlanDay(name, warmup, exercises)
    }

    private fun parseExercise(raw: Any?): PlanExercise? {
        val m = raw as? Map<*, *> ?: return null
        val id = m["exerciseId"] as? String ?: return null
        val sets = (m["sets"] as? Number)?.toInt() ?: return null
        val reps = m["reps"] as? String ?: return null
        val rest = (m["restSec"] as? Number)?.toInt() ?: return null
        return PlanExercise(id, sets, reps, rest)
    }
}
