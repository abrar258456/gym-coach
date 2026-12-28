package com.company.gymme.auth

import com.company.gymme.locale.AppLanguage
import com.company.gymme.testing.FakeAuthRepository
import com.company.gymme.testing.FakeLocaleManager
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    private val fake = FakeAuthRepository()
    private val locale = FakeLocaleManager()
    private lateinit var vm: AuthViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = AuthViewModel(fake, locale)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun fill(email: String = "a@b.co", password: String = "secret1", confirm: String = password) {
        vm.onEmail(email); vm.onPassword(password); vm.onConfirm(confirm)
    }

    @Test fun invalidEmailBlocksSignUpWithoutCallingFirebase() {
        fill(email = "nope")
        vm.signUp()
        assertThat(vm.uiState.value.formError).isEqualTo(FormError.EMAIL_INVALID)
        assertThat(fake.calls).isEmpty()
    }

    @Test fun shortPasswordBlocksSignUp() {
        fill(password = "12345")
        vm.signUp()
        assertThat(vm.uiState.value.formError).isEqualTo(FormError.PASSWORD_TOO_SHORT)
        assertThat(fake.calls).isEmpty()
    }

    @Test fun mismatchedConfirmBlocksSignUp() {
        fill(password = "secret1", confirm = "secret2")
        vm.signUp()
        assertThat(vm.uiState.value.formError).isEqualTo(FormError.PASSWORDS_DIFFER)
        assertThat(fake.calls).isEmpty()
    }

    @Test fun signUpTrimsEmailAndCallsRepository() {
        fill(email = " a@b.co ")
        vm.signUp()
        assertThat(fake.calls).containsExactly("signUp:a@b.co")
        assertThat(vm.uiState.value.busy).isFalse()
    }

    @Test fun failureShowsMappedError() {
        fake.result = AuthResult.Failure(AuthError.EMAIL_IN_USE)
        fill()
        vm.signUp()
        assertThat(vm.uiState.value.authError).isEqualTo(AuthError.EMAIL_IN_USE)
        assertThat(vm.uiState.value.busy).isFalse()
    }

    @Test fun signInDoesNotCheckConfirmOrLength() {
        fill(password = "1", confirm = "")
        vm.signIn()
        assertThat(fake.calls).containsExactly("signIn:a@b.co")
    }

    @Test fun editingClearsErrors() {
        fill(email = "nope")
        vm.signUp()
        vm.onEmail("a@b.co")
        assertThat(vm.uiState.value.formError).isNull()
    }

    @Test fun resetNeedsValidEmailThenSetsResetSent() {
        vm.onEmail("bad")
        vm.sendReset()
        assertThat(vm.uiState.value.formError).isEqualTo(FormError.EMAIL_INVALID)
        assertThat(fake.calls).isEmpty()
        vm.onEmail("a@b.co")
        vm.sendReset()
        assertThat(fake.calls).containsExactly("reset:a@b.co")
        assertThat(vm.uiState.value.resetSent).isTrue()
    }

    @Test fun toStringMasksPassword() {
        fill(password = "hunter2xyz")
        assertThat(vm.uiState.value.toString()).doesNotContain("hunter2xyz")
    }

    @Test fun languageChoiceAppliesLocale() {
        vm.onLanguage(AppLanguage.FRENCH)
        assertThat(locale.applied).containsExactly(AppLanguage.FRENCH)
        assertThat(vm.uiState.value.language).isEqualTo(AppLanguage.FRENCH)
    }

    @Test fun everyAuthErrorHasAMessage() {
        AuthError.entries.forEach { assertThat(it.messageRes()).isNotEqualTo(0) }
    }
}
