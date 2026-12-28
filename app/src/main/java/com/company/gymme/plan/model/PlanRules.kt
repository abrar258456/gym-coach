package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.exercise.model.Muscle
import com.company.gymme.exercise.model.Requirement
import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Place
import com.company.gymme.profile.model.Profile

/** Starter plan rules shared by [PlanBuilder] and [PlanValidator]. */
object PlanRules {
    const val MIN_SETS_PER_DAY = 9
    val SETS_PER_EXERCISE = 1..5
    val REST_SEC = 15..300

    /** DUMBBELL exercises that also work with body weight only. */
    private val BODYWEIGHT_CAPABLE = setOf("reverse_lunge", "step_up")

    private val GLUTES_BACK_AREAS = setOf(FocusArea.GLUTES, FocusArea.BACK)
    private val UPPER_AREAS = setOf(FocusArea.CHEST, FocusArea.SHOULDERS)

    fun archetypeFor(focus: Set<FocusArea>): Archetype {
        val lower = focus.any { it in GLUTES_BACK_AREAS }
        val upper = focus.any { it in UPPER_AREAS }
        return when {
            lower && !upper -> Archetype.GLUTES_BACK
            upper && !lower -> Archetype.UPPER_MUSCLE
            else -> Archetype.GENERAL
        }
    }

    /** Areas that must get the most weekly sets; [Archetype.GENERAL] has none (the rule is skipped). */
    fun priorityAreas(archetype: Archetype): Set<FocusArea> = when (archetype) {
        Archetype.GLUTES_BACK -> setOf(FocusArea.GLUTES, FocusArea.BACK, FocusArea.CORE)
        Archetype.UPPER_MUSCLE -> UPPER_AREAS
        Archetype.GENERAL -> emptySet()
    }

    /**
     * Whether [place] has what [e] needs. At the gym: warm-up cardio on a machine and the finisher walk always,
     * other MACHINE/CABLE only when its id is in [machineIds] (the confirmed machines of the user's gym). At home:
     * never MACHINE/CABLE nor the finisher, and the warm-up cardio is the floor one (march in place), which the gym
     * never offers. Both places: DUMBBELL only with dumbbells (except body-weight-capable moves), a bench or bands
     * only if there are some, MAT/BODYWEIGHT always. [eq] is that place's equipment; null (questions not answered) means no dumbbells, bench or bands.
     */
    fun isAvailable(e: Exercise, eq: AvailableEquipment?, machineIds: Set<String>, place: Place = Place.GYM): Boolean {
        val onMachine = e.equipment in MACHINE_OR_CABLE
        if (place == Place.HOME && onMachine) return false
        // Warm-up cardio: the gym offers the machine ones, home the floor one.
        if (e.warmupOnly) return if (place == Place.GYM) onMachine else !onMachine
        // The finisher walk, like warm-up cardio, needs no confirmed machine.
        if (e.finisherOnly) return place == Place.GYM
        val hasEquipment = when (e.equipment) {
            Equipment.MACHINE, Equipment.CABLE -> e.id in machineIds
            Equipment.DUMBBELL -> eq?.dumbbellsMaxKg != null || isBodyweightCapable(e.id)
            Equipment.MAT, Equipment.BODYWEIGHT -> true
        }
        val hasFacilities = e.requires.all {
            when (it) {
                Requirement.BENCH -> eq?.hasBench == true
                Requirement.BANDS -> eq?.hasBands == true
            }
        }
        return hasEquipment && hasFacilities
    }

    /** Whether [e] may fill a working slot or a swap list: never warm-up cardio nor the finisher walk. */
    fun isSlotExercise(e: Exercise): Boolean = !e.warmupOnly && !e.finisherOnly

    /** Whether the DUMBBELL exercise [id] also works with body weight only. */
    fun isBodyweightCapable(id: String): Boolean = id in BODYWEIGHT_CAPABLE

    /** Available at [place] (with that place's equipment) and not in `avoidIf` for any of [profile]'s injuries. */
    fun suits(e: Exercise, profile: Profile, machineIds: Set<String>, place: Place = Place.GYM): Boolean =
        isAvailable(e, equipmentAt(profile, place), machineIds, place) && e.avoidIf.none { it in profile.injuries }

    /** [profile]'s equipment at [place]; null when the questions were not answered. */
    fun equipmentAt(profile: Profile, place: Place): AvailableEquipment? = when (place) {
        Place.GYM -> profile.availableEquipment
        Place.HOME -> profile.homeEquipment
    }

    /**
     * The exercise ids of [plan] (warm-up and the gym finisher walk included) that no longer suit [profile]: in
     * `avoidIf` for one of its injuries or needing equipment it does not have; the home variants are checked at home
     * (no machines). Ids missing from [library] are left out.
     */
    fun conflicts(plan: Plan, profile: Profile, machineIds: Set<String>, library: Map<String, Exercise>): Set<String> =
        conflictsByPlace(plan, profile, machineIds, library).all

    /** [conflicts] kept apart by place: a stored home variant that no longer fits never blocks the gym days. */
    fun conflictsByPlace(
        plan: Plan,
        profile: Profile,
        machineIds: Set<String>,
        library: Map<String, Exercise>,
    ): PlanConflicts {
        fun PlanDayVariant.ids() = warmup + exercises.map { it.exerciseId }
        fun List<String>.unsuited(machines: Set<String>, place: Place) =
            filterTo(mutableSetOf()) { id -> library[id]?.let { !suits(it, profile, machines, place) } == true }
        val gym = plan.days.flatMap { PlanDayVariant(it.warmup, it.exercises).ids() + listOfNotNull(it.finisher?.exerciseId) }
            .unsuited(machineIds, Place.GYM)
        val home = plan.days.flatMap { it.home?.ids().orEmpty() }.unsuited(emptySet(), Place.HOME)
        return PlanConflicts(gym, home)
    }

    private val FLOOR = setOf(Equipment.MAT, Equipment.BODYWEIGHT)
    private val MACHINE_OR_CABLE = setOf(Equipment.MACHINE, Equipment.CABLE)

    /** Equipment-mix violations of one day's [working] exercises for [archetype]; empty = fine. */
    fun mixErrors(working: List<Exercise>, archetype: Archetype, hasDumbbells: Boolean): List<String> {
        val errors = mutableListOf<String>()
        val dumbbell = working.count { it.equipment == Equipment.DUMBBELL }
        val floorCore = working.count { it.equipment in FLOOR && Muscle.CORE in it.primaryMuscles }
        when (archetype) {
            Archetype.GLUTES_BACK -> {
                val mat = working.count { it.equipment == Equipment.MAT }
                if (mat < 2) errors += "$mat MAT exercises (min 2)"
                if (hasDumbbells && dumbbell == 0) errors += "no DUMBBELL exercise"
                val machine = working.count { it.equipment in MACHINE_OR_CABLE }
                if (machine * 2 > working.size) errors += "$machine of ${working.size} exercises on MACHINE/CABLE (max half)"
            }
            Archetype.UPPER_MUSCLE -> {
                if (hasDumbbells && dumbbell == 0) errors += "no DUMBBELL exercise"
                if (floorCore == 0) errors += "no MAT/BODYWEIGHT core exercise"
            }
            Archetype.GENERAL -> if (floorCore == 0) errors += "no MAT/BODYWEIGHT core exercise"
        }
        return errors
    }

    /**
     * The plan inputs; a plan built from another signature is out of date. Weekdays alone do not count, nor does
     * the BMI class: it only orders candidates when a plan is built, so weigh-ins never propose a plan. The home
     * equipment counts once answered (dumbbells, bench, bands); the default place never does. The LOSE_FAT goal adds
     * a `walk` part (the finisher walk follows it), so profiles without it keep their earlier signature.
     */
    fun signature(p: Profile, machineIds: Set<String>): String {
        val eq = p.availableEquipment
        val parts = mutableListOf(
            archetypeFor(p.focusAreas).name,
            p.trainingDays.size.toString(),
            p.injuries.map { it.name }.sorted().joinToString(","),
            if (eq?.dumbbellsMaxKg != null) "dumbbells" else "no-dumbbells",
            if (eq?.hasBench == true) "bench" else "no-bench",
        )
        val tuning = PlanTuning.of(p)
        parts += "goal:${tuning.goal}"
        parts += "age:${tuning.age}"
        parts += "min:${tuning.sessionMinutes}"
        if (Goal.LOSE_FAT in p.goals) parts += WALK_PART
        if (machineIds.isNotEmpty()) parts += "machines:" + machineIds.sorted().joinToString(",")
        // Only once answered, so plans made before the home questions stay current until then.
        p.homeEquipment?.let { home ->
            parts += HOME_PART + listOf(
                if (home.dumbbellsMaxKg != null) "dumbbells" else "no-dumbbells",
                if (home.hasBench) "bench" else "no-bench",
                if (home.hasBands) "bands" else "no-bands",
            ).joinToString(",")
        }
        return parts.joinToString("|")
    }

    /** [signature] without its home part: two signatures with the same gym signature differ only at home. */
    fun gymSignature(signature: String): String = signature.substringBefore("|$HOME_PART")

    private const val HOME_PART = "home:"
    private const val WALK_PART = "walk"
}

/** The exercise ids of a plan that no longer suit the profile, for its gym days and its stored home variants. */
data class PlanConflicts(val gym: Set<String> = emptySet(), val home: Set<String> = emptySet()) {
    val all: Set<String> get() = gym + home

    /** The conflicts that block a planned session at [place]. */
    fun at(place: Place): Set<String> = when (place) {
        Place.GYM -> gym
        Place.HOME -> home
    }
}
