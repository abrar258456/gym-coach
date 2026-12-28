package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.plan.model.PlanTestData.byId
import com.company.gymme.plan.model.PlanTestData.equipment
import com.company.gymme.plan.model.PlanTestData.library
import com.company.gymme.plan.model.PlanTestData.profile
import com.company.gymme.plan.model.PlanTestData.templates
import com.company.gymme.profile.model.FocusArea.ARMS
import com.company.gymme.profile.model.FocusArea.BACK
import com.company.gymme.profile.model.FocusArea.CHEST
import com.company.gymme.profile.model.FocusArea.CORE
import com.company.gymme.profile.model.FocusArea.GLUTES
import com.company.gymme.profile.model.FocusArea.LEGS
import com.company.gymme.profile.model.FocusArea.SHOULDERS
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Place
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class PlanRulesTest {

    // The sample profile: TONE goal, age 28, 60.5 kg at 165 cm (BMI 22), 60 minutes (the default).
    private companion object {
        const val TUNING_PART = "goal:LEAN|age:UNDER_50|min:60"
    }

    @Test fun archetypeMapping() {
        assertThat(PlanRules.archetypeFor(setOf(GLUTES))).isEqualTo(Archetype.GLUTES_BACK)
        assertThat(PlanRules.archetypeFor(setOf(BACK, LEGS, CORE))).isEqualTo(Archetype.GLUTES_BACK)
        assertThat(PlanRules.archetypeFor(setOf(CHEST))).isEqualTo(Archetype.UPPER_MUSCLE)
        assertThat(PlanRules.archetypeFor(setOf(SHOULDERS, ARMS))).isEqualTo(Archetype.UPPER_MUSCLE)
    }

    @Test fun mixedFocusIsGeneral() {
        assertThat(PlanRules.archetypeFor(setOf(GLUTES, CHEST))).isEqualTo(Archetype.GENERAL)
        assertThat(PlanRules.archetypeFor(setOf(BACK, SHOULDERS, LEGS))).isEqualTo(Archetype.GENERAL)
    }

    @Test fun focusOutsideBothGroupsIsGeneral() {
        assertThat(PlanRules.archetypeFor(setOf(LEGS, ARMS, CORE))).isEqualTo(Archetype.GENERAL)
        assertThat(PlanRules.archetypeFor(emptySet())).isEqualTo(Archetype.GENERAL)
    }

    @Test fun priorityAreas() {
        assertThat(PlanRules.priorityAreas(Archetype.GLUTES_BACK)).containsExactly(GLUTES, BACK, CORE)
        assertThat(PlanRules.priorityAreas(Archetype.UPPER_MUSCLE)).containsExactly(CHEST, SHOULDERS)
        assertThat(PlanRules.priorityAreas(Archetype.GENERAL)).isEmpty()
    }

    @Test fun machinesAndCablesAreNeverAvailable() {
        listOf("leg_press", "lat_pulldown", "seated_cable_row", "pallof_press").forEach {
            assertWithMessage(it).that(PlanRules.isAvailable(byId.getValue(it), equipment(), emptySet())).isFalse()
        }
    }

    @Test fun warmupCardioIsAlwaysAvailable() {
        listOf("bike_5min", "treadmill_walk_5min", "elliptical_5min").forEach {
            assertWithMessage(it).that(PlanRules.isAvailable(byId.getValue(it), null, emptySet())).isTrue()
        }
    }

    @Test fun dumbbellExercisesNeedDumbbells() {
        val curl = byId.getValue("dumbbell_curl")
        assertThat(PlanRules.isAvailable(curl, equipment(dumbbells = true), emptySet())).isTrue()
        assertThat(PlanRules.isAvailable(curl, equipment(dumbbells = false), emptySet())).isFalse()
        assertThat(PlanRules.isAvailable(curl, null, emptySet())).isFalse()
    }

    @Test fun lungeAndStepUpWorkWithoutDumbbells() {
        assertThat(PlanRules.isAvailable(byId.getValue("reverse_lunge"), equipment(dumbbells = false), emptySet())).isTrue()
        assertThat(PlanRules.isAvailable(byId.getValue("reverse_lunge"), null, emptySet())).isTrue()
        assertThat(PlanRules.isAvailable(byId.getValue("step_up"), equipment(dumbbells = false, bench = true), emptySet())).isTrue()
    }

    @Test fun benchRequirement() {
        listOf("dumbbell_hip_thrust", "one_arm_dumbbell_row", "step_up").forEach {
            val e = byId.getValue(it)
            assertWithMessage(it).that(PlanRules.isAvailable(e, equipment(bench = true), emptySet())).isTrue()
            assertWithMessage(it).that(PlanRules.isAvailable(e, equipment(bench = false), emptySet())).isFalse()
            assertWithMessage(it).that(PlanRules.isAvailable(e, null, emptySet())).isFalse()
        }
    }

    @Test fun matAndBodyweightAreAlwaysAvailable() {
        listOf("glute_bridge", "dead_bug", "incline_push_up", "bodyweight_squat").forEach {
            assertWithMessage(it).that(PlanRules.isAvailable(byId.getValue(it), null, emptySet())).isTrue()
            assertWithMessage(it)
                .that(PlanRules.isAvailable(byId.getValue(it), equipment(dumbbells = false, bench = false), emptySet())).isTrue()
        }
    }

    @Test fun machineAndCableExercisesNeedTheirMachineConfirmed() {
        val eq = equipment()
        listOf("leg_press", "lat_pulldown", "seated_cable_row", "pallof_press").forEach {
            val e = byId.getValue(it)
            assertWithMessage(it).that(PlanRules.isAvailable(e, eq, setOf(it))).isTrue()
            assertWithMessage(it).that(PlanRules.isAvailable(e, eq, setOf("other_machine"))).isFalse()
            assertWithMessage(it).that(PlanRules.isAvailable(e, eq, emptySet())).isFalse()
            assertWithMessage(it).that(PlanRules.isAvailable(e, null, setOf(it))).isTrue()
        }
    }

    @Test fun warmupCardioMachineIsAvailableWithoutConfirmation() {
        assertThat(PlanRules.isAvailable(byId.getValue("bike_5min"), null, emptySet())).isTrue()
        assertThat(PlanRules.isAvailable(byId.getValue("bike_5min"), equipment(), setOf("lat_pulldown"))).isTrue()
    }

    @Test fun finisherIsAvailableAtTheGymWithoutConfirmation() {
        val walk = byId.getValue("incline_treadmill_walk")
        assertThat(PlanRules.isAvailable(walk, null, emptySet())).isTrue()
        assertThat(PlanRules.isAvailable(walk, equipment(), setOf("lat_pulldown"))).isTrue()
        assertThat(PlanRules.isAvailable(walk, equipment(), setOf("incline_treadmill_walk"), Place.HOME)).isFalse()
        assertThat(PlanRules.isAvailable(walk, null, emptySet(), Place.HOME)).isFalse()
    }

    @Test fun kneePainRulesOutTheFinisher() {
        val walk = byId.getValue("incline_treadmill_walk")
        val base = profile(Archetype.UPPER_MUSCLE)
        assertThat(PlanRules.suits(walk, base, emptySet())).isTrue()
        assertThat(PlanRules.suits(walk, base.copy(injuries = setOf(Injury.KNEE_PAIN)), emptySet())).isFalse()
    }

    @Test fun finisherNeverFillsASlot() {
        assertThat(PlanRules.isSlotExercise(byId.getValue("incline_treadmill_walk"))).isFalse()
        assertThat(PlanRules.isSlotExercise(byId.getValue("bike_5min"))).isFalse()
        listOf("hack_squat", "cable_wood_chop", "dumbbell_sumo_squat", "reverse_crunch").forEach {
            assertWithMessage(it).that(PlanRules.isSlotExercise(byId.getValue(it))).isTrue()
        }
    }

    @Test fun newMachinesNeedTheirMachineConfirmed() {
        val eq = equipment()
        listOf(
            "hack_squat", "smith_squat", "incline_chest_press_machine", "chest_supported_row_machine",
            "rear_delt_fly_machine", "lying_leg_curl", "preacher_curl_machine", "knee_raise_station",
            "cable_wood_chop", "kneeling_cable_crunch", "overhead_cable_triceps_extension",
        ).forEach {
            val e = byId.getValue(it)
            assertWithMessage(it).that(PlanRules.isAvailable(e, eq, emptySet())).isFalse()
            assertWithMessage(it).that(PlanRules.isAvailable(e, eq, setOf(it))).isTrue()
        }
        val thrust = byId.getValue("smith_hip_thrust")
        assertThat(PlanRules.isAvailable(thrust, eq, setOf("smith_hip_thrust"))).isTrue()
        assertThat(PlanRules.isAvailable(thrust, equipment(bench = false), setOf("smith_hip_thrust"))).isFalse()
        assertThat(PlanRules.isAvailable(thrust, eq, emptySet())).isFalse()
    }

    @Test fun bandsRequirement() {
        val withBands = equipment().copy(hasBands = true)
        listOf("band_row", "band_pull_apart", "band_chest_press", "band_lateral_raise", "band_biceps_curl", "banded_side_walk").forEach {
            val e = byId.getValue(it)
            assertWithMessage(it).that(PlanRules.isAvailable(e, withBands, emptySet())).isTrue()
            assertWithMessage(it).that(PlanRules.isAvailable(e, equipment(), emptySet())).isFalse()
            assertWithMessage(it).that(PlanRules.isAvailable(e, null, emptySet())).isFalse()
            assertWithMessage(it).that(PlanRules.isAvailable(e, withBands, emptySet(), Place.HOME)).isTrue()
            assertWithMessage(it).that(PlanRules.isAvailable(e, equipment(), emptySet(), Place.HOME)).isFalse()
        }
    }

    @Test fun homeHasNoMachineOrCableEvenWhenConfirmed() {
        val machines = library.filter { it.equipment == Equipment.MACHINE || it.equipment == Equipment.CABLE }
        assertThat(machines).isNotEmpty()
        val allIds = machines.map { it.id }.toSet()
        machines.forEach {
            assertWithMessage(it.id).that(PlanRules.isAvailable(it, equipment(), allIds, Place.HOME)).isFalse()
        }
    }

    @Test fun warmupCardioFollowsThePlace() {
        val march = byId.getValue("march_in_place_5min")
        assertThat(PlanRules.isAvailable(march, null, emptySet(), Place.HOME)).isTrue()
        assertThat(PlanRules.isAvailable(march, null, emptySet(), Place.GYM)).isFalse()
        assertThat(PlanRules.isAvailable(march, equipment(), emptySet())).isFalse()
        listOf("bike_5min", "treadmill_walk_5min", "elliptical_5min").forEach {
            assertWithMessage(it).that(PlanRules.isAvailable(byId.getValue(it), null, emptySet(), Place.HOME)).isFalse()
            assertWithMessage(it).that(PlanRules.isAvailable(byId.getValue(it), null, emptySet(), Place.GYM)).isTrue()
        }
    }

    @Test fun floorAndDumbbellRulesAreTheSameAtHome() {
        val home = equipment(dumbbells = false, bench = false)
        listOf("glute_bridge", "knee_push_up", "chair_squat", "superman", "reverse_lunge").forEach {
            assertWithMessage(it).that(PlanRules.isAvailable(byId.getValue(it), home, emptySet(), Place.HOME)).isTrue()
        }
        assertThat(PlanRules.isAvailable(byId.getValue("dumbbell_curl"), home, emptySet(), Place.HOME)).isFalse()
        assertThat(PlanRules.isAvailable(byId.getValue("dumbbell_curl"), equipment(), emptySet(), Place.HOME)).isTrue()
        assertThat(PlanRules.isAvailable(byId.getValue("dumbbell_hip_thrust"), equipment(bench = false), emptySet(), Place.HOME)).isFalse()
    }

    @Test fun suitsUsesTheEquipmentOfThePlace() {
        val gymOnlyBands = profile(Archetype.UPPER_MUSCLE).let { p ->
            p.copy(
                availableEquipment = equipment().copy(hasBands = true),
                homeEquipment = equipment(dumbbells = false, bench = false),
            )
        }
        val row = byId.getValue("band_row")
        assertThat(PlanRules.suits(row, gymOnlyBands, emptySet())).isTrue()
        assertThat(PlanRules.suits(row, gymOnlyBands, emptySet(), Place.HOME)).isFalse()
        val homeBands = gymOnlyBands.copy(
            availableEquipment = equipment(),
            homeEquipment = equipment(dumbbells = false, bench = false).copy(hasBands = true),
        )
        assertThat(PlanRules.suits(row, homeBands, emptySet())).isFalse()
        assertThat(PlanRules.suits(row, homeBands, emptySet(), Place.HOME)).isTrue()
        // Injuries still filter at home; machines never suit there.
        assertThat(PlanRules.suits(byId.getValue("band_pull_apart"), homeBands.copy(injuries = setOf(Injury.SHOULDER_PAIN)), emptySet(), Place.HOME)).isFalse()
        assertThat(PlanRules.suits(byId.getValue("lat_pulldown"), homeBands, setOf("lat_pulldown"), Place.HOME)).isFalse()
        // Unanswered home equipment: floor moves only.
        val unanswered = homeBands.copy(homeEquipment = null)
        assertThat(PlanRules.suits(row, unanswered, emptySet(), Place.HOME)).isFalse()
        assertThat(PlanRules.suits(byId.getValue("knee_push_up"), unanswered, emptySet(), Place.HOME)).isTrue()
    }

    @Test fun suitsAndConflictsFollowTheConfirmedMachines() {
        val base = profile(Archetype.GLUTES_BACK)
        val pulldown = byId.getValue("lat_pulldown")
        assertThat(PlanRules.suits(pulldown, base, setOf("lat_pulldown"))).isTrue()
        assertThat(PlanRules.suits(pulldown, base, emptySet())).isFalse()
        // Shoulder pain: lat_pulldown is to avoid even when the machine is confirmed.
        assertThat(PlanRules.suits(pulldown, base.copy(injuries = setOf(Injury.SHOULDER_PAIN)), setOf("lat_pulldown"))).isFalse()

        val day = PlanDay("Full body A", listOf("bike_5min", "cat_cow", "glute_bridge"), listOf(PlanExercise("lat_pulldown", 3, "8-12", 90)))
        val plan = PlanBuilder.build(base, library, templates, "p", 0, emptySet()).copy(source = PlanSource.AI, days = listOf(day))
        assertThat(PlanRules.conflicts(plan, base, setOf("lat_pulldown"), byId)).isEmpty()
        // The only machine is removed after the plan was accepted.
        assertThat(PlanRules.conflicts(plan, base, emptySet(), byId)).containsExactly("lat_pulldown")
    }

    @Test fun signatureAppendsSortedMachinesOnlyWhenThereAreSome() {
        val base = profile(Archetype.GLUTES_BACK, days = 3, injuries = setOf(Injury.KNEE_PAIN, Injury.LOWER_BACK_PAIN))
        val before = "GLUTES_BACK|3|KNEE_PAIN,LOWER_BACK_PAIN|dumbbells|bench|$TUNING_PART"
        assertThat(PlanRules.signature(base, emptySet())).isEqualTo(before)
        assertThat(PlanRules.signature(base, setOf("lat_pulldown", "hip_abduction_machine")))
            .isEqualTo("$before|machines:hip_abduction_machine,lat_pulldown")
        assertThat(PlanRules.signature(base, setOf("b", "a"))).endsWith("|machines:a,b")
    }

    @Test fun signatureCoversThePlanInputsOnly() {
        val base = profile(Archetype.GLUTES_BACK, days = 3, injuries = setOf(Injury.KNEE_PAIN, Injury.LOWER_BACK_PAIN))
        assertThat(PlanRules.signature(base, emptySet())).isEqualTo("GLUTES_BACK|3|KNEE_PAIN,LOWER_BACK_PAIN|dumbbells|bench|$TUNING_PART")
        assertThat(PlanRules.signature(profile(Archetype.UPPER_MUSCLE, days = 2, equipment = null), emptySet()))
            .isEqualTo("UPPER_MUSCLE|2||no-dumbbells|no-bench|$TUNING_PART")
        // The same day count on other weekdays, a different weight limit or mats/bands do not change it.
        val moved = base.copy(
            trainingDays = setOf(java.time.DayOfWeek.TUESDAY, java.time.DayOfWeek.THURSDAY, java.time.DayOfWeek.SATURDAY),
            availableEquipment = base.availableEquipment!!.copy(dumbbellsMaxKg = 40, hasMats = false, hasBands = true),
        )
        assertThat(PlanRules.signature(moved, emptySet())).isEqualTo(PlanRules.signature(base, emptySet()))
    }

    @Test fun signatureCoversGoalClassAgeBandAndMinutes() {
        val base = profile(Archetype.GLUTES_BACK)
        val sig = PlanRules.signature(base, emptySet())
        assertThat(PlanRules.signature(base.copy(goals = setOf(Goal.BUILD_MUSCLE)), emptySet())).isNotEqualTo(sig)
        assertThat(PlanRules.signature(base.copy(age = 55), emptySet())).isNotEqualTo(sig)
        assertThat(PlanRules.signature(base.copy(sessionMinutes = 45), emptySet())).isNotEqualTo(sig)
        // The BMI class only orders candidates when a plan is built: weigh-ins around BMI 30 never propose a plan.
        assertThat(PlanRules.signature(base.copy(weightKg = 95.0), emptySet())).isEqualTo(sig)
        assertThat(PlanRules.signature(base.copy(weightKg = 81.5), emptySet()))
            .isEqualTo(PlanRules.signature(base.copy(weightKg = 82.0), emptySet()))
        // A small weight or age change keeps the plan current.
        assertThat(PlanRules.signature(base.copy(weightKg = 61.5), emptySet())).isEqualTo(sig)
        assertThat(PlanRules.signature(base.copy(weightKg = 80.0), emptySet()))
            .isEqualTo(PlanRules.signature(base.copy(weightKg = 81.0), emptySet()))
        assertThat(PlanRules.signature(base.copy(age = 30), emptySet())).isEqualTo(sig)
    }

    @Test fun mixErrorsMatchTheArchetypeRules() {
        val glutes = listOf("glute_bridge", "dead_bug", "dumbbell_hip_thrust").map { byId.getValue(it) }
        assertThat(PlanRules.mixErrors(glutes, Archetype.GLUTES_BACK, hasDumbbells = true)).isEmpty()
        assertThat(PlanRules.mixErrors(glutes.take(1), Archetype.GLUTES_BACK, hasDumbbells = true))
            .containsExactly("1 MAT exercises (min 2)", "no DUMBBELL exercise")
        assertThat(PlanRules.mixErrors(emptyList(), Archetype.GENERAL, hasDumbbells = false))
            .containsExactly("no MAT/BODYWEIGHT core exercise")
    }

    @Test fun conflictsListPlanExercisesThatNoLongerSuit() {
        val base = profile(Archetype.GLUTES_BACK)
        val plan = PlanBuilder.build(base, library, templates, "p", 0, emptySet())
        // The home variants count too (checked at home, with the home equipment).
        val ids = plan.days.flatMap { d -> d.warmup + d.exercises.map { it.exerciseId } + d.home!!.warmup + d.home!!.exercises.map { it.exerciseId } }.toSet()
        assertThat(PlanRules.conflicts(plan, base, emptySet(), byId)).isEmpty()

        // A new injury: every plan exercise to avoid with it.
        val knee = base.copy(injuries = setOf(Injury.KNEE_PAIN))
        val kneeUnsafe = ids.filter { Injury.KNEE_PAIN in byId.getValue(it).avoidIf }.toSet()
        assertThat(kneeUnsafe).isNotEmpty()
        assertThat(PlanRules.conflicts(plan, knee, emptySet(), byId)).isEqualTo(kneeUnsafe)

        // Warm-up moves count too.
        val wrist = base.copy(injuries = setOf(Injury.WRIST_PAIN))
        assertThat(plan.days[0].warmup).contains("cat_cow")
        assertThat(PlanRules.conflicts(plan, wrist, emptySet(), byId)).contains("cat_cow")

        // Equipment the gym no longer has; body-weight-capable dumbbell moves and warm-up cardio stay.
        val noDumbbells = base.copy(availableEquipment = equipment(dumbbells = false))
        val needDumbbells = ids.filter {
            byId.getValue(it).equipment == Equipment.DUMBBELL && !PlanRules.isBodyweightCapable(it)
        }.toSet()
        assertThat(needDumbbells).isNotEmpty()
        assertThat(PlanRules.conflicts(plan, noDumbbells, emptySet(), byId)).isEqualTo(needDumbbells)
    }

    @Test fun conflictsCoverTheHomeEquipment() {
        val bands = profile(Archetype.UPPER_MUSCLE).copy(
            homeEquipment = equipment(dumbbells = false, bench = false).copy(hasBands = true),
        )
        val plan = PlanBuilder.build(bands, library, templates, "p", 0, emptySet())
        val bandIds = plan.days.flatMap { d -> d.home!!.exercises.map { it.exerciseId } }.filter { it.startsWith("band") }.toSet()
        assertThat(bandIds).isNotEmpty()
        assertThat(PlanRules.conflicts(plan, bands, emptySet(), byId)).isEmpty()
        // The bands are gone at home; the gym keeps its bands-free days.
        val noBands = bands.copy(homeEquipment = bands.homeEquipment!!.copy(hasBands = false))
        assertThat(PlanRules.conflicts(plan, noBands, emptySet(), byId)).isEqualTo(bandIds)
    }

    @Test fun signatureCoversTheHomeEquipmentOnceAnswered() {
        val base = profile(Archetype.GLUTES_BACK)
        val sig = PlanRules.signature(base, emptySet())
        // Not answered: the signature of earlier plans, so they stay current.
        assertThat(base.homeEquipment).isNull()
        val home = equipment(dumbbells = false, bench = false)
        assertThat(PlanRules.signature(base.copy(homeEquipment = home), emptySet()))
            .isEqualTo("$sig|home:no-dumbbells,no-bench,no-bands")
        assertThat(PlanRules.signature(base.copy(homeEquipment = equipment().copy(hasBands = true)), setOf("lat_pulldown")))
            .isEqualTo("$sig|machines:lat_pulldown|home:dumbbells,bench,bands")
        // The dumbbell limit and mats do not count; the default place neither.
        assertThat(PlanRules.signature(base.copy(homeEquipment = home.copy(dumbbellsMaxKg = 5, hasMats = false)), emptySet()))
            .isEqualTo("$sig|home:dumbbells,no-bench,no-bands")
        assertThat(PlanRules.signature(base.copy(homeEquipment = home, defaultPlace = Place.HOME), emptySet()))
            .isEqualTo(PlanRules.signature(base.copy(homeEquipment = home), emptySet()))
    }

    @Test fun gymSignatureDropsOnlyTheHomePart() {
        val base = profile(Archetype.GLUTES_BACK)
        val home = base.copy(homeEquipment = equipment(dumbbells = false, bench = false))
        assertThat(PlanRules.gymSignature(PlanRules.signature(home, setOf("lat_pulldown"))))
            .isEqualTo(PlanRules.signature(base, setOf("lat_pulldown")))
        assertThat(PlanRules.gymSignature(PlanRules.signature(base, emptySet()))).isEqualTo(PlanRules.signature(base, emptySet()))
    }

    @Test fun signatureAddsTheWalkOnlyWithTheLoseFatGoal() {
        val base = profile(Archetype.UPPER_MUSCLE)
        // Without LOSE_FAT the signature is exactly today's one.
        assertThat(PlanRules.signature(base, emptySet())).doesNotContain("walk")
        val muscle = base.copy(goals = setOf(Goal.BUILD_MUSCLE))
        val muscleFat = base.copy(goals = setOf(Goal.BUILD_MUSCLE, Goal.LOSE_FAT))
        // Same goal class (MUSCLE), but the walk follows LOSE_FAT.
        assertThat(PlanRules.signature(muscleFat, emptySet())).isNotEqualTo(PlanRules.signature(muscle, emptySet()))
        assertThat(PlanRules.signature(muscleFat, emptySet())).contains("|walk")
        val tone = base.copy(goals = setOf(Goal.TONE))
        val toneFat = base.copy(goals = setOf(Goal.TONE, Goal.LOSE_FAT))
        assertThat(PlanRules.signature(toneFat, emptySet())).isNotEqualTo(PlanRules.signature(tone, emptySet()))
        // The walk is a gym part: it stays when the home part is dropped.
        val home = toneFat.copy(homeEquipment = equipment(dumbbells = false, bench = false))
        assertThat(PlanRules.gymSignature(PlanRules.signature(home, emptySet()))).isEqualTo(PlanRules.signature(toneFat, emptySet()))
    }

    @Test fun conflictsCoverTheFinisherWalkAtTheGym() {
        val base = profile(Archetype.UPPER_MUSCLE).copy(goals = setOf(Goal.BUILD_MUSCLE, Goal.LOSE_FAT))
        val built = PlanBuilder.build(base, library, templates, "p", 0, emptySet())
        val walk = PlanExercise("incline_treadmill_walk", 1, "15min", 0)
        // Only the walk can conflict: every other exercise is knee-safe.
        val day = PlanDay("Full body A", listOf("bike_5min"), listOf(PlanExercise("knee_push_up", 3, "8-12", 60)), finisher = walk)
        val plan = built.copy(days = listOf(day))
        assertThat(PlanRules.conflictsByPlace(plan, base, emptySet(), byId).gym).isEmpty()
        val knee = base.copy(injuries = setOf(Injury.KNEE_PAIN))
        val conflicts = PlanRules.conflictsByPlace(plan, knee, emptySet(), byId)
        assertThat(conflicts.gym).containsExactly("incline_treadmill_walk")
        assertThat(conflicts.home).isEmpty()
    }

    @Test fun conflictsIgnoreIdsMissingFromTheLibrary() {
        val base = profile(Archetype.GLUTES_BACK)
        val plan = PlanBuilder.build(base, library, templates, "p", 0, emptySet())
        val knee = base.copy(injuries = setOf(Injury.KNEE_PAIN))
        assertThat(PlanRules.conflicts(plan, knee, emptySet(), emptyMap())).isEmpty()
    }
}
