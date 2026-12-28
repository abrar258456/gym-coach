package com.company.gymme.auth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.company.gymme.R

@Composable
internal fun EmailField(state: AuthUiState, onEmail: (String) -> Unit) {
    OutlinedTextField(
        value = state.email,
        onValueChange = onEmail,
        label = { Text(stringResource(R.string.field_email)) },
        singleLine = true,
        isError = state.formError == FormError.EMAIL_INVALID,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Shows the current form/auth error, or the "reset e-mail sent" notice. */
@Composable
internal fun AuthMessages(state: AuthUiState) {
    Column {
        state.formError?.let { Text(stringResource(it.messageRes()), color = MaterialTheme.colorScheme.error) }
        state.authError?.let { Text(stringResource(it.messageRes()), color = MaterialTheme.colorScheme.error) }
        if (state.resetSent) Text(stringResource(R.string.reset_sent))
    }
}
