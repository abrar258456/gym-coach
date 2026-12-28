package com.company.gymme.auth

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException

object AuthErrorMapper {
    fun map(t: Throwable): AuthError = when (t) {
        is FirebaseTooManyRequestsException -> AuthError.TOO_MANY_ATTEMPTS
        is FirebaseNetworkException -> AuthError.NO_NETWORK
        is FirebaseAuthException -> when (t.errorCode) {
            "ERROR_INVALID_EMAIL" -> AuthError.INVALID_EMAIL
            "ERROR_WEAK_PASSWORD" -> AuthError.WEAK_PASSWORD
            "ERROR_EMAIL_ALREADY_IN_USE" -> AuthError.EMAIL_IN_USE
            "ERROR_INVALID_CREDENTIAL",
            "ERROR_WRONG_PASSWORD",
            "ERROR_USER_NOT_FOUND",
            "ERROR_INVALID_LOGIN_CREDENTIALS" -> AuthError.WRONG_CREDENTIALS
            "ERROR_TOO_MANY_REQUESTS" -> AuthError.TOO_MANY_ATTEMPTS
            else -> AuthError.UNKNOWN
        }
        else -> AuthError.UNKNOWN
    }
}
