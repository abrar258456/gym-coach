package com.company.gymme.plan.ai

import com.company.gymme.profile.model.Profile

/**
 * The `inputs` of the `generatePlan` request. Token lists are enum names, exactly what the function accepts.
 * [machineExerciseIds] are the exercises of the confirmed machines; [avoidExerciseIds] those the user rated
 * PAIN in the last 28 days.
 */
data class AiPlanInputs(
    val focusAreas: List<String>,
    val goals: List<String>,
    val injuries: List<String>,
    val trainingDays: Int,
    val availableEquipment: Map<String, Any?>?,
    val machineExerciseIds: List<String>,
    val avoidExerciseIds: List<String>,
    val age: Int,
    val heightCm: Int,
    /** Null when unknown; then left out of the request. */
    val weightKg: Double?,
    val sessionMinutes: Int,
) {
    companion object {
        fun from(profile: Profile, machineExerciseIds: Set<String>, avoidExerciseIds: Set<String>): AiPlanInputs {
            val eq = profile.availableEquipment
            return AiPlanInputs(
                focusAreas = profile.focusAreas.map { it.name }.sorted(),
                goals = profile.goals.map { it.name }.sorted(),
                injuries = profile.injuries.map { it.name }.sorted(),
                trainingDays = profile.trainingDays.size,
                availableEquipment = eq?.let {
                    mapOf(
                        "dumbbellsMaxKg" to it.dumbbellsMaxKg,
                        "hasMats" to it.hasMats,
                        "hasBench" to it.hasBench,
                        "hasBands" to it.hasBands,
                    )
                },
                machineExerciseIds = machineExerciseIds.sorted(),
                avoidExerciseIds = avoidExerciseIds.sorted(),
                age = profile.age,
                heightCm = profile.heightCm,
                weightKg = profile.weightKg,
                sessionMinutes = profile.sessionMinutes,
            )
        }
    }
}

fun AiPlanInputs.toMap(): Map<String, Any?> = buildMap {
    put("focusAreas", focusAreas)
    put("goals", goals)
    put("injuries", injuries)
    put("trainingDays", trainingDays)
    put("availableEquipment", availableEquipment)
    put("machineExerciseIds", machineExerciseIds)
    put("avoidExerciseIds", avoidExerciseIds)
    // Tuning: the server tunes reps, rest, sets per day and length from these.
    put("age", age)
    put("heightCm", heightCm)
    weightKg?.let { put("weightKg", it) }
    put("sessionMinutes", sessionMinutes)
}
