package com.company.gymme.plan.model

import com.company.gymme.testing.samplePlan
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class WeekGuideTest {
    private val start: LocalDate = LocalDate.of(2026, 10, 26)

    @Test fun theFirstBlockOfStageOneLearnsInWeekOneThenTrainsNormally() {
        assertThat(WeekGuide.of(1, 1)).isEqualTo(WeekGuide(WeekNote.FIRST_1, WeekDose.LEARNING))
        assertThat(WeekGuide.of(1, 2)).isEqualTo(WeekGuide(WeekNote.FIRST_2, WeekDose.NORMAL))
        assertThat(WeekGuide.of(1, 3)).isEqualTo(WeekGuide(WeekNote.FIRST_3, WeekDose.NORMAL))
        assertThat(WeekGuide.of(1, 4)).isEqualTo(WeekGuide(WeekNote.FIRST_4, WeekDose.NORMAL))
    }

    @Test fun aRepeatedStageOneBlockHasNoLearningWeekAndTheLaterNotes() {
        assertThat(WeekGuide.of(1, 1, firstBlock = false)).isEqualTo(WeekGuide(WeekNote.LATER_1, WeekDose.NORMAL))
        assertThat(WeekGuide.of(1, 4, firstBlock = false)).isEqualTo(WeekGuide(WeekNote.LATER_4, WeekDose.NORMAL))
    }

    @Test fun stageTwoHasTheLaterNotesAndNoLighterWeek() {
        (1..4).forEach { week ->
            assertThat(WeekGuide.of(2, week)).isEqualTo(WeekGuide(WeekNote.entries[WeekNote.LATER_1.ordinal + week - 1], WeekDose.NORMAL))
        }
        // The first-block flag only matters at stage 1.
        assertThat(WeekGuide.of(2, 1, firstBlock = true)!!.dose).isEqualTo(WeekDose.NORMAL)
    }

    @Test fun weekFourIsLighterFromStageThree() {
        (3..8).forEach { stage ->
            assertThat(WeekGuide.of(stage, 4)).isEqualTo(WeekGuide(WeekNote.LIGHTER, WeekDose.LIGHTER))
            assertThat(WeekGuide.of(stage, 1)).isEqualTo(WeekGuide(WeekNote.LATER_1, WeekDose.NORMAL))
            assertThat(WeekGuide.of(stage, 3)).isEqualTo(WeekGuide(WeekNote.LATER_3, WeekDose.NORMAL))
        }
    }

    @Test fun noGuideOutsideTheFourWeeks() {
        assertThat(WeekGuide.of(1, 0)).isNull()
        assertThat(WeekGuide.of(3, 5)).isNull()
    }

    @Test fun theDoseOnlyLowersTheSets() {
        assertThat(WeekDose.NORMAL.sets(3)).isEqualTo(3)
        assertThat(WeekDose.LEARNING.sets(4)).isEqualTo(2)
        assertThat(WeekDose.LEARNING.sets(3)).isEqualTo(2)
        assertThat(WeekDose.LEARNING.sets(1)).isEqualTo(1)
        assertThat(WeekDose.LIGHTER.sets(4)).isEqualTo(3)
        assertThat(WeekDose.LIGHTER.sets(2)).isEqualTo(1)
        assertThat(WeekDose.LIGHTER.sets(1)).isEqualTo(1)
        val exercises = listOf(PlanExercise("a", 4, "8-12", 120), PlanExercise("b", 3, "15/side", 45))
        assertThat(WeekDose.LIGHTER.applyTo(exercises))
            .containsExactly(PlanExercise("a", 3, "8-12", 120), PlanExercise("b", 2, "15/side", 45)).inOrder()
        assertThat(WeekDose.NORMAL.applyTo(exercises)).isEqualTo(exercises)
    }

    @Test fun aPlanStartedInTheUsersFirstWeekIsTheFirstBlock() {
        val plan = samplePlan(startDate = start)
        assertThat(WeekGuide.isFirstBlock(plan, start)).isTrue()
        // No other plan yet: this one is the first.
        assertThat(WeekGuide.isFirstBlock(plan, null)).isTrue()
        // A gym plan replacing the starter plan a few days later is still the first block.
        assertThat(WeekGuide.isFirstBlock(samplePlan(startDate = start.plusDays(6)), start)).isTrue()
        assertThat(WeekGuide.isFirstBlock(samplePlan(startDate = start.plusDays(7)), start)).isFalse()
        assertThat(WeekGuide.isFirstBlock(samplePlan(startDate = start.plusDays(28)), start)).isFalse()
        assertThat(WeekGuide.isFirstBlock(samplePlan(startDate = null), start)).isFalse()
    }

    @Test fun forPlanFollowsTheWeekOfTheBlock() {
        val stage1 = samplePlan(startDate = start)
        assertThat(WeekGuide.forPlan(stage1, start, start)!!.dose).isEqualTo(WeekDose.LEARNING)
        assertThat(WeekGuide.forPlan(stage1, start.plusDays(6), start)!!.dose).isEqualTo(WeekDose.LEARNING)
        assertThat(WeekGuide.forPlan(stage1, start.plusDays(7), start)!!.note).isEqualTo(WeekNote.FIRST_2)
        val stage3 = samplePlan(startDate = start).copy(stage = 3)
        assertThat(WeekGuide.forPlan(stage3, start.plusDays(21), start)!!.dose).isEqualTo(WeekDose.LIGHTER)
        assertThat(WeekGuide.forPlan(stage3, start.plusDays(27), start)!!.dose).isEqualTo(WeekDose.LIGHTER)
        assertThat(WeekGuide.forPlan(stage3, start.plusDays(20), start)!!.dose).isEqualTo(WeekDose.NORMAL)
    }

    @Test fun noGuideBeforeTheStartAfterTheEndOrWithoutDates() {
        val plan = samplePlan(startDate = start).copy(stage = 3)
        assertThat(WeekGuide.forPlan(plan, start.minusDays(1), start)).isNull()
        // Block over: the block-over card is shown instead, and no dose applies.
        assertThat(WeekGuide.forPlan(plan, start.plusDays(28), start)).isNull()
        assertThat(WeekGuide.forPlan(samplePlan(startDate = null), start, start)).isNull()
    }

    @Test fun isLighterOnlyInWeekFourFromStageThree() {
        val plan = samplePlan(startDate = start).copy(stage = 3)
        assertThat(WeekGuide.isLighter(plan, start.plusDays(22))).isTrue()
        assertThat(WeekGuide.isLighter(plan, start.plusDays(14))).isFalse()
        assertThat(WeekGuide.isLighter(plan, start.plusDays(30))).isFalse()
        assertThat(WeekGuide.isLighter(plan.copy(stage = 2), start.plusDays(22))).isFalse()
    }
}
