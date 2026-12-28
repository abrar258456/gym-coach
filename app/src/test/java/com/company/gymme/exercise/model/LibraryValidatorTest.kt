package com.company.gymme.exercise.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LibraryValidatorTest {

    private fun ex(
        id: String = "glute_bridge",
        equipment: Equipment = Equipment.MAT,
        warmupOnly: Boolean = false,
        finisherOnly: Boolean = false,
        measure: Measure = Measure.REPS,
        name: LocalizedText = LocalizedText("Glute bridge", "Pont fessier", "جسر الأرداف"),
        steps: LocalizedList = LocalizedList(listOf("a", "b", "c"), listOf("a", "b", "c"), listOf("a", "b", "c")),
        videoIds: Map<String, String> = mapOf("en" to "XXXXXXXXXXX"),
    ) = Exercise(
        id = id,
        equipment = equipment,
        primaryMuscles = listOf(Muscle.GLUTES),
        secondaryMuscles = emptyList(),
        measure = measure,
        warmupOnly = warmupOnly,
        beginnerSafe = true,
        avoidIf = emptySet(),
        name = name,
        setupSteps = steps,
        commonMistakes = LocalizedList(listOf("a", "b"), listOf("a", "b"), listOf("a", "b")),
        videoIds = videoIds,
        finisherOnly = finisherOnly,
    )

    private fun lib(vararg e: Exercise) = ExerciseLibrary(1, e.toList())

    @Test fun validLibraryHasNoErrors() {
        assertThat(LibraryValidator.validate(lib(ex()), requireVideos = true)).isEmpty()
    }

    @Test fun duplicateIdReported() {
        val errors = LibraryValidator.validate(lib(ex(), ex()), requireVideos = false)
        assertThat(errors).hasSize(1)
        assertThat(errors.single()).contains("glute_bridge")
    }

    @Test fun blankArabicNameReported() {
        val errors = LibraryValidator.validate(
            lib(ex(name = LocalizedText("Glute bridge", "Pont fessier", " "))), requireVideos = false,
        )
        assertThat(errors).hasSize(1)
        assertThat(errors.single()).contains("glute_bridge")
    }

    @Test fun stepCountMismatchAcrossLanguagesReported() {
        val steps = LocalizedList(listOf("a", "b", "c"), listOf("a", "b", "c", "d"), listOf("a", "b", "c"))
        val errors = LibraryValidator.validate(lib(ex(steps = steps)), requireVideos = false)
        assertThat(errors).isNotEmpty()
        assertThat(errors.all { it.contains("glute_bridge") }).isTrue()
    }

    @Test fun twoStepsReported() {
        val steps = LocalizedList(listOf("a", "b"), listOf("a", "b"), listOf("a", "b"))
        assertThat(LibraryValidator.validate(lib(ex(steps = steps)), requireVideos = false)).isNotEmpty()
    }

    @Test fun missingEnglishVideoOnlyWhenRequired() {
        val e = ex(videoIds = emptyMap())
        assertThat(LibraryValidator.validate(lib(e), requireVideos = false)).isEmpty()
        assertThat(LibraryValidator.validate(lib(e), requireVideos = true)).hasSize(1)
    }

    @Test fun malformedVideoIdReported() {
        val e = ex(videoIds = mapOf("en" to "abc"))
        assertThat(LibraryValidator.validate(lib(e), requireVideos = false)).isNotEmpty()
    }

    @Test fun warmupMustBeMachineOrBodyweight() {
        val mat = ex(warmupOnly = true, measure = Measure.DURATION_SEC)
        assertThat(LibraryValidator.validate(lib(mat), requireVideos = false))
            .containsExactly("glute_bridge: warmupOnly requires MACHINE or BODYWEIGHT equipment")
        val ok = ex(warmupOnly = true, equipment = Equipment.MACHINE, measure = Measure.DURATION_SEC)
        assertThat(LibraryValidator.validate(lib(ok), requireVideos = false)).isEmpty()
        // The home warm-up cardio (march in place) needs no machine.
        val home = ex(warmupOnly = true, equipment = Equipment.BODYWEIGHT, measure = Measure.DURATION_SEC)
        assertThat(LibraryValidator.validate(lib(home), requireVideos = false)).isEmpty()
    }

    @Test fun warmupMustBeTimed() {
        val reps = ex(warmupOnly = true, equipment = Equipment.MACHINE, measure = Measure.REPS)
        val errors = LibraryValidator.validate(lib(reps), requireVideos = false)
        assertThat(errors).containsExactly("glute_bridge: warmupOnly requires DURATION_SEC measure")
        val perSide = ex(warmupOnly = true, equipment = Equipment.MACHINE, measure = Measure.DURATION_PER_SIDE_SEC)
        assertThat(LibraryValidator.validate(lib(perSide), requireVideos = false)).hasSize(1)
    }

    @Test fun finisherMustBeATimedMachine() {
        val ok = ex(finisherOnly = true, equipment = Equipment.MACHINE, measure = Measure.DURATION_SEC)
        assertThat(LibraryValidator.validate(lib(ok), requireVideos = false)).isEmpty()
        val mat = ex(finisherOnly = true, measure = Measure.DURATION_SEC)
        assertThat(LibraryValidator.validate(lib(mat), requireVideos = false))
            .containsExactly("glute_bridge: finisherOnly requires MACHINE equipment")
        val reps = ex(finisherOnly = true, equipment = Equipment.MACHINE, measure = Measure.REPS)
        assertThat(LibraryValidator.validate(lib(reps), requireVideos = false))
            .containsExactly("glute_bridge: finisherOnly requires DURATION_SEC measure")
    }

    @Test fun finisherIsNotAlsoWarmup() {
        val both = ex(finisherOnly = true, warmupOnly = true, equipment = Equipment.MACHINE, measure = Measure.DURATION_SEC)
        assertThat(LibraryValidator.validate(lib(both), requireVideos = false))
            .containsExactly("glute_bridge: finisherOnly and warmupOnly cannot both be set")
    }
}
