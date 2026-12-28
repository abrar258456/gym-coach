package com.company.gymme.exercise

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.ExerciseLibrary
import com.company.gymme.exercise.model.ExerciseLibraryJson
import com.company.gymme.exercise.model.LibraryValidator
import com.company.gymme.exercise.model.Measure
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.exercise.model.Requirement
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Injury
import com.company.gymme.testing.repoFile
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class BundledLibraryTest {

    private val library: ExerciseLibrary by lazy { ExerciseLibraryJson.parse(repoFile("library/exercises.json").readText()) }

    private fun count(vararg equipment: Equipment, warmup: Boolean = false) =
        library.exercises.count { it.equipment in equipment && it.warmupOnly == warmup }

    @Test fun bundledLibraryIsValid() {
        assertThat(LibraryValidator.validate(library, requireVideos = true)).isEmpty()
    }

    @Test fun hasEnoughPerEquipment() {
        assertThat(count(Equipment.MACHINE)).isAtLeast(12)
        assertThat(count(Equipment.MACHINE, warmup = true)).isAtLeast(3)
        assertThat(count(Equipment.CABLE)).isAtLeast(8)
        assertThat(count(Equipment.DUMBBELL)).isAtLeast(10)
        assertThat(count(Equipment.MAT, Equipment.BODYWEIGHT)).isAtLeast(10)
        assertThat(library.exercises.size).isAtLeast(48)
    }

    @Test fun everyFocusAreaHasAtLeastThreeExercises() {
        FocusArea.entries.forEach { area ->
            val n = library.exercises.count { e -> e.primaryMuscles.any { it.focusArea == area } }
            assertWithMessage(area.name).that(n).isAtLeast(3)
        }
    }

    @Test fun lowerBackRiskTagged() {
        val byId = library.exercises.associateBy { it.id }
        listOf("back_extension", "dumbbell_romanian_deadlift").forEach { id ->
            assertThat(byId.getValue(id).avoidIf).contains(Injury.LOWER_BACK_PAIN)
        }
    }

    @Test fun safetyTagsAndMeasures() {
        val byId = library.exercises.associateBy { it.id }
        assertThat(byId.getValue("calf_raise_machine").avoidIf).contains(Injury.LOWER_BACK_PAIN)
        assertThat(byId.getValue("plank").avoidIf).containsAtLeast(Injury.SHOULDER_PAIN, Injury.WRIST_PAIN)
        assertThat(byId.getValue("side_plank").measure).isEqualTo(Measure.DURATION_PER_SIDE_SEC)
        val catCow = byId.getValue("cat_cow")
        assertThat(catCow.primaryMuscles).containsExactly(Muscle.CORE)
        assertThat(catCow.secondaryMuscles).contains(Muscle.LOWER_BACK)
    }

    @Test fun herPlanIsPossible() {
        val herAreas = setOf(FocusArea.GLUTES, FocusArea.BACK, FocusArea.CORE)
        val safe = library.exercises.filter { e ->
            Injury.LOWER_BACK_PAIN !in e.avoidIf && !e.warmupOnly &&
                e.primaryMuscles.any { it.focusArea in herAreas }
        }
        assertThat(safe.count { it.equipment == Equipment.MAT }).isAtLeast(6)
        assertThat(safe.count { it.equipment == Equipment.DUMBBELL }).isAtLeast(4)
    }

    @Test fun requiredIdsPresent() {
        val ids = library.exercises.map { it.id }
        assertThat(ids).containsAtLeast(
            "glute_bridge", "clamshell", "cat_cow", "dumbbell_hip_thrust",
            "bike_5min", "treadmill_walk_5min", "elliptical_5min",
            "leg_press", "lat_pulldown", "seated_row_machine", "chest_press_machine",
        )
    }

    @Test fun homeExercisesMatchTheSpecTable() {
        // New exercises: id to (equipment, requires, measure, primary muscles, avoidIf).
        data class Row(val eq: Equipment, val req: Set<Requirement>, val measure: Measure, val primary: Set<Muscle>, val avoid: Set<Injury>)
        val none = emptySet<Requirement>()
        val bands = setOf(Requirement.BANDS)
        val rows = mapOf(
            "knee_push_up" to Row(Equipment.BODYWEIGHT, none, Measure.REPS, setOf(Muscle.CHEST), setOf(Injury.SHOULDER_PAIN, Injury.WRIST_PAIN)),
            "chair_squat" to Row(Equipment.BODYWEIGHT, none, Measure.REPS, setOf(Muscle.QUADS, Muscle.GLUTES), emptySet()),
            "standing_calf_raise" to Row(Equipment.BODYWEIGHT, none, Measure.REPS, setOf(Muscle.CALVES), emptySet()),
            "prone_y_raise" to Row(Equipment.MAT, none, Measure.REPS, setOf(Muscle.UPPER_BACK, Muscle.SHOULDERS), setOf(Injury.NECK_PAIN)),
            "superman" to Row(Equipment.MAT, none, Measure.REPS, setOf(Muscle.LOWER_BACK, Muscle.GLUTES), setOf(Injury.LOWER_BACK_PAIN)),
            "band_row" to Row(Equipment.BODYWEIGHT, bands, Measure.REPS, setOf(Muscle.UPPER_BACK, Muscle.LATS), emptySet()),
            "band_pull_apart" to Row(Equipment.BODYWEIGHT, bands, Measure.REPS, setOf(Muscle.UPPER_BACK, Muscle.SHOULDERS), setOf(Injury.SHOULDER_PAIN)),
            "band_chest_press" to Row(Equipment.BODYWEIGHT, bands, Measure.REPS, setOf(Muscle.CHEST), setOf(Injury.SHOULDER_PAIN)),
            "band_lateral_raise" to Row(Equipment.BODYWEIGHT, bands, Measure.REPS, setOf(Muscle.SHOULDERS), setOf(Injury.SHOULDER_PAIN)),
            "band_biceps_curl" to Row(Equipment.BODYWEIGHT, bands, Measure.REPS, setOf(Muscle.BICEPS), emptySet()),
            "banded_side_walk" to Row(Equipment.BODYWEIGHT, bands, Measure.REPS_PER_SIDE, setOf(Muscle.HIP_ABDUCTORS, Muscle.GLUTES), setOf(Injury.KNEE_PAIN)),
        )
        val byId = library.exercises.associateBy { it.id }
        rows.forEach { (id, row) ->
            val e = byId[id]
            assertWithMessage(id).that(e).isNotNull()
            e!!
            assertWithMessage(id).that(e.equipment).isEqualTo(row.eq)
            assertWithMessage(id).that(e.requires).isEqualTo(row.req)
            assertWithMessage(id).that(e.measure).isEqualTo(row.measure)
            assertWithMessage(id).that(e.primaryMuscles.toSet()).isEqualTo(row.primary)
            assertWithMessage(id).that(e.avoidIf).isEqualTo(row.avoid)
            assertWithMessage(id).that(e.warmupOnly).isFalse()
            assertWithMessage(id).that(e.beginnerSafe).isTrue()
            listOf(e.name.en, e.name.fr, e.name.ar).forEach { assertWithMessage(id).that(it).isNotEmpty() }
        }
        val march = byId["march_in_place_5min"]
        assertThat(march).isNotNull()
        assertThat(march!!.equipment).isEqualTo(Equipment.BODYWEIGHT)
        assertThat(march.warmupOnly).isTrue()
        assertThat(march.measure).isEqualTo(Measure.DURATION_SEC)
        assertThat(march.requires).isEmpty()
        assertThat(march.avoidIf).isEmpty()
    }

    @Test fun bandExercisesRequireBands() {
        val ids = library.exercises.filter { Requirement.BANDS in it.requires }.map { it.id }
        assertThat(ids).containsExactly(
            "band_row", "band_pull_apart", "band_chest_press", "band_lateral_raise", "band_biceps_curl", "banded_side_walk",
        )
    }

    @Test fun benchExercisesRequireBench() {
        val ids = library.exercises.filter { Requirement.BENCH in it.requires }.map { it.id }
        assertThat(ids).containsExactly(
            "dumbbell_bench_press", "incline_dumbbell_press", "seated_dumbbell_shoulder_press",
            "dumbbell_hip_thrust", "one_arm_dumbbell_row", "step_up", "smith_hip_thrust",
        )
    }

    @Test fun guidedBlockExercisesMatchTheSpecTable() {
        // New exercises: id to (equipment, measure, primary muscles, avoidIf). "abs" and "obliques" are the
        // library's "core", "adductors" its "hip_adductors"; the finisher's primary is quads, like bike_5min.
        data class Row(val eq: Equipment, val measure: Measure, val primary: Set<Muscle>, val avoid: Set<Injury>)
        val knee = Injury.KNEE_PAIN
        val back = Injury.LOWER_BACK_PAIN
        val shoulder = Injury.SHOULDER_PAIN
        val rows = mapOf(
            "hack_squat" to Row(Equipment.MACHINE, Measure.REPS, setOf(Muscle.QUADS, Muscle.GLUTES), setOf(knee, back)),
            "smith_squat" to Row(Equipment.MACHINE, Measure.REPS, setOf(Muscle.QUADS, Muscle.GLUTES), setOf(knee, back)),
            "smith_hip_thrust" to Row(Equipment.MACHINE, Measure.REPS, setOf(Muscle.GLUTES), emptySet()),
            "incline_chest_press_machine" to Row(Equipment.MACHINE, Measure.REPS, setOf(Muscle.CHEST, Muscle.SHOULDERS), setOf(shoulder)),
            "chest_supported_row_machine" to Row(Equipment.MACHINE, Measure.REPS, setOf(Muscle.UPPER_BACK, Muscle.LATS), emptySet()),
            "rear_delt_fly_machine" to Row(Equipment.MACHINE, Measure.REPS, setOf(Muscle.SHOULDERS, Muscle.UPPER_BACK), emptySet()),
            "lying_leg_curl" to Row(Equipment.MACHINE, Measure.REPS, setOf(Muscle.HAMSTRINGS), emptySet()),
            "preacher_curl_machine" to Row(Equipment.MACHINE, Measure.REPS, setOf(Muscle.BICEPS), emptySet()),
            "knee_raise_station" to Row(Equipment.MACHINE, Measure.REPS, setOf(Muscle.CORE), setOf(back)),
            "cable_wood_chop" to Row(Equipment.CABLE, Measure.REPS_PER_SIDE, setOf(Muscle.CORE), setOf(back)),
            "kneeling_cable_crunch" to Row(Equipment.CABLE, Measure.REPS, setOf(Muscle.CORE), setOf(back, Injury.NECK_PAIN)),
            "overhead_cable_triceps_extension" to Row(Equipment.CABLE, Measure.REPS, setOf(Muscle.TRICEPS), setOf(shoulder)),
            "dumbbell_hammer_curl" to Row(Equipment.DUMBBELL, Measure.REPS, setOf(Muscle.BICEPS), emptySet()),
            "dumbbell_sumo_squat" to Row(Equipment.DUMBBELL, Measure.REPS, setOf(Muscle.GLUTES, Muscle.HIP_ADDUCTORS), setOf(knee)),
            "dumbbell_reverse_fly" to Row(Equipment.DUMBBELL, Measure.REPS, setOf(Muscle.SHOULDERS, Muscle.UPPER_BACK), setOf(back)),
            "reverse_crunch" to Row(Equipment.MAT, Measure.REPS, setOf(Muscle.CORE), setOf(back)),
            "incline_treadmill_walk" to Row(Equipment.MACHINE, Measure.DURATION_SEC, setOf(Muscle.QUADS), setOf(knee)),
        )
        assertThat(rows).hasSize(17)
        val byId = library.exercises.associateBy { it.id }
        rows.forEach { (id, row) ->
            val e = byId[id]
            assertWithMessage(id).that(e).isNotNull()
            e!!
            assertWithMessage(id).that(e.equipment).isEqualTo(row.eq)
            assertWithMessage(id).that(e.measure).isEqualTo(row.measure)
            assertWithMessage(id).that(e.primaryMuscles.toSet()).isEqualTo(row.primary)
            assertWithMessage(id).that(e.avoidIf).isEqualTo(row.avoid)
            assertWithMessage(id).that(e.warmupOnly).isFalse()
            assertWithMessage(id).that(e.finisherOnly).isEqualTo(id == "incline_treadmill_walk")
            assertWithMessage(id).that(e.beginnerSafe).isTrue()
            assertWithMessage(id).that(e.videoIds["en"]).isNotNull()
            listOf("en", "fr", "ar").forEach { lang ->
                assertWithMessage("$id $lang name").that(e.name.forLanguage(lang)).isNotEmpty()
                assertWithMessage("$id $lang steps").that(e.setupSteps.forLanguage(lang).size).isIn(3..5)
                assertWithMessage("$id $lang mistakes").that(e.commonMistakes.forLanguage(lang).size).isIn(2..3)
            }
        }
    }

    @Test fun theWalkIsTheOnlyFinisher() {
        assertThat(library.exercises.filter { it.finisherOnly }.map { it.id }).containsExactly("incline_treadmill_walk")
        val walk = library.exercises.single { it.id == "incline_treadmill_walk" }
        assertThat(walk.setupSteps.en).contains("10–12 % incline, a pace where you can still talk, don't hold the rails.")
    }
}
