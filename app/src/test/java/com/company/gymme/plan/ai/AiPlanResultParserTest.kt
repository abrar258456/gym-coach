package com.company.gymme.plan.ai

import com.company.gymme.plan.model.PlanDay
import com.company.gymme.plan.model.PlanExercise
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AiPlanResultParserTest {
    private fun day(extra: Map<String, Any?> = emptyMap()) = mapOf(
        "name" to "Full body A",
        "warmup" to listOf("bike_5min", "cat_cow", "glute_bridge"),
        "exercises" to listOf(mapOf("exerciseId" to "clamshell", "sets" to 3.0, "reps" to "15/side", "restSec" to 45)),
    ) + extra

    private fun valid(extra: Map<String, Any?> = emptyMap()) =
        mapOf("fallback" to false, "days" to listOf(day()), "coachNote" to " Go light. ") + extra

    @Test fun validPlan() {
        val r = AiPlanResultParser.parse(valid())
        assertThat(r).isEqualTo(
            AiPlanResult.Plan(
                listOf(PlanDay("Full body A", listOf("bike_5min", "cat_cow", "glute_bridge"), listOf(PlanExercise("clamshell", 3, "15/side", 45)))),
                "Go light.",
            ),
        )
    }

    @Test fun fallback() {
        assertThat(AiPlanResultParser.parse(mapOf("fallback" to true))).isEqualTo(AiPlanResult.Fallback)
    }

    @Test fun unknownFieldsAreIgnored() {
        val r = AiPlanResultParser.parse(valid(mapOf("extra" to 1, "days" to listOf(day(mapOf("note" to "x"))))))
        assertThat(r).isInstanceOf(AiPlanResult.Plan::class.java)
    }

    @Test fun malformedIsUnavailable() {
        val bad = AiPlanResult.Failed(AiPlanFailure.UNAVAILABLE)
        assertThat(AiPlanResultParser.parse(null)).isEqualTo(bad)
        assertThat(AiPlanResultParser.parse("x")).isEqualTo(bad)
        assertThat(AiPlanResultParser.parse(emptyMap<String, Any>())).isEqualTo(bad)
        assertThat(AiPlanResultParser.parse(valid(mapOf("days" to emptyList<Any>())))).isEqualTo(bad)
        assertThat(AiPlanResultParser.parse(valid(mapOf("days" to "x")))).isEqualTo(bad)
        assertThat(AiPlanResultParser.parse(valid(mapOf("coachNote" to "  ")))).isEqualTo(bad)
        assertThat(AiPlanResultParser.parse(valid(mapOf("coachNote" to null)))).isEqualTo(bad)
        assertThat(AiPlanResultParser.parse(valid(mapOf("days" to listOf(day(mapOf("warmup" to listOf(1)))))))).isEqualTo(bad)
        assertThat(AiPlanResultParser.parse(valid(mapOf("days" to listOf(day(mapOf("exercises" to listOf(mapOf("exerciseId" to "x"))))))))).isEqualTo(bad)
    }
}
