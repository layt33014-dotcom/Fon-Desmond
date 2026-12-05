const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validVideoPayload(userId, nowOffsetMs = -1000) {
  const ts = new Date(Date.now() + nowOffsetMs);
  return {
    userId,
    prompt: "a cat dancing in Bamenda",
    title: "Bamenda Groove Cat",
    style: "CARTOON",
    durationSeconds: 10,
    aspectRatio: "RATIO_9_16",
    narrationScript: "A joyful cat dances through the vibrant streets of Bamenda at golden hour.",
    sceneCount: 4,
    createdAt: ts,
    updatedAt: ts,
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

test("Unauthenticated user cannot read or write user videos", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/videos`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/videos`).doc("vid-1").set(validVideoPayload(ALICE_UID))
  );
});

test("Authenticated owner can create, list, rename, and delete valid video metadata", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const videosCol = aliceDb.collection(`users/${ALICE_UID}/videos`);

  // Empty list query succeeds
  await assertSucceeds(videosCol.orderBy("createdAt", "desc").get());

  // Valid create payload (no @DocumentId `id` field)
  await assertSucceeds(videosCol.doc("vid-1").set(validVideoPayload(ALICE_UID, -5000)));

  // List populated collection succeeds
  await assertSucceeds(videosCol.orderBy("createdAt", "desc").get());

  // Partial title update succeeds while preserving createdAt and userId
  await assertSucceeds(
    videosCol.doc("vid-1").update({
      title: "Dancing Cat in Bamenda",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Delete succeeds
  await assertSucceeds(videosCol.doc("vid-1").delete());
});

test("Rejects @DocumentId id field, ghost fields, invalid enums, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const videosCol = aliceDb.collection(`users/${ALICE_UID}/videos`);

  // Reject explicit id key
  await assertFails(
    videosCol.doc("vid-bad-id").set({
      id: "vid-bad-id",
      ...validVideoPayload(ALICE_UID),
    })
  );

  // Reject ghost field
  await assertFails(
    videosCol.doc("vid-ghost").set({
      ...validVideoPayload(ALICE_UID),
      isAdmin: true,
    })
  );

  // Reject invalid style enum
  await assertFails(
    videosCol.doc("vid-style").set({
      ...validVideoPayload(ALICE_UID),
      style: "PIXEL_ART",
    })
  );

  // Reject invalid duration
  await assertFails(
    videosCol.doc("vid-dur").set({
      ...validVideoPayload(ALICE_UID),
      durationSeconds: 30,
    })
  );

  // Reject future timestamp
  await assertFails(
    videosCol.doc("vid-future").set(validVideoPayload(ALICE_UID, 60000))
  );

  // Reject immutable createdAt/prompt mutation on update
  await assertSucceeds(videosCol.doc("vid-ok").set(validVideoPayload(ALICE_UID, -5000)));
  await assertFails(
    videosCol.doc("vid-ok").update({
      createdAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    videosCol.doc("vid-ok").update({
      prompt: "tampered prompt",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Cross-user access is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection(`users/${BOB_UID}/videos`).doc("bob-vid").set(
      validVideoPayload(BOB_UID, -5000)
    );
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection(`users/${BOB_UID}/videos`).get());
  await assertFails(aliceDb.collection(`users/${BOB_UID}/videos`).doc("bob-vid").get());
  await assertFails(
    aliceDb.collection(`users/${BOB_UID}/videos`).doc("bob-vid").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(aliceDb.collection(`users/${BOB_UID}/videos`).doc("bob-vid").delete());
});
