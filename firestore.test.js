const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_njia_123";
const BOB_UID = "bob_njia_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

function validUserPayload(uid = ALICE_UID) {
  const ts = pastDate();
  return {
    uid,
    email: "alice@njiafedha.ke",
    displayName: "Alice Wanjiku",
    currency: "KES",
    currentPeriod: "2026-12",
    workspaceMode: "ALL",
    experienceMode: "PRO",
    emergencyTargetMonths: 6,
    emergencySavedKes: 240000,
    paperBalanceUsd: 10000,
    propDrawdownLimitPct: 5,
    bridgeEnabled: true,
    bridgePct: 25,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validTransactionPayload(uid = ALICE_UID) {
  const ts = pastDate();
  return {
    userId: uid,
    txType: "EXPENSE",
    title: "KPLC Prepaid Tokens",
    amount: 3500,
    fee: 23,
    currency: "KES",
    category: "Utilities",
    paymentMethod: "M-Pesa",
    period: "2026-12",
    recurring: false,
    bucket: "NEEDS",
    mpesaRef: "UKL891XZ2P",
    counterparty: "KPLC PREPAID",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validWalletPayload(uid = ALICE_UID) {
  const ts = pastDate();
  return {
    userId: uid,
    itemKind: "WALLET",
    title: "M-Pesa Primary",
    institution: "Safaricom",
    accountType: "M-Pesa",
    balance: 48250,
    currency: "KES",
    dueDay: 0,
    paid: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validWealthPayload(uid = ALICE_UID) {
  const ts = pastDate();
  return {
    userId: uid,
    itemKind: "INVESTMENT",
    title: "Etica Money Market Fund",
    category: "MMF",
    currentAmount: 420000,
    targetAmount: 1000000,
    ratePercent: 16.4,
    period: "2026-12",
    scheduleNote: "Monthly compounding",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validSignalPayload(uid = ALICE_UID) {
  const ts = pastDate();
  return {
    userId: uid,
    pair: "XAU/USD",
    timeframe: "1H",
    direction: "STRONG_BUY",
    grade: "A+",
    entryPrice: 2642.5,
    stopLoss: 2630.0,
    tp1: 2658.0,
    tp2: 2680.0,
    confidence: 88,
    status: "ACTIVE",
    feedSource: "TV_LIVE",
    realizedR: 0,
    session: "London-NY Overlap",
    rationale: "Bullish Order Block + FVG sweep",
    archetype: "Gold Macro",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validTradePayload(uid = ALICE_UID) {
  const ts = pastDate();
  return {
    userId: uid,
    recordKind: "TRADE",
    pair: "EUR/USD",
    side: "BUY",
    lotSize: 0.25,
    entryPrice: 1.0542,
    stopLoss: 1.0512,
    tp1: 1.0582,
    tp2: 1.0632,
    closePrice: 0,
    status: "OPEN",
    pnlUsd: 42.5,
    pnlKes: 5482.5,
    routedToWealthKes: 0,
    accountMode: "PAPER",
    timeframe: "1H",
    riskPercent: 1.0,
    maxDrawdownPercent: 5.0,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write any user profile or subcollections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validUserPayload()));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("transactions").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("signals")
      .doc("sig_1")
      .set(validSignalPayload())
  );
});

test("User profile: owner create, partial update, ghost field rejection, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload()));

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      currency: "USD",
      bridgePct: 30,
      updatedAt: pastDate(500),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );

  // Reject ghost field on create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_ghost")
      .set({ ...validTransactionPayload(), isAdmin: true })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_future")
      .set({ ...validTransactionPayload(), createdAt: new Date(Date.now() + 120000) })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("transactions").get());
});

test("Transactions, Wallets, and Wealth subcollections: Kotlin-aligned create, list, and update", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").set(validTransactionPayload())
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("transactions").get());

  // Reject @DocumentId `id` field inside payload
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_2")
      .set({ ...validTransactionPayload(), id: "tx_2" })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wallets").doc("w_1").set(validWalletPayload())
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wallets").doc("w_1").update({
      balance: 52000,
      updatedAt: pastDate(500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wealth").doc("wl_1").set(validWealthPayload())
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("wealth").get());
});

test("Signals & Trades: terminal state locking and ownership enforcement", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const sigRef = aliceDb.collection("users").doc(ALICE_UID).collection("signals").doc("sig_xau");
  await assertSucceeds(sigRef.set(validSignalPayload()));

  // ACTIVE -> TP1_HIT allowed
  await assertSucceeds(
    sigRef.update({
      status: "TP1_HIT",
      realizedR: 1.5,
      updatedAt: pastDate(800),
    })
  );

  // TP1_HIT -> TP2_HIT allowed
  await assertSucceeds(
    sigRef.update({
      status: "TP2_HIT",
      realizedR: 3.0,
      updatedAt: pastDate(400),
    })
  );

  // Terminal state TP2_HIT cannot be mutated again
  await assertFails(
    sigRef.update({
      status: "STOPPED_OUT",
      realizedR: -1.0,
      updatedAt: pastDate(100),
    })
  );

  // Trades create & update
  const tradeRef = aliceDb.collection("users").doc(ALICE_UID).collection("trades").doc("tr_1");
  await assertSucceeds(tradeRef.set(validTradePayload()));
  await assertSucceeds(
    tradeRef.update({
      status: "CLOSED",
      closePrice: 1.0582,
      pnlUsd: 100.0,
      pnlKes: 12900.0,
      routedToWealthKes: 3225.0,
      updatedAt: pastDate(200),
    })
  );

  // Bob cannot read or write Alice's signals or trades
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("signals").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("trades").get());
});
