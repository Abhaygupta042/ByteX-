const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "teacher_alice_123";
const BOB_UID = "teacher_bob_456";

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

test("Unauthenticated users cannot read or write any LipiGuru collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("scans").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("error_events").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("flywheel_samples")
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("flywheel_samples")
      .doc("sample_1")
      .set({
        userId: ALICE_UID,
        studentName: "Aarav",
        subject: "Mathematics",
        originalOcrText: "factoriz",
        confirmedLabel: "Factorise",
        language: "Hinglish",
        verificationMethod: "tap_chip",
        confidenceBefore: 0.62,
        createdAt: now,
      })
  );
});

test("Owner can create, list, and partially update NotebookScan; extra fields and immutable mutations fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("scans")
      .doc("scan_1")
      .set({
        userId: ALICE_UID,
        studentName: "Aarav Sharma",
        subject: "Mathematics",
        language: "Hinglish",
        overallSummary: "Step 3 mein sign error hai.",
        redCount: 1,
        yellowCount: 2,
        greenCount: 3,
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("scans").get()
  );

  // Partial update of counts when user verifies a Yellow box into Green
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("scans")
      .doc("scan_1")
      .update({
        yellowCount: 1,
        greenCount: 4,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("scans")
      .doc("scan_1")
      .update({
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Reject ghost field / @DocumentId id injection on create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("scans")
      .doc("scan_2")
      .set({
        id: "scan_2",
        userId: ALICE_UID,
        studentName: "Priya",
        subject: "Science",
        language: "Hindi",
        overallSummary: "Good notes",
        redCount: 0,
        yellowCount: 0,
        greenCount: 2,
        createdAt: created,
        updatedAt: created,
      })
  );
});

test("Owner can log and resolve ErrorEvent; invalid category or cross-user read fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("error_events")
      .doc("err_1")
      .set({
        userId: ALICE_UID,
        scanId: "scan_1",
        studentName: "Aarav Sharma",
        subject: "Mathematics",
        category: "math_error",
        rawText: "2x(x-2) + 1(x-2) = 0",
        vernacularFeedback: "Step 3 mein +1 ki jagah -1 hona chahiye.",
        language: "Hinglish",
        resolved: false,
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("error_events").get()
  );

  // Toggle resolved status
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("error_events")
      .doc("err_1")
      .update({
        resolved: true,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Cross-user read & write blocked
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("error_events")
      .doc("err_1")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("error_events")
      .get()
  );

  // Invalid category rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("error_events")
      .doc("err_bad")
      .set({
        userId: ALICE_UID,
        scanId: "scan_1",
        studentName: "Aarav",
        subject: "Mathematics",
        category: "unknown_error",
        rawText: "test",
        vernacularFeedback: "feedback",
        language: "Hinglish",
        resolved: false,
        createdAt: created,
        updatedAt: created,
      })
  );
});

test("Owner can save FlywheelSample with or without cropBase64; future timestamps and cross-user writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 3000);

  // With optional cropBase64
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("flywheel_samples")
      .doc("fw_1")
      .set({
        userId: ALICE_UID,
        studentName: "Priya Verma",
        subject: "Science",
        originalOcrText: "प्रकाश सश्लेषण",
        confirmedLabel: "प्रकाश संश्लेषण",
        language: "Hindi",
        verificationMethod: "voice_confirm",
        confidenceBefore: 0.71,
        cropBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJ",
        createdAt: now,
      })
  );

  // Without optional cropBase64
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("flywheel_samples")
      .doc("fw_2")
      .set({
        userId: ALICE_UID,
        studentName: "Rohan Kumar",
        subject: "Physics",
        originalOcrText: "Accleration",
        confirmedLabel: "Acceleration",
        language: "English",
        verificationMethod: "tap_chip",
        confidenceBefore: 0.68,
        createdAt: now,
      })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("flywheel_samples")
      .doc("fw_future")
      .set({
        userId: ALICE_UID,
        studentName: "Rohan",
        subject: "Physics",
        originalOcrText: "test",
        confirmedLabel: "test",
        language: "English",
        verificationMethod: "custom_edit",
        confidenceBefore: 0.5,
        createdAt: new Date(Date.now() + 60000),
      })
  );

  // Reject cross-user write
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("flywheel_samples")
      .doc("fw_spoof")
      .set({
        userId: ALICE_UID,
        studentName: "Spoof",
        subject: "Physics",
        originalOcrText: "x",
        confirmedLabel: "y",
        language: "English",
        verificationMethod: "tap_chip",
        confidenceBefore: 0.5,
        createdAt: now,
      })
  );
});
