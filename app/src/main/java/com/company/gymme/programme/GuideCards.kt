package com.company.gymme.programme

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.plan.model.FoodTip
import com.company.gymme.ui.kit.GymCard

/** The "How to pick the weight" advice, shared by the Programme card and the logger's dialog. */
@Composable
fun WeightTips(modifier: Modifier = Modifier) {
    Tips(WEIGHT_TIPS.map { stringResource(it) }, modifier)
}

/** "How to pick the weight", below the days of the Programme. */
@Composable
fun PickWeightCard(modifier: Modifier = Modifier) {
    GymCard(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.weight_card_title), style = MaterialTheme.typography.titleMedium)
        WeightTips(Modifier.padding(top = 8.dp))
    }
}

/** "Food and sleep": [tips] for the profile's goals, each once; never a calorie or gram number. */
@Composable
fun FoodSleepCard(tips: List<FoodTip>, modifier: Modifier = Modifier) {
    GymCard(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.food_card_title), style = MaterialTheme.typography.titleMedium)
        Tips(tips.map { stringResource(it.textRes()) }, Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Tips(lines: List<String>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lines.forEach { Text(stringResource(R.string.tip_bullet, it), style = MaterialTheme.typography.bodyMedium) }
    }
}

private val WEIGHT_TIPS = listOf(
    R.string.weight_card_reps,
    R.string.weight_card_step,
    R.string.weight_card_side,
    R.string.weight_card_pain,
)

@StringRes
private fun FoodTip.textRes(): Int = when (this) {
    FoodTip.SMALL_DEFICIT -> R.string.food_tip_small_deficit
    FoodTip.WALK_DAILY -> R.string.food_tip_walk_daily
    FoodTip.DRINKS_AND_SNACKS -> R.string.food_tip_drinks_and_snacks
    FoodTip.EAT_ENOUGH -> R.string.food_tip_eat_enough
    FoodTip.PROTEIN -> R.string.food_tip_protein
    FoodTip.NO_DIET -> R.string.food_tip_no_diet
    FoodTip.CORE_POSTURE -> R.string.food_tip_core_posture
    FoodTip.WATER_AND_FIBRE -> R.string.food_tip_water_and_fibre
    FoodTip.SLEEP -> R.string.food_tip_sleep
}
