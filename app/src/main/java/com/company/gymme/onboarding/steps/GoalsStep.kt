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
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.Goal
import com.company.gymme.profile.model.labelRes
import com.company.gymme.ui.ChoiceChips

data class GoalsActions(
    val onGoal: (Goal) -> Unit,
    val onFocus: (FocusArea) -> Unit,
)

@Composable
fun GoalsStep(state: OnboardingUiState, actions: GoalsActions, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.step_goals), style = MaterialTheme.typography.headlineMedium)
        ChoiceChips(
            options = Goal.entries,
            selected = state.draft.goals,
            label = { stringResource(it.labelRes()) },
            onToggle = actions.onGoal,
        )
        Text(stringResource(R.string.step_focus_areas), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.focus_hint), style = MaterialTheme.typography.bodyMedium)
        ChoiceChips(
            options = FocusArea.entries,
            selected = state.draft.focusAreas,
            label = { stringResource(it.labelRes()) },
            onToggle = actions.onFocus,
        )
    }
}
