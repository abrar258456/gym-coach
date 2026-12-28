package com.company.gymme.plan.model

import com.company.gymme.profile.model.Profile
import com.company.gymme.profile.model.ProfileRules
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate

/**
 * How a finished block went: [done] of [planned] planned sessions, the [stage] it was built for
 * and the [nextStage] the next block uses. [offeredDays] is the number of training days the review offers, null
 * when no extra days are offered.
 */
data class BlockOutcome(
    val done: Int,
    val planned: Int,
    val stage: Int,
    val nextStage: Int,
    val offeredDays: Int?,
) {
    val stageRaised: Boolean get() = nextStage > stage
}

/** The end of a block: when it is over, how it went and which weekdays to suggest for more training days. */
object NextBlock {
    /** A block lasts 4 weeks. */
    const val WEEKS = 4

    /** A block is over once today is after the active plan's end date; a plan without dates never ends. */
    fun isOver(plan: Plan, today: LocalDate): Boolean = plan.endDate?.let { today > it } == true

    /**
     * [finished] planned sessions of [active] against its days × 4 (extra sessions do not count beyond that).
     * The stage goes up only from 50 % (low consistency never increases); more days are offered only
     * from 75 % and when the next stage aims for more days than [profile] trains, and then one day more than now
     * (never a jump of two days in one block).
     */
    fun outcome(active: Plan, profile: Profile, finished: Int): BlockOutcome {
        val planned = active.days.size * WEEKS
        val done = finished.coerceIn(0, planned)
        // Integer comparisons: done / planned >= 1/2 and >= 3/4.
        val raise = planned > 0 && done * 2 >= planned
        val nextStage = if (raise) active.stage + 1 else active.stage
        val target = Schedule.daysFor(PlanRules.archetypeFor(profile.focusAreas), nextStage, PlanTuning.of(profile).age)
        // One more day per block at most, even when the stage aims higher (3 -> 4 -> 5).
        val days = profile.trainingDays.size
        val offered = (days + 1).takeIf { planned > 0 && done * 4 >= planned * 3 && target > days }
        return BlockOutcome(done, planned, active.stage, nextStage, offered)
    }

    /**
     * A valid set of [count] weekdays to pre-fill the picker: him Mon Tue Thu Fri (+ Sat for 5), her and general
     * Mon Tue Thu Sat, shifted by whole days so it keeps [current] when one shift does; otherwise the first valid
     * set holding all of [current]; otherwise the shift keeping most of [current] (earliest shift on a tie).
     */
    fun suggestedDays(archetype: Archetype, count: Int, current: Set<DayOfWeek>): Set<DayOfWeek> {
        require(count in ProfileRules.TRAINING_DAY_COUNT) { "No training week has $count days" }
        val shifts = (0L until 7L).map { k -> base(archetype, count).mapTo(mutableSetOf()) { it.plus(k) } }
        shifts.firstOrNull { it.containsAll(current) }?.let { return it }
        validSupersets(current, count).firstOrNull()?.let { return it }
        return shifts.maxBy { shift -> shift.count { it in current } }
    }

    private fun base(archetype: Archetype, count: Int): List<DayOfWeek> = when (count) {
        2 -> listOf(MONDAY, THURSDAY)
        3 -> listOf(MONDAY, WEDNESDAY, FRIDAY)
        4 -> if (archetype == Archetype.UPPER_MUSCLE) {
            listOf(MONDAY, TUESDAY, THURSDAY, FRIDAY)
        } else {
            listOf(MONDAY, TUESDAY, THURSDAY, SATURDAY)
        }
        else -> listOf(MONDAY, TUESDAY, THURSDAY, FRIDAY, SATURDAY)
    }

    /** Every valid set of [count] days holding [current], in weekday order of the added days. */
    private fun validSupersets(current: Set<DayOfWeek>, count: Int): Sequence<Set<DayOfWeek>> {
        if (current.size > count) return emptySequence()
        val free = DayOfWeek.entries.filter { it !in current }
        return combinations(free, count - current.size).map { current + it }.filter(ProfileRules::isValidTrainingDays)
    }

    private fun <T> combinations(items: List<T>, k: Int): Sequence<List<T>> = sequence {
        if (k == 0) {
            yield(emptyList())
        } else {
            for (i in 0..items.size - k) {
                combinations(items.drop(i + 1), k - 1).forEach { yield(listOf(items[i]) + it) }
            }
        }
    }
}
