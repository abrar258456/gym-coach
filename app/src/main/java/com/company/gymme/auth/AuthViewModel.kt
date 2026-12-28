package com.company.gymme.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.company.gymme.locale.AppLanguage
import com.company.gymme.locale.AppLocaleManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class FormError { EMAIL_INVALID, PASSWORD_TOO_SHORT, PASSWORDS_DIFFER }

data class AuthUiState(
    val email: String = "",
    val password: String = "",
    val confirm: String = "",
    val busy: Boolean = false,
    val formError: FormError? = null,
    val authError: AuthError? = null,
    val resetSent: Boolean = false,
    val language: AppLanguage,
) {
    // Never leak the password into logs.
    override fun toString(): String =
        "AuthUiState(email=$email, password=***, confirm=***, busy=$busy, formError=$formError, " +
            "authError=$authError, resetSent=$resetSent, language=$language)"
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val localeManager: AppLocaleManager,
) : ViewModel() {
    private val _uiState = MutableStateFlow(AuthUiState(language = localeManager.current()))
    val uiState: StateFlow<AuthUiState> = _uiState

    private fun edit(transform: AuthUiState.() -> AuthUiState) =
        _uiState.update { it.transform().copy(formError = null, authError = null, resetSent = false) }

    fun onEmail(v: String) = edit { copy(email = v) }
    fun onPassword(v: String) = edit { copy(password = v) }
    fun onConfirm(v: String) = edit { copy(confirm = v) }

    fun onLanguage(l: AppLanguage) {
        if (l == _uiState.value.language) return
        localeManager.apply(l)
        _uiState.update { it.copy(language = l) }
    }

    fun clearErrors() = _uiState.update { it.copy(formError = null, authError = null, resetSent = false) }

    fun signUp() {
        val s = _uiState.value
        val error = when {
            !isValidEmail(s.email.trim()) -> FormError.EMAIL_INVALID
            s.password.length < MIN_PASSWORD -> FormError.PASSWORD_TOO_SHORT
            s.confirm != s.password -> FormError.PASSWORDS_DIFFER
            else -> null
        }
        if (error != null) return fail(error)
        submit { auth.signUp(s.email.trim(), s.password) }
    }

    fun signIn() {
        val s = _uiState.value
        if (!isValidEmail(s.email.trim())) return fail(FormError.EMAIL_INVALID)
        submit { auth.signIn(s.email.trim(), s.password) }
    }

    fun sendReset() {
        val s = _uiState.value
        if (!isValidEmail(s.email.trim())) return fail(FormError.EMAIL_INVALID)
        submit(onSuccess = { it.copy(resetSent = true) }) { auth.sendPasswordReset(s.email.trim()) }
    }

    private fun fail(error: FormError) = _uiState.update { it.copy(formError = error, authError = null) }

    private fun submit(
        onSuccess: (AuthUiState) -> AuthUiState = { it },
        call: suspend () -> AuthResult,
    ) {
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true, formError = null, authError = null, resetSent = false) }
        viewModelScope.launch {
            val result = call()
            // Success needs no navigation: AppStartViewModel reacts to currentUid.
            _uiState.update {
                when (result) {
                    AuthResult.Success -> onSuccess(it.copy(busy = false))
                    is AuthResult.Failure -> it.copy(busy = false, authError = result.error)
                }
            }
        }
    }

    private companion object {
        const val MIN_PASSWORD = 6
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
        fun isValidEmail(v: String) = EMAIL.matches(v)
    }
}
