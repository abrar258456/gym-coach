package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.plan.model.PlanTestData.byId
import com.company.gymme.plan.model.PlanTestData.equipment
import com.company.gymme.plan.model.PlanTestData.library
import com.company.gymme.plan.model.PlanTestData.profile
import com.company.gymme.plan.model.PlanTestData.templates
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Profile
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** Plans by stage: template selection, rotations, phases and the finisher. */
class PlanBuilderStageTest {

    private val machineOrCable = setOf(Equipment.MACHINE, Equipment.CABLE)

    private val allMachines: Set<String> by lazy {
        library.filter { PlanRules.isSlotExercise(it) && it.equipment in machineOrCable }.map { it.id }.toSet()
    }

    private fun Profile.tuned(goal: Goal = Goal.BUILD_MUSCLE, age: Int = 30, minutes: Int = 60) =
        copy(goals = setOf(goal), age = age, sessionMinutes = minutes, weightKg = 60.0, heightCm = 165)

    private fun build(profile: Profile, stage: Int, machines: Set<String> = emptySet()) =
        PlanBuilder.build(profile, library, templates, id = "p1", now = 42, machineIds = machines, stage = stage)

    private fun home(dumbbells: Boolean = false, bands: Boolean = false) =
        AvailableEquipment(dumbbellsMaxKg = if (dumbbells) 10 else null, hasMats = true, hasBench = false, hasBands = bands)

    private val homeEquipments: Map<String, AvailableEquipment?> = linkedMapOf(
        "none" to null,
        "dumbbells" to home(dumbbells = true),
        "bands" to home(bands = true),
        "both" to home(dumbbells = true, bands = true),
        "mats" to home(),
    )

    // --- Template selection ---

    private fun selected(archetype: Archetype, days: Int, stage: Int) = templates.select(archetype, days, stage)!!

    @Test fun selectionFollowsTheStageRanges() {
        // GLUTES_BACK 3 days: full body at stage 1, the split from stage 2.
        assertThat(selected(Archetype.GLUTES_BACK, 3, 1).plan.map { it.nameKey }).containsExactly("full_body_a", "full_body_b", "full_body_c").inOrder()
        assertThat(selected(Archetype.GLUTES_BACK, 3, 2).plan.map { it.nameKey })
            .containsExactly("glutes_legs", "upper_core", "glutes_hamstrings").inOrder()
        assertThat(selected(Archetype.GLUTES_BACK, 3, 6).fromStage).isEqualTo(2)
        // UPPER_MUSCLE: 4 days from stage 2, 5 days from stage 4; 3 days stays full body.
        assertThat(selected(Archetype.UPPER_MUSCLE, 4, 2).plan.map { it.nameKey })
            .containsExactly("upper_a", "lower_a", "upper_b", "lower_b").inOrder()
        assertThat(selected(Archetype.UPPER_MUSCLE, 5, 4).plan.map { it.nameKey })
            .containsExactly("upper_a", "lower_a", "upper_b", "lower_b", "upper_pump").inOrder()
        assertThat(selected(Archetype.UPPER_MUSCLE, 3, 5).plan.first().nameKey).isEqualTo("full_body_a")
        assertThat(selected(Archetype.GENERAL, 4, 4).plan.map { it.nameKey }).containsExactly("upper_a", "lower_a", "upper_b", "lower_b").inOrder()
    }

    @Test fun selectionFallsBackWithoutThrowing() {
        // 2 days at stage 4: the stage-1 template for 2 days (no end).
        assertThat(selected(Archetype.GLUTES_BACK, 2, 4).days).isEqualTo(2)
        // Before the split's first stage, a 4- or 5-day profile gets the split with the lowest fromStage.
        assertThat(selected(Archetype.UPPER_MUSCLE, 4, 1).fromStage).isEqualTo(2)
        assertThat(selected(Archetype.UPPER_MUSCLE, 5, 1).fromStage).isEqualTo(4)
        assertThat(selected(Archetype.GLUTES_BACK, 4, 2).fromStage).isEqualTo(4)
        // No 5-day template for her or the general one: the 4-day one, its days repeated.
        val her5 = selected(Archetype.GLUTES_BACK, 5, 4)
        assertThat(her5.days).isEqualTo(4)
        assertThat(her5.daysFor(5).map { it.nameKey })
            .containsExactly("glutes_legs", "upper_core", "glutes_hamstrings", "glute_pump", "glutes_legs").inOrder()
        assertThat(selected(Archetype.GENERAL, 5, 1).days).isEqualTo(4)
    }

    @Test fun aRepeatedDayGetsANumberSoTwoDaysNeverShareAName() {
        val her5 = build(PlanTestData.profile(Archetype.GLUTES_BACK, days = 5), stage = 4)
        assertThat(her5.days.map { it.name }).containsExactly(
            "Glutes and legs", "Upper body and core", "Glutes and hamstrings", "Glute pump and core", "Glutes and legs 2",
        ).inOrder()
        assertThat(build(PlanTestData.profile(Archetype.UPPER_MUSCLE, days = 5), stage = 4).days.map { it.name }.distinct())
            .hasSize(5)
    }

    @Test fun selectionRulesOnASyntheticFile() {
        fun t(days: Int, from: Int, to: Int?) = Template("GENERAL", days, from, to, listOf("bike_5min"), listOf("cat_cow"), emptyList())
        val file = TemplatesFile(1, listOf(t(3, 1, 2), t(3, 4, 5), t(4, 3, null)))
        // In a range.
        assertThat(file.select(Archetype.GENERAL, 3, 2)).isEqualTo(t(3, 1, 2))
        assertThat(file.select(Archetype.GENERAL, 3, 5)).isEqualTo(t(3, 4, 5))
        // A gap (stage 3): the highest fromStage at or below the stage.
        assertThat(file.select(Archetype.GENERAL, 3, 3)).isEqualTo(t(3, 1, 2))
        // Past every range: the highest fromStage.
        assertThat(file.select(Archetype.GENERAL, 3, 9)).isEqualTo(t(3, 4, 5))
        // Below every fromStage: the lowest one.
        assertThat(file.select(Archetype.GENERAL, 4, 1)).isEqualTo(t(4, 3, null))
        // Fewer days than any template: the fewest days; more: the most days below.
        assertThat(file.select(Archetype.GENERAL, 2, 1)).isEqualTo(t(3, 1, 2))
        assertThat(file.select(Archetype.GENERAL, 5, 3)).isEqualTo(t(4, 3, null))
        assertThat(file.select(Archetype.UPPER_MUSCLE, 3, 1)).isNull()
    }

    // --- Rotations ---

    @Test fun rotationIndexFollowsTheStage() {
        val slot = Slot(listOf("a"), 3, "8-12", 60, rotations = listOf(listOf("b"), listOf("c")))
        assertThat((1..8).map { slot.candidatesAt(it).single() }).containsExactly("a", "a", "b", "b", "c", "c", "a", "a").inOrder()
        val one = slot.copy(rotations = listOf(listOf("b")))
        assertThat((1..6).map { one.candidatesAt(it).single() }).containsExactly("a", "a", "b", "b", "a", "a").inOrder()
        assertThat(slot.copy(rotations = emptyList()).candidatesAt(3)).containsExactly("a")
        // A main slot never rotates.
        assertThat(slot.copy(main = true).candidatesAt(3)).containsExactly("a")
    }

    @Test fun rotationChangesAnAccessoryAndFallsBackToTheBaseList() {
        // UPPER_MUSCLE full body A's row slot: seated_row_machine at stages 1–2, seated_cable_row at 3–4.
        val p = profile(Archetype.UPPER_MUSCLE).tuned()
        val machines = setOf("seated_row_machine", "seated_cable_row")
        assertThat(build(p, 1, machines).days[0].exercises.map { it.exerciseId }).contains("seated_row_machine")
        assertThat(build(p, 3, machines).days[0].exercises.map { it.exerciseId }).contains("seated_cable_row")
        assertThat(build(p, 5, machines).days[0].exercises.map { it.exerciseId }).contains("seated_row_machine")
        // A rotation whose candidates do not fit falls back to the base list.
        val file = TemplatesFile(
            1,
            listOf(
                templates.select(Archetype.UPPER_MUSCLE, 3, 1)!!.let { t ->
                    t.copy(plan = t.plan.map { d -> d.copy(slots = d.slots.map { s -> if (s.main) s else s.copy(rotations = listOf(listOf("leg_extension"))) }) })
                },
            ),
        )
        val base = PlanBuilder.build(p, library, file, id = "p1", now = 42, machineIds = emptySet(), stage = 1)
        val rotated = PlanBuilder.build(p, library, file, id = "p1", now = 42, machineIds = emptySet(), stage = 3)
        // Main reps and sets change with the phase; the picks are the same.
        assertThat(rotated.days.map { d -> d.exercises.map { it.exerciseId } }).isEqualTo(base.days.map { d -> d.exercises.map { it.exerciseId } })
    }

    @Test fun mainSlotsNeverRotate() {
        templates.templates.flatMap { it.plan }.flatMap { it.slots }.filter { it.main }.forEach { slot ->
            assertWithMessage("${slot.candidates}").that(slot.rotations).isEmpty()
        }
    }

    // --- Phases ---

    /** The main item of each gym day: the first pick of the day's main slot. */
    private fun mainItems(plan: Plan, profile: Profile): List<PlanExercise> {
        val days = PlanBuilder.templateDays(profile, templates, plan.stage)
        return plan.days.mapIndexed { i, day ->
            val main = days[i].slots.first { it.main }
            day.exercises.first { it.exerciseId in main.candidates }
        }
    }

    @Test fun mainLiftFollowsThePhaseTable() {
        val muscle = profile(Archetype.UPPER_MUSCLE).tuned(goal = Goal.BUILD_MUSCLE)
        val lean = profile(Archetype.UPPER_MUSCLE).tuned(goal = Goal.TONE)
        // Stage → (reps, sets, rest) for goal MUSCLE (main rest 90, template sets 4 on the chest slot).
        mapOf(1 to Triple("8-12", 4, 90), 2 to Triple("8-12", 4, 90), 3 to Triple("8-10", 4, 120), 4 to Triple("10-12", 4, 90), 5 to Triple("8-10", 4, 120))
            .forEach { (stage, expected) ->
                val main = mainItems(build(muscle, stage), muscle).first()
                assertWithMessage("stage $stage").that(Triple(main.reps, main.sets, main.restSec)).isEqualTo(expected)
            }
        mapOf(1 to "10-15", 2 to "10-15", 3 to "10-12", 4 to "12-15").forEach { (stage, reps) ->
            assertWithMessage("lean stage $stage").that(mainItems(build(lean, stage), lean).first().reps).isEqualTo(reps)
        }
        // LEAN keeps its 75 s rest in the first two phases.
        assertThat(mainItems(build(lean, 2), lean).first().restSec).isEqualTo(75)
    }

    @Test fun mainSetsAreTheTemplatesAtStageOneThenFour() {
        // GENERAL 2 days, day B: the hip thrust main slot has 3 sets in the template, 4 from stage 2.
        val general = profile(Archetype.GENERAL, days = 2).tuned()
        assertThat(mainItems(build(general, 1), general)[1].sets).isEqualTo(3)
        assertThat(mainItems(build(general, 2), general)[1].sets).isEqualTo(4)
    }

    @Test fun fromFiftyTheMainLiftNeverGoesUnderTenReps() {
        listOf(55, 70).forEach { age ->
            val p = profile(Archetype.UPPER_MUSCLE).tuned(age = age)
            val extra = PlanTuning.of(p).age.extraRestSec
            (1..4).forEach { stage ->
                val main = mainItems(build(p, stage), p).first()
                assertWithMessage("age $age stage $stage").that(main.reps).isEqualTo("10-12")
            }
            assertThat(mainItems(build(p, 3), p).first().restSec).isEqualTo(120 + extra)
            assertThat(mainItems(build(p, 4), p).first().restSec).isEqualTo(90 + extra)
        }
    }

    @Test fun accessoriesKeepTodaysTuning() {
        val p = profile(Archetype.UPPER_MUSCLE).tuned()
        val stage1 = build(p, 1).days[0].exercises.drop(1)
        val stage3 = build(p, 3).days[0].exercises.drop(1)
        assertThat(stage3.map { it.reps to it.restSec }).isEqualTo(stage1.map { it.reps to it.restSec })
    }

    @Test fun planCarriesItsStageAndDayNames() {
        val p = profile(Archetype.UPPER_MUSCLE, days = 4).tuned()
        val plan = build(p, 2)
        assertThat(plan.stage).isEqualTo(2)
        assertThat(plan.days.map { it.name }).containsExactly("Upper A", "Lower A", "Upper B", "Lower B").inOrder()
        // A 4-day profile at stage 1 gets the split with the lowest fromStage.
        assertThat(build(p, 1).days.map { it.name }).containsExactly("Upper A", "Lower A", "Upper B", "Lower B").inOrder()
    }

    // --- Finisher ---

    @Test fun finisherOnlyForFatLossAtTheGym() {
        val fatLoss = profile(Archetype.UPPER_MUSCLE).tuned(goal = Goal.LOSE_FAT)
        val stage1 = build(fatLoss, 1)
        stage1.days.forEach { assertThat(it.finisher).isEqualTo(PlanExercise("incline_treadmill_walk", 1, "15min", 0)) }
        build(fatLoss, 2).days.forEach { assertThat(it.finisher!!.reps).isEqualTo("20min") }
        // From 65: 15 minutes at every stage.
        build(fatLoss.copy(age = 70), 4).days.forEach { assertThat(it.finisher!!.reps).isEqualTo("15min") }
        // Other goals: none. Knee pain: none.
        build(profile(Archetype.UPPER_MUSCLE).tuned(goal = Goal.BUILD_MUSCLE), 2).days.forEach { assertThat(it.finisher).isNull() }
        build(fatLoss.copy(injuries = setOf(Injury.KNEE_PAIN)), 2).days.forEach { assertThat(it.finisher).isNull() }
        // Several goals including fat loss.
        val both = fatLoss.copy(goals = setOf(Goal.BUILD_MUSCLE, Goal.LOSE_FAT))
        build(both, 2).days.forEach { assertThat(it.finisher).isNotNull() }
    }

    @Test fun finisherIsNotCountedInTheSessionLength() {
        val p = profile(Archetype.UPPER_MUSCLE).tuned(minutes = 30)
        val withWalk = build(p.copy(goals = setOf(Goal.LOSE_FAT)), 2)
        val without = build(p.copy(goals = setOf(Goal.TONE)), 2)
        assertThat(withWalk.days.map { it.copy(finisher = null) }).isEqualTo(without.days)
        withWalk.days.forEach { assertThat(PlanEstimate.finisherMinutes(it)).isEqualTo(20) }
    }

    @Test fun bodyWeightMainFallbacksKeepTheSlotTuning() {
        // No dumbbells, no bench, no machines: Upper A's chest main slot falls back to the incline push-up, which
        // keeps the slot's sets, reps and rest at every stage (phase tuning is for loaded lifts only).
        val p = profile(Archetype.UPPER_MUSCLE, days = 4, equipment = equipment(dumbbells = false, bench = false)).tuned()
        val stage2 = build(p, 2).days[0].exercises.first()
        val stage3 = build(p, 3).days[0].exercises.first()
        assertThat(stage2.exerciseId).isEqualTo("incline_push_up")
        assertThat(stage3).isEqualTo(stage2)
        assertThat(stage3).isEqualTo(PlanExercise("incline_push_up", 4, "8-12", 90))
        // With the machine confirmed the main lift takes the STRENGTH phase at stage 3.
        assertThat(build(p, 3, setOf("chest_press_machine")).days[0].exercises.first())
            .isEqualTo(PlanExercise("chest_press_machine", 4, "8-10", 120))
    }

    // --- Split templates with confirmed machines (review fix: no silent fallback) ---

    /** The MACHINE/CABLE candidates of [t] (base lists and rotations). */
    private fun machinesOf(t: Template): List<String> = t.plan.flatMap { d -> d.slots.flatMap { it.candidates + it.rotations.flatten() } }
        .distinct().filter { byId.getValue(it).equipment in machineOrCable }.sorted()

    /**
     * The only profiles whose confirmed machines may make the plan fall back to no machines (a valid plan: the
     * areas those machines made "usable" are then exempt again). Each is a case the priority rule cannot meet
     * with the machines, not a template gap:
     * 1. Him with shoulder pain and a rear delt fly or face pull: every other shoulder move is ruled out, and
     *    these two train the back as much as the shoulders, so the shoulders can never out-set the back.
     * 2. Him without dumbbells (and so without lateral raises) when his shoulder machines are only those two or
     *    the incline chest press: each sits in one slot a week (or once per upper day), far behind the legs.
     * 3. Him with wrist pain and no dumbbells: push-ups are ruled out, so the confirmed chest or shoulder
     *    machines are the only priority moves, once per day, while each day still needs 9 sets.
     * 4. Her with all five injuries, dumbbells and no bench: curls are the only dumbbell moves left, so the
     *    per-day dumbbell rule turns a machine row into a curl and the back falls behind the legs and arms.
     */
    private fun machineFallbackAllowed(
        archetype: Archetype,
        injuries: Set<Injury>,
        dumbbells: Boolean,
        machines: Set<String>,
        bench: Boolean = true,
    ): Boolean {
        if (archetype == Archetype.GLUTES_BACK) return injuries == Injury.entries.toSet() && dumbbells && !bench
        if (archetype != Archetype.UPPER_MUSCLE) return false
        val pairedWithBack = setOf("rear_delt_fly_machine", "face_pull")
        val shoulderOnly = setOf("shoulder_press_machine", "cable_lateral_raise")
        return (Injury.SHOULDER_PAIN in injuries && machines.any { it in pairedWithBack }) ||
            (!dumbbells && machines.none { it in shoulderOnly } && machines.any { it in pairedWithBack + "incline_chest_press_machine" }) ||
            (Injury.WRIST_PAIN in injuries && !dumbbells)
    }

    @Test fun splitTemplatesWithConfirmedMachinesNeverFallBack() {
        val injurySets = listOf(emptySet<Injury>()) + Injury.entries.map { setOf(it) }
        val failures = mutableListOf<String>()
        var combinations = 0
        for (t in templates.templates.filter { it.fromStage >= 2 }) {
            val archetype = Archetype.valueOf(t.archetype)
            val own = machinesOf(t)
            // Every machine, each one alone, and three partial sets (alternate ones, first half, second half).
            val machineSets = listOf(own.toSet()) + own.map { setOf(it) } + listOf(
                own.filterIndexed { i, _ -> i % 2 == 0 }.toSet(),
                own.take(own.size / 2).toSet(),
                own.drop(own.size / 2).toSet(),
            )
            for (stage in t.fromStage..6) for (machines in machineSets) for (injuries in injurySets) {
                for (dumbbells in listOf(true, false)) for (minutes in listOf(30, 60)) {
                    combinations++
                    val age = listOf(30, 55, 70)[combinations % 3]
                    val label = "$archetype days=${t.days} stage=$stage machines=${machines.sorted()} injuries=${injuries.sorted()} " +
                        "dumbbells=$dumbbells min=$minutes age=$age"
                    val p = profile(archetype, t.days, injuries, equipment(dumbbells)).tuned(age = age, minutes = minutes)
                    var fallback: List<String>? = null
                    val plan = try {
                        PlanBuilder.buildValid(p, library, templates, id = "p1", now = 42, machineIds = machines, stage = stage) { fallback = it }
                    } catch (e: IllegalStateException) {
                        failures += "$label: ${e.message}"
                        continue
                    }
                    val fellBack = fallback != null
                    if (fellBack && !machineFallbackAllowed(archetype, injuries, dumbbells, machines)) failures += "$label: fell back: $fallback"
                    PlanValidator.validate(plan, p, if (fellBack) emptySet() else machines, library, templates).forEach { failures += "$label: $it" }
                }
            }
        }
        assertThat(combinations).isGreaterThan(10_000)
        assertWithMessage("${failures.size} failures\n" + failures.take(60).joinToString("\n")).that(failures).isEmpty()
    }

    // --- Matrix ---

    @Test fun stageMatrixBuildsValidPlans() {
        val injurySets = listOf(emptySet<Injury>()) + Injury.entries.map { setOf(it) } + listOf(Injury.entries.toSet())
        val failures = mutableListOf<String>()
        val floorFallbacks = mutableListOf<String>()
        val gymFallbacks = mutableListOf<String>()
        var combinations = 0
        for (archetype in Archetype.entries) for (stage in 1..6) for (days in 2..5) for (injuries in injurySets) {
            for (minutes in listOf(30, 60)) for (machines in listOf(emptySet(), allMachines)) for ((homeName, homeEq) in homeEquipments) {
                combinations++
                // The other inputs vary along the loop so every value meets every archetype, stage and day count.
                val dumbbells = combinations % 3 != 0
                val bench = combinations % 4 != 1
                val goal = listOf(Goal.BUILD_MUSCLE, Goal.LOSE_FAT, Goal.TONE)[combinations % 3]
                val age = listOf(30, 55, 70)[(combinations / 3) % 3]
                val label = "$archetype stage=$stage days=$days injuries=${injuries.sorted()} min=$minutes machines=${machines.size} " +
                    "home=$homeName dumbbells=$dumbbells bench=$bench $goal age=$age"
                val p = profile(archetype, days, injuries, equipment(dumbbells, bench)).tuned(goal, age, minutes).copy(homeEquipment = homeEq)
                var gymFallback = false
                val plan = try {
                    PlanBuilder.buildValid(
                        p, library, templates, id = "p1", now = 42, machineIds = machines, stage = stage,
                        onHomeFallback = { errors ->
                            // Two known corners fall back to the floor at home (a valid, safe plan): all five
                            // injuries for her (no dumbbell move suits but curls), and wrist pain with bands but
                            // no dumbbells for him (the band press alone cannot give the chest the most sets).
                            val known = (archetype == Archetype.GLUTES_BACK && injuries == Injury.entries.toSet()) ||
                                (archetype == Archetype.UPPER_MUSCLE && Injury.WRIST_PAIN in injuries && homeEq?.hasBands == true)
                            if (!known) floorFallbacks += "$label: $errors"
                        },
                        onFallback = { errors ->
                            gymFallback = true
                            if (!machineFallbackAllowed(archetype, injuries, dumbbells, machines, bench)) gymFallbacks += "$label: $errors"
                        },
                    )
                } catch (e: IllegalStateException) {
                    failures += "$label: ${e.message}"
                    continue
                }
                PlanValidator.validate(plan, p, if (gymFallback) emptySet() else machines, library, templates)
                    .forEach { failures += "$label: $it" }
                if (plan.stage != stage) failures += "$label: stage ${plan.stage}"
                if (plan.days.size != days) failures += "$label: ${plan.days.size} days"
                val cap = PlanTuning.of(p).age.maxSetsPerDay
                val templateDays = PlanBuilder.templateDays(p, templates, stage)
                plan.days.forEachIndexed { i, day ->
                    val home = day.home
                    if (home == null) {
                        failures += "$label: ${day.name} has no home variant"
                    } else {
                        home.exercises.filter { byId.getValue(it.exerciseId).equipment in machineOrCable }
                            .forEach { failures += "$label: ${day.name} home has ${it.exerciseId}" }
                        if (home.exercises.sumOf { it.sets } > cap) failures += "$label: ${day.name} home over $cap sets"
                        if (home.exercises.size < 3) failures += "$label: ${day.name} home has ${home.exercises.size} exercises"
                    }
                    if (day.exercises.size < 3) failures += "$label: ${day.name} has ${day.exercises.size} exercises"
                    if (PlanEstimate.setCount(day) > cap) failures += "$label: ${day.name} ${PlanEstimate.setCount(day)} sets > $cap"
                    // A main lift is never lost while one of its candidates suits.
                    val main = templateDays[i].slots.first { it.main }
                    val mainPick = day.exercises.firstOrNull { it.exerciseId in main.candidates }
                    val used = if (gymFallback) emptySet() else machines
                    if (mainPick == null && main.candidates.any { id -> PlanRules.suits(byId.getValue(id), p, used) }) {
                        failures += "$label: ${day.name} lost its main lift"
                    }
                    // The finisher: only for fat loss, never with knee pain.
                    val expectFinisher = goal == Goal.LOSE_FAT && Injury.KNEE_PAIN !in injuries
                    if ((day.finisher != null) != expectFinisher) failures += "$label: ${day.name} finisher ${day.finisher}"
                }
            }
        }
        assertThat(combinations).isEqualTo(3 * 6 * 4 * 7 * 2 * 2 * 5)
        assertWithMessage("${failures.size} failures\n" + failures.take(60).joinToString("\n")).that(failures).isEmpty()
        assertWithMessage(floorFallbacks.take(20).joinToString("\n")).that(floorFallbacks).isEmpty()
        // Every confirmed machine is used: the plan never falls back to no machines.
        assertWithMessage("${gymFallbacks.size} machine fallbacks\n" + gymFallbacks.take(40).joinToString("\n")).that(gymFallbacks).isEmpty()
    }
}
