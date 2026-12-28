package com.company.gymme.workout.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Measure
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.profile.model.Injury
import java.text.Collator
import java.util.Locale
import org.junit.Test
import org.junit.Assert.assertEquals

class SwapCandidatesTest {
    private val collator = Collator.getInstance(Locale.ENGLISH)
    private val stopped = exercise("stopped", Equipment.MACHINE, Measure.REPS, primary = listOf(Muscle.GLUTES))

    private fun glute(id: String, extra: List<Muscle> = emptyList(), avoidIf: Set<Injury> = emptySet()) =
        exercise(id, Equipment.MAT, Measure.REPS, primary = listOf(Muscle.GLUTES) + extra, avoidIf = avoidIf)

    private fun pick(all: List<com.company.gymme.exercise.model.Exercise>, injuries: Set<Injury> = emptySet(),
                     inSession: Set<String> = emptySet()) =
        SwapCandidates.pick(stopped, all, injuries, inSession, { it.id }, collator).map { it.id }

    @Test
    fun sharesPrimaryMuscleNotAvoidedNotWarmupNotInSession() {
        val all = listOf(
            stopped,
            glute("ok"),
            glute("avoided", avoidIf = setOf(Injury.LOWER_BACK_PAIN)),
            exercise("warm", Equipment.MAT, Measure.DURATION_SEC, warmupOnly = true, primary = listOf(Muscle.GLUTES)),
            glute("inSession"),
            exercise("chest", Equipment.MAT, Measure.REPS, primary = listOf(Muscle.CHEST)),
        )
        assertEquals(listOf("ok"), pick(all, setOf(Injury.LOWER_BACK_PAIN), setOf("inSession")))
    }

    @Test
    fun orderedBySharedCountThenName() {
        val wide = stopped.copy(primaryMuscles = listOf(Muscle.GLUTES, Muscle.HAMSTRINGS))
        val all = listOf(
            glute("b"),
            glute("a"),
            glute("z", extra = listOf(Muscle.HAMSTRINGS)),
        )
        val result = SwapCandidates.pick(wide, all, emptySet(), emptySet(), { it.id }, collator).map { it.id }
        assertEquals(listOf("z", "a", "b"), result)
    }

    @Test
    fun atMostFive() {
        val all = (1..8).map { glute("g$it") }
        assertEquals(5, pick(all).size)
    }

    @Test
    fun neverOffersTheFinisher() {
        val walk = exercise("walk", Equipment.MACHINE, Measure.DURATION_SEC, primary = listOf(Muscle.GLUTES))
            .copy(finisherOnly = true)
        assertEquals(listOf("ok"), pick(listOf(walk, glute("ok"))))
    }
    @Test
    fun cardioStoppedForPainOffersNoSwap() {
        // Pain on the walk or the warm-up cardio: stop, never a loaded leg exercise instead.
        val walk = stopped.copy(id = "walk", measure = Measure.DURATION_SEC, finisherOnly = true)
        val bike = stopped.copy(id = "bike", measure = Measure.DURATION_SEC, warmupOnly = true)
        val all = listOf(glute("ok"), glute("other"))
        assertEquals(emptyList<String>(), SwapCandidates.pick(walk, all, emptySet(), emptySet(), { it.id }, collator).map { it.id })
        assertEquals(emptyList<String>(), SwapCandidates.pick(bike, all, emptySet(), emptySet(), { it.id }, collator).map { it.id })
    }
}
