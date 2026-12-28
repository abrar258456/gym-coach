package com.company.gymme.onboarding.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import com.company.gymme.ui.kit.GymCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.ui.theme.GymTheme
import com.company.gymme.onboarding.OnboardingStep
import com.company.gymme.onboarding.OnboardingUiState
import com.company.gymme.profile.model.formatWeightKg
import com.company.gymme.profile.model.labelRes
import com.company.gymme.profile.model.shortLabelRes
import java.time.DayOfWeek

/** Read-only recap; each section is tappable to jump back to its step. */
@Composable
fun SummaryStep(state: OnboardingUiState, onEdit: (OnboardingStep) -> Unit, modifier: Modifier = Modifier) {
    val d = state.draft
    val about = buildList {
        add(d.name.orEmpty())
        d.sex?.let { add(stringResource(it.labelRes())) }
        d.age?.let { add(stringResource(R.string.summary_age, it.toString())) }
        d.heightCm?.let { add(stringResource(R.string.summary_height, it.toString())) }
        d.weightKg?.let { add(stringResource(R.string.summary_weight, formatWeightKg(it))) }
        d.waistCm?.let { add(stringResource(R.string.summary_waist, it.toString())) }
    }.joinToString(" · ")
    val goals = labels(d.goals.sorted().map { it.labelRes() })
    val focus = labels(d.focusAreas.sorted().map { it.labelRes() })
    val injuries = if (d.injuries.isEmpty()) {
        stringResource(R.string.injury_none)
    } else {
        labels(d.injuries.sorted().map { it.labelRes() })
    }
    val days = labels(d.trainingDays.sortedBy(DayOfWeek::getValue).map { it.shortLabelRes() })

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.step_summary), style = MaterialTheme.typography.headlineMedium)
        SummarySection(stringResource(R.string.step_about_you), about) { onEdit(OnboardingStep.ABOUT_YOU) }
        SummarySection(stringResource(R.string.step_goals), goals) { onEdit(OnboardingStep.GOALS) }
        SummarySection(stringResource(R.string.step_focus_areas), focus) { onEdit(OnboardingStep.GOALS) }
        SummarySection(stringResource(R.string.step_injuries), injuries) { onEdit(OnboardingStep.INJURIES) }
        SummarySection(stringResource(R.string.step_training_days), days) { onEdit(OnboardingStep.TRAINING_DAYS) }
        Text(stringResource(R.string.level_line), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun labels(res: List<Int>): String =
    res.map { stringResource(it) }.joinToString(stringResource(R.string.list_separator))

@Composable
private fun SummarySection(title: String, value: String, onClick: () -> Unit) {
    GymCard(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = GymTheme.colors.accentText)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
