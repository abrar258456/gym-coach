package com.company.gymme.exercise.model

import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Injury
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class ExerciseLibraryJsonTest {

    private fun entry(
        id: String = "glute_bridge",
        muscle: String = "glutes",
        avoid: String = "",
        requiresField: String = "",
        finisherField: String = "",
    ) = """
        { "libraryVersion": 1, "exercises": [ { "id": "$id", "equipment": "MAT",
          "primaryMuscles": ["$muscle"], "secondaryMuscles": ["hamstrings"], "measure": "REPS",
          "warmupOnly": false, $finisherField"beginnerSafe": true, "avoidIf": [$avoid], $requiresField"avoidReason": "",
          "name": {"en": "Glute bridge", "fr": "Pont fessier", "ar": "جسر الأرداف"},
          "setupSteps": {"en": ["a","b","c"], "fr": ["a","b","c"], "ar": ["a","b","c"]},
          "commonMistakes": {"en": ["a","b"], "fr": ["a","b"], "ar": ["a","b"]},
          "videoIds": {"en": "XXXXXXXXXXX"} } ] }
    """.trimIndent()

    @Test fun parsesSampleEntry() {
        val lib = ExerciseLibraryJson.parse(entry())
        val e = lib.exercises.single()
        assertThat(lib.libraryVersion).isEqualTo(1)
        assertThat(e.id).isEqualTo("glute_bridge")
        assertThat(e.equipment).isEqualTo(Equipment.MAT)
        assertThat(e.primaryMuscles).containsExactly(Muscle.GLUTES)
        assertThat(e.secondaryMuscles).containsExactly(Muscle.HAMSTRINGS)
        assertThat(e.measure).isEqualTo(Measure.REPS)
        assertThat(e.name.fr).isEqualTo("Pont fessier")
    }

    @Test fun injuryTokensMapToInjury() {
        val e = ExerciseLibraryJson.parse(entry(avoid = "\"lower_back_pain\",\"knee_pain\"")).exercises.single()
        assertThat(e.avoidIf).containsExactly(Injury.LOWER_BACK_PAIN, Injury.KNEE_PAIN)
    }

    @Test fun unknownMuscleThrowsWithId() {
        val ex = assertThrows(IllegalArgumentException::class.java) {
            ExerciseLibraryJson.parse(entry(id = "bad_one", muscle = "biceps_femoris"))
        }
        assertThat(ex.message).contains("bad_one")
    }

    @Test fun forLanguageFallsBackToEnglish() {
        val t = LocalizedText("en", "fr", "ar")
        assertThat(t.forLanguage("de")).isEqualTo("en")
        assertThat(t.forLanguage("fr")).isEqualTo("fr")
        assertThat(t.forLanguage("ar")).isEqualTo("ar")
        val l = LocalizedList(listOf("en"), listOf("fr"), listOf("ar"))
        assertThat(l.forLanguage("de")).containsExactly("en")
        assertThat(l.forLanguage("ar")).containsExactly("ar")
    }

    @Test fun muscleFocusMapping() {
        assertThat(Muscle.LATS.focusArea).isEqualTo(FocusArea.BACK)
        assertThat(Muscle.HIP_ABDUCTORS.focusArea).isEqualTo(FocusArea.GLUTES)
        assertThat(Muscle.HIP_ADDUCTORS.focusArea).isEqualTo(FocusArea.LEGS)
        assertThat(Muscle.entries).hasSize(14)
    }

    @Test fun encodeDecodeRoundTrip() {
        val original = ExerciseLibraryJson.parse(
            entry(avoid = "\"wrist_pain\",\"neck_pain\",\"shoulder_pain\""),
        ).exercises.single()
        val decoded = ExerciseLibraryJson.decodeExercise(ExerciseLibraryJson.encode(original))
        assertThat(decoded).isEqualTo(original)
    }

    @Test fun parsesRequires() {
        val e = ExerciseLibraryJson.parse(entry(requiresField = "\"requires\": [\"bench\"], ")).exercises.single()
        assertThat(e.requires).containsExactly(Requirement.BENCH)
        assertThat(ExerciseLibraryJson.decodeExercise(ExerciseLibraryJson.encode(e))).isEqualTo(e)
    }

    @Test fun parsesBandsRequirement() {
        val e = ExerciseLibraryJson.parse(entry(requiresField = "\"requires\": [\"bands\"], ")).exercises.single()
        assertThat(e.requires).containsExactly(Requirement.BANDS)
        assertThat(ExerciseLibraryJson.decodeExercise(ExerciseLibraryJson.encode(e))).isEqualTo(e)
    }

    @Test fun missingRequiresIsEmpty() {
        assertThat(ExerciseLibraryJson.parse(entry()).exercises.single().requires).isEmpty()
    }

    @Test fun unknownRequiresTokenFails() {
        val ex = assertThrows(IllegalArgumentException::class.java) {
            ExerciseLibraryJson.parse(entry(id = "bad_one", requiresField = "\"requires\": [\"rack\"], "))
        }
        assertThat(ex.message).contains("bad_one")
    }

    @Test fun parsesFinisherOnly() {
        val e = ExerciseLibraryJson.parse(entry(finisherField = "\"finisherOnly\": true, ")).exercises.single()
        assertThat(e.finisherOnly).isTrue()
        assertThat(ExerciseLibraryJson.decodeExercise(ExerciseLibraryJson.encode(e))).isEqualTo(e)
    }

    @Test fun missingFinisherOnlyIsFalse() {
        assertThat(ExerciseLibraryJson.parse(entry()).exercises.single().finisherOnly).isFalse()
    }
}
