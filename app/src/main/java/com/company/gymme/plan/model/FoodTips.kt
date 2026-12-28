package com.company.gymme.plan.model

import com.company.gymme.profile.model.Goal

/** One "Food and sleep" tip; never a calorie or gram number. */
enum class FoodTip { SMALL_DEFICIT, WALK_DAILY, DRINKS_AND_SNACKS, EAT_ENOUGH, PROTEIN, NO_DIET, CORE_POSTURE, WATER_AND_FIBRE, SLEEP }

object FoodTips {
    private val BY_GOAL: Map<Goal, List<FoodTip>> = mapOf(
        Goal.LOSE_FAT to listOf(FoodTip.SMALL_DEFICIT, FoodTip.WALK_DAILY, FoodTip.DRINKS_AND_SNACKS),
        Goal.BUILD_MUSCLE to listOf(FoodTip.EAT_ENOUGH, FoodTip.PROTEIN),
        Goal.GET_STRONGER to listOf(FoodTip.EAT_ENOUGH, FoodTip.PROTEIN),
        Goal.TONE to listOf(FoodTip.NO_DIET, FoodTip.CORE_POSTURE, FoodTip.WATER_AND_FIBRE),
    )

    /**
     * The tips for [goals], each once, in goal order, then sleep (every goal's tip). "No diet needed" is left out
     * next to the fat-loss deficit, which it would contradict.
     */
    fun forGoals(goals: Set<Goal>): List<FoodTip> {
        val tips = Goal.entries.filter { it in goals }.flatMap { BY_GOAL.getValue(it) }.distinct()
            .filterNot { it == FoodTip.NO_DIET && Goal.LOSE_FAT in goals }
        return tips + FoodTip.SLEEP
    }
}
