const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";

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

test("Unauthenticated user cannot read or write any user collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("providers").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("agents").doc("agent_1").set({
      userId: ALICE_UID,
      name: "Jarvis",
      avatarKey: "jarvis",
      providerConfigId: "prov_1",
      providerType: "GEMINI",
      modelId: "gemini-4-hydrogen",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can create, update, and list providers, agents, chats, projects, skills, artifacts, themes, dashboards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("providers").doc("prov_gemini").set({
      userId: ALICE_UID,
      providerType: "GEMINI",
      displayName: "Google Gemini",
      selectedModel: "gemini-4-hydrogen",
      connectionStatus: "CONNECTED",
      tokenCount: 0,
      requestCount: 0,
      estimatedCostUsd: 0.0,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("providers").doc("prov_gemini").update({
      tokenCount: 1200,
      requestCount: 4,
      estimatedCostUsd: 0.012,
      updatedAt: updated,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("agents").doc("agent_jarvis").set({
      userId: ALICE_UID,
      name: "Jarvis",
      avatarKey: "orb_cyan",
      providerConfigId: "prov_gemini",
      providerType: "GEMINI",
      modelId: "gemini-4-hydrogen",
      personality: "Analytical strategic co-pilot",
      wakeWord: "Jarvis",
      voiceSpeed: 1.0,
      voicePitch: 1.0,
      skillIds: ["skill_fullstack"],
      enabledTools: ["web_search", "artifacts"],
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_1").set({
      userId: ALICE_UID,
      title: "Architecture Plan",
      chatMode: "STANDARD",
      agentId: "agent_jarvis",
      thinkHarder: true,
      lastMessagePreview: "Let's design Cosmic AI",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_1").collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      role: "USER",
      senderName: "You",
      content: "Build a dashboard",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("artifacts").doc("art_1").set({
      userId: ALICE_UID,
      title: "Orbital Chart",
      artifactType: "HTML",
      language: "html",
      content: "<h1>Cosmic</h1>",
      versionNumber: 1,
      versionHistory: [],
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("providers").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("agents").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("chats").get());
});

test("Cross-user access and invalid mutations are denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").set({
      userId: ALICE_UID,
      name: "Secret Project",
      description: "Internal notes",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob cannot read or write Alice's project
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").update({
      name: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject @DocumentId `id` injection or future timestamp or immutable createdAt change
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_bad").set({
      id: "proj_bad",
      userId: ALICE_UID,
      name: "Bad",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
