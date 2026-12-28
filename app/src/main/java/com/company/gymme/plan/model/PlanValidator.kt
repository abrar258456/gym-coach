package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile

/**
 * Checks a plan against the starter plan rules (to be ported to the `generatePlan` Cloud Function).
 * Error strings are English and stable; per-day errors start with the 1-based "day N: ".
 */
object PlanValidator {

    private val FLOOR = setOf(Equipment.MAT, Equipment.BODYWEIGHT)
    private const val WARMUP_SIZE = 3

    /**
     * Returns one message per violation; empty = valid. [machineIds] are the confirmed machines. "Usable"
     * exercises for the priority-muscle rule are, for an AI plan, every non-warm-up library exercise that suits
     * [profile] and are not in [avoidIds] (recent PAIN exercises); for a template plan, the candidates of the
     * template the plan's archetype, days and stage select (base lists and the stage's rotations) that suit it.
     * Home variants, when the plan has them, are checked by [validateHome]. Each day's finisher, when it has one,
     * must be the finisher walk for a profile with the LOSE_FAT goal it suits at the gym, for the minutes of the
     * plan's stage and the profile's age ([PlanBuilder.finisherMinutes]).
     */
    fun validate(
        plan: Plan,
        profile: Profile,
        machineIds: Set<String>,
        library: List<Exercise>,
        templates: TemplatesFile,
        avoidIds: Set<String> = emptySet(),
    ): List<String> {
        val byId = library.associateBy { it.id }
        val errors = mutableListOf<String>()
        val trainingDays = profile.trainingDays.size
        if (plan.days.size != trainingDays) {
            errors += "plan has ${plan.days.size} days, profile has $trainingDays training days"
        }
        val gym = plan.days.map { PlanDayVariant(it.warmup, it.exercises) }
        gym.forEachIndexed { i, day ->
            errors += validateDay(day, profile, machineIds, Place.GYM, plan.archetype, byId).map { "day ${i + 1}: $it" }
        }
        plan.days.forEachIndexed { i, day ->
            day.finisher?.let { f -> errors += validateFinisher(f, profile, plan.stage, byId).map { "day ${i + 1}: $it" } }
        }
        val usable = if (plan.source == PlanSource.AI) {
            library.filter { PlanRules.isSlotExercise(it) }
        } else {
            templateCandidates(plan.archetype, trainingDays, plan.stage, templates, byId)
        }
        errors += validatePriority(gym, plan.archetype, profile, machineIds, Place.GYM, usable.filter { it.id !in avoidIds }, byId)

        if (plan.days.any { it.home != null }) {
            plan.days.forEachIndexed { i, day -> if (day.home == null) errors += "day ${i + 1}: no home variant" }
            errors += validateHome(plan.days.mapNotNull { it.home }, plan.archetype, profile, library, templates, plan.stage)
        }
        return errors
    }

    /**
     * The home variants of a plan (built on device from the templates, so the priority rule's usable exercises
     * are the template candidates): every day at home, with the home equipment, no machine and the home warm-up
     * cardio. A week that needs only the floor (no dumbbells, bench or bands: the builder's fallback) is checked
     * as if the home had nothing more. Per-day errors start with "day N at home: ", the priority ones "at home: ".
     * [stage] selects the template whose candidates count as usable.
     */
    fun validateHome(
        home: List<PlanDayVariant>,
        archetype: Archetype,
        profile: Profile,
        library: List<Exercise>,
        templates: TemplatesFile,
        stage: Int = 1,
    ): List<String> {
        val byId = library.associateBy { it.id }
        val floorOnly = home.flatMap { it.warmup + it.exercises.map { pe -> pe.exerciseId } }
            .all { id -> byId[id]?.let { PlanRules.isAvailable(it, null, emptySet(), Place.HOME) } != false }
        val judged = if (floorOnly) profile.copy(homeEquipment = null) else profile
        val errors = mutableListOf<String>()
        home.forEachIndexed { i, day ->
            errors += validateDay(day, judged, emptySet(), Place.HOME, archetype, byId).map { "day ${i + 1} at home: $it" }
        }
        val usable = templateCandidates(archetype, profile.trainingDays.size, stage, templates, byId)
        errors += validatePriority(home, archetype, judged, emptySet(), Place.HOME, usable, byId)
            .map { "at home: $it" }
        return errors
    }

    private fun validateDay(
        day: PlanDayVariant,
        profile: Profile,
        machineIds: Set<String>,
        place: Place,
        archetype: Archetype,
        byId: Map<String, Exercise>,
    ): List<String> {
        val errors = mutableListOf<String>()
        val equipment = PlanRules.equipmentAt(profile, place)
        val where = if (place == Place.GYM) "the gym" else "the home"
        fun checkSuits(e: Exercise) {
            val conflicts = e.avoidIf.filter { it in profile.injuries }
            if (conflicts.isNotEmpty()) errors += "${e.id} is unsafe with ${conflicts.map { it.name }.sorted().joinToString(", ")}"
            if (!PlanRules.isAvailable(e, equipment, machineIds, place)) errors += "${e.id} needs equipment $where lacks"
        }
        for (id in day.warmup) {
            val e = byId[id]
            if (e == null) {
                errors += "unknown warm-up exercise $id"
                continue
            }
            if (!e.warmupOnly && e.equipment !in FLOOR) errors += "warm-up $id must be warm-up cardio or MAT/BODYWEIGHT"
            checkSuits(e)
        }
        // Structure: one warm-up cardio entry first, then exactly 2 distinct activation moves.
        val cardioFirst = day.warmup.firstOrNull()?.let { byId[it]?.warmupOnly } == true
        val cardioCount = day.warmup.count { byId[it]?.warmupOnly == true }
        if (day.warmup.size != WARMUP_SIZE || !cardioFirst || cardioCount != 1) {
            errors += "warm-up must be 1 warm-up cardio then 2 activation moves"
        }
        day.warmup.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.forEach { errors += "warm-up repeats $it" }

        val working = mutableListOf<Exercise>()
        val seen = mutableSetOf<String>()
        for (pe in day.exercises) {
            if (!seen.add(pe.exerciseId)) errors += "${pe.exerciseId} appears twice"
            val e = byId[pe.exerciseId]
            if (e == null) {
                errors += "unknown exercise ${pe.exerciseId}"
                continue
            }
            working += e
            if (e.warmupOnly) errors += "${e.id} is warm-up only"
            if (e.finisherOnly) errors += "${e.id} is finisher only"
            if (pe.sets !in PlanRules.SETS_PER_EXERCISE) {
                errors += "${e.id} has ${pe.sets} sets (${PlanRules.SETS_PER_EXERCISE.first}-${PlanRules.SETS_PER_EXERCISE.last})"
            }
            if (pe.restSec !in PlanRules.REST_SEC) {
                errors += "${e.id} rest ${pe.restSec}s (${PlanRules.REST_SEC.first}-${PlanRules.REST_SEC.last})"
            }
            val token = RepsTokens.parse(pe.reps)
            if (token == null || !RepsTokens.fits(token, e.measure, e.warmupOnly)) {
                errors += "${e.id} reps \"${pe.reps}\" do not fit ${e.measure.name}"
            }
            checkSuits(e)
        }

        val sets = day.exercises.sumOf { it.sets }
        val maxSets = PlanTuning.of(profile).age.maxSetsPerDay
        if (sets > maxSets) errors += "$sets working sets (max $maxSets)"
        if (sets < PlanRules.MIN_SETS_PER_DAY) errors += "$sets working sets (min ${PlanRules.MIN_SETS_PER_DAY})"

        errors += PlanRules.mixErrors(working, archetype, hasDumbbells = equipment?.dumbbellsMaxKg != null)
        return errors
    }

    /** The finisher [f] of a gym day of a plan at [stage]: errors without the "day N: " prefix. */
    private fun validateFinisher(f: PlanExercise, profile: Profile, stage: Int, byId: Map<String, Exercise>): List<String> {
        val e = byId[f.exerciseId] ?: return listOf("unknown finisher ${f.exerciseId}")
        val errors = mutableListOf<String>()
        if (!e.finisherOnly) errors += "finisher ${e.id} is not the finisher walk"
        if (Goal.LOSE_FAT !in profile.goals) errors += "finisher without the LOSE_FAT goal"
        val token = RepsTokens.parse(f.reps)
        val minutes = (token as? RepsToken.Minutes)?.n
        val fits = token != null && RepsTokens.fits(token, e.measure, e.warmupOnly, e.finisherOnly)
        val expected = PlanBuilder.finisherMinutes(profile, stage)
        if (!fits || minutes != expected) errors += "finisher ${e.id} \"${f.reps}\" (${expected}min)"
        if (f.sets != 1) errors += "finisher ${e.id} has ${f.sets} sets (1)"
        val conflicts = e.avoidIf.filter { it in profile.injuries }
        if (conflicts.isNotEmpty()) errors += "${e.id} is unsafe with ${conflicts.map { it.name }.sorted().joinToString(", ")}"
        if (!PlanRules.isAvailable(e, profile.availableEquipment, emptySet(), Place.GYM)) errors += "${e.id} needs equipment the gym lacks"
        return errors
    }

    /**
     * The candidates of the template [archetype], [days] and [stage] select: every slot's base list and its list
     * for the stage. Empty when the archetype has no template.
     */
    private fun templateCandidates(
        archetype: Archetype,
        days: Int,
        stage: Int,
        templates: TemplatesFile,
        byId: Map<String, Exercise>,
    ): List<Exercise> {
        val template = templates.select(archetype, days, stage) ?: return emptyList()
        return template.plan.flatMap { d -> d.slots.flatMap { it.candidates + it.candidatesAt(stage) } }
            .distinct()
            .mapNotNull { byId[it] }
    }

    /**
     * Every usable priority area must get at least the weekly working sets of every non-priority area; usable
     * areas are those of the [usable] exercises that suit [profile] at [place].
     */
    private fun validatePriority(
        week: List<PlanDayVariant>,
        archetype: Archetype,
        profile: Profile,
        machineIds: Set<String>,
        place: Place,
        usable: List<Exercise>,
        byId: Map<String, Exercise>,
    ): List<String> {
        val priority = PlanRules.priorityAreas(archetype)
        if (priority.isEmpty()) return emptyList()

        val weekly = FocusArea.entries.associateWith { 0 }.toMutableMap()
        week.flatMap { it.exercises }.forEach { pe ->
            byId[pe.exerciseId]?.areas()?.forEach { weekly[it] = weekly.getValue(it) + pe.sets }
        }
        val usableAreas = usable
            .filter { PlanRules.suits(it, profile, machineIds, place) }
            .flatMap { it.areas() }
            .toSet()

        val errors = mutableListOf<String>()
        for (p in FocusArea.entries.filter { it in priority && it in usableAreas }) {
            for (other in FocusArea.entries.filter { it !in priority }) {
                if (weekly.getValue(p) < weekly.getValue(other)) {
                    errors += "weekly sets: ${p.name} ${weekly.getValue(p)} < ${other.name} ${weekly.getValue(other)}"
                }
            }
        }
        return errors
    }

    /** Focus areas of the primary muscles, each counted once. */
    private fun Exercise.areas(): Set<FocusArea> = primaryMuscles.map { it.focusArea }.toSet()
}
