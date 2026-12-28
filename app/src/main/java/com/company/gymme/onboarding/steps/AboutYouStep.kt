package com.company.gymme.onboarding.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.onboarding.OnboardingUiState
import com.company.gymme.profile.model.NumberInput
import com.company.gymme.profile.model.ProfileRules
import com.company.gymme.profile.model.Sex
import com.company.gymme.profile.model.labelRes
import com.company.gymme.ui.ChoiceChips
import com.company.gymme.ui.NumberStepper

data class AboutYouActions(
    val onName: (String) -> Unit,
    val onSex: (Sex) -> Unit,
    val onAge: (String) -> Unit,
    val onHeight: (String) -> Unit,
    val onWeight: (String) -> Unit,
    val onWaist: (String) -> Unit,
)

@Composable
fun AboutYouStep(state: OnboardingUiState, actions: AboutYouActions, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.step_about_you), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(
            value = state.nameInput,
            onValueChange = actions.onName,
            label = { Text(stringResource(R.string.field_first_name)) },
            singleLine = true,
            isError = state.nameInput.isNotEmpty() && state.draft.name == null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
        )
        Text(stringResource(R.string.field_sex), style = MaterialTheme.typography.titleMedium)
        ChoiceChips(
            options = Sex.entries,
            selected = setOfNotNull(state.draft.sex),
            label = { stringResource(it.labelRes()) },
            onToggle = actions.onSex,
        )
        NumberStepper(
            value = state.ageInput,
            onValueChange = actions.onAge,
            step = 1.0,
            range = ProfileRules.AGE.first.toDouble()..ProfileRules.AGE.last.toDouble(),
            label = stringResource(R.string.field_age),
            unit = null,
            initial = 25.0,
            isError = state.ageInput.isNotEmpty() && state.draft.age == null,
        )
        NumberStepper(
            value = state.heightInput,
            onValueChange = actions.onHeight,
            step = 1.0,
            range = ProfileRules.HEIGHT_CM.first.toDouble()..ProfileRules.HEIGHT_CM.last.toDouble(),
            label = stringResource(R.string.field_height),
            unit = stringResource(R.string.unit_cm),
            initial = 170.0,
            isError = state.heightInput.isNotEmpty() && state.draft.heightCm == null,
        )
        NumberStepper(
            value = state.weightInput,
            onValueChange = actions.onWeight,
            step = 0.5,
            range = ProfileRules.WEIGHT_KG,
            label = stringResource(R.string.field_weight_optional),
            unit = stringResource(R.string.unit_kg),
            initial = 70.0,
            isError = state.weightInput.isNotBlank() &&
                NumberInput.parseDecimal(state.weightInput, ProfileRules.WEIGHT_KG) == null,
        )
        NumberStepper(
            value = state.waistInput,
            onValueChange = actions.onWaist,
            step = 1.0,
            range = ProfileRules.WAIST_CM.first.toDouble()..ProfileRules.WAIST_CM.last.toDouble(),
            label = stringResource(R.string.field_waist_optional),
            unit = stringResource(R.string.unit_cm),
            initial = 80.0,
            isError = state.waistInput.isNotBlank() && state.draft.waistCm == null,
        )
    }
}
