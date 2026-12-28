package com.company.gymme.plan.model

import com.company.gymme.profile.model.AvailableEquipment
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.Injury
import com.company.gymme.testing.sampleProfile
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlanExplanationTest {

    @Test fun defaultProfileLinesInOrder() {
        // sampleProfile: tone, glutes + back, 3 days, 28 years, 165 cm / 60.5 kg, equipment not answered.
        assertThat(PlanExplanation.lines(sampleProfile(), machinesUsed = 0)).containsExactly(
            WhyLine.Goal(GoalClass.LEAN, "10-15", 75),
            WhyLine.Stage(1, Phase.LEARN),
            WhyLine.Focus(listOf(FocusArea.BACK, FocusArea.GLUTES, FocusArea.CORE)),
            WhyLine.Schedule(days = 3, minutes = 60),
            WhyLine.Equipment(dumbbellsMaxKg = null, mats = false, bench = false, machines = 0),
            WhyLine.StartingLoads(weightKnown = true),
            WhyLine.LearningWeeks,
        ).inOrder()
    }

    @Test fun goalUsesTheTuningRepsAndRestWithTheAgeExtra() {
        val lines = PlanExplanation.lines(sampleProfile().copy(goals = setOf(Goal.BUILD_MUSCLE), age = 45), 0)
        assertThat(lines.first()).isEqualTo(WhyLine.Goal(GoalClass.MUSCLE, "8-12", 90))
        // From 50 the main lift never goes under 10 reps, with the extra rest.
        val fifty = PlanExplanation.lines(sampleProfile().copy(goals = setOf(Goal.BUILD_MUSCLE), age = 55), 0)
        assertThat(fifty.first()).isEqualTo(WhyLine.Goal(GoalClass.MUSCLE, "10-12", 120))
    }

    @Test fun phaseLineAndGoalFollowTheStage() {
        val muscle = sampleProfile().copy(goals = setOf(Goal.BUILD_MUSCLE))
        assertThat(PlanExplanation.lines(muscle, 0, stage = 3).take(2))
            .containsExactly(WhyLine.Goal(GoalClass.MUSCLE, "8-10", 120), WhyLine.Stage(3, Phase.STRENGTH)).inOrder()
        assertThat(PlanExplanation.lines(muscle, 0, stage = 4).take(2))
            .containsExactly(WhyLine.Goal(GoalClass.MUSCLE, "10-12", 90), WhyLine.Stage(4, Phase.VOLUME)).inOrder()
        assertThat(PlanExplanation.lines(muscle, 0, stage = 2)[1]).isEqualTo(WhyLine.Stage(2, Phase.BUILD))
    }

    @Test fun ageFrom50AddsTheSetCapAfterSchedule() {
        val lines = PlanExplanation.lines(sampleProfile().copy(age = 55), 0)
        assertThat(lines[4]).isEqualTo(WhyLine.Age(16))
        assertThat(PlanExplanation.lines(sampleProfile().copy(age = 70), 0)).contains(WhyLine.Age(14))
        assertThat(PlanExplanation.lines(sampleProfile().copy(age = 49), 0).filterIsInstance<WhyLine.Age>()).isEmpty()
    }

    @Test fun bmi30PlusAddsKneeFriendly() {
        // 165 cm, 82 kg: BMI 30.1.
        val lines = PlanExplanation.lines(sampleProfile().copy(weightKg = 82.0), 0)
        assertThat(lines[4]).isEqualTo(WhyLine.KneeFriendly)
        assertThat(PlanExplanation.lines(sampleProfile(), 0)).doesNotContain(WhyLine.KneeFriendly)
    }

    @Test fun injuriesAddOneLine() {
        val lines = PlanExplanation.lines(
            sampleProfile().copy(injuries = setOf(Injury.KNEE_PAIN, Injury.LOWER_BACK_PAIN)), 0,
        )
        assertThat(lines.filterIsInstance<WhyLine.Injuries>())
            .containsExactly(WhyLine.Injuries(listOf(Injury.LOWER_BACK_PAIN, Injury.KNEE_PAIN)))
        assertThat(lines[4]).isInstanceOf(WhyLine.Injuries::class.java)
    }

    @Test fun allOptionalLinesKeepTheSpecOrder() {
        val p = sampleProfile().copy(age = 60, weightKg = 90.0, injuries = setOf(Injury.WRIST_PAIN))
        assertThat(PlanExplanation.lines(p, 0).map { it::class }).containsExactly(
            WhyLine.Goal::class, WhyLine.Stage::class, WhyLine.Focus::class, WhyLine.Schedule::class, WhyLine.Age::class,
            WhyLine.KneeFriendly::class, WhyLine.Injuries::class, WhyLine.Equipment::class,
            WhyLine.StartingLoads::class, WhyLine.LearningWeeks::class,
        ).inOrder()
    }

    @Test fun unknownWeightAsksForIt() {
        val lines = PlanExplanation.lines(sampleProfile().copy(weightKg = null), 0)
        assertThat(lines).contains(WhyLine.StartingLoads(weightKnown = false))
        assertThat(lines).doesNotContain(WhyLine.KneeFriendly)
    }

    @Test fun generalFocusIsBalanced() {
        val lines = PlanExplanation.lines(sampleProfile().copy(focusAreas = setOf(FocusArea.LEGS)), 0)
        assertThat(lines[2]).isEqualTo(WhyLine.Focus(emptyList()))
    }

    @Test fun equipmentAndMachines() {
        val p = sampleProfile().copy(
            availableEquipment = AvailableEquipment(dumbbellsMaxKg = 20, hasMats = true, hasBench = false, hasBands = true),
            sessionMinutes = 45,
        )
        val lines = PlanExplanation.lines(p, machinesUsed = 3)
        assertThat(lines).contains(WhyLine.Equipment(20, mats = true, bench = false, machines = 3))
        assertThat(lines).contains(WhyLine.Schedule(3, 45))
    }

    @Test fun machinesUsedCountsDistinctConfirmedMachineAndCableExercises() {
        val day = { ids: List<String> -> PlanDay("Full body", listOf("bike_5min"), ids.map { PlanExercise(it, 3, "8-12", 90) }) }
        val plan = samplePlanOf(
            listOf(
                day(listOf("lat_pulldown", "seated_row_machine", "clamshell")),
                day(listOf("lat_pulldown", "leg_press")),
            ),
        )
        // leg_press is a machine but not confirmed; bike_5min is a warm-up; clamshell is a mat move.
        val confirmed = setOf("lat_pulldown", "seated_row_machine", "clamshell", "bike_5min")
        assertThat(PlanExplanation.machinesUsed(plan, PlanTestData.byId, confirmed)).isEqualTo(2)
        assertThat(PlanExplanation.machinesUsed(plan, PlanTestData.byId, emptySet())).isEqualTo(0)
    }

    private fun samplePlanOf(days: List<PlanDay>) = com.company.gymme.testing.samplePlan().copy(days = days)
}
