package com.company.gymme.onboarding.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.onboarding.OnboardingUiState
import com.company.gymme.profile.model.Injury
import com.company.gymme.profile.model.labelRes
import com.company.gymme.ui.ChoiceChips

data class InjuriesActions(
    val onInjury: (Injury) -> Unit,
    val onNone: () -> Unit,
)

@Composable
fun InjuriesStep(state: OnboardingUiState, actions: InjuriesActions, modifier: Modifier = Modifier) {
    val noneSelected = state.draft.injuriesAnswered && state.draft.injuries.isEmpty()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.step_injuries), style = MaterialTheme.typography.headlineMedium)
        ChoiceChips(
            options = Injury.entries,
            selected = state.draft.injuries,
            label = { stringResource(it.labelRes()) },
            onToggle = actions.onInjury,
        )
        FilterChip(
            selected = noneSelected,
            onClick = actions.onNone,
            label = { Text(stringResource(R.string.injury_none)) },
            modifier = Modifier.heightIn(min = 52.dp),
        )
        Text(stringResource(R.string.injury_note), style = MaterialTheme.typography.bodyMedium)
    }
}
