package com.company.gymme.plan.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlanDiffTest {

    private val squat = PlanExercise("goblet_squat", 3, "8-12", 90)
    private val row = PlanExercise("one_arm_dumbbell_row", 3, "8-12/side", 90)
    private val deadBug = PlanExercise("dead_bug", 3, "8-10/side", 45)
    private val bridge = PlanExercise("glute_bridge", 3, "8-12", 60)

    private fun day(letter: Char, vararg exercises: PlanExercise) =
        PlanDay("Full body $letter", listOf("bike_5min", "cat_cow", "dead_bug"), exercises.toList())

    private fun plan(vararg days: PlanDay) = Plan(
        id = "p", uid = "u1", blockNumber = 1, startDate = null, endDate = null, status = PlanStatus.PROPOSED,
        source = PlanSource.TEMPLATE, archetype = Archetype.GENERAL, inputsSignature = "", days = days.toList(),
        coachNote = null, coachNoteKey = "GENERAL", createdAt = 1, updatedAt = 1,
    )

    @Test fun identicalPlansHaveNoChanges() {
        val p = plan(day('A', squat, row), day('B', deadBug))
        assertThat(PlanDiff.between(p, p)).isEmpty()
    }

    @Test fun addedRemovedAndModifiedAreMatchedByExerciseId() {
        val old = plan(day('A', squat, row, deadBug))
        val new = plan(day('A', row.copy(sets = 4), deadBug, bridge))
        assertThat(PlanDiff.between(old, new)).containsExactly(
            DayDiff(dayIndex = 0, added = listOf(bridge), removed = listOf(squat), modified = listOf(row to row.copy(sets = 4))),
        )
    }

    @Test fun repsAndRestChangesAreModifications() {
        val old = plan(day('A', squat, row))
        val new = plan(day('A', squat.copy(reps = "10-12"), row.copy(restSec = 60)))
        assertThat(PlanDiff.between(old, new).single().modified)
            .containsExactly(squat to squat.copy(reps = "10-12"), row to row.copy(restSec = 60)).inOrder()
    }

    @Test fun reorderingAloneIsNoChange() {
        assertThat(PlanDiff.between(plan(day('A', squat, row)), plan(day('A', row, squat)))).isEmpty()
    }

    @Test fun unchangedDaysAreOmitted() {
        val old = plan(day('A', squat), day('B', row), day('C', deadBug))
        val new = plan(day('A', squat), day('B', bridge), day('C', deadBug))
        assertThat(PlanDiff.between(old, new).map { it.dayIndex }).containsExactly(1)
    }

    @Test fun extraDaysAreAllAddedOrAllRemoved() {
        val two = plan(day('A', squat), day('B', row))
        val three = plan(day('A', squat), day('B', row), day('C', deadBug, bridge))
        val warmup = three.days[2].warmup
        assertThat(PlanDiff.between(two, three))
            .containsExactly(DayDiff(2, listOf(deadBug, bridge), emptyList(), emptyList(), warmupAdded = warmup))
        assertThat(PlanDiff.between(three, two))
            .containsExactly(DayDiff(2, emptyList(), listOf(deadBug, bridge), emptyList(), warmupRemoved = warmup))
    }

    @Test fun warmupOnlyChangeIsReported() {
        val old = plan(day('A', squat, row))
        val newDay = day('A', squat, row).copy(warmup = listOf("treadmill_walk_5min", "cat_cow", "glute_bridge"))
        assertThat(PlanDiff.between(old, plan(newDay))).containsExactly(
            DayDiff(
                dayIndex = 0, added = emptyList(), removed = emptyList(), modified = emptyList(),
                warmupAdded = listOf("treadmill_walk_5min", "glute_bridge"), warmupRemoved = listOf("bike_5min", "dead_bug"),
            ),
        )
    }

    @Test fun warmupReorderAloneIsNoChange() {
        val old = plan(day('A', squat))
        val reordered = day('A', squat).copy(warmup = listOf("bike_5min", "dead_bug", "cat_cow"))
        assertThat(PlanDiff.between(old, plan(reordered))).isEmpty()
    }

    // --- Home variants ---

    private val march = listOf("march_in_place_5min", "cat_cow", "dead_bug")

    @Test fun homeChangesAreReportedUnderTheirDay() {
        val oldDay = day('A', squat, row).copy(home = PlanDayVariant(march, listOf(squat, deadBug)))
        val newDay = day('A', squat, row).copy(home = PlanDayVariant(march, listOf(squat.copy(sets = 4), bridge)))
        assertThat(PlanDiff.between(plan(oldDay), plan(newDay))).containsExactly(
            DayDiff(
                dayIndex = 0, added = emptyList(), removed = emptyList(), modified = emptyList(),
                home = DayDiff(0, added = listOf(bridge), removed = listOf(deadBug), modified = listOf(squat to squat.copy(sets = 4))),
            ),
        )
    }

    @Test fun identicalHomeVariantsHaveNoChanges() {
        val withHome = day('A', squat, row).copy(home = PlanDayVariant(march, listOf(squat, deadBug)))
        assertThat(PlanDiff.between(plan(withHome), plan(withHome))).isEmpty()
        val gymChange = DayDiff(0, added = listOf(bridge), removed = emptyList(), modified = emptyList())
        assertThat(PlanDiff.between(plan(withHome), plan(withHome.copy(exercises = withHome.exercises + bridge))))
            .containsExactly(gymChange)
    }

    @Test fun withoutAHomeVariantTheGymDayIsWhatHomeUsed() {
        // An old plan without home variants was done at home as the gym day: the new home variant is compared to it.
        val old = day('A', squat, row)
        val new = day('A', squat, row).copy(home = PlanDayVariant(march, listOf(squat, deadBug)))
        assertThat(PlanDiff.between(plan(old), plan(new))).containsExactly(
            DayDiff(
                dayIndex = 0, added = emptyList(), removed = emptyList(), modified = emptyList(),
                home = DayDiff(
                    0, added = listOf(deadBug), removed = listOf(row), modified = emptyList(),
                    warmupAdded = listOf("march_in_place_5min"), warmupRemoved = listOf("bike_5min"),
                ),
            ),
        )
        // A home variant equal to the gym day is no change.
        val same = old.copy(home = PlanDayVariant(old.warmup, old.exercises))
        assertThat(PlanDiff.between(plan(old), plan(same))).isEmpty()
    }

    @Test fun finisherChangesAreShown() {
        val walk15 = PlanExercise("incline_treadmill_walk", 1, "15min", 0)
        val walk20 = walk15.copy(reps = "20min")
        val base = day('A', squat)
        val fifteen = plan(base.copy(finisher = walk15))
        val twenty = plan(base.copy(finisher = walk20))
        val none = plan(base)
        assertThat(PlanDiff.between(fifteen, twenty))
            .containsExactly(DayDiff(0, emptyList(), emptyList(), emptyList(), finisherBefore = walk15, finisherAfter = walk20))
        assertThat(PlanDiff.between(none, twenty).single().let { it.finisherBefore to it.finisherAfter }).isEqualTo(null to walk20)
        assertThat(PlanDiff.between(fifteen, none).single().let { it.finisherBefore to it.finisherAfter }).isEqualTo(walk15 to null)
        assertThat(PlanDiff.between(twenty, twenty)).isEmpty()
    }
}
