package com.company.gymme.onboarding

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.company.gymme.R
import com.company.gymme.data.local.OnboardingDraftEntity
import com.company.gymme.navigation.AppStartViewModel
import com.company.gymme.onboarding.steps.AboutYouActions
import com.company.gymme.onboarding.steps.AboutYouStep
import com.company.gymme.onboarding.steps.GoalsActions
import com.company.gymme.onboarding.steps.GoalsStep
import com.company.gymme.onboarding.steps.InjuriesActions
import com.company.gymme.onboarding.steps.InjuriesStep
import com.company.gymme.onboarding.steps.SummaryStep
import com.company.gymme.onboarding.steps.TrainingDaysActions
import com.company.gymme.onboarding.steps.TrainingDaysStep

private const val STEP_COUNT = 6

@Composable
fun OnboardingScreen(
    prefill: OnboardingDraftEntity?,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
    appStart: AppStartViewModel = hiltViewModel(LocalActivity.current as ComponentActivity),
) {
    LaunchedEffect(Unit) { viewModel.start(prefill) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (!state.loaded) return

    val isFirst = state.step == OnboardingStep.ABOUT_YOU
    BackHandler(enabled = !isFirst) { viewModel.back() }

    Column(modifier = modifier.fillMaxSize()) {
        LinearProgressIndicator(
            progress = { state.step.number / STEP_COUNT.toFloat() },
            modifier = Modifier.fillMaxWidth(),
        )
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp),
        ) {
            when (state.step) {
                OnboardingStep.ABOUT_YOU -> AboutYouStep(
                    state,
                    AboutYouActions(
                        onName = viewModel::onName, onSex = viewModel::onSex, onAge = viewModel::onAge,
                        onHeight = viewModel::onHeight, onWeight = viewModel::onWeight, onWaist = viewModel::onWaist,
                    ),
                )
                OnboardingStep.GOALS -> GoalsStep(
                    state, GoalsActions(onGoal = viewModel::toggleGoal, onFocus = viewModel::toggleFocus),
                )
                OnboardingStep.INJURIES -> InjuriesStep(
                    state, InjuriesActions(onInjury = viewModel::toggleInjury, onNone = viewModel::chooseNoInjury),
                )
                OnboardingStep.TRAINING_DAYS -> TrainingDaysStep(
                    state, TrainingDaysActions(onDay = viewModel::toggleDay, onSessionMinutes = viewModel::onSessionMinutes),
                )
                OnboardingStep.SUMMARY -> SummaryStep(state, onEdit = viewModel::goTo)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isFirst) {
                TextButton(
                    onClick = appStart::signOut,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) { Text(stringResource(R.string.action_sign_out)) }
            } else {
                OutlinedButton(
                    onClick = viewModel::back,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) { Text(stringResource(R.string.action_back)) }
            }
            val last = state.step == OnboardingStep.SUMMARY
            Button(
                onClick = if (last) viewModel::finish else viewModel::next,
                enabled = state.canGoNext && !state.saving,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) { Text(stringResource(if (last) R.string.action_lets_go else R.string.action_next)) }
        }
    }
}
