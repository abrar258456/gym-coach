package com.company.gymme.auth

import com.google.common.truth.Truth.assertThat
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import android.app.Application
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class AuthErrorMapperTest {
    private fun code(c: String) = AuthErrorMapper.map(FirebaseAuthException(c, "msg"))

    @Test fun invalidEmail() = assertThat(code("ERROR_INVALID_EMAIL")).isEqualTo(AuthError.INVALID_EMAIL)
    @Test fun weakPassword() = assertThat(code("ERROR_WEAK_PASSWORD")).isEqualTo(AuthError.WEAK_PASSWORD)
    @Test fun emailInUse() = assertThat(code("ERROR_EMAIL_ALREADY_IN_USE")).isEqualTo(AuthError.EMAIL_IN_USE)
    @Test fun invalidCredential() = assertThat(code("ERROR_INVALID_CREDENTIAL")).isEqualTo(AuthError.WRONG_CREDENTIALS)
    @Test fun wrongPassword() = assertThat(code("ERROR_WRONG_PASSWORD")).isEqualTo(AuthError.WRONG_CREDENTIALS)
    @Test fun userNotFound() = assertThat(code("ERROR_USER_NOT_FOUND")).isEqualTo(AuthError.WRONG_CREDENTIALS)
    @Test fun invalidLoginCredentials() = assertThat(code("ERROR_INVALID_LOGIN_CREDENTIALS")).isEqualTo(AuthError.WRONG_CREDENTIALS)
    @Test fun tooManyRequestsCode() = assertThat(code("ERROR_TOO_MANY_REQUESTS")).isEqualTo(AuthError.TOO_MANY_ATTEMPTS)
    @Test fun tooManyRequestsException() =
        assertThat(AuthErrorMapper.map(FirebaseTooManyRequestsException("x"))).isEqualTo(AuthError.TOO_MANY_ATTEMPTS)
    @Test fun network() = assertThat(AuthErrorMapper.map(FirebaseNetworkException("x"))).isEqualTo(AuthError.NO_NETWORK)
    @Test fun unknownAuthCode() = assertThat(code("ERROR_SOMETHING")).isEqualTo(AuthError.UNKNOWN)
    @Test fun otherThrowable() = assertThat(AuthErrorMapper.map(IllegalStateException())).isEqualTo(AuthError.UNKNOWN)
}
