package com.example.domain.security

import kotlin.math.ceil

data class PasswordCriterion(
    val id: String,
    val label: String,
    val satisfied: Boolean
)

data class PasswordValidationResult(
    val isValid: Boolean,
    val strengthScore: Int,
    val strengthLabel: String,
    val criteria: List<PasswordCriterion>,
    val primaryError: String?
)

data class IdentifierValidationResult(
    val isValid: Boolean,
    val normalizedEmail: String,
    val errorMessage: String?
)

data class LockoutState(
    val isLocked: Boolean,
    val remainingSeconds: Long,
    val failedAttempts: Int,
    val attemptsRemainingBeforeLockout: Int
)

enum class SessionValidityStatus(val noticeMessage: String?) {
    VALID(null),
    REQUIRES_LOGIN_REMEMBER_ME_DISABLED("Sign in required — Remember Me was disabled for your previous session."),
    EXPIRED_ABSOLUTE("Your session expired automatically for security. Please sign in again."),
    EXPIRED_IDLE("Your session timed out due to inactivity. Please sign in again."),
    REVOKED_ALL_DEVICES("You were signed out because 'Logout from All Devices' was triggered on your account.")
}

/**
 * Pure Kotlin authentication security policy engine for SIGNALORA AI.
 * Handles password complexity rules, failed-login lockout thresholds,
 * session expiration/revocation evaluation, and safe non-enumerating error mapping.
 *
 * Security invariants:
 * - Never embeds hardcoded passwords or credentials.
 * - Never stores plaintext passwords.
 * - Delegates password hashing and token issuance exclusively to Firebase Authentication.
 */
object AuthSecurityManager {

    const val MIN_PASSWORD_LENGTH = 8
    const val MAX_PASSWORD_LENGTH = 128
    const val MAX_FAILED_ATTEMPTS_BEFORE_LOCKOUT = 5
    const val ESCALATED_FAILED_ATTEMPTS_THRESHOLD = 10
    const val BASE_LOCKOUT_DURATION_MS = 5L * 60L * 1000L // 5 minutes
    const val ESCALATED_LOCKOUT_DURATION_MS = 15L * 60L * 1000L // 15 minutes
    const val DEFAULT_SESSION_EXPIRY_HOURS = 24L
    const val NON_REMEMBER_IDLE_TIMEOUT_MS = 30L * 60L * 1000L // 30 minutes

    private val EMAIL_REGEX = Regex(
        "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
    )

    fun normalizeAndValidateIdentifier(rawInput: String): IdentifierValidationResult {
        val trimmed = rawInput.trim().lowercase()
        if (trimmed.isBlank()) {
            return IdentifierValidationResult(
                isValid = false,
                normalizedEmail = "",
                errorMessage = "Enter your email address or registered username email."
            )
        }
        if (trimmed.length > 200 || trimmed.any { it.isWhitespace() }) {
            return IdentifierValidationResult(
                isValid = false,
                normalizedEmail = trimmed,
                errorMessage = "Email address cannot contain spaces or exceed 200 characters."
            )
        }
        if (!EMAIL_REGEX.matches(trimmed)) {
            return IdentifierValidationResult(
                isValid = false,
                normalizedEmail = trimmed,
                errorMessage = "Enter a valid email address (for example, trader@domain.com)."
            )
        }
        return IdentifierValidationResult(
            isValid = true,
            normalizedEmail = trimmed,
            errorMessage = null
        )
    }

    fun validatePasswordPolicy(
        password: String,
        emailOrUsername: String = ""
    ): PasswordValidationResult {
        val hasMinLength = password.length >= MIN_PASSWORD_LENGTH
        val withinMaxLength = password.length <= MAX_PASSWORD_LENGTH
        val hasUppercase = password.any { it in 'A'..'Z' }
        val hasLowercase = password.any { it in 'a'..'z' }
        val hasDigit = password.any { it in '0'..'9' }
        val hasSpecial = password.any { !it.isLetterOrDigit() && !it.isWhitespace() }
        val hasNoSpaces = password.none { it.isWhitespace() }

        val localPart = emailOrUsername.trim().lowercase().substringBefore("@")
        val containsIdentifier = localPart.length >= 4 &&
            password.lowercase().contains(localPart)

        val criteria = listOf(
            PasswordCriterion("len", "At least $MIN_PASSWORD_LENGTH characters", hasMinLength && withinMaxLength),
            PasswordCriterion("upper", "At least 1 uppercase letter (A-Z)", hasUppercase),
            PasswordCriterion("lower", "At least 1 lowercase letter (a-z)", hasLowercase),
            PasswordCriterion("digit", "At least 1 number (0-9)", hasDigit),
            PasswordCriterion("special", "At least 1 special character (!@#\$%^&*)", hasSpecial),
            PasswordCriterion("nospace", "No spaces or whitespace", hasNoSpaces)
        )

        var score = 0
        if (hasMinLength) score += 25
        if (password.length >= 12) score += 15
        if (hasUppercase) score += 15
        if (hasLowercase) score += 15
        if (hasDigit) score += 15
        if (hasSpecial) score += 15
        if (!hasNoSpaces || containsIdentifier) score = (score - 30).coerceAtLeast(0)
        score = score.coerceIn(0, 100)

        val isValid = hasMinLength &&
            withinMaxLength &&
            hasUppercase &&
            hasLowercase &&
            hasDigit &&
            hasSpecial &&
            hasNoSpaces &&
            !containsIdentifier

        val strengthLabel = when {
            password.isEmpty() -> "Enter Password"
            !isValid && score < 50 -> "Weak"
            !isValid -> "Incomplete"
            score >= 90 -> "Institutional Strong"
            score >= 75 -> "Strong"
            else -> "Fair"
        }

        val primaryError = when {
            password.isEmpty() -> "Password is required."
            !hasMinLength -> "Password must be at least $MIN_PASSWORD_LENGTH characters."
            !withinMaxLength -> "Password must not exceed $MAX_PASSWORD_LENGTH characters."
            !hasNoSpaces -> "Password cannot contain spaces."
            !hasUppercase -> "Include at least one uppercase letter (A-Z)."
            !hasLowercase -> "Include at least one lowercase letter (a-z)."
            !hasDigit -> "Include at least one number (0-9)."
            !hasSpecial -> "Include at least one special character (e.g., !@#\$%^&*)."
            containsIdentifier -> "Password cannot contain your email username."
            else -> null
        }

        return PasswordValidationResult(
            isValid = isValid,
            strengthScore = score,
            strengthLabel = strengthLabel,
            criteria = criteria,
            primaryError = primaryError
        )
    }

    fun evaluateLockout(
        failedAttempts: Int,
        lockoutUntilEpochMs: Long,
        nowEpochMs: Long
    ): LockoutState {
        val safeAttempts = failedAttempts.coerceAtLeast(0)
        if (lockoutUntilEpochMs > nowEpochMs) {
            val remainingMs = lockoutUntilEpochMs - nowEpochMs
            val remainingSec = ceil(remainingMs / 1000.0).toLong().coerceAtLeast(1L)
            return LockoutState(
                isLocked = true,
                remainingSeconds = remainingSec,
                failedAttempts = safeAttempts,
                attemptsRemainingBeforeLockout = 0
            )
        }
        val attemptsInCurrentCycle = safeAttempts % MAX_FAILED_ATTEMPTS_BEFORE_LOCKOUT
        val remaining = (MAX_FAILED_ATTEMPTS_BEFORE_LOCKOUT - attemptsInCurrentCycle)
            .coerceIn(1, MAX_FAILED_ATTEMPTS_BEFORE_LOCKOUT)
        return LockoutState(
            isLocked = false,
            remainingSeconds = 0L,
            failedAttempts = safeAttempts,
            attemptsRemainingBeforeLockout = remaining
        )
    }

    fun computeNextLockout(
        currentFailedAttempts: Int,
        nowEpochMs: Long
    ): Pair<Int, Long> {
        val nextAttempts = currentFailedAttempts.coerceAtLeast(0) + 1
        val lockoutUntil = when {
            nextAttempts >= ESCALATED_FAILED_ATTEMPTS_THRESHOLD &&
                nextAttempts % MAX_FAILED_ATTEMPTS_BEFORE_LOCKOUT == 0 ->
                nowEpochMs + ESCALATED_LOCKOUT_DURATION_MS
            nextAttempts >= MAX_FAILED_ATTEMPTS_BEFORE_LOCKOUT &&
                nextAttempts % MAX_FAILED_ATTEMPTS_BEFORE_LOCKOUT == 0 ->
                nowEpochMs + BASE_LOCKOUT_DURATION_MS
            else -> 0L
        }
        return nextAttempts to lockoutUntil
    }

    fun formatCountdown(remainingSeconds: Long): String {
        val safe = remainingSeconds.coerceAtLeast(0L)
        val mins = safe / 60L
        val secs = safe % 60L
        return String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
    }

    fun evaluateSessionValidity(
        hasAuthenticatedInProcess: Boolean,
        rememberMeEnabled: Boolean,
        sessionStartedAtEpochMs: Long,
        sessionLastActiveAtEpochMs: Long,
        sessionRevokedAfterEpochMs: Long,
        sessionExpiryHours: Long = DEFAULT_SESSION_EXPIRY_HOURS,
        nowEpochMs: Long
    ): SessionValidityStatus {
        // Cross-device revocation always wins first (with 5s clock-skew grace so fresh re-login is never bounced)
        if (sessionRevokedAfterEpochMs > 0L &&
            sessionStartedAtEpochMs > 0L &&
            sessionRevokedAfterEpochMs > (sessionStartedAtEpochMs + 5_000L)
        ) {
            return SessionValidityStatus.REVOKED_ALL_DEVICES
        }

        // Cold app launch when Remember Me was disabled requires fresh authentication
        if (!hasAuthenticatedInProcess && !rememberMeEnabled) {
            return SessionValidityStatus.REQUIRES_LOGIN_REMEMBER_ME_DISABLED
        }

        val clampedExpiryMs = sessionExpiryHours.coerceIn(1L, 168L) * 60L * 60L * 1000L
        if (sessionStartedAtEpochMs > 0L && (nowEpochMs - sessionStartedAtEpochMs) > clampedExpiryMs) {
            return SessionValidityStatus.EXPIRED_ABSOLUTE
        }

        // When Remember Me is OFF, also enforce 30-minute inactivity expiration
        if (!rememberMeEnabled &&
            sessionLastActiveAtEpochMs > 0L &&
            (nowEpochMs - sessionLastActiveAtEpochMs) > NON_REMEMBER_IDLE_TIMEOUT_MS
        ) {
            return SessionValidityStatus.EXPIRED_IDLE
        }

        return SessionValidityStatus.VALID
    }

    fun mapAuthErrorToUserMessage(errorCode: String?, rawMessage: String?): String {
        val normalizedCode = errorCode?.uppercase().orEmpty()
        val normalizedMsg = rawMessage?.lowercase().orEmpty()
        return when {
            normalizedCode == "ERROR_OPERATION_NOT_ALLOWED" ||
                normalizedMsg.contains("operation_not_allowed") ||
                normalizedMsg.contains("password sign-in is disabled") ->
                "Email/Password sign-in is not yet enabled in Firebase Console (Authentication → Sign-in method → Email/Password). Enable it in Firebase Console or continue with Google Sign-In."

            normalizedCode in setOf(
                "ERROR_INVALID_CREDENTIAL",
                "ERROR_WRONG_PASSWORD",
                "ERROR_USER_NOT_FOUND",
                "ERROR_INVALID_LOGIN_CREDENTIALS"
            ) || normalizedMsg.contains("invalid_login_credentials") ||
                normalizedMsg.contains("supplied auth credential is incorrect") ->
                "Invalid email or password. Please verify your credentials and try again."

            normalizedCode == "ERROR_TOO_MANY_REQUESTS" ||
                normalizedMsg.contains("too many requests") ||
                normalizedMsg.contains("blocked all requests") ->
                "Too many failed login attempts detected. Access is temporarily locked for your security."

            normalizedCode == "ERROR_USER_DISABLED" ->
                "This account has been disabled. Contact the SIGNALORA AI Owner for assistance."

            normalizedCode == "ERROR_EMAIL_ALREADY_IN_USE" ->
                "An account with this email already exists. Sign in with your password, use Forgot Password, or continue with Google Sign-In."

            normalizedCode == "ERROR_CREDENTIAL_ALREADY_IN_USE" ||
                normalizedCode == "ERROR_PROVIDER_ALREADY_LINKED" ->
                "Email/Password login is already linked to this account. Use Change Password to update it."

            normalizedCode == "ERROR_WEAK_PASSWORD" ->
                "Password does not meet minimum security strength (8+ characters with uppercase, lowercase, number, and special character)."

            normalizedCode == "ERROR_REQUIRES_RECENT_LOGIN" ->
                "For your security, please re-authenticate before changing your password."

            normalizedCode == "ERROR_NETWORK_REQUEST_FAILED" ||
                normalizedMsg.contains("network error") ->
                "Network connection unavailable. Check internet connectivity and retry."

            else -> rawMessage?.take(220)?.ifBlank { null }
                ?: "Authentication failed. Please check your credentials and try again."
        }
    }

    /**
     * Returns true ONLY for credential rejection failures that should count toward brute-force lockout.
     * Network outages, App Check attestation errors, and Firebase Console configuration errors
     * must NOT lock the user out.
     */
    fun isCredentialRejectionError(errorCode: String?, message: String?): Boolean {
        val code = errorCode?.uppercase().orEmpty()
        if (code in setOf(
                "ERROR_INVALID_CREDENTIAL",
                "ERROR_WRONG_PASSWORD",
                "ERROR_USER_NOT_FOUND",
                "ERROR_INVALID_LOGIN_CREDENTIALS",
                "ERROR_TOO_MANY_REQUESTS"
            )
        ) {
            return true
        }
        val msg = message?.lowercase().orEmpty()
        if (msg.contains("network") ||
            msg.contains("app check") ||
            msg.contains("recaptcha") ||
            msg.contains("firebase console") ||
            msg.contains("operation_not_allowed") ||
            msg.contains("not initialized")
        ) {
            return false
        }
        return msg.contains("invalid email or password") ||
            msg.contains("invalid_login_credentials") ||
            msg.contains("supplied auth credential is incorrect") ||
            msg.contains("wrong password") ||
            msg.contains("too many failed login attempts")
    }
}
