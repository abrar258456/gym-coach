package com.company.gymme.auth

import kotlinx.coroutines.flow.StateFlow

enum class AuthError { INVALID_EMAIL, WEAK_PASSWORD, EMAIL_IN_USE, WRONG_CREDENTIALS, TOO_MANY_ATTEMPTS, NO_NETWORK, UNKNOWN }

sealed interface AuthResult {
    data object Success : AuthResult
    data class Failure(val error: AuthError) : AuthResult
}

interface AuthRepository {
    /** Driven by FirebaseAuth.AuthStateListener. */
    val currentUid: StateFlow<String?>
    suspend fun signUp(email: String, password: String): AuthResult
    suspend fun signIn(email: String, password: String): AuthResult
    suspend fun sendPasswordReset(email: String): AuthResult
    fun signOut()
}
