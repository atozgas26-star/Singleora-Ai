package com.example.domain.validation

import com.example.domain.model.FeedConnectionStatus
import java.net.URI
import java.util.Locale

data class ProxyUrlValidationResult(
    val isValid: Boolean,
    val normalizedUrl: String,
    val errorMessage: String? = null
)

data class ConfigHistoryEntry(
    val id: String,
    val timestampIst: String,
    val section: String,
    val actorEmail: String,
    val summary: String
)

enum class InstitutionalFeedBadgeKind(val label: String) {
    LIVE("LIVE"),
    OFFLINE("OFFLINE"),
    INFO("INFO"),
    ERROR("ERROR"),
    NOT_CONFIGURED("NOT CONFIGURED")
}

object SettingsSecurityValidators {

    /**
     * Strictly validates a backend HTTPS proxy URL before saving or allowing live market feeds.
     * Rejects empty URLs, cleartext http://, whitespace, embedded userinfo credentials, and query secrets.
     */
    fun validateHttpsProxyUrl(raw: String, allowBlankForDisabled: Boolean = false): ProxyUrlValidationResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return if (allowBlankForDisabled) {
                ProxyUrlValidationResult(true, "", null)
            } else {
                ProxyUrlValidationResult(false, "", "Proxy URL is required and must start with https://")
            }
        }
        if (trimmed.any { it.isWhitespace() }) {
            return ProxyUrlValidationResult(false, trimmed, "Proxy URL must not contain spaces or line breaks.")
        }
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return ProxyUrlValidationResult(
                false,
                trimmed,
                "Insecure protocol blocked: Backend Proxy URL must use https:// (TLS encrypted)."
            )
        }
        val parsed = runCatching { URI(trimmed) }.getOrNull()
            ?: return ProxyUrlValidationResult(false, trimmed, "Invalid URL syntax. Example: https://proxy.signalora.in")
        if (!parsed.userInfo.isNullOrBlank()) {
            return ProxyUrlValidationResult(false, trimmed, "Security violation: never embed credentials in the Proxy URL.")
        }
        val host = parsed.host?.lowercase(Locale.US).orEmpty()
        if (host.isBlank() || !host.contains('.')) {
            return ProxyUrlValidationResult(false, trimmed, "Proxy URL must include a valid HTTPS domain host.")
        }
        if (host == "localhost" || host == "127.0.0.1" || host == "0.0.0.0") {
            return ProxyUrlValidationResult(false, trimmed, "Local loopback hosts are blocked; deploy a public HTTPS proxy.")
        }
        val query = parsed.query.orEmpty().lowercase(Locale.US)
        if (query.contains("key=") || query.contains("token=") || query.contains("secret=")) {
            return ProxyUrlValidationResult(false, trimmed, "Security violation: remove API keys/tokens from URL query parameters.")
        }
        val normalized = trimmed.trimEnd('/')
        return ProxyUrlValidationResult(true, normalized, null)
    }

    /**
     * Masks sensitive credential strings or reports strictly masked presence without ever exposing raw secrets.
     */
    fun maskSecretForDisplay(rawValue: String?, configuredLabel: String = "Configured on Server Proxy"): String {
        val trimmed = rawValue?.trim().orEmpty()
        if (trimmed.isEmpty()) return "Not Configured"
        if (trimmed.length <= 4) return "•••• ($configuredLabel)"
        val suffix = trimmed.takeLast(2)
        return "••••••••$suffix ($configuredLabel)"
    }

    fun formatMaskedProxyCredentialStatus(
        hasLocalBuildKey: Boolean,
        proxyCredentialsConfigured: Boolean,
        proxyUrlValid: Boolean
    ): String {
        return when {
            !proxyUrlValid && !hasLocalBuildKey -> "NOT CONFIGURED (Server HTTPS Proxy required)"
            proxyCredentialsConfigured -> "Server-Managed (•••••• Verified)"
            hasLocalBuildKey -> "Build Secret Masked (••••••)"
            else -> "Not Verified on Backend Proxy"
        }
    }

    fun mapFeedStatusToInstitutionalBadge(status: FeedConnectionStatus): InstitutionalFeedBadgeKind = when (status) {
        FeedConnectionStatus.LIVE -> InstitutionalFeedBadgeKind.LIVE
        FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED -> InstitutionalFeedBadgeKind.NOT_CONFIGURED
        FeedConnectionStatus.AUTHENTICATION_FAILED,
        FeedConnectionStatus.SUBSCRIPTION_REQUIRED,
        FeedConnectionStatus.STALE_OPTION_CHAIN -> InstitutionalFeedBadgeKind.ERROR
        FeedConnectionStatus.FEED_DISCONNECTED,
        FeedConnectionStatus.MARKET_CLOSED,
        FeedConnectionStatus.DELAYED -> InstitutionalFeedBadgeKind.OFFLINE
    }

    fun validateNumericRange(
        label: String,
        raw: String,
        min: Double,
        max: Double
    ): String? {
        val parsed = raw.trim().toDoubleOrNull()
            ?: return "$label must be a valid number."
        if (parsed.isNaN() || parsed.isInfinite() || parsed < min || parsed > max) {
            return "$label must be between $min and $max."
        }
        return null
    }
}
