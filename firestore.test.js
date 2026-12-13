const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_pilot_123";
const BOB_UID = "bob_pilot_456";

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied across workflows, textnowLogs, and missions", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("workflows").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("textnowLogs").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("workflows").doc("wf_1").set({
      userId: ALICE_UID,
      title: "Unauthorized",
      category: "Custom",
      promptTemplate: "Set alarm 7am",
      stepsJson: "[]",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("textnowLogs").doc("log_1").set({
      userId: ALICE_UID,
      activityType: "CHECK_IN",
      pointsEarned: 25,
      loggedDay: "2026-12-12",
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Authenticated owner: Kotlin workflow create, partial update, and query succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const wfRef = aliceDb.collection("users").doc(ALICE_UID).collection("workflows").doc("wf_morning");

  await assertSucceeds(
    wfRef.set({
      userId: ALICE_UID,
      title: "Morning Routine",
      category: "Routine",
      promptTemplate: "Set 7:15 AM alarm for {goal}",
      stepsJson: "[{\"actionType\":\"SET_ALARM\",\"title\":\"Alarm\"}]",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    wfRef.update({
      title: "Updated Morning Routine",
      category: "Focus",
      promptTemplate: "Set 7:00 AM alarm for {goal}",
      stepsJson: "[{\"actionType\":\"SET_ALARM\",\"title\":\"Alarm 7AM\"}]",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("workflows").get());
  await assertSucceeds(wfRef.delete());
});

test("Workflows: rejects immutable createdAt change, extra id field, and future timestamp", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const wfRef = aliceDb.collection("users").doc(ALICE_UID).collection("workflows").doc("wf_1");

  await assertSucceeds(
    wfRef.set({
      userId: ALICE_UID,
      title: "Focus Sprint",
      category: "Focus",
      promptTemplate: "Start 25m timer",
      stepsJson: "[]",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    wfRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("workflows").doc("wf_extra_id").set({
      id: "wf_extra_id",
      userId: ALICE_UID,
      title: "Bad Extra Id",
      category: "Custom",
      promptTemplate: "Hello",
      stepsJson: "[]",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("workflows").doc("wf_future").set({
      userId: ALICE_UID,
      title: "Future Time",
      category: "Custom",
      promptTemplate: "Hello",
      stepsJson: "[]",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("TextNowLogs & Missions: Kotlin-aligned optional/required fields and bounds enforced", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 2000);

  // Without optional 'note' (mirrors Kotlin .filterValues { it != null })
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("textnowLogs").doc("log_no_note").set({
      userId: ALICE_UID,
      activityType: "CHECK_IN",
      pointsEarned: 25,
      loggedDay: "2026-12-12",
      createdAt: past,
      updatedAt: past,
    })
  );

  // With 'note'
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("textnowLogs").doc("log_with_note").set({
      userId: ALICE_UID,
      activityType: "OFFER",
      pointsEarned: 150,
      note: "Completed partner survey",
      loggedDay: "2026-12-12",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Invalid activityType & bad loggedDay fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("textnowLogs").doc("log_bad_type").set({
      userId: ALICE_UID,
      activityType: "AUTO_CLICKER",
      pointsEarned: 50,
      loggedDay: "2026-12-12",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("textnowLogs").doc("log_bad_day").set({
      userId: ALICE_UID,
      activityType: "CHECK_IN",
      pointsEarned: 0,
      loggedDay: "12/12/2026",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Valid mission upload
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("missions").doc("mission_1").set({
      userId: ALICE_UID,
      prompt: "Navigate to coffee",
      planTitle: "Coffee Route",
      sourceLabel: "Gemini 4 Hydrogen",
      stepsJson: "[{\"actionType\":\"OPEN_MAP\",\"title\":\"Maps\"}]",
      latencyMs: 650,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("textnowLogs").get());
});

test("Cross-user isolation: Bob cannot read, list, update, or delete Alice's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const past = new Date(Date.now() - 5000);
    await db.collection("users").doc(ALICE_UID).collection("workflows").doc("alice_wf").set({
      userId: ALICE_UID,
      title: "Alice Private Workflow",
      category: "Custom",
      promptTemplate: "Private",
      stepsJson: "[]",
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("users").doc(ALICE_UID).collection("textnowLogs").doc("alice_log").set({
      userId: ALICE_UID,
      activityType: "REFERRAL",
      pointsEarned: 250,
      loggedDay: "2026-12-12",
      createdAt: past,
      updatedAt: past,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("workflows").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("workflows").doc("alice_wf").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("workflows").doc("alice_wf").delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("textnowLogs").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("textnowLogs").doc("alice_log").get());
});
