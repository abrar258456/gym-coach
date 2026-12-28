package com.company.gymme.workout.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.plan.model.PlanRules
import com.company.gymme.profile.model.Injury
import java.text.Collator

object SwapCandidates {
    /**
     * Safe alternatives sharing a primary muscle (never warm-up cardio or the finisher): most shared first, then by
     * name. None for a cardio [stopped] (warm-up cardio or the finisher walk): pain there means stop, never a
     * loaded leg exercise instead.
     */
    fun pick(
        stopped: Exercise,
        all: List<Exercise>,
        injuries: Set<Injury>,
        inSession: Set<String>,
        nameOf: (Exercise) -> String,
        collator: Collator,
    ): List<Exercise> {
        if (WorkoutDefaults.isCardio(stopped)) return emptyList()
        val wanted = stopped.primaryMuscles.toSet()
        return all.asSequence()
            .filter { it.id != stopped.id && it.id !in inSession && PlanRules.isSlotExercise(it) }
            .filter { candidate -> candidate.avoidIf.none { it in injuries } }
            .map { it to it.primaryMuscles.count { m -> m in wanted } }
            .filter { it.second > 0 }
            .sortedWith(
                compareByDescending<Pair<Exercise, Int>> { it.second }
                    .thenComparator { a, b -> collator.compare(nameOf(a.first), nameOf(b.first)) },
            )
            .map { it.first }
            .take(WorkoutDefaults.SWAP_LIMIT)
            .toList()
    }
}
