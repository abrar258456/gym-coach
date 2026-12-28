package com.company.gymme.plan.model

import com.company.gymme.profile.model.Goal
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FoodTipsTest {
    @Test fun eachGoalHasItsTipsAndSleepComesLast() {
        assertThat(FoodTips.forGoals(setOf(Goal.LOSE_FAT))).containsExactly(
            FoodTip.SMALL_DEFICIT, FoodTip.WALK_DAILY, FoodTip.DRINKS_AND_SNACKS, FoodTip.SLEEP,
        ).inOrder()
        assertThat(FoodTips.forGoals(setOf(Goal.BUILD_MUSCLE)))
            .containsExactly(FoodTip.EAT_ENOUGH, FoodTip.PROTEIN, FoodTip.SLEEP).inOrder()
        assertThat(FoodTips.forGoals(setOf(Goal.GET_STRONGER)))
            .containsExactly(FoodTip.EAT_ENOUGH, FoodTip.PROTEIN, FoodTip.SLEEP).inOrder()
        assertThat(FoodTips.forGoals(setOf(Goal.TONE)))
            .containsExactly(FoodTip.NO_DIET, FoodTip.CORE_POSTURE, FoodTip.WATER_AND_FIBRE, FoodTip.SLEEP).inOrder()
    }

    @Test fun severalGoalsShowEachTipOnce() {
        val all = FoodTips.forGoals(Goal.entries.toSet())
        assertThat(all).containsNoDuplicates()
        assertThat(all.last()).isEqualTo(FoodTip.SLEEP)
        assertThat(FoodTips.forGoals(setOf(Goal.BUILD_MUSCLE, Goal.GET_STRONGER)))
            .containsExactly(FoodTip.EAT_ENOUGH, FoodTip.PROTEIN, FoodTip.SLEEP).inOrder()
    }

    @Test fun noDietIsNeverShownWithTheFatLossDeficit() {
        val tips = FoodTips.forGoals(setOf(Goal.TONE, Goal.LOSE_FAT))
        assertThat(tips).contains(FoodTip.SMALL_DEFICIT)
        assertThat(tips).doesNotContain(FoodTip.NO_DIET)
        assertThat(tips).contains(FoodTip.CORE_POSTURE)
    }

    @Test fun noGoalStillGetsSleep() {
        assertThat(FoodTips.forGoals(emptySet())).containsExactly(FoodTip.SLEEP)
    }
}
