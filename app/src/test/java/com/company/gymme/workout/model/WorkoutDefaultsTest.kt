package com.company.gymme.workout.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.LocalizedList
import com.company.gymme.exercise.model.LocalizedText
import com.company.gymme.exercise.model.Measure
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.profile.model.Injury
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

internal fun exercise(
    id: String,
    equipment: Equipment,
    measure: Measure,
    warmupOnly: Boolean = false,
    primary: List<Muscle> = listOf(Muscle.CHEST),
    avoidIf: Set<Injury> = emptySet(),
    finisherOnly: Boolean = false,
) = Exercise(
    id = id,
    equipment = equipment,
    primaryMuscles = primary,
    secondaryMuscles = emptyList(),
    measure = measure,
    warmupOnly = warmupOnly,
    beginnerSafe = true,
    avoidIf = avoidIf,
    name = LocalizedText(id, id, id),
    setupSteps = LocalizedList(emptyList(), emptyList(), emptyList()),
    commonMistakes = LocalizedList(emptyList(), emptyList(), emptyList()),
    videoIds = emptyMap(),
    finisherOnly = finisherOnly,
)

class WorkoutDefaultsTest {
    private val machine = exercise("m", Equipment.MACHINE, Measure.REPS)
    private val cable = exercise("c", Equipment.CABLE, Measure.REPS)
    private val dumbbell = exercise("d", Equipment.DUMBBELL, Measure.REPS)
    private val mat = exercise("mat", Equipment.MAT, Measure.REPS_PER_SIDE)
    private val body = exercise("b", Equipment.BODYWEIGHT, Measure.REPS)
    private val plank = exercise("plank", Equipment.MAT, Measure.DURATION_SEC)
    private val warmup = exercise("w", Equipment.MACHINE, Measure.DURATION_SEC, warmupOnly = true)
    private val walk = exercise("walk", Equipment.MACHINE, Measure.DURATION_SEC, finisherOnly = true)

    @Test
    fun theFinisherWalkIsLoggedLikeWarmupCardio() {
        // No weight field, no rest timer after it, minutes-sized steps and a 5-minute default.
        assertFalse(WorkoutDefaults.hasWeight(walk))
        assertNull(WorkoutDefaults.restSec(walk))
        assertEquals(30, WorkoutDefaults.durationStep(walk))
        assertEquals(SetInput(null, null, 300), WorkoutDefaults.defaultInput(walk))
        assertTrue(WorkoutDefaults.isValid(walk, SetInput(null, null, 900)))
        assertFalse(WorkoutDefaults.isValid(walk, SetInput(20.0, null, 900)))
    }

    @Test
    fun restByEquipment() {
        listOf(machine, cable, dumbbell).forEach { assertEquals(90, WorkoutDefaults.restSec(it)) }
        listOf(mat, body).forEach { assertEquals(45, WorkoutDefaults.restSec(it)) }
        assertNull(WorkoutDefaults.restSec(warmup))
    }

    @Test
    fun weightFieldOnlyForLoadedEquipment() {
        listOf(machine, cable, dumbbell).forEach { assertTrue(WorkoutDefaults.hasWeight(it)) }
        listOf(mat, body, warmup).forEach { assertFalse(WorkoutDefaults.hasWeight(it)) }
    }

    @Test
    fun steps() {
        assertEquals(2.5, WorkoutDefaults.weightStep(machine), 0.0)
        assertEquals(2.5, WorkoutDefaults.weightStep(cable), 0.0)
        assertEquals(1.0, WorkoutDefaults.weightStep(dumbbell), 0.0)
        assertEquals(30, WorkoutDefaults.durationStep(warmup))
        assertEquals(5, WorkoutDefaults.durationStep(plank))
    }

    @Test
    fun defaults() {
        assertEquals(SetInput(null, 10, null), WorkoutDefaults.defaultInput(dumbbell))
        assertEquals(SetInput(null, null, 30), WorkoutDefaults.defaultInput(plank))
        assertEquals(SetInput(null, null, 300), WorkoutDefaults.defaultInput(warmup))
    }

    @Test
    fun validationRejectsBadInput() {
        assertFalse(WorkoutDefaults.isValid(machine, SetInput(null, 10, null)))
        assertTrue(WorkoutDefaults.isValid(machine, SetInput(20.0, 10, null)))
        assertFalse(WorkoutDefaults.isValid(machine, SetInput(-5.0, 10, null)))
        assertFalse(WorkoutDefaults.isValid(machine, SetInput(301.0, 10, null)))
        assertFalse(WorkoutDefaults.isValid(machine, SetInput(20.0, 0, null)))
        assertFalse(WorkoutDefaults.isValid(machine, SetInput(20.0, 101, null)))
        assertTrue(WorkoutDefaults.isValid(mat, SetInput(null, 12, null)))
        assertFalse(WorkoutDefaults.isValid(plank, SetInput(null, null, 4)))
        assertTrue(WorkoutDefaults.isValid(plank, SetInput(null, null, 3600)))
        assertFalse(WorkoutDefaults.isValid(plank, SetInput(null, 10, null)))
    }

    @Test
    fun warmupIsThePlannedEntriesBeforeTheFirstWorkingExercise() {
        val planned = listOf(
            SessionExercise(0, 0, "bike", false, 1, "5min", null),
            SessionExercise(1, 1, "cat_cow", false, 1, "10", null),
            // A swap inserted into the warm-up inherits its target and no rest.
            SessionExercise(4, 2, "dead_bug", false, 1, "10-12/side", null),
            SessionExercise(2, 3, "squat", false, 3, "8-12", 90),
            // Added later without a target.
            SessionExercise(3, 4, "plank", false),
        )
        assertTrue(WorkoutDefaults.isWarmup(planned, 0))
        assertTrue(WorkoutDefaults.isWarmup(planned, 1))
        assertTrue(WorkoutDefaults.isWarmup(planned, 4))
        assertFalse(WorkoutDefaults.isWarmup(planned, 2))
        assertFalse(WorkoutDefaults.isWarmup(planned, 3))
        // A free workout has no warm-up.
        val free = listOf(SessionExercise(0, 0, "plank", false), SessionExercise(1, 1, "squat", false))
        assertFalse(WorkoutDefaults.isWarmup(free, 0))
        assertFalse(WorkoutDefaults.isWarmup(free, 1))
    }
}
