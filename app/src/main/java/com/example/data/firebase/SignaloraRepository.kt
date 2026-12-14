package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.domain.model.AdminRoleDoc
import com.example.domain.model.AlertItemDoc
import com.example.domain.model.AuditLogDoc
import com.example.domain.model.ErrorLogDoc
import com.example.domain.model.PublishedSignalDoc
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.domain.model.SubscriptionOrderDoc
import com.example.domain.model.SystemConfigDoc
import com.example.domain.model.TradingSignal
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.model.WatchlistDoc
import com.example.domain.time.IndianMarketClock
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Authoritative Firestore data layer for Signalora AI.
 * Strictly uses the custom database ID from R.string.firestore_database_id.
 */
class SignaloraRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val BOOTSTRAPPED_SUPER_ADMIN_EMAIL = "atozgas26@gmail.com"
    }

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun sanitizeDocId(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank {
            UUID.randomUUID().toString().replace("-", "_")
        }
    }

    // --- USER PROFILE & AUTH SYNC ---

    suspend fun ensureUserProfileExists(): Result<UserProfile> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = user.uid
        val path = "users/$uid"
        var currentOp = OperationType.GET
        var currentPath = path
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            val isBootstrapSuper = user.isEmailVerified &&
                user.email?.trim().equals(BOOTSTRAPPED_SUPER_ADMIN_EMAIL, ignoreCase = true)
            val safeDisplayName = (user.displayName?.trim()?.ifBlank { null }
                ?: user.email?.substringBefore("@")?.trim()?.ifBlank { null }
                ?: "Trader").take(100)
            val safeEmail = (user.email?.trim()?.ifBlank { null }
                ?: if (isBootstrapSuper) BOOTSTRAPPED_SUPER_ADMIN_EMAIL else "trader@signalora.in").take(200)

            if (snap.exists()) {
                val raw = snap.data.orEmpty()
                val existing = runCatching {
                    snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull() ?: UserProfile(
                    id = uid,
                    userId = (raw["userId"] as? String).orEmpty().ifBlank { uid },
                    displayName = (raw["displayName"] as? String).orEmpty().ifBlank { safeDisplayName },
                    email = (raw["email"] as? String).orEmpty().ifBlank { safeEmail },
                    role = (raw["role"] as? String).orEmpty().ifBlank {
                        if (isBootstrapSuper) UserRole.SUPER_ADMIN.name else UserRole.FREE_USER.name
                    },
                    subscriptionTier = (raw["subscriptionTier"] as? String).orEmpty().ifBlank { "FREE" },
                    subscriptionStatus = (raw["subscriptionStatus"] as? String).orEmpty().ifBlank { "INACTIVE" },
                    sebiRiskAcknowledged = (raw["sebiRiskAcknowledged"] as? Boolean) ?: false,
                    notificationsEnabled = (raw["notificationsEnabled"] as? Boolean) ?: true,
                    preferredTheme = (raw["preferredTheme"] as? String).orEmpty().ifBlank { "DARK" }
                )
                val repairUpdates = mutableMapOf<String, Any>()
                val existingUserId = raw["userId"] as? String
                if (existingUserId != uid) repairUpdates["userId"] = uid
                val existingName = raw["displayName"] as? String
                if (existingName.isNullOrBlank() || existingName.length > 100) repairUpdates["displayName"] = safeDisplayName
                val existingEmail = (raw["email"] as? String).orEmpty().trim()
                if (existingEmail.length < 3 || existingEmail.length > 200 || (isBootstrapSuper && !existingEmail.equals(safeEmail, ignoreCase = true))) {
                    repairUpdates["email"] = safeEmail
                }
                val existingRole = raw["role"] as? String
                if (isBootstrapSuper && existingRole != UserRole.SUPER_ADMIN.name) {
                    repairUpdates["role"] = UserRole.SUPER_ADMIN.name
                } else if (existingRole !in listOf("FREE_USER", "PREMIUM_USER", "STAFF", "ADMIN", "SUPER_ADMIN")) {
                    repairUpdates["role"] = if (isBootstrapSuper) UserRole.SUPER_ADMIN.name else UserRole.FREE_USER.name
                }
                val existingTier = raw["subscriptionTier"] as? String
                if (existingTier !in listOf("FREE", "MONTHLY", "YEARLY", "PREMIUM")) {
                    repairUpdates["subscriptionTier"] = "FREE"
                }
                val existingStatus = raw["subscriptionStatus"] as? String
                if (existingStatus !in listOf("INACTIVE", "ACTIVE", "EXPIRED", "CANCELLED")) {
                    repairUpdates["subscriptionStatus"] = "INACTIVE"
                }
                if (raw["sebiRiskAcknowledged"] !is Boolean) {
                    repairUpdates["sebiRiskAcknowledged"] = existing.sebiRiskAcknowledged
                }
                if (raw["notificationsEnabled"] !is Boolean) {
                    repairUpdates["notificationsEnabled"] = existing.notificationsEnabled
                }
                val existingTheme = raw["preferredTheme"] as? String
                if (existingTheme !in listOf("SYSTEM", "DARK", "LIGHT")) {
                    repairUpdates["preferredTheme"] = "DARK"
                }
                if (raw["createdAt"] !is com.google.firebase.Timestamp) {
                    repairUpdates["createdAt"] = FieldValue.serverTimestamp()
                }

                if (repairUpdates.isNotEmpty()) {
                    repairUpdates["updatedAt"] = FieldValue.serverTimestamp()
                    currentOp = OperationType.UPDATE
                    docRef.update(repairUpdates).await()
                    logAuditInternal(
                        category = "AUTH",
                        action = if (isBootstrapSuper) "OWNER_PROFILE_REPAIRED" else "USER_PROFILE_REPAIRED",
                        targetPath = path,
                        details = "Synchronized profile fields: ${repairUpdates.keys.joinToString(",")}"
                    )
                    return Result.success(
                        existing.copy(
                            userId = (repairUpdates["userId"] as? String) ?: existing.userId.ifBlank { uid },
                            displayName = (repairUpdates["displayName"] as? String) ?: existing.displayName,
                            email = (repairUpdates["email"] as? String) ?: existing.email,
                            role = (repairUpdates["role"] as? String) ?: existing.role,
                            preferredTheme = (repairUpdates["preferredTheme"] as? String) ?: existing.preferredTheme
                        )
                    )
                }
                return Result.success(existing)
            }
            val initialRole = if (isBootstrapSuper) UserRole.SUPER_ADMIN.name else UserRole.FREE_USER.name
            val profile = UserProfile(
                id = uid,
                userId = uid,
                displayName = safeDisplayName,
                email = safeEmail,
                role = initialRole,
                subscriptionTier = "FREE",
                subscriptionStatus = "INACTIVE",
                sebiRiskAcknowledged = false,
                notificationsEnabled = true,
                preferredTheme = "DARK"
            )
            currentOp = OperationType.CREATE
            docRef.set(profile.toCreateMap()).await()

            // Seed default watchlist on first account creation (non-blocking & idempotent)
            try {
                val defaultWatchlistRef = db.collection("users").document(uid)
                    .collection("watchlists").document("default_nse_core")
                if (!defaultWatchlistRef.get().await().exists()) {
                    val defaultWatchlist = WatchlistDoc(
                        userId = uid,
                        name = "NSE Core Watchlist",
                        symbols = listOf("NIFTY50", "BANKNIFTY", "RELIANCE", "TCS", "HDFCBANK", "INFY")
                    )
                    defaultWatchlistRef.set(defaultWatchlist.toCreateMap()).await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "users/$uid/watchlists/default_nse_core")
            }

            logAuditInternal(
                category = "AUTH",
                action = "USER_PROFILE_CREATED",
                targetPath = path,
                details = "Initial profile created with role=$initialRole"
            )

            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, currentOp, currentPath)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user profile listener." }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    runCatching {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }.getOrNull()
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.GET, path, uid)
                }
        )
    }

    suspend fun updateUserPreferences(
        userId: String,
        displayName: String,
        sebiRiskAcknowledged: Boolean,
        notificationsEnabled: Boolean,
        preferredTheme: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cannot update another user's profile." }
            val safeTheme = if (preferredTheme in listOf("SYSTEM", "DARK", "LIGHT")) preferredTheme else "DARK"
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to displayName.trim().take(100).ifBlank { "Trader" },
                    "sebiRiskAcknowledged" to sebiRiskAcknowledged,
                    "notificationsEnabled" to notificationsEnabled,
                    "preferredTheme" to safeTheme,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun revokeAllDeviceSessions(
        userId: String,
        revokedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Cannot revoke sessions for another user." }
            db.collection("users").document(uid).update(
                mapOf(
                    "sessionRevokedAfterEpochMs" to revokedAtEpochMs.coerceAtLeast(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditInternal(
                category = "AUTH",
                action = "LOGOUT_ALL_DEVICES",
                targetPath = path,
                details = "All active device sessions revoked at epoch=$revokedAtEpochMs"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteUserAccountRecord(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- WATCHLISTS ---

    fun observeWatchlists(userId: String): Flow<List<WatchlistDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$userId/watchlists"
        emitAll(
            db.collection("users").document(userId).collection("watchlists")
                .snapshots()
                .map { snap ->
                    snap.toObjects(WatchlistDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun saveWatchlist(userId: String, watchlistId: String?, name: String, symbols: List<String>): Result<Unit> {
        val cleanName = name.trim().take(50).ifBlank { "Custom Watchlist" }
        val cleanSymbols = symbols.distinct().take(30)
        val docId = sanitizeDocId(watchlistId ?: "wl_${System.currentTimeMillis()}")
        val path = "users/$userId/watchlists/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("watchlists").document(docId)
            if (watchlistId == null) {
                docRef.set(
                    WatchlistDoc(userId = uid, name = cleanName, symbols = cleanSymbols).toCreateMap()
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "name" to cleanName,
                        "symbols" to cleanSymbols,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWatchlist(userId: String, watchlistId: String): Result<Unit> {
        val path = "users/$userId/watchlists/$watchlistId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("watchlists").document(watchlistId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- IMMUTABLE SIGNAL RECORDS & HISTORY ---

    fun observeSignalRecords(userId: String): Flow<List<SignalRecordDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$userId/signal_records"
        emitAll(
            db.collection("users").document(userId).collection("signal_records")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SignalRecordDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun saveGeneratedSignal(
        userId: String,
        signal: TradingSignal,
        aiInterpretation: String? = null,
        plannedRiskPct: Double? = null,
        estimatedChargesPct: Double? = 0.08,
        validationSummary: String? = null
    ): Result<String> {
        val recordId = sanitizeDocId("sig_${signal.instrument.symbol}_${System.currentTimeMillis()}")
        val path = "users/$userId/signal_records/$recordId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val doc = SignalRecordDoc(
                userId = uid,
                symbol = signal.tradingSymbol,
                stockName = signal.instrument.name,
                exchange = signal.instrument.exchange.name,
                segment = signal.instrument.segment.displayName,
                signalType = signal.signalType.name,
                signalKind = signal.signalKind.name,
                optionType = signal.optionType.name,
                strikePrice = signal.strikePrice,
                expiryDateIst = signal.expiryDateIst,
                entryLow = signal.entryLow,
                entryHigh = signal.entryHigh,
                stopLoss = signal.stopLoss,
                target1 = signal.target1,
                target2 = signal.target2,
                target3 = signal.target3,
                riskReward = signal.riskReward,
                confidenceScore = signal.confidenceScore.toLong(),
                timeframe = signal.timeframe.label,
                status = SignalStatus.ACTIVE.name,
                trackingMode = signal.trackingMode.name,
                generatedAtIst = signal.generatedAtIst,
                expiresAtIst = signal.expiresAtIst,
                marketDataTimestampIst = signal.marketDataTimestampIst,
                dataFreshness = signal.freshness.name,
                technicalExplanation = signal.technicalExplanation,
                aiInterpretation = aiInterpretation,
                riskDisclosure = signal.riskDisclosure,
                plannedRiskPct = plannedRiskPct,
                estimatedChargesPct = estimatedChargesPct,
                validationSummary = validationSummary
            )
            db.collection("users").document(uid)
                .collection("signal_records").document(recordId)
                .set(doc.toCreateMap())
                .await()

            logAuditInternal(
                category = "SIGNAL",
                action = "SIGNAL_RECORDED",
                targetPath = path,
                details = "${signal.instrument.symbol} ${signal.signalType.name} (${signal.timeframe.label}) R:R ${signal.riskReward}"
            )
            Result.success(recordId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSignalStatus(
        userId: String,
        recordId: String,
        newStatus: SignalStatus,
        aiInterpretation: String? = null,
        outcomePrice: Double? = null,
        outcomeTimestampIst: String? = null,
        exitReason: String? = null
    ): Result<Unit> {
        val path = "users/$userId/signal_records/$recordId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val updates = mutableMapOf<String, Any>(
                "status" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!aiInterpretation.isNullOrBlank()) {
                updates["aiInterpretation"] = aiInterpretation.take(4000)
            }
            if (outcomePrice != null && outcomePrice >= 0.0) {
                updates["outcomePrice"] = outcomePrice
            }
            if (!outcomeTimestampIst.isNullOrBlank()) {
                updates["outcomeTimestampIst"] = outcomeTimestampIst.take(60)
            }
            if (!exitReason.isNullOrBlank()) {
                updates["exitReason"] = exitReason.take(500)
            }
            db.collection("users").document(uid)
                .collection("signal_records").document(recordId)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- PUBLISHED SIGNALS ---

    fun observePublishedSignals(): Flow<List<PublishedSignalDoc>> = flow {
        val uid = requireUserId()
        val path = "published_signals"
        emitAll(
            db.collection("published_signals")
                .whereEqualTo("publishedFlag", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PublishedSignalDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun publishSignalAsAdmin(signal: TradingSignal, requiredTier: String = "FREE"): Result<Unit> {
        val sigId = sanitizeDocId("pub_${signal.instrument.symbol}_${System.currentTimeMillis()}")
        val path = "published_signals/$sigId"
        return try {
            val uid = requireUserId()
            val payload = mutableMapOf<String, Any?>(
                "authorUid" to uid,
                "publishedFlag" to true,
                "requiredTier" to requiredTier,
                "symbol" to signal.tradingSymbol,
                "stockName" to signal.instrument.name,
                "exchange" to signal.instrument.exchange.name,
                "segment" to signal.instrument.segment.displayName,
                "signalType" to signal.signalType.name,
                "signalKind" to signal.signalKind.name,
                "optionType" to signal.optionType.name,
                "strikePrice" to signal.strikePrice,
                "expiryDateIst" to signal.expiryDateIst?.take(60),
                "entryLow" to signal.entryLow,
                "entryHigh" to signal.entryHigh,
                "stopLoss" to signal.stopLoss,
                "target1" to signal.target1,
                "target2" to signal.target2,
                "target3" to signal.target3,
                "riskReward" to signal.riskReward,
                "confidenceScore" to signal.confidenceScore.toLong(),
                "timeframe" to signal.timeframe.label,
                "status" to SignalStatus.ACTIVE.name,
                "generatedAtIst" to signal.generatedAtIst,
                "expiresAtIst" to signal.expiresAtIst,
                "marketDataTimestampIst" to signal.marketDataTimestampIst,
                "dataFreshness" to signal.freshness.name,
                "technicalExplanation" to signal.technicalExplanation.take(2000),
                "riskDisclosure" to signal.riskDisclosure.take(600),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            @Suppress("UNCHECKED_CAST")
            db.collection("published_signals").document(sigId).set(payload as Map<String, Any>).await()
            logAuditInternal("ADMIN", "SIGNAL_PUBLISHED", path, "Published ${signal.instrument.symbol} (${signal.signalType.name})")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- ALERTS & NOTIFICATIONS ---

    fun observeAlerts(userId: String): Flow<List<AlertItemDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$userId/alerts"
        emitAll(
            db.collection("users").document(userId).collection("alerts")
                .snapshots()
                .map { snap ->
                    snap.toObjects(AlertItemDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun createAlert(
        userId: String,
        symbol: String,
        exchange: String,
        alertType: String,
        targetPrice: Double,
        message: String
    ): Result<Unit> {
        val alertId = sanitizeDocId("al_${symbol}_${System.currentTimeMillis()}")
        val path = "users/$userId/alerts/$alertId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val doc = AlertItemDoc(
                userId = uid,
                symbol = symbol,
                exchange = exchange,
                alertType = alertType,
                targetPrice = targetPrice,
                message = message,
                readFlag = false,
                triggeredAtIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            )
            db.collection("users").document(uid).collection("alerts").document(alertId)
                .set(doc.toCreateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun markAlertRead(userId: String, alertId: String): Result<Unit> {
        val path = "users/$userId/alerts/$alertId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("alerts").document(alertId)
                .update(mapOf("readFlag" to true, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- SUBSCRIPTIONS (SERVER VERIFICATION GATE) ---

    fun observeSubscriptions(userId: String): Flow<List<SubscriptionOrderDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId)
        val path = "users/$userId/subscriptions"
        emitAll(
            db.collection("users").document(userId).collection("subscriptions")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SubscriptionOrderDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.LIST, path, uid)
                }
        )
    }

    /**
     * Submits a Google Play Billing purchase token for server-side verification.
     * NEVER unlocks paid tiers client-side.
     */
    suspend fun submitSubscriptionOrderForVerification(
        userId: String,
        planId: String,
        amountInr: Long,
        purchaseToken: String
    ): Result<String> {
        val subId = sanitizeDocId("sub_${planId}_${System.currentTimeMillis()}")
        val path = "users/$userId/subscriptions/$subId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val payload = mapOf(
                "userId" to uid,
                "planId" to planId,
                "status" to "PENDING_VERIFICATION",
                "purchaseToken" to purchaseToken.take(512).ifBlank { "gp_pending_${System.currentTimeMillis()}" },
                "amountInr" to amountInr,
                "verifiedByServer" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("subscriptions").document(subId)
                .set(payload).await()
            logAuditInternal("SUBSCRIPTION", "SUBSCRIPTION_SUBMITTED", path, "Submitted $planId INR $amountInr for server verification")
            Result.success(subId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun cancelSubscriptionOrder(userId: String, subId: String): Result<Unit> {
        val path = "users/$userId/subscriptions/$subId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("subscriptions").document(subId)
                .update(mapOf("status" to "CANCELLED", "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- SYSTEM CONFIG & SUPER ADMIN PANEL ---

    fun observeSystemConfig(): Flow<SystemConfigDoc> = flow {
        val uid = requireUserId()
        val path = "system_config/global"
        emitAll(
            db.collection("system_config").document("global")
                .snapshots()
                .map { snap ->
                    runCatching {
                        snap.toObject(SystemConfigDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }.getOrNull() ?: SystemConfigDoc()
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.GET, path, uid)
                }
        )
    }

    suspend fun saveSystemConfigAsSuperAdmin(config: SystemConfigDoc): Result<Unit> {
        val path = "system_config/global"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("system_config").document("global")
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val createPayload = mapOf(
                    "configType" to "GLOBAL",
                    "providerMode" to config.providerMode,
                    "providerBaseUrl" to config.providerBaseUrl.take(300),
                    "refreshIntervalSec" to config.refreshIntervalSec.coerceIn(5L, 3600L),
                    "minConfidenceThreshold" to config.minConfidenceThreshold.coerceIn(40L, 95L),
                    "minRiskReward" to config.minRiskReward.coerceIn(1.0, 10.0),
                    "monthlyPriceInr" to 0L,
                    "yearlyPriceInr" to 0L,
                    "premiumPriceInr" to 0L,
                    "sebiApprovalActive" to config.sebiApprovalActive,
                    "legalComplianceVerified" to config.legalComplianceVerified,
                    "singleBestSignalOnly" to config.singleBestSignalOnly,
                    "maxRiskPerTradePct" to config.maxRiskPerTradePct.coerceIn(0.25, 10.0),
                    "maxDailyRiskPct" to config.maxDailyRiskPct.coerceIn(0.25, 25.0),
                    "noTradeOnStaleData" to config.noTradeOnStaleData,
                    "privateOwnerTestingMode" to config.privateOwnerTestingMode,
                    "eventShieldEnabled" to config.eventShieldEnabled,
                    "eventShieldForcePause" to config.eventShieldForcePause,
                    "privacyPolicyReviewed" to config.privacyPolicyReviewed,
                    "termsReviewed" to config.termsReviewed,
                    "securityTested" to config.securityTested,
                    "lastScanAtIst" to config.lastScanAtIst.take(80),
                    "instrumentsScannedCount" to config.instrumentsScannedCount.coerceAtLeast(0L),
                    "signalsGeneratedCount" to config.signalsGeneratedCount.coerceAtLeast(0L),
                    "rejectedSignalsCount" to config.rejectedSignalsCount.coerceAtLeast(0L),
                    "currencySessionHours" to config.currencySessionHours.take(60),
                    "commoditySessionHours" to config.commoditySessionHours.take(60),
                    "signalEnginePaused" to config.signalEnginePaused,
                    "autoScanEnabled" to config.autoScanEnabled,
                    "indexOptionsAutoEnabled" to config.indexOptionsAutoEnabled,
                    "minOptionVolume" to config.minOptionVolume.coerceAtLeast(0L),
                    "minOptionOi" to config.minOptionOi.coerceAtLeast(0L),
                    "maxBidAskSpreadPct" to config.maxBidAskSpreadPct.coerceIn(0.5, 25.0),
                    "preferredMoneyness" to config.preferredMoneyness,
                    "defaultSignalExpiryMin" to config.defaultSignalExpiryMin.coerceIn(5L, 20160L),
                    "updatedByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            } else {
                val existingData = existing.data.orEmpty()
                val updatePayload = mutableMapOf<String, Any>(
                    "providerMode" to config.providerMode,
                    "providerBaseUrl" to config.providerBaseUrl.take(300),
                    "refreshIntervalSec" to config.refreshIntervalSec.coerceIn(5L, 3600L),
                    "minConfidenceThreshold" to config.minConfidenceThreshold.coerceIn(40L, 95L),
                    "minRiskReward" to config.minRiskReward.coerceIn(1.0, 10.0),
                    "monthlyPriceInr" to 0L,
                    "yearlyPriceInr" to 0L,
                    "premiumPriceInr" to 0L,
                    "sebiApprovalActive" to config.sebiApprovalActive,
                    "legalComplianceVerified" to config.legalComplianceVerified,
                    "singleBestSignalOnly" to config.singleBestSignalOnly,
                    "maxRiskPerTradePct" to config.maxRiskPerTradePct.coerceIn(0.25, 10.0),
                    "maxDailyRiskPct" to config.maxDailyRiskPct.coerceIn(0.25, 25.0),
                    "noTradeOnStaleData" to config.noTradeOnStaleData,
                    "privateOwnerTestingMode" to config.privateOwnerTestingMode,
                    "eventShieldEnabled" to config.eventShieldEnabled,
                    "eventShieldForcePause" to config.eventShieldForcePause,
                    "privacyPolicyReviewed" to config.privacyPolicyReviewed,
                    "termsReviewed" to config.termsReviewed,
                    "securityTested" to config.securityTested,
                    "lastScanAtIst" to config.lastScanAtIst.take(80),
                    "instrumentsScannedCount" to config.instrumentsScannedCount.coerceAtLeast(0L),
                    "signalsGeneratedCount" to config.signalsGeneratedCount.coerceAtLeast(0L),
                    "rejectedSignalsCount" to config.rejectedSignalsCount.coerceAtLeast(0L),
                    "currencySessionHours" to config.currencySessionHours.take(60),
                    "commoditySessionHours" to config.commoditySessionHours.take(60),
                    "signalEnginePaused" to config.signalEnginePaused,
                    "autoScanEnabled" to config.autoScanEnabled,
                    "indexOptionsAutoEnabled" to config.indexOptionsAutoEnabled,
                    "minOptionVolume" to config.minOptionVolume.coerceAtLeast(0L),
                    "minOptionOi" to config.minOptionOi.coerceAtLeast(0L),
                    "maxBidAskSpreadPct" to config.maxBidAskSpreadPct.coerceIn(0.5, 25.0),
                    "preferredMoneyness" to config.preferredMoneyness,
                    "defaultSignalExpiryMin" to config.defaultSignalExpiryMin.coerceIn(5L, 20160L),
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if ((existingData["configType"] as? String).isNullOrBlank()) {
                    updatePayload["configType"] = "GLOBAL"
                }
                if (existingData["createdAt"] !is com.google.firebase.Timestamp) {
                    updatePayload["createdAt"] = FieldValue.serverTimestamp()
                }
                docRef.update(updatePayload).await()
            }
            logAuditInternal(
                "ADMIN",
                "SYSTEM_CONFIG_UPDATED",
                path,
                "Mode=${config.providerMode}, OwnerTest=${config.privateOwnerTestingMode}, Legal=${config.legalComplianceVerified}, SEBI=${config.sebiApprovalActive}"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateEngineStateAsAdmin(
        signalEnginePaused: Boolean,
        autoScanEnabled: Boolean,
        eventShieldForcePause: Boolean
    ): Result<Unit> {
        val path = "system_config/global"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("system_config").document("global")
            val existing = docRef.get().await()
            if (!existing.exists()) {
                return Result.failure(IllegalStateException("Global config must be initialized by Owner first."))
            }
            docRef.update(
                mapOf(
                    "signalEnginePaused" to signalEnginePaused,
                    "autoScanEnabled" to autoScanEnabled,
                    "eventShieldForcePause" to eventShieldForcePause,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditInternal(
                "ADMIN",
                "ENGINE_STATE_UPDATED",
                path,
                "Paused=$signalEnginePaused AutoScan=$autoScanEnabled ForcePause=$eventShieldForcePause"
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateScannerTelemetryAsOwner(
        lastScanAtIst: String,
        instrumentsScannedCount: Long,
        signalsGeneratedCount: Long,
        rejectedSignalsCount: Long
    ) {
        val user = auth.currentUser ?: return
        if (!user.isEmailVerified || !user.email?.trim().equals(BOOTSTRAPPED_SUPER_ADMIN_EMAIL, ignoreCase = true)) {
            return
        }
        val docRef = db.collection("system_config").document("global")
        try {
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "lastScanAtIst" to lastScanAtIst.take(80),
                        "instrumentsScannedCount" to instrumentsScannedCount.coerceAtLeast(0L),
                        "signalsGeneratedCount" to signalsGeneratedCount.coerceAtLeast(0L),
                        "rejectedSignalsCount" to rejectedSignalsCount.coerceAtLeast(0L),
                        "updatedByUid" to user.uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                saveSystemConfigAsSuperAdmin(
                    SystemConfigDoc(
                        lastScanAtIst = lastScanAtIst.take(80),
                        instrumentsScannedCount = instrumentsScannedCount.coerceAtLeast(0L),
                        signalsGeneratedCount = signalsGeneratedCount.coerceAtLeast(0L),
                        rejectedSignalsCount = rejectedSignalsCount.coerceAtLeast(0L)
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Non-blocking telemetry update
        }
    }

    fun observeMyAdminRole(userId: String): Flow<AdminRoleDoc?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user admin role listener." }
        val path = "admins/$userId"
        emitAll(
            db.collection("admins").document(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        runCatching {
                            snap.toObject(AdminRoleDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        }.getOrNull()
                    } else {
                        null
                    }
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.GET, path, uid)
                }
        )
    }

    fun observeAdmins(): Flow<List<AdminRoleDoc>> = flow {
        val uid = requireUserId()
        val path = "admins"
        emitAll(
            db.collection("admins")
                .snapshots()
                .map { snap ->
                    snap.toObjects(AdminRoleDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun upsertAdminAsSuperAdmin(
        targetUid: String,
        email: String,
        displayName: String,
        role: String,
        status: String,
        permissions: List<String>
    ): Result<Unit> {
        val cleanUid = sanitizeDocId(targetUid)
        val path = "admins/$cleanUid"
        return try {
            val actorUid = requireUserId()
            val docRef = db.collection("admins").document(cleanUid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "uid" to cleanUid,
                        "email" to email.trim().take(200),
                        "displayName" to displayName.trim().take(100),
                        "role" to role,
                        "status" to status,
                        "permissions" to permissions.take(20),
                        "assignedByUid" to actorUid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to displayName.trim().take(100),
                        "role" to role,
                        "status" to status,
                        "permissions" to permissions.take(20),
                        "assignedByUid" to actorUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            logAuditInternal("ADMIN", "ADMIN_ROLE_UPSERT", path, "Set $email role=$role status=$status")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeAuditLogs(): Flow<List<AuditLogDoc>> = flow {
        val uid = requireUserId()
        val path = "audit_logs"
        emitAll(
            db.collection("audit_logs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(AuditLogDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                        .take(50)
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.LIST, path, uid)
                }
        )
    }

    fun observeErrorLogs(): Flow<List<ErrorLogDoc>> = flow {
        val uid = requireUserId()
        val path = "error_logs"
        emitAll(
            db.collection("error_logs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ErrorLogDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                        .take(100)
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun recordErrorLog(
        symbol: String,
        errorCode: String,
        severity: String,
        source: String,
        message: String,
        timestampIst: String = IndianMarketClock.formatIstShort(System.currentTimeMillis())
    ) {
        val user = auth.currentUser ?: return
        val errId = sanitizeDocId("err_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}")
        val normalizedSeverity = if (severity in listOf("ERROR", "WARNING", "CRITICAL")) severity else "ERROR"
        try {
            db.collection("error_logs").document(errId).set(
                mapOf(
                    "actorUid" to user.uid,
                    "symbol" to symbol.take(40).ifBlank { "SYSTEM" },
                    "errorCode" to errorCode.take(80).ifBlank { "UNKNOWN_ERROR" },
                    "severity" to normalizedSeverity,
                    "source" to source.take(60).ifBlank { "ERROR_DETECTOR" },
                    "message" to message.take(1000).ifBlank { "Validation failure recorded." },
                    "timestampIst" to timestampIst.take(60),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Non-blocking error log best-effort
        }
    }

    fun observeAllUsersForSuperAdmin(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    unwrapAndThrowFirestoreFlowError(error, OperationType.LIST, path, uid)
                }
        )
    }

    suspend fun updateUserSubscriptionAsSuperAdmin(
        targetUserId: String,
        tier: String,
        status: String,
        role: String
    ): Result<Unit> {
        val path = "users/$targetUserId"
        return try {
            requireUserId()
            db.collection("users").document(targetUserId).update(
                mapOf(
                    "subscriptionTier" to tier,
                    "subscriptionStatus" to status,
                    "role" to role,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditInternal("ADMIN", "USER_SUBSCRIPTION_UPDATED", path, "Tier=$tier Status=$status Role=$role")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordSettingsAudit(
        section: String,
        action: String,
        details: String
    ) {
        logAuditInternal(
            category = "SYSTEM",
            action = action.take(100),
            targetPath = "settings/${sanitizeDocId(section)}",
            details = details
        )
    }

    private suspend fun logAuditInternal(
        category: String,
        action: String,
        targetPath: String,
        details: String
    ) {
        val user = auth.currentUser ?: return
        val logId = sanitizeDocId("log_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}")
        try {
            db.collection("audit_logs").document(logId).set(
                mapOf(
                    "actorUid" to user.uid,
                    "actorEmail" to (user.email ?: "").take(200),
                    "category" to category,
                    "action" to action.take(100),
                    "targetPath" to targetPath.take(200),
                    "details" to details.take(1000),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Non-blocking audit best-effort
        }
    }

    suspend fun savePaperTrade(userId: String, trade: com.example.domain.analysis.PaperTradeRecord): Result<Unit> {
        val docId = sanitizeDocId(trade.id)
        val path = "users/$userId/paper_trades/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("paper_trades").document(docId)
            val exists = runCatching { docRef.get().await().exists() }.getOrDefault(false)
            val baseFields = mutableMapOf<String, Any>(
                "userId" to uid,
                "signalId" to (trade.signalId ?: ""),
                "symbol" to trade.symbol.take(40),
                "segmentLabel" to trade.segmentLabel.take(40),
                "direction" to trade.direction.take(20),
                "isLong" to trade.isLong,
                "entryPrice" to trade.entryPrice,
                "currentOrExitPrice" to trade.currentOrExitPrice,
                "stopLoss" to trade.stopLoss,
                "target1" to trade.target1,
                "target2" to trade.target2,
                "quantity" to trade.quantity,
                "status" to trade.status.name,
                "openedAtIst" to trade.openedAtIst.take(60),
                "closedAtIst" to (trade.closedAtIst ?: "").take(60),
                "isSimulated" to true,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (exists) {
                docRef.update(baseFields).await()
            } else {
                baseFields["createdAt"] = FieldValue.serverTimestamp()
                docRef.set(baseFields).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveFiveMinuteSignalToHistory(
        userId: String,
        signal: com.example.domain.analysis.FiveMinuteSignal
    ): Result<Unit> {
        val docId = sanitizeDocId(signal.deduplicationKey)
        val sigPath = "users/$userId/generated_signals/$docId"
        val histPath = "users/$userId/signal_history/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val baseFields = mutableMapOf<String, Any>(
                "userId" to uid,
                "signalId" to signal.id.take(80),
                "deduplicationKey" to signal.deduplicationKey.take(160),
                "strategyId" to signal.strategyId.take(60),
                "symbol" to signal.instrument.symbol.take(40),
                "segment" to signal.segmentLabel.take(40),
                "timeframe" to signal.timeframe.label.take(16),
                "action" to signal.action.name,
                "lifecycle" to signal.lifecycle.name,
                "entryPrice" to (signal.entryPrice ?: 0.0),
                "stopLoss" to (signal.stopLoss ?: 0.0),
                "target1" to (signal.target1 ?: 0.0),
                "target2" to (signal.target2 ?: 0.0),
                "target3" to (signal.target3 ?: 0.0),
                "riskReward" to (signal.riskRewardRatio ?: 0.0),
                "ruleConfirmationScore" to signal.ruleConfirmationScore,
                "dataQualityStatus" to signal.dataQualityStatus.name,
                "dataSource" to signal.dataSource.take(120),
                "candleTimestampIst" to signal.candleTimestampIst.take(60),
                "generatedAtIst" to signal.generatedAtIst.take(60),
                "expiresAtIst" to signal.expiresAtIst.take(60),
                "explanation" to signal.explanation.take(1000)
            )
            val sigRef = db.collection("users").document(uid).collection("generated_signals").document(docId)
            val histRef = db.collection("users").document(uid).collection("signal_history").document(docId)
            val sigExists = runCatching { sigRef.get().await().exists() }.getOrDefault(false)
            if (sigExists) {
                sigRef.update(baseFields).await()
            } else {
                sigRef.set(baseFields + ("createdAt" to FieldValue.serverTimestamp())).await()
            }
            val histExists = runCatching { histRef.get().await().exists() }.getOrDefault(false)
            if (histExists) {
                histRef.update(baseFields).await()
            } else {
                histRef.set(baseFields + ("createdAt" to FieldValue.serverTimestamp())).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "$sigPath | $histPath")
            Result.failure(e)
        }
    }

    suspend fun saveMarketSnapshotMetadata(
        userId: String,
        symbol: String,
        status: com.example.domain.model.DataQualityStatus,
        source: String,
        ltp: Double,
        barsCount: Int
    ): Result<Unit> {
        val docId = sanitizeDocId("snap_${symbol}_${System.currentTimeMillis()}")
        val path = "users/$userId/market_snapshots/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("market_snapshots").document(docId)
                .set(
                    mapOf(
                        "userId" to uid,
                        "symbol" to symbol.take(40),
                        "status" to status.name,
                        "source" to source.take(120),
                        "ltp" to ltp,
                        "barsCount" to barsCount,
                        "capturedAtIst" to IndianMarketClock.formatIstShort(System.currentTimeMillis()),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveNotificationLog(
        userId: String,
        title: String,
        body: String,
        eventType: String
    ): Result<Unit> {
        val docId = sanitizeDocId("notif_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}")
        val path = "users/$userId/notifications/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("notifications").document(docId)
                .set(
                    mapOf(
                        "userId" to uid,
                        "eventType" to eventType.take(40),
                        "title" to title.take(160),
                        "body" to body.take(500),
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun unwrapAndThrowFirestoreFlowError(
        error: Throwable,
        op: OperationType,
        path: String,
        listeningUid: String
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == listeningUid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
        throw error
    }
}
