package com.example.domain.validation

import com.example.domain.model.FeedConnectionStatus
import java.net.URI
import java.util.Locale

data class EndpointUrlValidationResult(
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
     * Strictly validates an authorized market-data REST endpoint URL (TLS https:// only).
     * Rejects cleartext http://, whitespace, embedded credentials, loopback hosts, and query secrets.
     */
    fun validateProviderRestUrl(raw: String, allowBlank: Boolean = false): EndpointUrlValidationResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return if (allowBlank) {
                EndpointUrlValidationResult(true, "", null)
            } else {
                EndpointUrlValidationResult(false, "", "REST API URL is required and must start with https://")
            }
        }
        if (trimmed.any { it.isWhitespace() }) {
            return EndpointUrlValidationResult(false, trimmed, "Endpoint URL must not contain spaces or line breaks.")
        }
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return EndpointUrlValidationResult(
                false,
                trimmed,
                "Insecure protocol blocked: Market Data REST URL must use https:// (TLS encrypted)."
            )
        }
        val parsed = runCatching { URI(trimmed) }.getOrNull()
            ?: return EndpointUrlValidationResult(false, trimmed, "Invalid URL syntax. Example: https://api.provider.in")
        if (!parsed.userInfo.isNullOrBlank()) {
            return EndpointUrlValidationResult(false, trimmed, "Security violation: never embed credentials in the URL.")
        }
        val host = parsed.host?.lowercase(Locale.US).orEmpty()
        if (host.isBlank() || !host.contains('.')) {
            return EndpointUrlValidationResult(false, trimmed, "Endpoint URL must include a valid domain host.")
        }
        if (host == "localhost" || host == "127.0.0.1" || host == "0.0.0.0") {
            return EndpointUrlValidationResult(false, trimmed, "Local loopback hosts are blocked; use an authorized provider host.")
        }
        val query = parsed.query.orEmpty().lowercase(Locale.US)
        if (query.contains("key=") || query.contains("token=") || query.contains("secret=")) {
            return EndpointUrlValidationResult(false, trimmed, "Security violation: remove API keys/tokens from URL query parameters.")
        }
        return EndpointUrlValidationResult(true, trimmed.trimEnd('/'), null)
    }

    /**
     * Strictly validates an authorized market-data WebSocket URL (TLS wss:// only).
     */
    fun validateProviderWebSocketUrl(raw: String, allowBlank: Boolean = true): EndpointUrlValidationResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return if (allowBlank) {
                EndpointUrlValidationResult(true, "", null)
            } else {
                EndpointUrlValidationResult(false, "", "WebSocket URL is required and must start with wss://")
            }
        }
        if (trimmed.any { it.isWhitespace() }) {
            return EndpointUrlValidationResult(false, trimmed, "WebSocket URL must not contain spaces or line breaks.")
        }
        if (!trimmed.startsWith("wss://", ignoreCase = true)) {
            return EndpointUrlValidationResult(
                false,
                trimmed,
                "Insecure protocol blocked: Live WebSocket URL must use wss:// (TLS encrypted)."
            )
        }
        val parsed = runCatching { URI(trimmed) }.getOrNull()
            ?: return EndpointUrlValidationResult(false, trimmed, "Invalid WebSocket URL syntax. Example: wss://stream.provider.in/ws")
        if (!parsed.userInfo.isNullOrBlank()) {
            return EndpointUrlValidationResult(false, trimmed, "Security violation: never embed credentials in the WebSocket URL.")
        }
        val host = parsed.host?.lowercase(Locale.US).orEmpty()
        if (host.isBlank() || !host.contains('.')) {
            return EndpointUrlValidationResult(false, trimmed, "WebSocket URL must include a valid domain host.")
        }
        if (host == "localhost" || host == "127.0.0.1" || host == "0.0.0.0") {
            return EndpointUrlValidationResult(false, trimmed, "Local loopback hosts are blocked for live market streams.")
        }
        val query = parsed.query.orEmpty().lowercase(Locale.US)
        if (query.contains("key=") || query.contains("token=") || query.contains("secret=")) {
            return EndpointUrlValidationResult(false, trimmed, "Security violation: pass API keys/tokens via secure headers, not query params.")
        }
        return EndpointUrlValidationResult(true, trimmed.trimEnd('/'), null)
    }

    /**
     * Masks sensitive credential strings without ever exposing raw secrets in UI.
     */
    fun maskSecretForDisplay(rawValue: String?, configuredLabel: String = "Configured"): String {
        val trimmed = rawValue?.trim().orEmpty()
        if (trimmed.isEmpty()) return "Not Configured"
        if (trimmed.length <= 4) return "•••• ($configuredLabel)"
        val suffix = trimmed.takeLast(2)
        return "••••••••$suffix ($configuredLabel)"
    }

    fun formatMaskedProviderCredentialStatus(
        hasApiKey: Boolean,
        hasAccessToken: Boolean,
        hasValidRestUrl: Boolean,
        hasValidWsUrl: Boolean
    ): String {
        return when {
            hasApiKey && hasAccessToken && hasValidRestUrl && hasValidWsUrl ->
                "API Key + Token Masked (•••••• REST + WSS Ready)"
            (hasApiKey || hasAccessToken) && (hasValidRestUrl || hasValidWsUrl) ->
                "Credentials Masked (•••••• Partial Setup)"
            hasApiKey || hasAccessToken ->
                "Key Stored (•••••• Configure Provider Endpoints)"
            else ->
                "NOT CONFIGURED (Enter Authorized Provider Credentials)"
        }
    }

    fun mapFeedStatusToInstitutionalBadge(status: FeedConnectionStatus): InstitutionalFeedBadgeKind = when (status) {
        FeedConnectionStatus.LIVE -> InstitutionalFeedBadgeKind.LIVE
        FeedConnectionStatus.CONNECTING,
        FeedConnectionStatus.RECONNECTING -> InstitutionalFeedBadgeKind.INFO
        FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED -> InstitutionalFeedBadgeKind.NOT_CONFIGURED
        FeedConnectionStatus.AUTHENTICATION_FAILED,
        FeedConnectionStatus.TOKEN_EXPIRED,
        FeedConnectionStatus.STALE_OPTION_CHAIN -> InstitutionalFeedBadgeKind.ERROR
        FeedConnectionStatus.OFFLINE,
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
