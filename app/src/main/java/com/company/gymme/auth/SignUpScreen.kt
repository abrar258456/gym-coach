package com.company.gymme.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.ui.PasswordField

@Composable
fun SignUpScreen(
    state: AuthUiState,
    onEmail: (String) -> Unit,
    onPassword: (String) -> Unit,
    onConfirm: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.action_create_account), style = MaterialTheme.typography.headlineMedium)
        EmailField(state, onEmail)
        PasswordField(
            value = state.password,
            onValueChange = onPassword,
            label = stringResource(R.string.field_password),
            isError = state.formError == FormError.PASSWORD_TOO_SHORT,
            imeAction = ImeAction.Next,
            modifier = Modifier.fillMaxWidth(),
        )
        PasswordField(
            value = state.confirm,
            onValueChange = onConfirm,
            label = stringResource(R.string.field_confirm_password),
            isError = state.formError == FormError.PASSWORDS_DIFFER,
            modifier = Modifier.fillMaxWidth(),
        )
        AuthMessages(state)
        Button(
            onClick = onSubmit,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text(stringResource(R.string.action_sign_up)) }
    }
}
