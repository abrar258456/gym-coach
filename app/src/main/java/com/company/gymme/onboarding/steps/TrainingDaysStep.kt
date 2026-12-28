package com.company.gymme.onboarding.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.onboarding.OnboardingUiState
import com.company.gymme.profile.model.ProfileRules
import com.company.gymme.profile.model.fullLabelRes
import com.company.gymme.profile.model.shortLabelRes
import com.company.gymme.ui.ChoiceChips
import com.company.gymme.ui.kit.SegmentedChoice
import java.time.DayOfWeek

data class TrainingDaysActions(val onDay: (DayOfWeek) -> Unit, val onSessionMinutes: (Int) -> Unit)

@Composable
fun TrainingDaysStep(state: OnboardingUiState, actions: TrainingDaysActions, modifier: Modifier = Modifier) {
    val valid = if (state.wideTrainingDays) {
        ProfileRules.isValidTrainingDays(state.draft.trainingDays)
    } else {
        ProfileRules.isChoosableTrainingDays(state.draft.trainingDays)
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.step_training_days), style = MaterialTheme.typography.headlineMedium)
        ChoiceChips(
            options = DayOfWeek.entries,
            selected = state.draft.trainingDays,
            label = { stringResource(it.shortLabelRes()) },
            onToggle = actions.onDay,
            description = { stringResource(it.fullLabelRes()) },
        )
        Text(
            stringResource(if (state.wideTrainingDays) R.string.days_rule_wide else R.string.days_rule),
            style = MaterialTheme.typography.bodyMedium,
            color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
        Text(
            stringResource(R.string.session_length_title),
            style = MaterialTheme.typography.titleMedium,
        )
        SegmentedChoice(
            options = ProfileRules.SESSION_MINUTES,
            selected = state.draft.sessionMinutes,
            label = { stringResource(R.string.session_length_option, it.toString()) },
            onSelect = actions.onSessionMinutes,
        )
        Text(stringResource(R.string.level_line), style = MaterialTheme.typography.bodyMedium)
    }
}
