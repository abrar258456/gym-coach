package com.company.gymme.auth

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

class FirebaseAuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
) : AuthRepository {

    private val uid = MutableStateFlow(auth.currentUser?.uid)
    override val currentUid: StateFlow<String?> = uid

    init {
        // Singleton lifetime: the listener is intentionally never removed.
        auth.addAuthStateListener { uid.value = it.currentUser?.uid }
    }

    override suspend fun signUp(email: String, password: String): AuthResult =
        run { auth.createUserWithEmailAndPassword(email.trim(), password).await() }

    override suspend fun signIn(email: String, password: String): AuthResult =
        run { auth.signInWithEmailAndPassword(email.trim(), password).await() }

    override suspend fun sendPasswordReset(email: String): AuthResult =
        run(hideUnknownAccount = true) { auth.sendPasswordResetEmail(email.trim()).await() }

    override fun signOut() = auth.signOut()

    private suspend fun run(
        hideUnknownAccount: Boolean = false,
        block: suspend () -> Unit,
    ): AuthResult = try {
        block()
        AuthResult.Success
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (hideUnknownAccount && e is FirebaseAuthException && e.errorCode == "ERROR_USER_NOT_FOUND") {
            AuthResult.Success
        } else {
            AuthResult.Failure(AuthErrorMapper.map(e))
        }
    }
}
