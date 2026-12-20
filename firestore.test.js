const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function nowTs() {
  return new Date(Date.now() - 2000);
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("incidents").where("cityScope", "==", "PAGADIAN").get());
  await assertFails(db.collection("audit_logs").where("cityScope", "==", "PAGADIAN").get());
});

test("User profile PII is strictly isolated to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = nowTs();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Santos",
      email: "alice@pagadian.gov.ph",
      activeRole: "RESIDENT",
      homeBarangay: "Balangasan",
      checklistDone: ["go_bag"],
      registeredDrills: [],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      activeRole: "CDRRMO",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Ghost field rejection
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Incidents enforce scoped queries, terminal lock, and no @DocumentId field", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = nowTs();

  await assertSucceeds(
    aliceDb.collection("incidents").doc("inc_1").set({
      cityScope: "PAGADIAN",
      userId: ALICE_UID,
      reporterName: "Alice Santos",
      category: "FLOOD",
      severity: "HIGH",
      barangay: "Balangasan",
      latitude: 7.8265,
      longitude: 123.4352,
      description: "Waist-deep flood along Purok Tabing Ilog",
      affectedCount: 12,
      vulnerableTags: ["SENIOR"],
      status: "SUBMITTED",
      aiPriorityScore: 78,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Scoped list succeeds; unfiltered list fails
  await assertSucceeds(aliceDb.collection("incidents").where("cityScope", "==", "PAGADIAN").get());
  await assertFails(aliceDb.collection("incidents").get());

  // Reject 'id' field in payload
  await assertFails(
    aliceDb.collection("incidents").doc("inc_2").set({
      id: "inc_2",
      cityScope: "PAGADIAN",
      userId: ALICE_UID,
      reporterName: "Alice Santos",
      category: "FLOOD",
      severity: "LOW",
      barangay: "Dao",
      latitude: 7.84,
      longitude: 123.44,
      description: "Minor drainage backup",
      affectedCount: 2,
      vulnerableTags: [],
      status: "SUBMITTED",
      aiPriorityScore: 25,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Resolve and verify terminal lock
  await assertSucceeds(
    aliceDb.collection("incidents").doc("inc_1").update({
      status: "RESOLVED",
      afterActionNote: "Evacuated families safely",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("incidents").doc("inc_1").update({
      status: "VERIFIED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Rescue units prevent duplicate dispatch to different incidents", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = nowTs();

  await assertSucceeds(
    aliceDb.collection("rescue_units").doc("unit_1").set({
      cityScope: "PAGADIAN",
      name: "CDRRMO Rescue Boat 1",
      unitType: "BOAT",
      status: "AVAILABLE",
      baseBarangay: "Balangasan",
      latitude: 7.826,
      longitude: 123.436,
      personnelCount: 5,
      maintenanceNote: "Ready",
      assignedIncidentId: "",
      createdByUid: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("rescue_units").doc("unit_1").update({
      status: "DISPATCHED",
      assignedIncidentId: "inc_1",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Re-dispatching to inc_2 while already DISPATCHED must fail
  await assertFails(
    aliceDb.collection("rescue_units").doc("unit_1").update({
      status: "DISPATCHED",
      assignedIncidentId: "inc_2",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Audit logs are strictly append-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    aliceDb.collection("audit_logs").doc("log_1").set({
      cityScope: "PAGADIAN",
      actorUid: ALICE_UID,
      actorRole: "CDRRMO",
      actionType: "DISPATCH_UNIT",
      entityType: "INCIDENT",
      entityId: "inc_1",
      summary: "Dispatched Rescue Boat 1 to Balangasan",
      createdAt: nowTs(),
    })
  );
  await assertFails(
    aliceDb.collection("audit_logs").doc("log_1").update({ summary: "Tampered" })
  );
  await assertFails(aliceDb.collection("audit_logs").doc("log_1").delete());
});
