package com.company.gymme.plan.model

import com.company.gymme.exercise.model.Equipment
import com.company.gymme.exercise.model.Exercise
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.Profile

/** One line of the "Why this plan?" card; the card turns it into text in the viewer's language. */
sealed interface WhyLine {
    /** [reps] is the phase's main-lift reps token ("8-12"), [restSec] its main rest with the age extra. */
    data class Goal(val goal: GoalClass, val reps: String, val restSec: Int) : WhyLine

    /** The plan's stage and its phase. */
    data class Stage(val stage: Int, val phase: Phase) : WhyLine

    /** The areas that get the most sets; empty = balanced full body. */
    data class Focus(val areas: List<FocusArea>) : WhyLine
    data class Schedule(val days: Int, val minutes: Int) : WhyLine

    /** Only from 50. */
    data class Age(val maxSets: Int) : WhyLine

    /** Only at BMI 30+. */
    data object KneeFriendly : WhyLine

    /** Only when the profile has any. */
    data class Injuries(val injuries: List<Injury>) : WhyLine
    data class Equipment(val dumbbellsMaxKg: Int?, val mats: Boolean, val bench: Boolean, val machines: Int) : WhyLine
    data class StartingLoads(val weightKnown: Boolean) : WhyLine
    data object LearningWeeks : WhyLine
}

/** How the plan was adapted to the profile, using the same rules as the builder. */
object PlanExplanation {

    /**
     * The lines for a plan at [stage] with [days] training days (the plan's own: a next block may add one); the goal
     * line gives the phase's main lift (main slots rest 90 s in the templates).
     */
    fun lines(profile: Profile, machinesUsed: Int, stage: Int = 1, days: Int = profile.trainingDays.size): List<WhyLine> {
        val tuning = PlanTuning.of(profile)
        val priority = PlanRules.priorityAreas(PlanRules.archetypeFor(profile.focusAreas))
        val eq = profile.availableEquipment
        val phase = Phase.of(stage)
        val main = tuning.mainLift(phase, MAIN_SLOT_REST_SEC)
        return buildList {
            add(WhyLine.Goal(tuning.goal, main.reps, main.restSec))
            add(WhyLine.Stage(stage, phase))
            add(WhyLine.Focus(FocusArea.entries.filter { it in priority }))
            add(WhyLine.Schedule(days, tuning.sessionMinutes))
            if (tuning.age != AgeBand.UNDER_50) add(WhyLine.Age(tuning.age.maxSetsPerDay))
            if (tuning.build == BuildClass.BMI_30_PLUS) add(WhyLine.KneeFriendly)
            if (profile.injuries.isNotEmpty()) add(WhyLine.Injuries(Injury.entries.filter { it in profile.injuries }))
            add(WhyLine.Equipment(eq?.dumbbellsMaxKg, eq?.hasMats == true, eq?.hasBench == true, machinesUsed))
            add(WhyLine.StartingLoads(weightKnown = profile.weightKg != null))
            add(WhyLine.LearningWeeks)
        }
    }

    private const val MAIN_SLOT_REST_SEC = 90

    /** Distinct MACHINE/CABLE working exercises of [plan] whose id is one of the confirmed [machineIds]. */
    fun machinesUsed(plan: Plan, library: Map<String, Exercise>, machineIds: Set<String>): Int =
        plan.days.asSequence()
            .flatMap { it.exercises }
            .map { it.exerciseId }
            .filter { it in machineIds && library[it]?.equipment.let { e -> e == Equipment.MACHINE || e == Equipment.CABLE } }
            .distinct()
            .count()
}
