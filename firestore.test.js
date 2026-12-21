const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_dev_123";
const BOB_UID = "bob_dev_456";
const SAMPLE_HASH_A = "a".repeat(64);
const SAMPLE_HASH_B = "b".repeat(64);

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

function buildApiKeyPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 5000);
  return {
    ownerUid: uid,
    name: "Production Mobile App",
    description: "Android client integration",
    keyPrefix: "abhi_live_",
    maskedKey: "abhi_live_••••9f2a",
    keyHash: SAMPLE_HASH_A,
    status: "ACTIVE",
    totalRequests: 0,
    requestsToday: 0,
    lastUsedDateKey: "",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Unauthenticated user cannot read or write any developer collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("apiKeys").get());
  await assertFails(unauthDb.collection("apiKeys").doc("k1").set(buildApiKeyPayload(ALICE_UID)));
  await assertFails(unauthDb.collection("apiUsage").get());
  await assertFails(unauthDb.collection("abhiKnowledge").get());
  await assertFails(unauthDb.collection("developerSettings").doc(ALICE_UID).get());
});

test("Owner can create, rename, record usage, and revoke API key (terminal lock enforced)", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const keyRef = aliceDb.collection("apiKeys").doc("key_alice_1");

  await assertSucceeds(keyRef.set(buildApiKeyPayload(ALICE_UID)));

  // Reject ghost field / shadow update
  await assertFails(
    keyRef.update({ name: "Renamed", isAdmin: true, updatedAt: new Date(Date.now() - 1000) })
  );

  // Reject invalid hash format or raw secret saved in maskedKey/keyHash
  await assertFails(
    aliceDb.collection("apiKeys").doc("key_bad_hash").set(
      buildApiKeyPayload(ALICE_UID, { keyHash: "abhi_live_raw_secret_not_sha256" })
    )
  );

  // Reject @DocumentId `id` field
  await assertFails(
    aliceDb.collection("apiKeys").doc("key_with_id").set(
      buildApiKeyPayload(ALICE_UID, { id: "key_with_id" })
    )
  );

  // Valid metadata rename
  await assertSucceeds(
    keyRef.update({
      name: "Updated Key Name",
      description: "Internal testing",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Valid usage counter update
  await assertSucceeds(
    keyRef.update({
      totalRequests: 1,
      requestsToday: 1,
      lastUsedDateKey: "2026-12-20",
      lastUsedAt: new Date(Date.now() - 1500),
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Reject decrementing totalRequests
  await assertFails(
    keyRef.update({
      totalRequests: 0,
      requestsToday: 0,
      lastUsedDateKey: "2026-12-20",
      lastUsedAt: new Date(Date.now() - 1200),
      updatedAt: new Date(Date.now() - 1200),
    })
  );

  // Reject future timestamp
  await assertFails(
    keyRef.update({
      name: "Future",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Revoke key (terminal transition)
  await assertSucceeds(
    keyRef.update({
      status: "REVOKED",
      revokedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Once REVOKED, cannot re-activate or mutate
  await assertFails(
    keyRef.update({
      status: "ACTIVE",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    keyRef.update({
      name: "Should fail after revoke",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation: Alice cannot read, list, update, or delete Bob's keys/usage/knowledge", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("apiKeys").doc("bob_key_1").set(
      buildApiKeyPayload(BOB_UID, { keyHash: SAMPLE_HASH_B })
    );
    await db.collection("apiKeyLimits").doc("bob_key_1").set({
      ownerUid: BOB_UID,
      keyId: "bob_key_1",
      windowStartMs: Date.now() - 1000,
      requestCount: 2,
      limitPerMinute: 30,
      updatedAt: now,
    });
    await db.collection("apiUsage").doc("bob_usage_1").set({
      ownerUid: BOB_UID,
      keyId: "bob_key_1",
      keyName: "Bob Key",
      endpoint: "/api/v1/chat/completions",
      statusCode: 200,
      success: true,
      latencyMs: 320,
      dateKey: "2026-12-20",
      sourceCount: 1,
      createdAt: now,
    });
    await db.collection("abhiKnowledge").doc("bob_doc_1").set({
      ownerUid: BOB_UID,
      title: "Private Note",
      topic: "Secret",
      content: "Bob only knowledge",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("developerSettings").doc(BOB_UID).set({
      ownerUid: BOB_UID,
      rateLimitPerMinute: 30,
      useCloudKnowledge: true,
      useLocalKnowledge: true,
      createdAt: now,
      updatedAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("apiKeys").doc("bob_key_1").get());
  await assertFails(aliceDb.collection("apiKeys").doc("bob_key_1").delete());
  await assertFails(aliceDb.collection("apiKeys").get());
  await assertSucceeds(aliceDb.collection("apiKeys").where("ownerUid", "==", ALICE_UID).get());
  await assertFails(aliceDb.collection("apiKeyLimits").doc("bob_key_1").get());
  await assertFails(aliceDb.collection("apiUsage").doc("bob_usage_1").get());
  await assertFails(aliceDb.collection("abhiKnowledge").doc("bob_doc_1").get());
  await assertFails(aliceDb.collection("developerSettings").doc(BOB_UID).get());
});

test("Rate limit & append-only usage validation against owned key", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);
  await assertSucceeds(aliceDb.collection("apiKeys").doc("alice_key_1").set(buildApiKeyPayload(ALICE_UID)));

  // Valid rate limit doc
  const limitRef = aliceDb.collection("apiKeyLimits").doc("alice_key_1");
  await assertSucceeds(
    limitRef.set({
      ownerUid: ALICE_UID,
      keyId: "alice_key_1",
      windowStartMs: Date.now() - 2000,
      requestCount: 1,
      limitPerMinute: 30,
      updatedAt: now,
    })
  );

  // Reject exceeding 30 req/min cap
  await assertFails(
    limitRef.update({
      windowStartMs: Date.now() - 2000,
      requestCount: 31,
      limitPerMinute: 30,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Valid usage log without PII
  const usageRef = aliceDb.collection("apiUsage").doc("usage_1");
  await assertSucceeds(
    usageRef.set({
      ownerUid: ALICE_UID,
      keyId: "alice_key_1",
      keyName: "Production Mobile App",
      endpoint: "/api/v1/chat/completions",
      statusCode: 200,
      success: true,
      latencyMs: 412,
      dateKey: "2026-12-20",
      sourceCount: 2,
      createdAt: now,
    })
  );

  // Reject usage log referencing non-existent key
  await assertFails(
    aliceDb.collection("apiUsage").doc("usage_orphan").set({
      ownerUid: ALICE_UID,
      keyId: "missing_key_99",
      keyName: "Ghost",
      endpoint: "/api/v1/chat/completions",
      statusCode: 200,
      success: true,
      latencyMs: 100,
      dateKey: "2026-12-20",
      sourceCount: 0,
      createdAt: now,
    })
  );

  // Reject updating immutable usage log
  await assertFails(usageRef.update({ statusCode: 500 }));
});

test("Cloud Knowledge and Developer Settings enforce schema and ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const knowledgeRef = aliceDb.collection("abhiKnowledge").doc("doc_1");
  await assertSucceeds(
    knowledgeRef.set({
      ownerUid: ALICE_UID,
      title: "ABHI AI Creator",
      topic: "Identity",
      question: "Who created ABHI AI?",
      content: "Abhishek Kumar created ABHI AI.",
      sourceName: "manual",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("abhiKnowledge").where("ownerUid", "==", ALICE_UID).get()
  );

  const settingsRef = aliceDb.collection("developerSettings").doc(ALICE_UID);
  await assertSucceeds(
    settingsRef.set({
      ownerUid: ALICE_UID,
      rateLimitPerMinute: 30,
      useCloudKnowledge: true,
      useLocalKnowledge: true,
      customApiBaseUrl: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    settingsRef.update({
      rateLimitPerMinute: 100,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
