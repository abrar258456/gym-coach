package com.company.gymme.plan.model

import com.company.gymme.plan.model.PlanTestData.equipment
import com.company.gymme.plan.model.PlanTestData.library
import com.company.gymme.plan.model.PlanTestData.profile
import com.company.gymme.plan.model.PlanTestData.templates
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Profile
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlanValidatorTest {

    private fun ex(id: String, sets: Int, reps: String, restSec: Int = 60) = PlanExercise(id, sets, reps, restSec)

    /** 16 working sets: GLUTES 7, BACK 4, CORE 3, ARMS 2 per day; 2 MAT and 3 DUMBBELL exercises. */
    private val glutesBackDay = PlanDay(
        name = "Full body A",
        warmup = listOf("bike_5min", "cat_cow", "glute_bridge"),
        exercises = listOf(
            ex("dumbbell_hip_thrust", 4, "8-12", 90),
            ex("one_arm_dumbbell_row", 4, "8-12/side", 90),
            ex("dead_bug", 3, "8-10/side", 45),
            ex("clamshell", 3, "12-15/side", 45),
            ex("dumbbell_curl", 2, "10-12"),
        ),
    )

    private fun plan(vararg days: PlanDay, archetype: Archetype = Archetype.GLUTES_BACK) = Plan(
        id = "p1", uid = "u1", blockNumber = 1, startDate = null, endDate = null, status = PlanStatus.PROPOSED,
        source = PlanSource.TEMPLATE, archetype = archetype, inputsSignature = "", days = days.toList(),
        coachNote = null, coachNoteKey = archetype.name, createdAt = 1, updatedAt = 1,
    )

    private fun threeDays(day: PlanDay, archetype: Archetype = Archetype.GLUTES_BACK) =
        plan(day, day.copy(name = "Full body B"), day.copy(name = "Full body C"), archetype = archetype)

    private fun validate(plan: Plan, profile: Profile = profile()) =
        PlanValidator.validate(plan, profile, emptySet(), library, templates)

    private fun PlanDay.replace(id: String, with: PlanExercise) =
        copy(exercises = exercises.map { if (it.exerciseId == id) with else it })

    private operator fun PlanDay.plus(e: PlanExercise) = copy(exercises = exercises + e)

    @Test fun restOutsideRangeIsRejected() {
        val day = glutesBackDay.replace("dead_bug", ex("dead_bug", 3, "8-10/side", 10))
        assertThat(validate(threeDays(day))).contains("day 1: dead_bug rest 10s (15-300)")
        val long = glutesBackDay.replace("dead_bug", ex("dead_bug", 3, "8-10/side", 301))
        assertThat(validate(threeDays(long))).contains("day 1: dead_bug rest 301s (15-300)")
    }

    @Test fun avoidIdsLeaveAnAreaOutOfThePriorityRule() {
        val day = glutesBackDay.replace("dead_bug", ex("glute_bridge", 3, "8-12", 45))
        val aiPlan = threeDays(day).copy(source = PlanSource.AI)
        val coreIds = library.filter { !it.warmupOnly && it.primaryMuscles.any { m -> m.focusArea == com.company.gymme.profile.model.FocusArea.CORE } }
            .map { it.id }.toSet()
        val without = PlanValidator.validate(aiPlan, profile(), emptySet(), library, templates)
        assertThat(without.any { it.startsWith("weekly sets: CORE") }).isTrue()
        val with = PlanValidator.validate(aiPlan, profile(), emptySet(), library, templates, coreIds)
        assertThat(with.any { it.startsWith("weekly sets: CORE") }).isFalse()
    }

    @Test fun validPlanHasNoErrors() {
        assertThat(validate(threeDays(glutesBackDay))).isEmpty()
    }

    @Test fun unknownExerciseId() {
        val day = glutesBackDay.replace("dumbbell_curl", ex("flying_kick", 2, "10-12"))
        assertThat(validate(threeDays(day))).contains("day 1: unknown exercise flying_kick")
    }

    @Test fun unknownWarmupId() {
        val day = glutesBackDay.copy(warmup = listOf("rowing_5min", "cat_cow", "glute_bridge"))
        assertThat(validate(threeDays(day))).contains("day 1: unknown warm-up exercise rowing_5min")
    }

    @Test fun warmupMustBeCardioOrFloorWork() {
        val day = glutesBackDay.copy(warmup = listOf("bike_5min", "dumbbell_lateral_raise"))
        assertThat(validate(threeDays(day)))
            .contains("day 1: warm-up dumbbell_lateral_raise must be warm-up cardio or MAT/BODYWEIGHT")
    }

    @Test fun warmupIsOneCardioThenTwoActivationMoves() {
        val structure = "day 1: warm-up must be 1 warm-up cardio then 2 activation moves"
        val twoCardio = glutesBackDay.copy(warmup = listOf("bike_5min", "treadmill_walk_5min", "cat_cow"))
        assertThat(validate(threeDays(twoCardio))).contains(structure)
        val oneActivation = glutesBackDay.copy(warmup = listOf("bike_5min", "cat_cow"))
        assertThat(validate(threeDays(oneActivation))).contains(structure)
        val threeActivation = glutesBackDay.copy(warmup = listOf("bike_5min", "cat_cow", "glute_bridge", "dead_bug"))
        assertThat(validate(threeDays(threeActivation))).contains(structure)
        val cardioLast = glutesBackDay.copy(warmup = listOf("cat_cow", "glute_bridge", "bike_5min"))
        assertThat(validate(threeDays(cardioLast))).contains(structure)
        val noCardio = glutesBackDay.copy(warmup = listOf("cat_cow", "glute_bridge", "dead_bug"))
        assertThat(validate(threeDays(noCardio))).contains(structure)
    }

    @Test fun warmupActivationMovesAreDistinct() {
        val day = glutesBackDay.copy(warmup = listOf("bike_5min", "glute_bridge", "glute_bridge"))
        assertThat(validate(threeDays(day))).containsExactly(
            "day 1: warm-up repeats glute_bridge", "day 2: warm-up repeats glute_bridge", "day 3: warm-up repeats glute_bridge",
        )
    }

    @Test fun workingExerciseIsNeverWarmupOnly() {
        val day = glutesBackDay.replace("dumbbell_curl", ex("bike_5min", 1, "5min"))
        assertThat(validate(threeDays(day))).contains("day 1: bike_5min is warm-up only")
    }

    @Test fun workingExerciseIsNeverTheFinisher() {
        val day = glutesBackDay.replace("dumbbell_curl", ex("incline_treadmill_walk", 1, "20-30s"))
        assertThat(validate(threeDays(day))).contains("day 1: incline_treadmill_walk is finisher only")
    }

    // --- Finisher ---

    private val walk = ex("incline_treadmill_walk", 1, "15min", 0)
    private val fatLoss = profile().copy(goals = setOf(Goal.LOSE_FAT))

    @Test fun aFinisherWalkForFatLossIsValid() {
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = walk)), fatLoss)).isEmpty()
        val twenty = threeDays(glutesBackDay.copy(finisher = walk.copy(reps = "20min"))).copy(stage = 2)
        assertThat(validate(twenty, fatLoss)).isEmpty()
    }

    @Test fun finisherNeedsTheFatLossGoal() {
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = walk))))
            .contains("day 1: finisher without the LOSE_FAT goal")
    }

    @Test fun finisherMinutesFollowTheStageAndAge() {
        // 15 at stage 1, 20 from stage 2, 15 again from 65.
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = walk.copy(reps = "20min"))), fatLoss))
            .contains("day 1: finisher incline_treadmill_walk \"20min\" (15min)")
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = walk)).copy(stage = 2), fatLoss))
            .contains("day 1: finisher incline_treadmill_walk \"15min\" (20min)")
        // From 65 (the day's sets go over that age's cap here, but the finisher itself is fine).
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = walk)).copy(stage = 2), fatLoss.copy(age = 70)).filter { "finisher" in it })
            .isEmpty()
    }

    @Test fun finisherIsTheWalkForFifteenOrTwentyMinutes() {
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = walk.copy(reps = "30min"))), fatLoss))
            .contains("day 1: finisher incline_treadmill_walk \"30min\" (15min)")
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = walk.copy(reps = "20-30s"))), fatLoss))
            .contains("day 1: finisher incline_treadmill_walk \"20-30s\" (15min)")
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = walk.copy(sets = 2))), fatLoss))
            .contains("day 1: finisher incline_treadmill_walk has 2 sets (1)")
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = ex("bike_5min", 1, "15min", 0))), fatLoss))
            .contains("day 1: finisher bike_5min is not the finisher walk")
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = ex("ghost_walk", 1, "15min", 0))), fatLoss))
            .contains("day 1: unknown finisher ghost_walk")
    }

    @Test fun finisherFollowsTheInjuries() {
        val knee = fatLoss.copy(injuries = setOf(Injury.KNEE_PAIN))
        assertThat(validate(threeDays(glutesBackDay.copy(finisher = walk)), knee))
            .contains("day 1: incline_treadmill_walk is unsafe with KNEE_PAIN")
    }

    // --- 4 and 5 days ---

    @Test fun fourAndFiveDayPlansUseThePerDayAndWeeklyRules() {
        val four = profile(days = 4)
        val week = listOf(glutesBackDay, glutesBackDay.copy(name = "Full body B"), glutesBackDay.copy(name = "Full body C"))
        assertThat(validate(plan(*(week + glutesBackDay).toTypedArray()).copy(stage = 4), four)).isEmpty()
        val tooMany = glutesBackDay + ex("glute_bridge", 5, "8-12") + ex("bird_dog", 2, "8-10/side")
        assertThat(validate(plan(*(week + tooMany).toTypedArray()).copy(stage = 4), four)).contains("day 4: 23 working sets (max 20)")
        assertThat(validate(plan(*(week + glutesBackDay).toTypedArray()), profile(days = 5)))
            .contains("plan has 4 days, profile has 5 training days")
    }

    @Test fun dayCountMatchesTrainingDays() {
        assertThat(validate(plan(glutesBackDay, glutesBackDay.copy(name = "Full body B"))))
            .contains("plan has 2 days, profile has 3 training days")
    }

    @Test fun tooManyWorkingSets() {
        val day = glutesBackDay + ex("glute_bridge", 5, "8-12") + ex("bird_dog", 2, "8-10/side")
        assertThat(validate(threeDays(day))).contains("day 1: 23 working sets (max 20)")
    }

    @Test fun maxSetsPerDayFollowsTheAgeBand() {
        // 16 sets a day: fine at 55 (cap 16), too many at 70 (cap 14), for template and AI plans alike.
        listOf(PlanSource.TEMPLATE, PlanSource.AI).forEach { source ->
            val plan = threeDays(glutesBackDay).copy(source = source)
            assertThat(validate(plan, profile().copy(age = 55)).filter { "working sets" in it }).isEmpty()
            assertThat(validate(plan, profile().copy(age = 70))).contains("day 1: 16 working sets (max 14)")
        }
    }

    @Test fun tooFewWorkingSets() {
        val day = glutesBackDay.copy(exercises = glutesBackDay.exercises.take(2))
        assertThat(validate(threeDays(day))).contains("day 1: 8 working sets (min 9)")
    }

    @Test fun setsPerExerciseOneToFive() {
        val six = glutesBackDay.replace("dumbbell_hip_thrust", ex("dumbbell_hip_thrust", 6, "8-12"))
        assertThat(validate(threeDays(six))).contains("day 1: dumbbell_hip_thrust has 6 sets (1-5)")
        val zero = glutesBackDay.replace("dumbbell_curl", ex("dumbbell_curl", 0, "10-12"))
        assertThat(validate(threeDays(zero))).contains("day 1: dumbbell_curl has 0 sets (1-5)")
    }

    @Test fun repsTokenMustFitTheMeasure() {
        val wrongMeasure = glutesBackDay.replace("dead_bug", ex("dead_bug", 3, "8-10"))
        assertThat(validate(threeDays(wrongMeasure))).contains("day 1: dead_bug reps \"8-10\" do not fit REPS_PER_SIDE")
        val malformed = glutesBackDay.replace("dumbbell_curl", ex("dumbbell_curl", 2, "ten"))
        assertThat(validate(threeDays(malformed))).contains("day 1: dumbbell_curl reps \"ten\" do not fit REPS")
    }

    @Test fun injuryConflict() {
        val kneeProfile = profile(injuries = setOf(Injury.KNEE_PAIN))
        val day = glutesBackDay.replace("dumbbell_curl", ex("goblet_squat", 2, "8-12"))
        assertThat(validate(threeDays(day), kneeProfile)).contains("day 1: goblet_squat is unsafe with KNEE_PAIN")
        // The warm-up follows the same rule (cat_cow is avoided with wrist pain).
        assertThat(validate(threeDays(glutesBackDay), profile(injuries = setOf(Injury.WRIST_PAIN))))
            .contains("day 1: cat_cow is unsafe with WRIST_PAIN")
    }

    @Test fun missingEquipment() {
        val noBench = validate(threeDays(glutesBackDay), profile(equipment = equipment(bench = false)))
        assertThat(noBench).contains("day 1: dumbbell_hip_thrust needs equipment the gym lacks")
        assertThat(noBench).contains("day 1: one_arm_dumbbell_row needs equipment the gym lacks")
        val noDumbbells = validate(threeDays(glutesBackDay), profile(equipment = equipment(dumbbells = false)))
        assertThat(noDumbbells).contains("day 1: dumbbell_curl needs equipment the gym lacks")
        val machine = glutesBackDay.replace("dumbbell_curl", ex("leg_press", 2, "8-12"))
        assertThat(validate(threeDays(machine))).contains("day 1: leg_press needs equipment the gym lacks")
    }

    @Test fun glutesBackNeedsTwoMatExercises() {
        val day = glutesBackDay.replace("clamshell", ex("dumbbell_lateral_raise", 3, "10-12"))
        assertThat(validate(threeDays(day))).contains("day 1: 1 MAT exercises (min 2)")
    }

    @Test fun glutesBackNeedsADumbbellExerciseWhenDumbbellsExist() {
        val floorOnly = PlanDay(
            name = "Full body A",
            warmup = listOf("bike_5min", "cat_cow", "glute_bridge"),
            exercises = listOf(
                ex("glute_bridge", 4, "8-12"), ex("bird_dog", 4, "8-12/side"), ex("dead_bug", 3, "8-10/side"),
                ex("clamshell", 3, "12-15/side"), ex("reverse_lunge", 2, "8-10/side"),
            ),
        )
        // reverse_lunge is tagged DUMBBELL, so swap it for another floor move to drop every dumbbell exercise.
        val noDumbbell = floorOnly.replace("reverse_lunge", ex("fire_hydrant", 2, "12-15/side"))
        assertThat(validate(threeDays(noDumbbell))).contains("day 1: no DUMBBELL exercise")
        assertThat(validate(threeDays(noDumbbell), profile(equipment = equipment(dumbbells = false)))).isEmpty()
    }

    @Test fun glutesBackAtMostHalfMachineOrCable() {
        val day = glutesBackDay.copy(
            exercises = listOf(
                ex("leg_press", 3, "8-12"), ex("seated_cable_row", 3, "8-12"), ex("hip_abduction_machine", 3, "8-12"),
                ex("dead_bug", 3, "8-10/side"), ex("clamshell", 3, "12-15/side"),
            ),
        )
        assertThat(validate(threeDays(day))).contains("day 1: 3 of 5 exercises on MACHINE/CABLE (max half)")
    }

    private val upperDay = PlanDay(
        name = "Full body A",
        warmup = listOf("treadmill_walk_5min", "cat_cow", "bodyweight_squat"),
        exercises = listOf(
            ex("dumbbell_bench_press", 4, "8-12", 90),
            ex("seated_dumbbell_shoulder_press", 3, "8-12", 90),
            ex("reverse_lunge", 3, "8-10/side", 90),
            ex("dead_bug", 3, "8-10/side", 45),
        ),
    )

    @Test fun upperMusclePassingPlan() {
        assertThat(validate(threeDays(upperDay, Archetype.UPPER_MUSCLE), profile(Archetype.UPPER_MUSCLE))).isEmpty()
    }

    @Test fun upperMuscleNeedsADumbbellExerciseWhenDumbbellsExist() {
        val day = upperDay.copy(
            exercises = listOf(
                ex("incline_push_up", 4, "8-12"), ex("glute_bridge", 3, "8-12"), ex("dead_bug", 3, "8-10/side"),
            ),
        )
        val upper = profile(Archetype.UPPER_MUSCLE)
        assertThat(validate(threeDays(day, Archetype.UPPER_MUSCLE), upper)).contains("day 1: no DUMBBELL exercise")
        val noDumbbells = profile(Archetype.UPPER_MUSCLE, equipment = equipment(dumbbells = false))
        assertThat(validate(threeDays(day, Archetype.UPPER_MUSCLE), noDumbbells)).isEmpty()
    }

    @Test fun upperMuscleNeedsAFloorCoreExercise() {
        val day = upperDay.replace("dead_bug", ex("clamshell", 3, "12-15/side"))
        assertThat(validate(threeDays(day, Archetype.UPPER_MUSCLE), profile(Archetype.UPPER_MUSCLE)))
            .contains("day 1: no MAT/BODYWEIGHT core exercise")
    }

    @Test fun generalNeedsAFloorCoreExercise() {
        val day = upperDay.replace("dead_bug", ex("clamshell", 3, "12-15/side"))
        assertThat(validate(threeDays(day, Archetype.GENERAL), profile(Archetype.GENERAL)))
            .contains("day 1: no MAT/BODYWEIGHT core exercise")
        assertThat(validate(threeDays(upperDay, Archetype.GENERAL), profile(Archetype.GENERAL))).isEmpty()
    }

    @Test fun priorityAreasGetTheMostWeeklySets() {
        // LEGS 10 per day from the lunge and the squat beats SHOULDERS 3.
        val day = upperDay.replace("reverse_lunge", ex("reverse_lunge", 5, "8-10/side")) + ex("bodyweight_squat", 5, "8-12")
        assertThat(validate(threeDays(day, Archetype.UPPER_MUSCLE), profile(Archetype.UPPER_MUSCLE)))
            .contains("weekly sets: SHOULDERS 9 < LEGS 30")
    }

    @Test fun priorityAreaWithoutUsableExerciseIsExempt() {
        // No dumbbells: every SHOULDERS candidate of the UPPER_MUSCLE templates needs dumbbells.
        val day = upperDay.copy(
            exercises = listOf(
                ex("incline_push_up", 4, "8-12"), ex("reverse_lunge", 3, "8-10/side"), ex("dead_bug", 3, "8-10/side"),
            ),
        )
        val noDumbbells = profile(Archetype.UPPER_MUSCLE, equipment = equipment(dumbbells = false))
        assertThat(validate(threeDays(day, Archetype.UPPER_MUSCLE), noDumbbells)).isEmpty()
        // With dumbbells the same plan gives SHOULDERS 0 sets, which fails.
        assertThat(validate(threeDays(day, Archetype.UPPER_MUSCLE), profile(Archetype.UPPER_MUSCLE)))
            .contains("weekly sets: SHOULDERS 0 < LEGS 9")
    }

    @Test fun generalHasNoPriorityRule() {
        val day = upperDay.replace("reverse_lunge", ex("reverse_lunge", 5, "8-10/side"))
        assertThat(validate(threeDays(day, Archetype.GENERAL), profile(Archetype.GENERAL))).isEmpty()
    }

    @Test fun duplicateWorkingExercise() {
        val day = glutesBackDay.replace("dumbbell_curl", ex("dead_bug", 2, "8-10/side"))
        assertThat(validate(threeDays(day))).contains("day 1: dead_bug appears twice")
    }

    @Test fun warmupMoveMayAlsoBeAWorkingExercise() {
        // glute_bridge is in the warm-up and a working exercise on the same day.
        val day = glutesBackDay + ex("glute_bridge", 2, "10-12")
        assertThat(validate(threeDays(day))).isEmpty()
    }

    @Test fun errorsNameTheDay() {
        val bad = glutesBackDay.replace("dumbbell_curl", ex("flying_kick", 2, "10-12"))
        assertThat(validate(plan(glutesBackDay, bad, glutesBackDay)))
            .containsExactly("day 2: unknown exercise flying_kick")
    }

    // --- Home variants ---

    /** [glutesBackDay] at home on the floor: march in place, no dumbbells, no bench. */
    private val floorHome = PlanDayVariant(
        warmup = listOf("march_in_place_5min", "cat_cow", "glute_bridge"),
        exercises = listOf(
            ex("glute_bridge", 4, "8-12"), ex("bird_dog", 4, "8-10/side"), ex("dead_bug", 3, "8-10/side"),
            ex("clamshell", 3, "12-15/side"),
        ),
    )

    private fun PlanDayVariant.replace(id: String, with: PlanExercise) =
        copy(exercises = exercises.map { if (it.exerciseId == id) with else it })

    private fun withHome(home: PlanDayVariant) = threeDays(glutesBackDay.copy(home = home))

    private fun homeProfile(dumbbells: Boolean = false, bands: Boolean = false) = profile().copy(
        homeEquipment = AvailableEquipment(dumbbellsMaxKg = if (dumbbells) 10 else null, hasMats = true, hasBench = false, hasBands = bands),
    )

    @Test fun validHomeVariantHasNoErrors() {
        assertThat(validate(withHome(floorHome))).isEmpty()
        assertThat(validate(withHome(floorHome), homeProfile(bands = true))).isEmpty()
    }

    @Test fun homeVariantNeverUsesAMachine() {
        val machine = floorHome.replace("clamshell", ex("leg_press", 3, "8-12"))
        // Even when the machine is confirmed at the gym.
        val errors = PlanValidator.validate(withHome(machine), profile(), setOf("leg_press"), library, templates)
        assertThat(errors).contains("day 1 at home: leg_press needs equipment the home lacks")
        assertThat(errors.none { it.startsWith("day 1: ") }).isTrue()
    }

    @Test fun warmupCardioFollowsThePlace() {
        val gymCardioAtHome = floorHome.copy(warmup = listOf("bike_5min", "cat_cow", "glute_bridge"))
        assertThat(validate(withHome(gymCardioAtHome))).contains("day 1 at home: bike_5min needs equipment the home lacks")
        val marchAtTheGym = glutesBackDay.copy(warmup = listOf("march_in_place_5min", "cat_cow", "glute_bridge"), home = floorHome)
        assertThat(validate(threeDays(marchAtTheGym))).contains("day 1: march_in_place_5min needs equipment the gym lacks")
    }

    @Test fun homeVariantFollowsTheHomeEquipment() {
        // The gym has dumbbells and a bench; the home has none.
        val curl = floorHome.replace("clamshell", ex("dumbbell_curl", 3, "10-12"))
        assertThat(validate(withHome(curl))).contains("day 1 at home: dumbbell_curl needs equipment the home lacks")
        val bandRow = floorHome.replace("bird_dog", ex("band_row", 4, "8-12"))
        assertThat(validate(withHome(bandRow))).contains("day 1 at home: band_row needs equipment the home lacks")
        assertThat(validate(withHome(bandRow), homeProfile(bands = true))).isEmpty()
    }

    @Test fun homeMixRulesUseTheHomeDumbbells() {
        // Bands and dumbbells at home: a day using the bands but no dumbbell breaks the mix rule.
        val bandRow = floorHome.replace("bird_dog", ex("band_row", 4, "8-12"))
        assertThat(validate(withHome(bandRow), homeProfile(dumbbells = true, bands = true)))
            .contains("day 1 at home: no DUMBBELL exercise")
        // A floor-only week (the builder's fallback) is checked as floor only.
        assertThat(validate(withHome(floorHome), homeProfile(dumbbells = true, bands = true))).isEmpty()
        // Two MAT exercises at home too.
        val oneMat = floorHome.replace("clamshell", ex("chair_squat", 3, "8-12")).replace("bird_dog", ex("band_row", 4, "8-12"))
            .replace("dead_bug", ex("standing_calf_raise", 3, "12-15"))
        assertThat(validate(withHome(oneMat), homeProfile(bands = true))).contains("day 1 at home: 1 MAT exercises (min 2)")
    }

    @Test fun homePriorityAreasGetTheMostWeeklySets() {
        val curls = PlanDayVariant(floorHome.warmup, floorHome.exercises + ex("band_biceps_curl", 5, "10-12"))
        assertThat(validate(withHome(curls), homeProfile(bands = true))).contains("at home: weekly sets: BACK 12 < ARMS 15")
    }

    @Test fun homeVariantIsOnEveryDayOrNone() {
        val plan = plan(glutesBackDay.copy(home = floorHome), glutesBackDay.copy(name = "Full body B"), glutesBackDay.copy(name = "Full body C"))
        assertThat(validate(plan)).containsExactly("day 2: no home variant", "day 3: no home variant")
    }
}
