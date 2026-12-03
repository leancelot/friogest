const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_butcher_01";
const BOB_UID = "bob_butcher_02";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProductPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    internalCode: "AC-001",
    barcode: "7891234567890",
    name: "Picanha Bovina Resfriada",
    category: "BOVINO",
    defaultUnit: "KG",
    idealTempMin: -2.0,
    idealTempMax: 4.0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validBatchPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    productId: "prod_01",
    productName: "Picanha Bovina Resfriada",
    internalCode: "AC-001",
    productBarcode: "7891234567890",
    boxTrackingCode: "01078912345678901726122510L042",
    lotNumber: "L042",
    expiryDateMillis: Date.now() + 7 * 86400000,
    arrivalTempCelsius: 2.4,
    weightKg: 24.5,
    initialWeightKg: 24.5,
    boxCount: 2,
    initialBoxCount: 2,
    baleCount: 0,
    initialBaleCount: 0,
    receivedBy: "Carlos",
    receivedAtMillis: Date.now() - 3600000,
    supplierName: "",
    invoiceNumber: "",
    status: "ACTIVE",
    notifiedThresholds: [],
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validMovementPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    batchId: "batch_01",
    productId: "prod_01",
    productName: "Picanha Bovina Resfriada",
    internalCode: "AC-001",
    lotNumber: "L042",
    movementType: "EXIT",
    reason: "VENDA",
    deltaKg: -5.0,
    deltaBoxes: 0,
    deltaBales: 0,
    operatorName: "Marcos",
    notes: "Corte balcao",
    timestampMillis: Date.now() - 1000,
    createdAt: now,
    ...overrides,
  };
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

test("Unauthenticated access is denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("products").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("batches").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("movements").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("batches").doc("b1").set(validBatchPayload(ALICE_UID))
  );
});

test("Owner can create, list, and partially update products, batches, and movements", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const baseRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(baseRef.collection("products").doc("prod_01").set(validProductPayload(ALICE_UID)));
  await assertSucceeds(baseRef.collection("products").get());
  await assertSucceeds(
    baseRef.collection("products").doc("prod_01").update({
      name: "Picanha Maturada",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(baseRef.collection("batches").doc("batch_01").set(validBatchPayload(ALICE_UID)));
  await assertSucceeds(baseRef.collection("batches").get());
  await assertSucceeds(
    baseRef.collection("batches").doc("batch_01").update({
      weightKg: 19.5,
      boxCount: 1,
      status: "ACTIVE",
      notifiedThresholds: [15],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(baseRef.collection("movements").doc("mov_01").set(validMovementPayload(ALICE_UID)));
  await assertSucceeds(baseRef.collection("movements").get());
});

test("Cross-user reads and writes are rejected", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const bobBase = ctx.firestore().collection("users").doc(BOB_UID);
    await bobBase.collection("products").doc("bob_p1").set(validProductPayload(BOB_UID));
    await bobBase.collection("batches").doc("bob_b1").set(validBatchPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobBaseAsAlice = aliceDb.collection("users").doc(BOB_UID);
  await assertFails(bobBaseAsAlice.collection("products").get());
  await assertFails(bobBaseAsAlice.collection("batches").doc("bob_b1").get());
  await assertFails(
    bobBaseAsAlice.collection("batches").doc("bob_b1").update({
      weightKg: 0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobBaseAsAlice.collection("batches").doc("alice_inject").set(validBatchPayload(ALICE_UID))
  );
});

test("Validation rejects ghost fields, @DocumentId 'id' leakage, immutable mutations, and out-of-bounds values", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const baseRef = aliceDb.collection("users").doc(ALICE_UID);

  // Reject 'id' field leakage
  await assertFails(
    baseRef.collection("batches").doc("b_id_leak").set(validBatchPayload(ALICE_UID, { id: "b_id_leak" }))
  );

  // Reject ghost field
  await assertFails(
    baseRef.collection("products").doc("p_ghost").set(validProductPayload(ALICE_UID, { isAdmin: true }))
  );

  // Reject negative weightKg
  await assertFails(
    baseRef.collection("batches").doc("b_neg").set(validBatchPayload(ALICE_UID, { weightKg: -1.0 }))
  );

  // Reject future server timestamp spoofing
  await assertFails(
    baseRef.collection("batches").doc("b_future").set(validBatchPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject immutable createdAt mutation and movement edits
  await assertSucceeds(baseRef.collection("batches").doc("b_imm").set(validBatchPayload(ALICE_UID)));
  await assertFails(
    baseRef.collection("batches").doc("b_imm").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertSucceeds(baseRef.collection("movements").doc("m_imm").set(validMovementPayload(ALICE_UID)));
  await assertFails(
    baseRef.collection("movements").doc("m_imm").update({
      deltaKg: -10.0,
    })
  );
});
