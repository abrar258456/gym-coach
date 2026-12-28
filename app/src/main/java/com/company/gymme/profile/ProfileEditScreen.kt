package com.company.gymme.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.company.gymme.R
import com.company.gymme.onboarding.steps.AboutYouActions
import com.company.gymme.onboarding.steps.AboutYouStep
import com.company.gymme.onboarding.steps.GoalsActions
import com.company.gymme.onboarding.steps.GoalsStep
import com.company.gymme.onboarding.steps.InjuriesActions
import com.company.gymme.onboarding.steps.InjuriesStep
import com.company.gymme.onboarding.steps.TrainingDaysActions
import com.company.gymme.onboarding.steps.TrainingDaysStep
import com.company.gymme.profile.model.Profile

/** Edits one section of [profile] with the matching onboarding step; Save is enabled only when valid. */
@Composable
fun ProfileEditScreen(
    section: ProfileSection,
    profile: Profile?,
    onSave: (Profile) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileEditViewModel = hiltViewModel(),
) {
    LaunchedEffect(profile) { if (profile != null) viewModel.start(profile, section) }
    val form by viewModel.form.collectAsStateWithLifecycle()
    val current = form ?: return
    val state = current.toUiState()

    Column(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp)) {
            when (section) {
                ProfileSection.ABOUT_YOU -> AboutYouStep(
                    state,
                    AboutYouActions(
                        onName = viewModel::onName, onSex = viewModel::onSex, onAge = viewModel::onAge,
                        onHeight = viewModel::onHeight, onWeight = viewModel::onWeight, onWaist = viewModel::onWaist,
                    ),
                )
                ProfileSection.GOALS -> GoalsStep(
                    state, GoalsActions(onGoal = viewModel::toggleGoal, onFocus = viewModel::toggleFocus),
                )
                ProfileSection.INJURIES -> InjuriesStep(
                    state, InjuriesActions(onInjury = viewModel::toggleInjury, onNone = viewModel::clearInjuries),
                )
                ProfileSection.TRAINING_DAYS -> TrainingDaysStep(
                    state, TrainingDaysActions(onDay = viewModel::toggleDay, onSessionMinutes = viewModel::onSessionMinutes),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Text(stringResource(R.string.action_cancel))
            }
            Button(
                onClick = { onSave(current.toProfile()) },
                enabled = current.isValid,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.action_save)) }
        }
    }
}
