package com.company.gymme.workout.model

import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.Sex
import com.company.gymme.testing.repoFile
import com.company.gymme.testing.sampleProfile
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StartingLoadTest {
    private val library: Map<String, Exercise> by lazy {
        ExerciseLibraryJson.parse(repoFile("library/exercises.json").readText()).exercises.associateBy { it.id }
    }

    private fun ex(id: String) = library.getValue(id)

    private fun person(
        sex: Sex = Sex.MALE,
        weightKg: Double? = 80.0,
        age: Int = 30,
        dumbbellsMaxKg: Int? = 20,
        heightCm: Int = 180,
    ): Profile = sampleProfile().copy(
        sex = sex, weightKg = weightKg, age = age, heightCm = heightCm,
        availableEquipment = AvailableEquipment(dumbbellsMaxKg, hasMats = true, hasBench = true, hasBands = false),
    )

    private fun suggest(id: String, profile: Profile, learning: Boolean = false) =
        StartingLoad.suggest(ex(id), profile, learning)

    @Test fun specExampleManChestPressLearning() {
        // 80 × 0.30 × 0.8 = 19.2 → 17.5 kg.
        assertThat(suggest("chest_press_machine", person(), learning = true)).isEqualTo(17.5)
    }

    @Test fun specExampleWomanHipThrustLearning() {
        // 60 × 0.15 × 0.8 × 0.8 = 5.76 → 5 kg.
        assertThat(suggest("dumbbell_hip_thrust", person(Sex.FEMALE, 60.0), learning = true)).isEqualTo(5.0)
    }

    @Test fun bodyWeightCappedAtBmiTwentySeven() {
        // 120 kg at 175 cm: counted as 27 × 1.75² = 82.69 kg. Pulldown 82.69 × 0.35 = 28.9 → 27.5; leg press 57.9 → 57.5.
        val heavy = person(weightKg = 120.0, heightCm = 175)
        assertThat(suggest("lat_pulldown", heavy)).isEqualTo(27.5)
        assertThat(suggest("leg_press", heavy)).isEqualTo(57.5)
        // Under BMI 27 the real weight counts: 80 kg at 180 cm, 80 × 0.35 = 28 → 27.5; 80 × 0.70 = 56 → 55.
        assertThat(suggest("lat_pulldown", person(weightKg = 80.0))).isEqualTo(27.5)
        assertThat(suggest("leg_press", person(weightKg = 80.0))).isEqualTo(55.0)
        // Unknown height: no cap.
        assertThat(suggest("leg_press", person(weightKg = 120.0, heightCm = 0))).isEqualTo(82.5)
    }

    @Test fun afterLearningNoLearningFactor() {
        // 80 × 0.30 = 24 → 22.5 kg.
        assertThat(suggest("chest_press_machine", person())).isEqualTo(22.5)
    }

    @Test fun dumbbellRoundsDownToWholeKilo() {
        // 80 × 0.10 × 0.8 = 6.4 → 6 kg per hand.
        assertThat(suggest("dumbbell_bench_press", person(), learning = true)).isEqualTo(6.0)
    }

    @Test fun dumbbellCappedAtTheRack() {
        // 100 × 0.15 = 15 → capped at 12.
        assertThat(suggest("dumbbell_hip_thrust", person(weightKg = 100.0, dumbbellsMaxKg = 12))).isEqualTo(12.0)
    }

    @Test fun floors() {
        // 50 × 0.15 × 0.8 × 0.8 = 4.8 → 2.5 → floor 5 kg on a machine.
        assertThat(suggest("ab_crunch_machine", person(Sex.FEMALE, 50.0), learning = true)).isEqualTo(5.0)
        // 50 × 0.03 × 0.6 × 0.8 = 0.72 → floor 2 kg per hand.
        assertThat(suggest("dumbbell_lateral_raise", person(Sex.FEMALE, 50.0), learning = true)).isEqualTo(2.0)
    }

    @Test fun rackLighterThanTheFloorWins() {
        assertThat(suggest("dumbbell_lateral_raise", person(weightKg = 50.0, dumbbellsMaxKg = 1))).isEqualTo(1.0)
    }

    @Test fun femaleUpperBodyVsLowerBody() {
        // Upper: 60 × 0.35 × 0.6 = 12.6 → 12.5. Lower: 60 × 0.70 × 0.8 = 33.6 → 32.5.
        assertThat(suggest("lat_pulldown", person(Sex.FEMALE, 60.0))).isEqualTo(12.5)
        assertThat(suggest("leg_press", person(Sex.FEMALE, 60.0))).isEqualTo(32.5)
        // Core counts as "otherwise": 60 × 0.15 × 0.8 = 7.2 → 5.
        assertThat(suggest("ab_crunch_machine", person(Sex.FEMALE, 60.0))).isEqualTo(5.0)
    }

    @Test fun ageFactors() {
        // 70 years: 80 × 0.70 × 0.7 = 39.2 → 37.5. 55 years: 80 × 0.70 × 0.8 = 44.8 → 42.5.
        assertThat(suggest("leg_press", person(age = 70))).isEqualTo(37.5)
        assertThat(suggest("leg_press", person(age = 55))).isEqualTo(42.5)
        assertThat(suggest("leg_press", person(age = 49))).isEqualTo(55.0)
    }

    @Test fun nullWhenUnknownOrNotWeighted() {
        assertThat(suggest("chest_press_machine", person(weightKg = null))).isNull()
        assertThat(suggest("glute_bridge", person())).isNull()
        assertThat(suggest("bike_5min", person())).isNull()
        assertThat(suggest("back_extension", person())).isNull()
    }

    @Test fun nullForDumbbellsWithoutDumbbells() {
        // Body-weight mode (no dumbbells) and dumbbells not confirmed: nothing to suggest.
        assertThat(suggest("reverse_lunge", person(dumbbellsMaxKg = null))).isNull()
        assertThat(suggest("dumbbell_curl", person(dumbbellsMaxKg = null))).isNull()
        assertThat(StartingLoad.suggest(ex("dumbbell_curl"), person().copy(availableEquipment = null), false)).isNull()
    }

    @Test fun everyFractionIsAWeightedLibraryExercise() {
        assertThat(StartingLoad.FRACTIONS).hasSize(34)
        StartingLoad.FRACTIONS.keys.forEach { id ->
            assertThat(library).containsKey(id)
            assertThat(WorkoutDefaults.hasWeight(ex(id))).isTrue()
        }
        assertThat(StartingLoad.FRACTIONS).doesNotContainKey("back_extension")
    }
}
