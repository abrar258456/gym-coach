package com.company.gymme.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.gym.equipmentSummary
import com.company.gymme.plan.model.GoalClass
import com.company.gymme.plan.model.WhyLine
import com.company.gymme.profile.model.labelRes
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.theme.GymTheme
import java.util.Locale

/**
 * "Why this plan?": one short paragraph per line. With [collapsedCount] set and more lines than that, only the
 * first [collapsedCount] are shown until [expanded]; [onToggle] switches "Show all" / "Show less".
 */
@Composable
fun WhyThisPlanCard(
    lines: List<WhyLine>,
    modifier: Modifier = Modifier,
    collapsedCount: Int? = null,
    expanded: Boolean = false,
    onToggle: () -> Unit = {},
) {
    val limit = collapsedCount?.takeIf { lines.size > it }
    val collapsible = limit != null
    val shown = if (limit != null && !expanded) lines.take(limit) else lines
    GymCard(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.why_title), style = MaterialTheme.typography.titleMedium)
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            shown.forEach { line ->
                Text(text(line), style = MaterialTheme.typography.bodyMedium, color = GymTheme.colors.textDim)
            }
        }
        if (collapsible) {
            TextButton(onClick = onToggle, modifier = Modifier.heightIn(min = 48.dp).padding(top = 4.dp)) {
                Text(
                    stringResource(if (expanded) R.string.why_show_less else R.string.why_show_all),
                    color = GymTheme.colors.accentText,
                )
            }
        }
    }
}

@Composable
private fun text(line: WhyLine): String = when (line) {
    is WhyLine.Goal -> stringResource(
        if (line.goal == GoalClass.MUSCLE) R.string.why_goal_muscle else R.string.why_goal_lean,
        PlanLabels.reps(line.reps).text(),
        number(line.restSec),
    )
    is WhyLine.Stage -> stringResource(
        R.string.why_phase,
        number(line.stage),
        // Mid-sentence after "Stage N:": lower case (Arabic is caseless).
        stringResource(PlanLabels.phase(line.phase)).replaceFirstChar { it.lowercase() },
    )
    is WhyLine.Focus -> if (line.areas.isEmpty()) {
        stringResource(R.string.why_balanced)
    } else {
        stringResource(R.string.why_focus, joined(line.areas.map { stringResource(it.labelRes()) }, capitalizeFirst = false))
    }
    is WhyLine.Schedule ->
        pluralStringResource(R.plurals.why_schedule, line.days, number(line.days), number(line.minutes))
    is WhyLine.Age -> stringResource(R.string.why_age, number(line.maxSets))
    WhyLine.KneeFriendly -> stringResource(R.string.why_knee)
    is WhyLine.Injuries ->
        stringResource(R.string.why_injuries, joined(line.injuries.map { stringResource(it.labelRes()) }, capitalizeFirst = true))
    is WhyLine.Equipment -> {
        // Mid-sentence after "Your gym:": lower case, unlike the standalone gym card (Arabic is caseless).
        val gym = equipmentSummary(line.dumbbellsMaxKg, line.mats, line.bench).replaceFirstChar { it.lowercase() }
        val text = if (line.machines > 0) {
            gym + stringResource(R.string.gym_card_separator) +
                pluralStringResource(R.plurals.why_machines, line.machines, number(line.machines))
        } else {
            gym
        }
        stringResource(R.string.why_equipment, text)
    }
    is WhyLine.StartingLoads -> stringResource(if (line.weightKnown) R.string.why_loads else R.string.why_loads_missing)
    WhyLine.LearningWeeks -> stringResource(R.string.why_learning)
}

// Area and injury labels are titles ("Lower back"); inside a sentence they read in lower case after the first word.
@Composable
private fun joined(labels: List<String>, capitalizeFirst: Boolean): String {
    val words = labels.mapIndexed { i, label -> if (i == 0 && capitalizeFirst) label else label.lowercase() }
    if (words.size < 2) return words.joinToString("")
    // "a, b and c": the last pair takes the language's "and".
    return words.dropLast(1).joinToString(stringResource(R.string.list_separator)) +
        stringResource(R.string.list_last_separator) + words.last()
}

// Latin digits in every language.
private fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)
