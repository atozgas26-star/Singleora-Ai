const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const SUPER_ADMIN_UID = "super_admin_uid";
const SUPER_ADMIN_EMAIL = "atozgas26@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("published_signals").where("publishedFlag", "==", true).get());
  await assertFails(unauthDb.collection("system_config").doc("global").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Unauth",
      email: "unauth@example.com",
      role: "FREE_USER",
      subscriptionTier: "FREE",
      subscriptionStatus: "INACTIVE",
      sebiRiskAcknowledged: false,
      notificationsEnabled: true,
      preferredTheme: "DARK",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Users can create own FREE_USER profile but cannot self-escalate role or tier", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Trader",
      email: "alice@example.com",
      role: "FREE_USER",
      subscriptionTier: "FREE",
      subscriptionStatus: "INACTIVE",
      sebiRiskAcknowledged: false,
      notificationsEnabled: true,
      preferredTheme: "DARK",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  // Self-escalation to SUPER_ADMIN on create must fail
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Hacker",
      email: "alice@example.com",
      role: "SUPER_ADMIN",
      subscriptionTier: "PREMIUM",
      subscriptionStatus: "ACTIVE",
      sebiRiskAcknowledged: true,
      notificationsEnabled: true,
      preferredTheme: "DARK",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Self-escalation on update must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "ADMIN",
      updatedAt: pastDate(1000),
    })
  );

  // Allowed profile preference update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      sebiRiskAcknowledged: true,
      preferredTheme: "LIGHT",
      updatedAt: pastDate(1000),
    })
  );
});

test("Bootstrapped Super Admin (verified email) can manage admins, config, and audit logs; spoofed unverified email fails", async () => {
  const spoofedDb = testEnv.authenticatedContext(SUPER_ADMIN_UID, {
    email: SUPER_ADMIN_EMAIL,
    email_verified: false,
  }).firestore();

  await assertFails(
    spoofedDb.collection("system_config").doc("global").set({
      configType: "GLOBAL",
      providerMode: "PUBLIC_DELAYED_FEED",
      providerBaseUrl: "",
      refreshIntervalSec: 30,
      minConfidenceThreshold: 65,
      minRiskReward: 1.5,
      monthlyPriceInr: 499,
      yearlyPriceInr: 4499,
      premiumPriceInr: 8999,
      sebiApprovalActive: false,
      currencySessionHours: "09:00-17:00 IST",
      commoditySessionHours: "09:00-23:30 IST",
      updatedByUid: SUPER_ADMIN_UID,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  const superAdminDb = testEnv.authenticatedContext(SUPER_ADMIN_UID, {
    email: SUPER_ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    superAdminDb.collection("system_config").doc("global").set({
      configType: "GLOBAL",
      providerMode: "PUBLIC_DELAYED_FEED",
      providerBaseUrl: "",
      refreshIntervalSec: 30,
      minConfidenceThreshold: 65,
      minRiskReward: 1.5,
      monthlyPriceInr: 0,
      yearlyPriceInr: 0,
      premiumPriceInr: 0,
      sebiApprovalActive: false,
      legalComplianceVerified: false,
      singleBestSignalOnly: true,
      maxRiskPerTradePct: 1.5,
      noTradeOnStaleData: true,
      currencySessionHours: "09:00-17:00 IST",
      commoditySessionHours: "09:00-23:30 IST",
      signalEnginePaused: false,
      autoScanEnabled: true,
      indexOptionsAutoEnabled: true,
      minOptionVolume: 5000,
      minOptionOi: 10000,
      maxBidAskSpreadPct: 3.5,
      preferredMoneyness: "ATM",
      defaultSignalExpiryMin: 90,
      updatedByUid: SUPER_ADMIN_UID,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Invalid maxRiskPerTradePct (> 10.0) must be rejected by rules
  await assertFails(
    superAdminDb.collection("system_config").doc("global").update({
      maxRiskPerTradePct: 25.0,
      updatedByUid: SUPER_ADMIN_UID,
      updatedAt: pastDate(),
    })
  );

  // Super Admin can pause automatic signal engine and update legal/risk config
  await assertSucceeds(
    superAdminDb.collection("system_config").doc("global").update({
      signalEnginePaused: true,
      legalComplianceVerified: true,
      singleBestSignalOnly: true,
      maxRiskPerTradePct: 2.0,
      updatedByUid: SUPER_ADMIN_UID,
      updatedAt: pastDate(),
    })
  );

  await assertSucceeds(
    superAdminDb.collection("admins").doc(BOB_UID).set({
      uid: BOB_UID,
      email: "bob@example.com",
      displayName: "Bob Ops Admin",
      role: "ADMIN",
      status: "ACTIVE",
      permissions: ["VIEW_STATS", "MONITOR_SIGNALS"],
      assignedByUid: SUPER_ADMIN_UID,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Watchlists and Alerts are strictly owner-isolated", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchlists").doc("wl_1").set({
      userId: ALICE_UID,
      name: "Nifty Bluechips",
      symbols: ["RELIANCE", "TCS", "HDFCBANK"],
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("watchlists").get()
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("watchlists").doc("wl_1").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("watchlists").get()
  );
});

test("Signal history enforces multi-stage target tracking, terminal locking, and prohibits user deletion", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const sigRef = aliceDb.collection("users").doc(ALICE_UID).collection("signal_records").doc("sig_1");

  await assertSucceeds(
    sigRef.set({
      userId: ALICE_UID,
      symbol: "NIFTY50_24500_CE",
      stockName: "NIFTY 50 Index",
      exchange: "NSE",
      segment: "Index Options",
      signalType: "BUY",
      signalKind: "NEW_ENTRY",
      optionType: "CE",
      strikePrice: 24500.0,
      expiryDateIst: "Next Weekly Expiry (Thu 15:30 IST)",
      entryLow: 140.0,
      entryHigh: 150.0,
      stopLoss: 105.0,
      target1: 205.0,
      target2: 255.0,
      target3: 310.0,
      riskReward: 1.65,
      confidenceScore: 80,
      timeframe: "15m",
      status: "ACTIVE",
      trackingMode: "LIVE_SIGNAL",
      generatedAtIst: "11 Dec 2026, 10:15 IST",
      expiresAtIst: "11 Dec 2026, 15:15 IST",
      marketDataTimestampIst: "11 Dec 2026, 10:14 IST",
      dataFreshness: "REAL_TIME",
      technicalExplanation: "Supertrend BUY + PCR 1.24",
      riskDisclosure: "Options carry high volatility risk.",
      createdAt: pastDate(6000),
      updatedAt: pastDate(6000),
    })
  );

  // User cannot delete signal history (even losing signals)
  await assertFails(sigRef.delete());

  // Non-terminal TARGET_1_HIT progression is allowed
  await assertSucceeds(
    sigRef.update({
      status: "TARGET_1_HIT",
      outcomePrice: 206.5,
      outcomeTimestampIst: "11 Dec 2026, 11:05 IST",
      exitReason: "Target 1 reached",
      updatedAt: pastDate(4000),
    })
  );

  // Subsequent transition from TARGET_1_HIT to STOP_LOSS_HIT (terminal) is allowed
  await assertSucceeds(
    sigRef.update({
      status: "STOP_LOSS_HIT",
      outcomePrice: 104.0,
      outcomeTimestampIst: "11 Dec 2026, 12:15 IST",
      exitReason: "Trailing SL hit after T1",
      updatedAt: pastDate(2000),
    })
  );

  // Terminal state locking prevents user from flipping back to TARGET_ACHIEVED or TARGET_3_HIT
  await assertFails(
    sigRef.update({
      status: "TARGET_3_HIT",
      updatedAt: pastDate(1000),
    })
  );
});

test("Subscriptions cannot be self-verified on client; Super Admin can verify", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const superAdminDb = testEnv.authenticatedContext(SUPER_ADMIN_UID, {
    email: SUPER_ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  const subRef = aliceDb.collection("users").doc(ALICE_UID).collection("subscriptions").doc("sub_1");

  // Client cannot directly create verified ACTIVE subscription
  await assertFails(
    subRef.set({
      userId: ALICE_UID,
      planId: "MONTHLY",
      status: "ACTIVE",
      purchaseToken: "tok_fake",
      amountInr: 499,
      verifiedByServer: true,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Client submits PENDING_VERIFICATION order
  await assertSucceeds(
    subRef.set({
      userId: ALICE_UID,
      planId: "MONTHLY",
      status: "PENDING_VERIFICATION",
      purchaseToken: "play_tok_12345",
      amountInr: 499,
      verifiedByServer: false,
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  // Client cannot self-verify
  await assertFails(
    subRef.update({
      status: "ACTIVE",
      verifiedByServer: true,
      updatedAt: pastDate(1000),
    })
  );

  // Super Admin / backend verification succeeds
  await assertSucceeds(
    superAdminDb.collection("users").doc(ALICE_UID).collection("subscriptions").doc("sub_1").update({
      status: "ACTIVE",
      verifiedByServer: true,
      updatedAt: pastDate(1000),
    })
  );
});

test("Published signals query alignment & Audit logs immutability", async () => {
  const superAdminDb = testEnv.authenticatedContext(SUPER_ADMIN_UID, {
    email: SUPER_ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertSucceeds(
    superAdminDb.collection("published_signals").doc("pub_1").set({
      authorUid: SUPER_ADMIN_UID,
      publishedFlag: true,
      requiredTier: "FREE",
      symbol: "NIFTY50",
      stockName: "NIFTY 50 Index",
      exchange: "NSE",
      segment: "Index Futures",
      signalType: "BUY",
      entryLow: 24500.0,
      entryHigh: 24540.0,
      stopLoss: 24410.0,
      target1: 24650.0,
      target2: 24740.0,
      target3: 24850.0,
      riskReward: 1.75,
      confidenceScore: 81,
      timeframe: "15m",
      status: "ACTIVE",
      generatedAtIst: "11 Dec 2026, 09:45 IST",
      expiresAtIst: "11 Dec 2026, 15:15 IST",
      marketDataTimestampIst: "11 Dec 2026, 09:44 IST",
      dataFreshness: "DELAYED",
      technicalExplanation: "Supertrend BUY + MACD positive crossover",
      riskDisclosure: "Derivatives carry high risk.",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Aligned query succeeds, unfiltered query fails
  await assertSucceeds(
    aliceDb.collection("published_signals").where("publishedFlag", "==", true).get()
  );
  await assertFails(aliceDb.collection("published_signals").get());

  // Audit logs create & immutability
  const logRef = aliceDb.collection("audit_logs").doc("log_1");
  await assertSucceeds(
    logRef.set({
      actorUid: ALICE_UID,
      actorEmail: "alice@example.com",
      category: "AUTH",
      action: "SIGN_IN",
      targetPath: "users/" + ALICE_UID,
      details: "Google Sign-In completed",
      createdAt: pastDate(),
    })
  );
  await assertFails(logRef.update({ action: "TAMPERED" }));
  await assertFails(logRef.delete());
  await assertFails(aliceDb.collection("audit_logs").where("category", "in", ["AUTH"]).get());
  await assertSucceeds(
    superAdminDb.collection("audit_logs").where("category", "in", ["AUTH", "SIGNAL", "SUBSCRIPTION", "ADMIN", "SYSTEM"]).get()
  );
});

test("Error logs are immutable and strictly readable only by Super Admin owner, and new SystemConfig fields validate properly", async () => {
  const superAdminDb = testEnv.authenticatedContext(SUPER_ADMIN_UID, {
    email: SUPER_ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertSucceeds(
    superAdminDb.collection("system_config").doc("global").set({
      configType: "GLOBAL",
      providerMode: "PUBLIC_DELAYED_FEED",
      providerBaseUrl: "",
      refreshIntervalSec: 30,
      minConfidenceThreshold: 65,
      minRiskReward: 1.5,
      monthlyPriceInr: 0,
      yearlyPriceInr: 0,
      premiumPriceInr: 0,
      sebiApprovalActive: false,
      legalComplianceVerified: false,
      singleBestSignalOnly: true,
      maxRiskPerTradePct: 0.5,
      maxDailyRiskPct: 1.0,
      noTradeOnStaleData: true,
      privateOwnerTestingMode: true,
      eventShieldEnabled: true,
      eventShieldForcePause: false,
      privacyPolicyReviewed: true,
      termsReviewed: true,
      securityTested: false,
      lastScanAtIst: "11 Dec 2026, 10:30 IST",
      instrumentsScannedCount: 28,
      signalsGeneratedCount: 1,
      rejectedSignalsCount: 3,
      currencySessionHours: "09:00-17:00 IST",
      commoditySessionHours: "09:00-23:30 IST",
      updatedByUid: SUPER_ADMIN_UID,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // Max daily risk > 25.0 must fail
  await assertFails(
    superAdminDb.collection("system_config").doc("global").update({
      maxDailyRiskPct: 40.0,
      updatedByUid: SUPER_ADMIN_UID,
      updatedAt: pastDate(),
    })
  );

  const errRef = aliceDb.collection("error_logs").doc("err_1");
  await assertSucceeds(
    errRef.set({
      actorUid: ALICE_UID,
      symbol: "NIFTY50",
      errorCode: "STALE_OPTION_CHAIN",
      severity: "WARNING",
      source: "ERROR_DETECTOR",
      message: "Live option chain missing; withheld signal.",
      timestampIst: "11 Dec 2026, 10:30 IST",
      createdAt: pastDate(),
    })
  );

  // Regular users cannot read, update, or delete error_logs
  await assertFails(errRef.get());
  await assertFails(aliceDb.collection("error_logs").where("severity", "in", ["ERROR", "WARNING", "CRITICAL"]).get());
  await assertFails(errRef.update({ severity: "ERROR" }));
  await assertFails(errRef.delete());

  // Verified owner can read & list error_logs
  await assertSucceeds(superAdminDb.collection("error_logs").doc("err_1").get());
  await assertSucceeds(
    superAdminDb.collection("error_logs").where("severity", "in", ["ERROR", "WARNING", "CRITICAL"]).get()
  );
});

test("4-Role RBAC isolation: Owner mixed-case self-repair, Admin engine-only updates, and Staff strictly read-only", async () => {
  const mixedCaseOwnerDb = testEnv.authenticatedContext(SUPER_ADMIN_UID, {
    email: "AtoZGas26@gmail.com",
    email_verified: true,
  }).firestore();
  const STAFF_UID = "staff_uid_3";
  const staffDb = testEnv.authenticatedContext(STAFF_UID, {
    email: "staff@example.com",
    email_verified: true,
  }).firestore();
  const adminDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  // Seed legacy owner profile with wrong role FREE_USER, verify owner can self-repair via mixed-case verified email
  await assertSucceeds(
    mixedCaseOwnerDb.collection("users").doc(SUPER_ADMIN_UID).set({
      userId: SUPER_ADMIN_UID,
      displayName: "Owner",
      email: "old@example.com",
      role: "FREE_USER",
      subscriptionTier: "FREE",
      subscriptionStatus: "INACTIVE",
      sebiRiskAcknowledged: false,
      notificationsEnabled: true,
      preferredTheme: "DARK",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );
  await assertSucceeds(
    mixedCaseOwnerDb.collection("users").doc(SUPER_ADMIN_UID).update({
      email: "atozgas26@gmail.com",
      role: "SUPER_ADMIN",
      updatedAt: pastDate(1000),
    })
  );

  // Owner seeds global config with GROWW_API_PROXY and assigns ADMIN + STAFF roles
  await assertSucceeds(
    mixedCaseOwnerDb.collection("system_config").doc("global").set({
      configType: "GLOBAL",
      providerMode: "GROWW_API_PROXY",
      providerBaseUrl: "https://proxy.example.com",
      refreshIntervalSec: 30,
      minConfidenceThreshold: 65,
      minRiskReward: 1.5,
      monthlyPriceInr: 0,
      yearlyPriceInr: 0,
      premiumPriceInr: 0,
      sebiApprovalActive: false,
      signalEnginePaused: false,
      autoScanEnabled: true,
      eventShieldForcePause: false,
      currencySessionHours: "09:00-17:00 IST",
      commoditySessionHours: "09:00-23:30 IST",
      updatedByUid: SUPER_ADMIN_UID,
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );
  await assertSucceeds(
    mixedCaseOwnerDb.collection("admins").doc(BOB_UID).set({
      uid: BOB_UID,
      email: "bob@example.com",
      displayName: "Bob Admin",
      role: "ADMIN",
      status: "ACTIVE",
      permissions: ["VIEW_STATS", "MONITOR_SIGNALS", "RUN_DIAGNOSTICS", "PAUSE_ENGINE"],
      assignedByUid: SUPER_ADMIN_UID,
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );
  await assertSucceeds(
    mixedCaseOwnerDb.collection("admins").doc(STAFF_UID).set({
      uid: STAFF_UID,
      email: "staff@example.com",
      displayName: "Sam Staff",
      role: "STAFF",
      status: "ACTIVE",
      permissions: ["VIEW_STATS", "MONITOR_SIGNALS"],
      assignedByUid: SUPER_ADMIN_UID,
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // ADMIN & STAFF can read their own admins/{uid} doc, but neither can list admins or mutate roles
  await assertSucceeds(adminDb.collection("admins").doc(BOB_UID).get());
  await assertSucceeds(staffDb.collection("admins").doc(STAFF_UID).get());
  await assertFails(adminDb.collection("admins").get());
  await assertFails(staffDb.collection("admins").get());
  await assertFails(
    adminDb.collection("admins").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      role: "STAFF",
      status: "ACTIVE",
      permissions: ["VIEW_STATS"],
      assignedByUid: BOB_UID,
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );

  // ADMIN can toggle engine controls only, cannot change risk limits or providerBaseUrl
  await assertSucceeds(
    adminDb.collection("system_config").doc("global").update({
      signalEnginePaused: true,
      autoScanEnabled: false,
      eventShieldForcePause: true,
      updatedByUid: BOB_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    adminDb.collection("system_config").doc("global").update({
      providerBaseUrl: "https://evil.example.com",
      updatedByUid: BOB_UID,
      updatedAt: pastDate(1000),
    })
  );

  // STAFF and NON_OWNER cannot modify system_config or read audit/error logs
  await assertFails(
    staffDb.collection("system_config").doc("global").update({
      signalEnginePaused: false,
      updatedByUid: STAFF_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    aliceDb.collection("system_config").doc("global").update({
      signalEnginePaused: true,
      updatedByUid: ALICE_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(staffDb.collection("audit_logs").where("category", "in", ["AUTH"]).get());
  await assertFails(adminDb.collection("audit_logs").where("category", "in", ["AUTH"]).get());
  await assertFails(staffDb.collection("error_logs").where("severity", "in", ["ERROR"]).get());
});

test("Bootstrapped owner UID A8YGz7ssjVTMdJMzMroGtIeuo153 can create profile, seed default watchlist, and repair legacy docs; non-owner cannot escalate or tamper createdAt", async () => {
  const OWNER_PROD_UID = "A8YGz7ssjVTMdJMzMroGtIeuo153";
  const ownerDb = testEnv.authenticatedContext(OWNER_PROD_UID, {
    email: SUPER_ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  // 1. Fresh owner profile creation with SUPER_ADMIN role + default watchlist creation
  await assertSucceeds(
    ownerDb.collection("users").doc(OWNER_PROD_UID).set({
      userId: OWNER_PROD_UID,
      displayName: "Signalora Owner",
      email: SUPER_ADMIN_EMAIL,
      role: "SUPER_ADMIN",
      subscriptionTier: "FREE",
      subscriptionStatus: "INACTIVE",
      sebiRiskAcknowledged: false,
      notificationsEnabled: true,
      preferredTheme: "DARK",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  const defaultWlRef = ownerDb
    .collection("users")
    .doc(OWNER_PROD_UID)
    .collection("watchlists")
    .doc("default_nse_core");

  await assertSucceeds(
    defaultWlRef.set({
      userId: OWNER_PROD_UID,
      name: "NSE Core Watchlist",
      symbols: ["NIFTY50", "BANKNIFTY", "RELIANCE", "TCS", "HDFCBANK", "INFY"],
      createdAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // 2. Seed a legacy owner document missing userId, createdAt, preferredTheme, and with FREE_USER role
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminBypassDb = ctx.firestore();
    await adminBypassDb.collection("users").doc(OWNER_PROD_UID).set({
      displayName: "Legacy Owner",
      email: "legacy@example.com",
      role: "FREE_USER",
      subscriptionTier: "FREE",
      subscriptionStatus: "INACTIVE",
      sebiRiskAcknowledged: false,
      notificationsEnabled: true,
      updatedAt: pastDate(9000),
    });
  });

  // Bootstrapped verified owner can repair all missing legacy fields + elevate role to SUPER_ADMIN
  await assertSucceeds(
    ownerDb.collection("users").doc(OWNER_PROD_UID).update({
      userId: OWNER_PROD_UID,
      email: SUPER_ADMIN_EMAIL,
      role: "SUPER_ADMIN",
      preferredTheme: "DARK",
      createdAt: pastDate(2000),
      updatedAt: pastDate(1000),
    })
  );

  // 3. Regular user with legacy doc missing createdAt/preferredTheme can backfill safely,
  //    but cannot escalate role/tier or alter createdAt once present.
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminBypassDb = ctx.firestore();
    await adminBypassDb.collection("users").doc(ALICE_UID).set({
      displayName: "Legacy Alice",
      email: "alice@example.com",
      role: "FREE_USER",
      subscriptionTier: "FREE",
      subscriptionStatus: "INACTIVE",
      sebiRiskAcknowledged: false,
      notificationsEnabled: true,
      updatedAt: pastDate(9000),
    });
  });

  // Escalation during legacy repair must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      userId: ALICE_UID,
      role: "SUPER_ADMIN",
      preferredTheme: "DARK",
      createdAt: pastDate(3000),
      updatedAt: pastDate(2000),
    })
  );

  // Legitimate legacy backfill for regular user succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      userId: ALICE_UID,
      preferredTheme: "DARK",
      createdAt: pastDate(3000),
      updatedAt: pastDate(2000),
    })
  );

  // Once createdAt exists, tampering with createdAt must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(1000),
      updatedAt: pastDate(500),
    })
  );

  // 4. Super Admin can list users, audit_logs, and error_logs cleanly; regular users cannot
  await assertSucceeds(ownerDb.collection("users").get());
  await assertSucceeds(ownerDb.collection("audit_logs").get());
  await assertSucceeds(ownerDb.collection("error_logs").get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(aliceDb.collection("audit_logs").get());
  await assertFails(aliceDb.collection("error_logs").get());
  await assertSucceeds(aliceDb.collection("published_signals").doc("nonexistent_sig").get());
});

test("User can trigger Logout from All Devices via sessionRevokedAfterEpochMs; negative values and cross-user revocations fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Trader",
      email: "alice@example.com",
      role: "FREE_USER",
      subscriptionTier: "FREE",
      subscriptionStatus: "INACTIVE",
      sebiRiskAcknowledged: false,
      notificationsEnabled: true,
      preferredTheme: "DARK",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      sessionRevokedAfterEpochMs: Date.now(),
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      sessionRevokedAfterEpochMs: -1,
      updatedAt: pastDate(500),
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      sessionRevokedAfterEpochMs: Date.now(),
      updatedAt: pastDate(500),
    })
  );
});



