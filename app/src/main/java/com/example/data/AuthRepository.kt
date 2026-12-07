package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val AUTH_TAG = "PhonePassAuth"

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun signUpWithPhoneAndPassword(
    displayName: String,
    e164Phone: String,
    password: String,
    confirmPassword: String,
    scope: CoroutineScope,
    onSuccess: (displayName: String, e164Phone: String) -> Unit,
    onError: (String) -> Unit
) {
    val cleanName = displayName.trim()
    if (cleanName.isEmpty()) {
        onError("Please enter your name.")
        return
    }
    if (e164Phone !in ALLOWED_E164_PHONES) {
        onError("This phone number is not authorized for Mew Chat.")
        return
    }
    if (password.length < 6) {
        onError("Password must be at least 6 characters.")
        return
    }
    if (password != confirmPassword) {
        onError("Passwords do not match.")
        return
    }

    val email = phoneToAuthEmail(e164Phone)
    scope.launch {
        try {
            val result = Firebase.auth.createUserWithEmailAndPassword(email, password).await()
            val user = result.user
            if (user != null) {
                runCatching {
                    val profileUpdates = userProfileChangeRequest {
                        this.displayName = cleanName.take(30)
                    }
                    user.updateProfile(profileUpdates).await()
                }
            }
            onSuccess(cleanName.take(30), e164Phone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthUserCollisionException) {
            Log.w(AUTH_TAG, "Account already exists for $e164Phone", e)
            onError("This phone number is already registered. Please use Login.")
        } catch (e: FirebaseAuthWeakPasswordException) {
            Log.w(AUTH_TAG, "Weak password", e)
            onError("Password is too weak. Please use at least 6 characters.")
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Sign up failed", e)
            onError(e.localizedMessage ?: "Sign up failed. Please try again.")
        }
    }
}

fun signInWithPhoneAndPassword(
    e164Phone: String,
    password: String,
    scope: CoroutineScope,
    onSuccess: (e164Phone: String) -> Unit,
    onError: (String) -> Unit
) {
    if (e164Phone !in ALLOWED_E164_PHONES) {
        onError("This phone number is not authorized for Mew Chat.")
        return
    }
    if (password.isEmpty()) {
        onError("Please enter your password.")
        return
    }

    val email = phoneToAuthEmail(e164Phone)
    scope.launch {
        try {
            Firebase.auth.signInWithEmailAndPassword(email, password).await()
            onSuccess(e164Phone)
        } catch (e: CancellationException) {
            throw e
        } catch (_: FirebaseAuthInvalidUserException) {
            onError("No account found for this phone number. Please Sign Up first.")
        } catch (_: FirebaseAuthInvalidCredentialsException) {
            onError("Incorrect phone number or password.")
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Login failed", e)
            val msg = e.localizedMessage.orEmpty()
            if ("INVALID_LOGIN_CREDENTIALS" in msg || "wrong-password" in msg) {
                onError("Incorrect phone number or password.")
            } else {
                onError(msg.ifBlank { "Login failed. Please try again." })
            }
        }
    }
}

fun signOutUser(
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            Firebase.auth.signOut()
            onSignOutComplete()
        }
    }
}
