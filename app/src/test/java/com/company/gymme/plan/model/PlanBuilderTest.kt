package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.plan.model.PlanTestData.byId
import com.company.gymme.plan.model.PlanTestData.equipment
import com.company.gymme.plan.model.PlanTestData.library
import com.company.gymme.plan.model.PlanTestData.profile
import com.company.gymme.plan.model.PlanTestData.templates
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class PlanBuilderTest {

    private companion object {
        const val MIN_EXERCISES_PER_DAY = 4
        val PULL = setOf(Muscle.UPPER_BACK, Muscle.LATS)
    }

    private fun build(profile: Profile) = PlanBuilder.build(profile, library, templates, id = "p1", now = 42, machineIds = emptySet())

    private fun Plan.workingIds() = days.flatMap { d -> d.exercises.map { it.exerciseId } }

    @Test fun bookkeepingFields() {
        val p = profile(Archetype.GLUTES_BACK, days = 3)
        val plan = build(p)
        assertThat(plan.id).isEqualTo("p1")
        assertThat(plan.uid).isEqualTo(p.uid)
        assertThat(plan.status).isEqualTo(PlanStatus.PROPOSED)
        assertThat(plan.source).isEqualTo(PlanSource.TEMPLATE)
        assertThat(plan.blockNumber).isEqualTo(1)
        assertThat(plan.startDate).isNull()
        assertThat(plan.endDate).isNull()
        assertThat(plan.archetype).isEqualTo(Archetype.GLUTES_BACK)
        assertThat(plan.inputsSignature).isEqualTo(PlanRules.signature(p, emptySet()))
        assertThat(plan.coachNote).isNull()
        assertThat(plan.coachNoteKey).isEqualTo("GLUTES_BACK")
        assertThat(plan.createdAt).isEqualTo(42)
        assertThat(plan.updatedAt).isEqualTo(42)
        assertThat(plan.days.map { it.name }).containsExactly("Full body A", "Full body B", "Full body C").inOrder()
    }

    @Test fun glutesBackThreeDaysWithDumbbells() {
        val plan = build(profile(Archetype.GLUTES_BACK, days = 3))
        plan.days.forEach { day ->
            assertThat(day.exercises.map { it.exerciseId }).contains("dumbbell_hip_thrust")
            assertThat(day.warmup).containsExactly("bike_5min", "cat_cow", "glute_bridge").inOrder()
        }
        // The sample profile's goal is TONE: LEAN tuning turns the "8-12" main slot into "10-15" with 75 s rest.
        val thrust = plan.days[0].exercises.first { it.exerciseId == "dumbbell_hip_thrust" }
        assertThat(thrust).isEqualTo(PlanExercise("dumbbell_hip_thrust", 4, "10-15", 75))
    }

    @Test fun noDumbbellsFallsBackToBodyweight() {
        val plan = build(profile(Archetype.GLUTES_BACK, days = 3, equipment = equipment(dumbbells = false)))
        val ids = plan.workingIds()
        assertThat(ids).contains("glute_bridge")
        assertThat(ids).doesNotContain("dumbbell_hip_thrust")
        ids.forEach { id ->
            val e = byId.getValue(id)
            assertWithMessage(id).that(e.equipment != Equipment.DUMBBELL || id in setOf("reverse_lunge", "step_up")).isTrue()
        }
    }

    @Test fun unansweredEquipmentMeansNoDumbbellsAndNoBench() {
        val plan = build(profile(Archetype.UPPER_MUSCLE, days = 3, equipment = null))
        val ids = plan.workingIds()
        assertThat(ids).contains("incline_push_up")
        ids.forEach { assertWithMessage(it).that(PlanRules.isAvailable(byId.getValue(it), null, emptySet())).isTrue() }
    }

    @Test fun lowerBackPainNeverGetsBackExtensionOrRdl() {
        Archetype.entries.forEach { a ->
            listOf(true, false).forEach { dumbbells ->
                val plan = build(profile(a, injuries = setOf(Injury.LOWER_BACK_PAIN), equipment = equipment(dumbbells)))
                val ids = plan.workingIds() + plan.days.flatMap { it.warmup }
                assertWithMessage("$a").that(ids).containsNoneOf("back_extension", "dumbbell_romanian_deadlift")
                ids.forEach { id ->
                    assertWithMessage("$a $id").that(byId.getValue(id).avoidIf).doesNotContain(Injury.LOWER_BACK_PAIN)
                }
            }
        }
    }

    @Test fun twoTrainingDaysGivesTwoDays() {
        Archetype.entries.forEach { a ->
            val plan = build(profile(a, days = 2))
            assertWithMessage("$a").that(plan.days.map { it.name }).containsExactly("Full body A", "Full body B").inOrder()
        }
    }

    @Test fun warmupActivationFallsBackWhenTheTemplateMovesAreUnsafe() {
        // UPPER_MUSCLE prefers cat_cow and bodyweight_squat; wrist and knee pain rule both out.
        val plan = build(profile(Archetype.UPPER_MUSCLE, injuries = setOf(Injury.WRIST_PAIN, Injury.KNEE_PAIN)))
        plan.days.forEach { assertThat(it.warmup).containsExactly("treadmill_walk_5min", "glute_bridge", "dead_bug").inOrder() }
    }

    @Test fun neverTheSameWorkingExerciseTwiceInADay() {
        // With no bench and no dumbbells several slots fall back to the same floor moves.
        val plan = build(profile(Archetype.GLUTES_BACK, equipment = equipment(dumbbells = false, bench = false)))
        plan.days.forEach { day ->
            val ids = day.exercises.map { it.exerciseId }
            assertWithMessage(day.name).that(ids).containsNoDuplicates()
        }
    }

    /**
     * The hardest case, all five injuries and no dumbbells: only four template candidates suit (the chair squat
     * and three floor moves), so some days have 3 working exercises, at the gym and at home alike.
     */
    @Test fun allInjuriesWithoutDumbbellsUsesTheFourSuitableExercises() {
        val floorOnly = setOf("glute_bridge", "clamshell", "dead_bug", "chair_squat")
        Archetype.entries.forEach { a ->
            listOf(true, false).forEach { bench ->
                val profile = profile(a, injuries = Injury.entries.toSet(), equipment = equipment(dumbbells = false, bench = bench))
                build(profile).days.forEach { day ->
                    listOf("gym" to day.exercises, "home" to day.home!!.exercises).forEach { (place, exercises) ->
                        val ids = exercises.map { it.exerciseId }
                        assertWithMessage("$a bench=$bench ${day.name} $place").that(floorOnly).containsAtLeastElementsIn(ids)
                        assertWithMessage("$a bench=$bench ${day.name} $place").that(ids.size).isAtLeast(MIN_EXERCISES_PER_DAY - 1)
                    }
                }
            }
        }
    }

    @Test fun everyCombinationBuildsAValidPlan() {
        val injurySets = buildList {
            add(emptySet<Injury>())
            Injury.entries.forEach { add(setOf(it)) }
            add(setOf(Injury.LOWER_BACK_PAIN, Injury.KNEE_PAIN))
            add(Injury.entries.toSet())
        }
        val failures = mutableListOf<String>()
        var combinations = 0
        for (archetype in Archetype.entries) for (days in listOf(2, 3)) for (dumbbells in listOf(true, false)) {
            for (bench in listOf(true, false)) for (injuries in injurySets) {
                combinations++
                val label = "$archetype days=$days dumbbells=$dumbbells bench=$bench injuries=${injuries.sorted()}"
                val profile = profile(archetype, days, injuries, equipment(dumbbells, bench))
                val plan = try {
                    build(profile)
                } catch (e: IllegalStateException) {
                    failures += "$label: ${e.message}"
                    continue
                }
                PlanValidator.validate(plan, profile, emptySet(), library, templates).forEach { failures += "$label: $it" }
                plan.days.forEachIndexed { i, day ->
                    if (day.warmup.size != 3) failures += "$label: day ${i + 1} warm-up ${day.warmup}"
                }
                // At least 4 working exercises a day, at the gym and at home; 3 only with all five injuries (above).
                val minExercises = if (injuries == Injury.entries.toSet()) MIN_EXERCISES_PER_DAY - 1 else MIN_EXERCISES_PER_DAY
                plan.days.forEachIndexed { i, day ->
                    if (day.exercises.size < minExercises) {
                        failures += "$label: day ${i + 1} has ${day.exercises.size} working exercises (min $minExercises)"
                    }
                    val home = day.home?.exercises.orEmpty()
                    if (home.size < minExercises) {
                        failures += "$label: day ${i + 1} at home has ${home.size} working exercises (min $minExercises)"
                    }
                }
            }
        }
        assertThat(combinations).isEqualTo(192)
        assertWithMessage(failures.joinToString("\n")).that(failures).isEmpty()
    }

    // --- Machines and tuning ---

    private val allMachines: Set<String> by lazy {
        library.filter { !it.warmupOnly && it.equipment in setOf(Equipment.MACHINE, Equipment.CABLE) }.map { it.id }.toSet()
    }

    private fun Profile.tuned(
        goal: Goal = Goal.BUILD_MUSCLE,
        age: Int = 30,
        minutes: Int = 45,
        weightKg: Double? = 60.0,
    ) = copy(goals = setOf(goal), age = age, sessionMinutes = minutes, weightKg = weightKg, heightCm = 165)

    private fun buildWith(profile: Profile, machines: Set<String>) =
        PlanBuilder.build(profile, library, templates, id = "p1", now = 42, machineIds = machines)

    private fun PlanDay.ids() = exercises.map { it.exerciseId }

    @Test fun confirmedChestPressLeadsUpperMuscleDayA() {
        val plan = buildWith(profile(Archetype.UPPER_MUSCLE).tuned(minutes = 60), allMachines)
        assertThat(plan.days[0].exercises.first().exerciseId).isEqualTo("chest_press_machine")
        assertThat(plan.workingIds()).containsAtLeast("leg_press", "seated_row_machine", "shoulder_press_machine")
    }

    @Test fun fortyFiveMinutesTrimsNonPriorityExercisesFirst() {
        // User A: build muscle, chest and shoulders, 3 days, dumbbells up to 20 kg, the shoulder press confirmed.
        val userA = profile(Archetype.UPPER_MUSCLE, days = 3, equipment = equipment(dumbbells = true)).tuned(minutes = 45)
        val plan = buildWith(userA, allMachines)
        assertThat(plan.days[0].ids()).contains("shoulder_press_machine")
        plan.days.forEach { assertWithMessage(it.name).that(PlanEstimate.minutes(it, byId)).isAtMost(45) }
    }

    @Test fun glutesBackWithEveryMachineKeepsTheEquipmentMix() {
        val plan = buildWith(profile(Archetype.GLUTES_BACK).tuned(), allMachines)
        plan.days.forEach { day ->
            val equipment = day.ids().map { byId.getValue(it).equipment }
            val machines = equipment.count { it == Equipment.MACHINE || it == Equipment.CABLE }
            assertWithMessage("${day.name} ${day.ids()}").that(machines * 2).isAtMost(equipment.size)
            assertWithMessage("${day.name} ${day.ids()}").that(equipment.count { it == Equipment.MAT }).isAtLeast(2)
            assertWithMessage("${day.name} ${day.ids()}").that(equipment.count { it == Equipment.DUMBBELL }).isAtLeast(1)
        }
        assertThat(plan.workingIds()).contains("seated_row_machine")
    }

    @Test fun kneePainNeverGetsTheLegPress() {
        Archetype.entries.forEach { a ->
            val plan = buildWith(profile(a, injuries = setOf(Injury.KNEE_PAIN)).tuned(), allMachines)
            assertWithMessage("$a").that(plan.workingIds()).doesNotContain("leg_press")
        }
    }

    @Test fun bmiThirtyPlusPutsKneeHeavyMovesLast() {
        // 84.5 kg at 1.65 m: BMI 31.
        Archetype.entries.forEach { a ->
            val plan = buildWith(profile(a).tuned(weightKg = 84.5), emptySet())
            assertWithMessage("$a").that(plan.workingIds()).containsNoneIn(PlanTuning.KNEE_HEAVY)
        }
        // Under 30 the same plans keep them.
        val lean = buildWith(profile(Archetype.UPPER_MUSCLE).tuned(weightKg = 60.0), emptySet())
        assertThat(lean.workingIds()).contains("reverse_lunge")
    }

    @Test fun thirtyMinutesTrimsEveryDayToTheLengthOrTheFloor() {
        Archetype.entries.forEach { a ->
            listOf(emptySet(), allMachines).forEach { machines ->
                val plan = buildWith(profile(a).tuned(minutes = 30), machines)
                plan.days.forEach { day ->
                    val sets = PlanEstimate.setCount(day)
                    val atFloor = sets <= PlanRules.MIN_SETS_PER_DAY || day.exercises.all { it.sets <= 2 }
                    assertWithMessage("$a machines=${machines.size} ${day.name}")
                        .that(PlanEstimate.minutes(day, byId) <= 30 || atFloor).isTrue()
                }
            }
        }
        val long = buildWith(profile(Archetype.UPPER_MUSCLE).tuned(minutes = 60), emptySet())
        val short = buildWith(profile(Archetype.UPPER_MUSCLE).tuned(minutes = 30), emptySet())
        assertThat(short.days.sumOf { PlanEstimate.setCount(it) }).isLessThan(long.days.sumOf { PlanEstimate.setCount(it) })
    }

    @Test fun ageSeventyCapsTheSetsPerDay() {
        Archetype.entries.forEach { a ->
            listOf(emptySet(), allMachines).forEach { machines ->
                val plan = buildWith(profile(a).tuned(age = 70, minutes = 60), machines)
                plan.days.forEach { day ->
                    assertWithMessage("$a ${day.name}").that(PlanEstimate.setCount(day)).isAtMost(14)
                }
                plan.days.flatMap { it.exercises }.forEach { assertWithMessage("$a ${it.exerciseId}").that(it.restSec).isAtLeast(75) }
            }
        }
    }

    @Test fun leanGoalUsesTenToFifteenOnMainSlots() {
        val plan = buildWith(profile(Archetype.UPPER_MUSCLE).tuned(goal = Goal.LOSE_FAT, minutes = 60), emptySet())
        assertThat(plan.days[0].exercises.first()).isEqualTo(PlanExercise("dumbbell_bench_press", 4, "10-15", 75))
        // Per-side main slot keeps "/side"; accessories keep their reps.
        assertThat(plan.days[0].exercises.first { it.exerciseId == "one_arm_dumbbell_row" }.reps).isEqualTo("10-15/side")
        assertThat(plan.days[0].exercises.first { it.exerciseId == "dead_bug" }).isEqualTo(PlanExercise("dead_bug", 2, "8-10/side", 45))
    }

    @Test fun machinePickTakesTheRepsOfItsMeasure() {
        // The row slot is "8-12/side" for the one-arm row; a machine row is counted in plain reps.
        val plan = buildWith(profile(Archetype.UPPER_MUSCLE).tuned(minutes = 60), allMachines)
        assertThat(plan.days[0].exercises.first { it.exerciseId == "seated_row_machine" }.reps).isEqualTo("8-12")
        assertThat(plan.days[0].exercises.first { it.exerciseId == "leg_press" }.reps).isEqualTo("8-10")
    }

    /** Today's algorithm: the first suitable unused candidate of every slot, no machines, template sets. */
    private fun naivePick(profile: Profile): List<List<String>> {
        val template = templates.templates.first {
            it.archetype == PlanRules.archetypeFor(profile.focusAreas).name && it.days == profile.trainingDays.size
        }
        return template.plan.map { day ->
            val used = mutableListOf<String>()
            day.slots.forEach { slot ->
                slot.candidates.firstOrNull { it !in used && PlanRules.suits(byId.getValue(it), profile, emptySet()) }?.let { used += it }
            }
            used
        }
    }

    @Test fun withoutMachinesAndAtSixtyMinutesThePlanIsTodays() {
        Archetype.entries.forEach { a ->
            listOf(2, 3).forEach { days ->
                val p = profile(a, days).tuned(minutes = 60)
                assertWithMessage("$a $days").that(build(p).days.map { it.ids() }).isEqualTo(naivePick(p))
            }
        }
    }

    @Test fun profileMatrixBuildsValidPlans() {
        val failures = mutableListOf<String>()
        var combinations = 0
        val injurySets = listOf(emptySet<Injury>()) + Injury.entries.map { setOf(it) }
        for (archetype in Archetype.entries) for (days in listOf(2, 3)) for (machines in listOf(emptySet(), allMachines)) {
            for (dumbbells in listOf(false, true)) for (injuries in injurySets) for (minutes in listOf(30, 45, 60)) {
                for (age in listOf(30, 55, 70)) for (goal in listOf(Goal.BUILD_MUSCLE, Goal.TONE)) {
                    combinations++
                    val label = "$archetype days=$days machines=${machines.size} dumbbells=$dumbbells " +
                        "injuries=${injuries.sorted()} min=$minutes age=$age $goal"
                    val p = profile(archetype, days, injuries, equipment(dumbbells)).tuned(goal = goal, age = age, minutes = minutes)
                    val plan = try {
                        buildWith(p, machines)
                    } catch (e: IllegalStateException) {
                        failures += "$label: ${e.message}"
                        continue
                    }
                    PlanValidator.validate(plan, p, machines, library, templates).forEach { failures += "$label: $it" }
                    val cap = PlanTuning.of(p).age.maxSetsPerDay
                    plan.days.forEach { day ->
                        if (PlanEstimate.setCount(day) > cap) failures += "$label: ${day.name} ${PlanEstimate.setCount(day)} sets > $cap"
                    }
                }
            }
        }
        assertThat(combinations).isEqualTo(2592)
        assertWithMessage(failures.take(40).joinToString("\n")).that(failures).isEmpty()
    }

    // --- Partial machine sets (final review F1) and pulling at shorter lengths (F2) ---

    /** The machines and cables the stage-1 templates (2 and 3 days) can pick: the only ones that change a starter plan. */
    private val templateMachines: List<String> by lazy {
        templates.templates.filter { it.fromStage == 1 && it.days <= 3 }
            .flatMap { t -> t.plan.flatMap { d -> d.slots.flatMap { it.candidates } } }
            .distinct().filter { it in allMachines }.sorted()
    }

    @Test fun everySingleAndPairedMachineGivesAValidStarterPlan() {
        val subsets = templateMachines.map { setOf(it) } +
            templateMachines.flatMapIndexed { i, a -> templateMachines.drop(i + 1).map { b -> setOf(a, b) } }
        val injurySets = listOf(emptySet<Injury>()) + Injury.entries.map { setOf(it) }
        val failures = mutableListOf<String>()
        var combinations = 0
        var fallbacks = 0
        for (archetype in Archetype.entries) for (days in listOf(2, 3)) for (machines in subsets) {
            for (dumbbells in listOf(false, true)) for (bench in listOf(false, true)) for (injuries in injurySets) {
                for (minutes in listOf(60, 30)) {
                    combinations++
                    val label = "$archetype days=$days machines=${machines.sorted()} dumbbells=$dumbbells bench=$bench " +
                        "injuries=${injuries.sorted()} min=$minutes"
                    val p = profile(archetype, days, injuries, equipment(dumbbells, bench)).tuned(minutes = minutes)
                    var fellBack = false
                    val plan = try {
                        PlanBuilder.buildValid(p, library, templates, id = "p1", now = 42, machineIds = machines) { fellBack = true }
                    } catch (e: IllegalStateException) {
                        failures += "$label: ${e.message}"
                        continue
                    }
                    if (fellBack) fallbacks++
                    // A fallback plan uses no machine, so it is checked as one; it keeps the real signature.
                    PlanValidator.validate(plan, p, if (fellBack) emptySet() else machines, library, templates)
                        .forEach { failures += "$label: $it" }
                    if (plan.inputsSignature != PlanRules.signature(p, machines)) failures += "$label: signature ${plan.inputsSignature}"
                }
            }
        }
        assertThat(combinations).isEqualTo(3 * 2 * 78 * 2 * 2 * 6 * 2)
        assertWithMessage(failures.take(40).joinToString("\n")).that(failures).isEmpty()
        // The fallback is the exception, not the rule.
        assertThat(fallbacks).isLessThan(combinations / 10)
    }

    @Test fun aSingleMachineThatBreaksThePriorityRuleFallsBackToNoMachines() {
        // Final review F1: 3 days, wrist pain, no dumbbells, only the pec deck: the machine makes chest "usable"
        // for the priority rule, but the plan cannot give the chest the most sets (day C's optional fly only).
        val p = profile(Archetype.UPPER_MUSCLE, days = 3, injuries = setOf(Injury.WRIST_PAIN), equipment = equipment(dumbbells = false))
            .tuned(minutes = 60)
        val machines = setOf("pec_deck")
        val raw = buildWith(p, machines)
        assertThat(PlanValidator.validate(raw, p, machines, library, templates)).isNotEmpty()
        var errors = emptyList<String>()
        val plan = PlanBuilder.buildValid(p, library, templates, id = "p1", now = 42, machineIds = machines) { errors = it }
        assertThat(errors).isNotEmpty()
        assertThat(plan.workingIds()).doesNotContain("pec_deck")
        assertThat(PlanValidator.validate(plan, p, emptySet(), library, templates)).isEmpty()
        assertThat(plan.inputsSignature).isEqualTo(PlanRules.signature(p, machines))
    }

    @Test fun aValidBuildWithMachinesIsKept() {
        val p = profile(Archetype.UPPER_MUSCLE).tuned(minutes = 60)
        var fellBack = false
        val plan = PlanBuilder.buildValid(p, library, templates, id = "p1", now = 42, machineIds = allMachines) { fellBack = true }
        assertThat(fellBack).isFalse()
        assertThat(plan).isEqualTo(buildWith(p, allMachines))
    }

    private fun PlanDay.hasPull() = exercises.any { pe -> byId.getValue(pe.exerciseId).primaryMuscles.any { it in PULL } }

    private fun Plan.weeklySets(area: FocusArea) = days.flatMap { it.exercises }
        .filter { pe -> byId.getValue(pe.exerciseId).primaryMuscles.any { it.focusArea == area } }.sumOf { it.sets }

    // --- Home variant of every plan day ---

    private val machineOrCable = setOf(Equipment.MACHINE, Equipment.CABLE)

    private fun home(dumbbells: Boolean = false, bands: Boolean = false) =
        AvailableEquipment(dumbbellsMaxKg = if (dumbbells) 10 else null, hasMats = true, hasBench = false, hasBands = bands)

    /** The home equipment of the brief: none (unanswered), dumbbells up to 10 kg, bands, both, mats only. */
    private val homeEquipments: Map<String, AvailableEquipment?> = linkedMapOf(
        "none" to null,
        "dumbbells" to home(dumbbells = true),
        "bands" to home(bands = true),
        "both" to home(dumbbells = true, bands = true),
        "mats" to home(),
    )

    @Test fun everyDayHasAHomeVariantWithoutMachines() {
        val p = profile(Archetype.UPPER_MUSCLE).tuned(minutes = 60).copy(homeEquipment = home(dumbbells = true, bands = true))
        val plan = buildWith(p, allMachines)
        plan.days.forEach { day ->
            val variant = day.home
            assertWithMessage(day.name).that(variant).isNotNull()
            assertWithMessage(day.name).that(variant!!.warmup.first()).isEqualTo("march_in_place_5min")
            variant.exercises.forEach { pe ->
                assertWithMessage("${day.name} ${pe.exerciseId}").that(byId.getValue(pe.exerciseId).equipment).isNotIn(machineOrCable)
            }
        }
        // The gym day keeps its machines and its machine warm-up.
        assertThat(plan.days[0].exercises.first().exerciseId).isEqualTo("chest_press_machine")
        assertThat(plan.days[0].warmup.first()).isEqualTo("treadmill_walk_5min")
        // Same muscle focus at home: the chest slot takes the band press, the row slot a band pull.
        assertThat(plan.days[0].home!!.exercises.first().exerciseId).isEqualTo("band_chest_press")
        assertThat(plan.days[0].home!!.exercises.map { it.exerciseId }).contains("band_pull_apart")
    }

    @Test fun homeVariantUsesTheHomeEquipmentNotTheGyms() {
        // A gym with dumbbells and a bench, home equipment not answered: the home days are floor only.
        val p = profile(Archetype.GLUTES_BACK).tuned(minutes = 60)
        val plan = build(p)
        assertThat(plan.workingIds()).contains("dumbbell_hip_thrust")
        plan.days.forEach { day ->
            (day.home!!.warmup + day.home!!.exercises.map { it.exerciseId }).forEach { id ->
                assertWithMessage("${day.name} $id").that(PlanRules.isAvailable(byId.getValue(id), null, emptySet(), Place.HOME)).isTrue()
            }
        }
        // Home dumbbells (no bench at home): the home days use them where the template allows.
        val withDumbbells = build(p.copy(homeEquipment = home(dumbbells = true)))
        assertThat(withDumbbells.days.flatMap { it.home!!.exercises }.map { byId.getValue(it.exerciseId).equipment })
            .contains(Equipment.DUMBBELL)
    }

    @Test fun homeMatrixBuildsValidVariants() {
        val injurySets = listOf(emptySet<Injury>()) + Injury.entries.map { setOf(it) }
        val failures = mutableListOf<String>()
        val floorFallbacks = mutableListOf<String>()
        var combinations = 0
        for (archetype in Archetype.entries) for (days in listOf(2, 3)) for (injuries in injurySets) {
            for (minutes in listOf(30, 45, 60)) for (machines in listOf(emptySet(), allMachines)) {
                var gymDays: List<PlanDay>? = null
                for ((homeName, homeEq) in homeEquipments) {
                    combinations++
                    val label = "$archetype days=$days injuries=${injuries.sorted()} min=$minutes machines=${machines.size} home=$homeName"
                    val p = profile(archetype, days, injuries).tuned(minutes = minutes).copy(homeEquipment = homeEq)
                    var gymFallback = false
                    val plan = try {
                        PlanBuilder.buildValid(
                            p, library, templates, id = "p1", now = 42, machineIds = machines,
                            onFallback = { gymFallback = true },
                            onHomeFallback = { floorFallbacks += "$label: $it" },
                        )
                    } catch (e: IllegalStateException) {
                        failures += "$label: ${e.message}"
                        continue
                    }
                    PlanValidator.validate(plan, p, if (gymFallback) emptySet() else machines, library, templates)
                        .forEach { failures += "$label: $it" }
                    val cap = PlanTuning.of(p).age.maxSetsPerDay
                    plan.days.forEach { day ->
                        val variant = day.home
                        if (variant == null) {
                            failures += "$label: ${day.name} has no home variant"
                            return@forEach
                        }
                        if (variant.warmup.firstOrNull() != "march_in_place_5min") failures += "$label: ${day.name} home warm-up ${variant.warmup}"
                        variant.exercises.filter { byId.getValue(it.exerciseId).equipment in machineOrCable }
                            .forEach { failures += "$label: ${day.name} home has ${it.exerciseId}" }
                        // A 30-minute day may be trimmed to 3 exercises, at the gym as at home.
                        val minExercises = if (minutes == 30) MIN_EXERCISES_PER_DAY - 1 else MIN_EXERCISES_PER_DAY
                        if (variant.exercises.size < minExercises) {
                            failures += "$label: ${day.name} home has ${variant.exercises.size} working exercises (min $minExercises)"
                        }
                        val sets = variant.exercises.sumOf { it.sets }
                        if (sets > cap) failures += "$label: ${day.name} home $sets sets > $cap"
                    }
                    // The gym days do not depend on the home equipment.
                    val gym = plan.days.map { it.copy(home = null) }
                    if (gymDays == null) gymDays = gym else if (gym != gymDays) failures += "$label: gym days changed with the home equipment"
                }
            }
        }
        assertThat(combinations).isEqualTo(3 * 2 * 6 * 3 * 2 * 5)
        assertWithMessage(failures.take(40).joinToString("\n")).that(failures).isEmpty()
        assertWithMessage(floorFallbacks.joinToString("\n")).that(floorFallbacks).isEmpty()
    }

    @Test fun aHomeVariantThatBreaksThePriorityRuleIsBalancedBeforeAnyFallback() {
        // A test template where the band curl (5 sets) outweighs the push-up (4 sets): with bands at home the
        // arms would get more weekly sets than the chest (CHEST 12 < ARMS 15). The builder's priority balance
        // drops the optional curl where needed, so the home days need no fallback to the floor.
        fun slot(id: String, sets: Int, reps: String, optional: Boolean = false) = Slot(listOf(id), sets, reps, 60, optional)
        val day = TemplateDay(
            "Full body A",
            "full_body_a",
            listOf(
                slot("incline_push_up", 4, "8-12"),
                slot("band_biceps_curl", 5, "10-12", optional = true),
                slot("dead_bug", 3, "8-10/side"),
                slot("glute_bridge", 2, "8-12"),
            ),
        )
        val file = TemplatesFile(
            templatesVersion = 1,
            templates = listOf(
                Template(
                    archetype = Archetype.UPPER_MUSCLE.name, days = 3,
                    warmupCardio = listOf("bike_5min", "march_in_place_5min"), warmupActivation = listOf("cat_cow", "glute_bridge"),
                    plan = listOf(day, day.copy(name = "Full body B", nameKey = "full_body_b"), day.copy(name = "Full body C", nameKey = "full_body_c")),
                ),
            ),
        )
        val p = profile(Archetype.UPPER_MUSCLE, equipment = equipment(dumbbells = false)).tuned(minutes = 60).copy(homeEquipment = home(bands = true))
        var errors = emptyList<String>()
        val variants = PlanBuilder.homeVariants(p, library, file) { errors = it }
        assertThat(errors).isEmpty()
        // The curl goes from as many days as it takes (here the first) until the chest leads again.
        val sets = variants.flatMap { it.exercises }.groupBy { it.exerciseId }.mapValues { (_, list) -> list.sumOf { it.sets } }
        assertThat(sets.getValue("band_biceps_curl")).isAtMost(sets.getValue("incline_push_up"))
        assertThat(variants.first().exercises.map { it.exerciseId }).doesNotContain("band_biceps_curl")
        val plan = PlanBuilder.build(p, library, file, id = "p1", now = 42, machineIds = emptySet())
        assertThat(plan.days.map { it.home }).isEqualTo(variants)
        assertThat(PlanValidator.validate(plan, p, emptySet(), library, file)).isEmpty()
    }

    @Test fun shorterSessionsKeepEveryDaysPull() {
        // User A: build muscle, chest and shoulders, 3 days, dumbbells, bench; every machine or none.
        val userA = profile(Archetype.UPPER_MUSCLE, days = 3, equipment = equipment(dumbbells = true)).tuned(minutes = 60)
        listOf(emptySet(), allMachines).forEach { machines ->
            val full = buildWith(userA, machines)
            listOf(45, 30).forEach { minutes ->
                val plan = buildWith(userA.copy(sessionMinutes = minutes), machines)
                val label = "machines=${machines.size} min=$minutes"
                plan.days.forEachIndexed { i, day ->
                    if (full.days[i].hasPull()) assertWithMessage("$label ${day.name} ${day.ids()}").that(day.hasPull()).isTrue()
                }
                assertThat(PlanValidator.validate(plan, userA.copy(sessionMinutes = minutes), machines, library, templates)).isEmpty()
                // Sane push/pull: the back gets at least half the sets of the busiest pressing area.
                val back = plan.weeklySets(FocusArea.BACK)
                val press = maxOf(
                    plan.weeklySets(FocusArea.CHEST),
                    plan.weeklySets(FocusArea.SHOULDERS),
                )
                assertWithMessage("$label back=$back press=$press").that(back * 2).isAtLeast(press)
            }
        }
    }
}
