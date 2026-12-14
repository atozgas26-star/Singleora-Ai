package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserRole {
    FREE_USER,
    PREMIUM_USER,
    STAFF,
    ADMIN,
    SUPER_ADMIN
}

enum class RbacTier(
    val label: String,
    val canViewControlCentre: Boolean,
    val canOperateDiagnostics: Boolean,
    val canEditEngineControls: Boolean,
    val canManageAdminsAndSystemConfig: Boolean
) {
    OWNER(
        label = "Verified Owner (Full Control)",
        canViewControlCentre = true,
        canOperateDiagnostics = true,
        canEditEngineControls = true,
        canManageAdminsAndSystemConfig = true
    ),
    ADMIN(
        label = "Admin (Engine & Diagnostics)",
        canViewControlCentre = true,
        canOperateDiagnostics = true,
        canEditEngineControls = true,
        canManageAdminsAndSystemConfig = false
    ),
    STAFF(
        label = "Staff (Read-Only Monitoring)",
        canViewControlCentre = true,
        canOperateDiagnostics = false,
        canEditEngineControls = false,
        canManageAdminsAndSystemConfig = false
    ),
    NON_OWNER(
        label = "Restricted (Non-Owner Read-Only)",
        canViewControlCentre = false,
        canOperateDiagnostics = false,
        canEditEngineControls = false,
        canManageAdminsAndSystemConfig = false
    )
}

enum class SubscriptionTier(val label: String) {
    FREE("Free"),
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
    PREMIUM("Premium")
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val role: String = UserRole.FREE_USER.name,
    val subscriptionTier: String = SubscriptionTier.FREE.name,
    val subscriptionStatus: String = "INACTIVE",
    val sebiRiskAcknowledged: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val preferredTheme: String = "DARK",
    val sessionRevokedAfterEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun roleEnum(): UserRole =
        enumValues<UserRole>().firstOrNull { it.name == role } ?: UserRole.FREE_USER

    fun tierEnum(): SubscriptionTier =
        enumValues<SubscriptionTier>().firstOrNull { it.name == subscriptionTier } ?: SubscriptionTier.FREE

    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "displayName" to displayName.take(100).ifBlank { "Trader" },
        "email" to email.take(200),
        "role" to role,
        "subscriptionTier" to subscriptionTier,
        "subscriptionStatus" to subscriptionStatus,
        "sebiRiskAcknowledged" to sebiRiskAcknowledged,
        "notificationsEnabled" to notificationsEnabled,
        "preferredTheme" to preferredTheme,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class WatchlistDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val symbols: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "name" to name.take(50),
        "symbols" to symbols.take(30),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class SignalRecordDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "",
    val stockName: String = "",
    val exchange: String = "NSE",
    val segment: String = "Equity Delivery",
    val signalType: String = "HOLD",
    val signalKind: String = SignalKind.NEW_ENTRY.name,
    val optionType: String = OptionContractType.NONE.name,
    val strikePrice: Double? = null,
    val expiryDateIst: String? = null,
    val entryLow: Double = 0.0,
    val entryHigh: Double = 0.0,
    val stopLoss: Double = 0.0,
    val target1: Double = 0.0,
    val target2: Double = 0.0,
    val target3: Double = 0.0,
    val riskReward: Double = 0.0,
    val confidenceScore: Long = 0L,
    val timeframe: String = "1D",
    val status: String = SignalStatus.ACTIVE.name,
    val trackingMode: String = TrackingMode.PAPER_TRACKED.name,
    val generatedAtIst: String = "",
    val expiresAtIst: String = "",
    val marketDataTimestampIst: String = "",
    val dataFreshness: String = "DELAYED",
    val technicalExplanation: String = "",
    val aiInterpretation: String? = null,
    val riskDisclosure: String = "",
    val outcomePrice: Double? = null,
    val outcomeTimestampIst: String? = null,
    val exitReason: String? = null,
    val plannedRiskPct: Double? = null,
    val estimatedChargesPct: Double? = null,
    val validationSummary: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun signalTypeEnum(): SignalType =
        enumValues<SignalType>().firstOrNull { it.name == signalType } ?: SignalType.HOLD

    fun signalKindEnum(): SignalKind =
        enumValues<SignalKind>().firstOrNull { it.name == signalKind } ?: SignalKind.NEW_ENTRY

    fun optionTypeEnum(): OptionContractType =
        enumValues<OptionContractType>().firstOrNull { it.name == optionType } ?: OptionContractType.NONE

    fun statusEnum(): SignalStatus =
        enumValues<SignalStatus>().firstOrNull { it.name == status } ?: SignalStatus.ACTIVE

    fun trackingModeEnum(): TrackingMode =
        enumValues<TrackingMode>().firstOrNull { it.name == trackingMode } ?: TrackingMode.PAPER_TRACKED

    fun toCreateMap(): Map<String, Any> {
        val safeEntryLow = entryLow.coerceAtLeast(0.05)
        val safeEntryHigh = entryHigh.coerceAtLeast(safeEntryLow)
        val safeTarget1 = target1.coerceAtLeast(0.05)
        val safeTarget2 = target2.coerceAtLeast(0.05)
        val safeTarget3 = target3.coerceAtLeast(0.05)
        val base = mutableMapOf<String, Any?>(
            "userId" to userId,
            "symbol" to symbol.take(40).ifBlank { "MARKET" },
            "stockName" to stockName.take(100).ifBlank { symbol.take(40).ifBlank { "Market Instrument" } },
            "exchange" to if (exchange in listOf("NSE", "BSE")) exchange else "NSE",
            "segment" to segment.take(40).ifBlank { "Equity Delivery" },
            "signalType" to signalType,
            "signalKind" to signalKind,
            "optionType" to optionType,
            "strikePrice" to strikePrice?.coerceAtLeast(0.0),
            "expiryDateIst" to expiryDateIst?.take(60),
            "entryLow" to safeEntryLow,
            "entryHigh" to safeEntryHigh,
            "stopLoss" to stopLoss.coerceAtLeast(0.0),
            "target1" to safeTarget1,
            "target2" to safeTarget2,
            "target3" to safeTarget3,
            "riskReward" to riskReward.coerceAtLeast(0.0),
            "confidenceScore" to confidenceScore.coerceIn(0L, 100L),
            "timeframe" to timeframe.take(20).ifBlank { "1D" },
            "status" to "ACTIVE",
            "trackingMode" to trackingMode,
            "generatedAtIst" to generatedAtIst.take(60),
            "expiresAtIst" to expiresAtIst.take(60),
            "marketDataTimestampIst" to marketDataTimestampIst.take(60),
            "dataFreshness" to dataFreshness.take(40),
            "technicalExplanation" to technicalExplanation.take(2000).ifBlank { "Deterministic technical analysis setup recorded." },
            "aiInterpretation" to aiInterpretation?.take(4000),
            "riskDisclosure" to riskDisclosure.take(600).ifBlank { "Market investments carry risk. Signals-only analytics." },
            "plannedRiskPct" to plannedRiskPct?.coerceIn(0.0, 25.0),
            "estimatedChargesPct" to estimatedChargesPct?.coerceIn(0.0, 10.0),
            "validationSummary" to validationSummary?.take(500),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return base.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class PublishedSignalDoc(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val publishedFlag: Boolean = true,
    val requiredTier: String = "FREE",
    val symbol: String = "",
    val stockName: String = "",
    val exchange: String = "NSE",
    val segment: String = "Equity Delivery",
    val signalType: String = "HOLD",
    val signalKind: String = SignalKind.NEW_ENTRY.name,
    val optionType: String = OptionContractType.NONE.name,
    val strikePrice: Double? = null,
    val expiryDateIst: String? = null,
    val entryLow: Double = 0.0,
    val entryHigh: Double = 0.0,
    val stopLoss: Double = 0.0,
    val target1: Double = 0.0,
    val target2: Double = 0.0,
    val target3: Double = 0.0,
    val riskReward: Double = 0.0,
    val confidenceScore: Long = 0L,
    val timeframe: String = "1D",
    val status: String = "ACTIVE",
    val generatedAtIst: String = "",
    val expiresAtIst: String = "",
    val marketDataTimestampIst: String = "",
    val dataFreshness: String = "DELAYED",
    val technicalExplanation: String = "",
    val riskDisclosure: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun signalTypeEnum(): SignalType =
        enumValues<SignalType>().firstOrNull { it.name == signalType } ?: SignalType.HOLD

    fun signalKindEnum(): SignalKind =
        enumValues<SignalKind>().firstOrNull { it.name == signalKind } ?: SignalKind.NEW_ENTRY

    fun optionTypeEnum(): OptionContractType =
        enumValues<OptionContractType>().firstOrNull { it.name == optionType } ?: OptionContractType.NONE

    fun statusEnum(): SignalStatus =
        enumValues<SignalStatus>().firstOrNull { it.name == status } ?: SignalStatus.ACTIVE
}

@Keep
@IgnoreExtraProperties
data class AlertItemDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "",
    val exchange: String = "NSE",
    val alertType: String = "PRICE_ALERT",
    val targetPrice: Double = 0.0,
    val message: String = "",
    val readFlag: Boolean = false,
    val triggeredAtIst: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "symbol" to symbol.take(40).ifBlank { "MARKET" },
        "exchange" to if (exchange in listOf("NSE", "BSE")) exchange else "NSE",
        "alertType" to alertType.take(40).ifBlank { "PRICE_ALERT" },
        "targetPrice" to targetPrice.coerceAtLeast(0.0),
        "message" to message.take(500).ifBlank { "Signalora alert triggered." },
        "readFlag" to readFlag,
        "triggeredAtIst" to triggeredAtIst.take(60),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class SubscriptionOrderDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val planId: String = "FREE",
    val status: String = "PENDING_VERIFICATION",
    val purchaseToken: String = "",
    val amountInr: Long = 0L,
    val verifiedByServer: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AdminRoleDoc(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val role: String = "ADMIN",
    val status: String = "ACTIVE",
    val permissions: List<String> = emptyList(),
    val assignedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SystemConfigDoc(
    @DocumentId val id: String = "",
    val configType: String = "GLOBAL",
    val providerMode: String = "PUBLIC_DELAYED_FEED",
    val providerBaseUrl: String = "",
    val refreshIntervalSec: Long = 30L,
    val minConfidenceThreshold: Long = 65L,
    val minRiskReward: Double = 1.5,
    val monthlyPriceInr: Long = 0L,
    val yearlyPriceInr: Long = 0L,
    val premiumPriceInr: Long = 0L,
    val sebiApprovalActive: Boolean = false,
    val legalComplianceVerified: Boolean = false,
    val singleBestSignalOnly: Boolean = true,
    val maxRiskPerTradePct: Double = 0.5,
    val maxDailyRiskPct: Double = 1.0,
    val noTradeOnStaleData: Boolean = true,
    val privateOwnerTestingMode: Boolean = true,
    val eventShieldEnabled: Boolean = true,
    val eventShieldForcePause: Boolean = false,
    val privacyPolicyReviewed: Boolean = false,
    val termsReviewed: Boolean = false,
    val securityTested: Boolean = false,
    val lastScanAtIst: String = "Not scanned yet",
    val instrumentsScannedCount: Long = 0L,
    val signalsGeneratedCount: Long = 0L,
    val rejectedSignalsCount: Long = 0L,
    val currencySessionHours: String = "09:00-17:00 IST",
    val commoditySessionHours: String = "09:00-23:30 IST",
    val signalEnginePaused: Boolean = false,
    val autoScanEnabled: Boolean = true,
    val indexOptionsAutoEnabled: Boolean = true,
    val minOptionVolume: Long = 5000L,
    val minOptionOi: Long = 10000L,
    val maxBidAskSpreadPct: Double = 3.5,
    val preferredMoneyness: String = "ATM",
    val defaultSignalExpiryMin: Long = 180L,
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLogDoc(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorEmail: String = "",
    val category: String = "SYSTEM",
    val action: String = "",
    val targetPath: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ErrorLogDoc(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val symbol: String = "",
    val errorCode: String = "",
    val severity: String = "ERROR",
    val source: String = "ERROR_DETECTOR",
    val message: String = "",
    val timestampIst: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
