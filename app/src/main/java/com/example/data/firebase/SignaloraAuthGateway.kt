package com.example.data.firebase

import android.content.Context
import android.util.Log
import com.example.domain.security.AuthSecurityManager
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

data class AuthSessionUser(
    val uid: String,
    val email: String,
    val displayName: String,
    val isEmailVerified: Boolean,
    val providerIds: List<String>
) {
    val hasPasswordProvider: Boolean
        get() = providerIds.contains(EmailAuthProvider.PROVIDER_ID)
    val hasGoogleProvider: Boolean
        get() = providerIds.contains("google.com")
}

/**
 * Abstraction over Firebase Authentication for Email/Password login, account creation,
 * password reset, password updates, and account credential linking.
 * Enables deterministic JVM/Robolectric testing without weakening production Firebase security.
 */
interface SignaloraAuthGateway {
    fun currentSessionUser(): AuthSessionUser?
    suspend fun signInWithEmailAndPassword(email: String, password: String): Result<AuthSessionUser>
    suspend fun createAccountWithEmailAndPassword(
        email: String,
        password: String,
        displayName: String
    ): Result<AuthSessionUser>
    suspend fun sendPasswordResetEmail(email: String): Result<Unit>
    suspend fun changePassword(currentPassword: String, newPassword: String): Result<Unit>
    suspend fun linkEmailPasswordToCurrentUser(email: String, newPassword: String): Result<Unit>
    suspend fun sendEmailVerification(): Result<Unit>
    suspend fun reloadCurrentUser(): Result<AuthSessionUser?>
    fun signOut()
}

class FirebaseAuthGateway(
    private val context: Context? = null,
    private val authProvider: () -> FirebaseAuth = { Firebase.auth }
) : SignaloraAuthGateway {

    private fun authOrNull(): FirebaseAuth? = runCatching { authProvider() }.getOrNull()

    private suspend fun prewarmAppCheckNonFatal() {
        runCatching {
            FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
        }
    }

    private suspend fun <T> executeWithAppCheckRetry(block: suspend () -> T): T {
        prewarmAppCheckNonFatal()
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val isStandardAuthCode = e is FirebaseAuthException && e.errorCode.uppercase() in setOf(
                "ERROR_INVALID_CREDENTIAL",
                "ERROR_WRONG_PASSWORD",
                "ERROR_USER_NOT_FOUND",
                "ERROR_INVALID_LOGIN_CREDENTIALS",
                "ERROR_OPERATION_NOT_ALLOWED",
                "ERROR_EMAIL_ALREADY_IN_USE",
                "ERROR_WEAK_PASSWORD",
                "ERROR_REQUIRES_RECENT_LOGIN",
                "ERROR_TOO_MANY_REQUESTS",
                "ERROR_USER_DISABLED",
                "ERROR_NETWORK_REQUEST_FAILED"
            )
            if (isStandardAuthCode || !isAppCheckTokenError(e)) throw e
            Log.w("AuthGateway", "Firebase Auth rejected App Check token; performing one secure refresh retry.")
            val refresh = runCatching {
                FirebaseAppCheck.getInstance().getAppCheckToken(true).await()
            }
            if (refresh.isFailure) {
                val app = runCatching { FirebaseApp.getInstance() }.getOrNull()
                val sha = context?.let { readApkSigningSha256Short(it) } ?: "UNKNOWN"
                throw IllegalStateException(
                    buildAppCheckTroubleshootingMessage(
                        projectId = app?.options?.projectId ?: "UNCONFIGURED",
                        packageId = context?.packageName ?: "com.aistudio.signalora.xkqmpz",
                        providerLabel = "reCAPTCHA Enterprise / App Check",
                        shaShort = sha,
                        cause = refresh.exceptionOrNull()?.localizedMessage ?: e.localizedMessage
                    ),
                    e
                )
            }
            block()
        }
    }

    private fun mapException(e: Exception): IllegalStateException {
        if (e is FirebaseAuthException) {
            val friendly = AuthSecurityManager.mapAuthErrorToUserMessage(e.errorCode, e.localizedMessage)
            return IllegalStateException(friendly, e)
        }
        val friendly = AuthSecurityManager.mapAuthErrorToUserMessage(null, e.localizedMessage)
        return IllegalStateException(friendly, e)
    }

    private fun toSessionUser(user: com.google.firebase.auth.FirebaseUser): AuthSessionUser {
        val providers = user.providerData.mapNotNull { it.providerId }.distinct()
        return AuthSessionUser(
            uid = user.uid,
            email = user.email.orEmpty(),
            displayName = user.displayName.orEmpty().ifBlank {
                user.email?.substringBefore("@").orEmpty().ifBlank { "Trader" }
            },
            isEmailVerified = user.isEmailVerified,
            providerIds = providers
        )
    }

    override fun currentSessionUser(): AuthSessionUser? {
        val user = authOrNull()?.currentUser ?: return null
        return toSessionUser(user)
    }

    override suspend fun signInWithEmailAndPassword(
        email: String,
        password: String
    ): Result<AuthSessionUser> {
        val auth = authOrNull()
            ?: return Result.failure(IllegalStateException("Firebase Authentication is not initialized."))
        return try {
            val result = executeWithAppCheckRetry {
                auth.signInWithEmailAndPassword(email.trim().lowercase(), password).await()
            }
            val user = result.user
                ?: return Result.failure(IllegalStateException("Authentication succeeded without an active user session."))
            Result.success(toSessionUser(user))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapException(e))
        }
    }

    override suspend fun createAccountWithEmailAndPassword(
        email: String,
        password: String,
        displayName: String
    ): Result<AuthSessionUser> {
        val auth = authOrNull()
            ?: return Result.failure(IllegalStateException("Firebase Authentication is not initialized."))
        return try {
            val result = executeWithAppCheckRetry {
                auth.createUserWithEmailAndPassword(email.trim().lowercase(), password).await()
            }
            val user = result.user
                ?: return Result.failure(IllegalStateException("Account creation failed to initialize user session."))
            val safeName = displayName.trim().take(60)
            if (safeName.isNotBlank()) {
                runCatching {
                    user.updateProfile(
                        UserProfileChangeRequest.Builder().setDisplayName(safeName).build()
                    ).await()
                }
            }
            runCatching { user.sendEmailVerification().await() }
            Result.success(toSessionUser(user))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapException(e))
        }
    }

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        val auth = authOrNull()
            ?: return Result.failure(IllegalStateException("Firebase Authentication is not initialized."))
        return try {
            executeWithAppCheckRetry {
                auth.sendPasswordResetEmail(email.trim().lowercase()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            // Preserve non-enumeration: if user not found, still return success so attackers cannot probe emails
            if (e.errorCode.equals("ERROR_USER_NOT_FOUND", ignoreCase = true)) {
                Result.success(Unit)
            } else {
                Result.failure(mapException(e))
            }
        } catch (e: Exception) {
            Result.failure(mapException(e))
        }
    }

    override suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ): Result<Unit> {
        val user = authOrNull()?.currentUser
            ?: return Result.failure(IllegalStateException("You must be signed in to change your password."))
        val email = user.email?.trim()?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("No verified email address is associated with this account."))
        return try {
            val credential = EmailAuthProvider.getCredential(email, currentPassword)
            executeWithAppCheckRetry {
                user.reauthenticate(credential).await()
                user.updatePassword(newPassword).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapException(e))
        }
    }

    override suspend fun linkEmailPasswordToCurrentUser(
        email: String,
        newPassword: String
    ): Result<Unit> {
        val user = authOrNull()?.currentUser
            ?: return Result.failure(IllegalStateException("You must be signed in to link a password."))
        val targetEmail = user.email?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            ?: email.trim().lowercase()
        return try {
            val credential = EmailAuthProvider.getCredential(targetEmail, newPassword)
            executeWithAppCheckRetry {
                user.linkWithCredential(credential).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapException(e))
        }
    }

    override suspend fun sendEmailVerification(): Result<Unit> {
        val user = authOrNull()?.currentUser
            ?: return Result.failure(IllegalStateException("Sign in first to verify your email address."))
        return try {
            executeWithAppCheckRetry {
                user.sendEmailVerification().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapException(e))
        }
    }

    override suspend fun reloadCurrentUser(): Result<AuthSessionUser?> {
        val user = authOrNull()?.currentUser ?: return Result.success(null)
        return try {
            user.reload().await()
            Result.success(toSessionUser(user))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapException(e))
        }
    }

    override fun signOut() {
        runCatching { authOrNull()?.signOut() }
    }
}
