package com.example.domain.config

/**
 * Private Single-Owner Institutional Intelligence Feature Flags.
 * Enforces strictly private, signals-only, non-broker execution mode.
 */
object SignaloraFeatureFlags {
    const val APP_BRAND_NAME = "SIGNALORA AI"
    const val APP_SUBTITLE = "ADVANCED MARKET INTELLIGENCE"

    // Private Single-Owner Mode
    const val PRIVATE_MODE = true
    const val PUBLIC_REGISTRATION_ENABLED = false
    const val PUBLIC_SUBSCRIPTIONS_ENABLED = false
    const val PAYMENTS_ENABLED = false
    const val PUBLIC_SIGNAL_DISTRIBUTION_ENABLED = false

    // Strict No-Broker Execution Guarantees
    const val BROKER_INTEGRATION_ENABLED = false
    const val GROWW_INTEGRATION_ENABLED = false
    const val LIVE_BROKER_EXECUTION_ENABLED = false
    const val AUTOMATIC_ORDER_EXECUTION_ENABLED = false

    // Analytical & Tracking Modes
    const val PAPER_TRADING_ENABLED = true
    const val COMPLIANCE_APPROVED_FOR_PUBLIC_LAUNCH = false

    // Capital Discipline Constants
    const val MAX_ACTIVE_BEST_SIGNAL = 1
    const val STRICT_EVIDENCE_ENTRY_THRESHOLD = 99
    const val SETUP_DETECTED_THRESHOLD = 88
}
