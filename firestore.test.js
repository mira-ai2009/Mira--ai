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

test("Unauthenticated user cannot read or write profiles, conversations, messages, or memories", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("studioMedia").get()
  );
});

test("User profile CRUD and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      preferredLanguage: "en",
      voiceEnabled: true,
      memoryConsentGranted: true,
      assistantTone: "balanced",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update of allowed fields succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "hinglish",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Shadow update with ghost field fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt mutation fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write/list fails
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
});

test("Conversations & messages CRUD, parent gate, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Creating message before parent conversation exists fails
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .collection("messages")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        role: "user",
        content: "Hello Mira",
        createdAt: now,
      })
  );

  // Creating conversation succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .set({
        userId: ALICE_UID,
        title: "Morning Briefing",
        lastMessagePreview: "Hello Mira",
        languageHint: "en",
        messageCount: 1,
        createdAt: now,
        updatedAt: now,
      })
  );

  // Creating message under existing conversation succeeds (omitting null optional keys)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .collection("messages")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        role: "user",
        content: "Hello Mira",
        attachmentType: "none",
        toolsUsed: ["datetime"],
        createdAt: now,
      })
  );

  // Listing conversations & messages succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .collection("messages")
      .get()
  );

  // Reject @DocumentId `id` key in payload
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_2")
      .set({
        id: "conv_2",
        userId: ALICE_UID,
        title: "Bad Doc",
        lastMessagePreview: "",
        languageHint: "en",
        messageCount: 0,
        createdAt: now,
        updatedAt: now,
      })
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_1")
      .collection("messages")
      .get()
  );
});

test("Memories CRUD, bounds validation, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").set({
      userId: ALICE_UID,
      content: "Prefers concise Kotlin code examples",
      category: "preference",
      source: "user_approved",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Future timestamp fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_2").set({
      userId: ALICE_UID,
      content: "Future memory",
      category: "fact",
      source: "manual",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user memory list & delete fails
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").delete()
  );

  // Owner delete succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").delete()
  );
});

test("StudioMedia CRUD, bounds validation, immutability, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("studioMedia").doc("media_1").set({
      userId: ALICE_UID,
      mediaType: "image",
      mode: "text_to_image",
      prompt: "Futuristic neon Tokyo alleyway at dusk",
      style: "cinematic",
      providerId: "firebase_ai_image",
      modelName: "gemini-nano-banana-2.1",
      storagePath: "users/alice_uid_123/studio/media_1.png",
      downloadUrl: "https://firebasestorage.googleapis.com/v0/b/demo/o/media_1.png",
      durationSeconds: 0,
      resolution: "1024x1024",
      estimatedCostNote: "Blaze pay-as-you-go (~$0.039/image)",
      createdAt: now,
    })
  );

  // Valid video metadata succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("studioMedia").doc("media_2").set({
      userId: ALICE_UID,
      mediaType: "video",
      mode: "text_to_video",
      prompt: "A golden retriever running along a misty beach",
      style: "photorealistic",
      providerId: "backend_video_proxy",
      modelName: "cloud-video-backend",
      durationSeconds: 10,
      resolution: "720p",
      estimatedCostNote: "Configured via secure video backend",
      createdAt: now,
    })
  );

  // Invalid video duration fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("studioMedia").doc("media_bad").set({
      userId: ALICE_UID,
      mediaType: "video",
      mode: "text_to_video",
      prompt: "Invalid duration test",
      style: "cinematic",
      providerId: "backend_video_proxy",
      modelName: "cloud-video-backend",
      durationSeconds: 12,
      resolution: "720p",
      estimatedCostNote: "Test",
      createdAt: now,
    })
  );

  // Ghost field fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("studioMedia").doc("media_ghost").set({
      id: "media_ghost",
      userId: ALICE_UID,
      mediaType: "image",
      mode: "text_to_image",
      prompt: "Ghost id test",
      style: "cinematic",
      providerId: "firebase_ai_image",
      modelName: "gemini-nano-banana-2.1",
      durationSeconds: 0,
      resolution: "1024x1024",
      estimatedCostNote: "Test",
      createdAt: now,
    })
  );

  // Update is disallowed (immutable media history items)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("studioMedia").doc("media_1").update({
      prompt: "Modified prompt",
    })
  );

  // Owner list & delete succeed; cross-user denied
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("studioMedia").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("studioMedia").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("studioMedia").doc("media_1").delete()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("studioMedia").doc("media_1").delete()
  );
});

test("SocialApprovals enforce explicit userApproved==true, immutability, owner isolation, and studioUsage read-only client protection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Publishing without userApproved == true must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("socialApprovals").doc("soc_bad").set({
      userId: ALICE_UID,
      mediaId: "media_1",
      mediaType: "image",
      platform: "instagram",
      caption: "Sharing art",
      userApproved: false,
      dispatchMethod: "android_share_intent",
      createdAt: now,
    })
  );

  // Client cannot forge server usage counters
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("studioUsage").doc("2026-12-08").set({
      userId: ALICE_UID,
      totalRequests: 0,
    })
  );

  // Explicit userApproved == true succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("socialApprovals").doc("soc_ok").set({
      userId: ALICE_UID,
      mediaId: "media_1",
      mediaType: "image",
      platform: "instagram",
      caption: "Created with MIRA AI #art",
      userApproved: true,
      dispatchMethod: "android_share_intent",
      createdAt: now,
    })
  );

  // Cross-user read & write denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("socialApprovals").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("socialApprovals").doc("soc_ok").delete()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("socialApprovals").doc("soc_ok").delete()
  );
});

test("SocialConnections prevent client spoofing and platformSecrets/oauthStates block all client access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Client cannot forge OAuth connection status
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("socialConnections").doc("instagram").set({
      userId: ALICE_UID,
      platformId: "instagram",
      status: "connected",
      updatedAt: now,
    })
  );

  // Server-only secrets and OAuth PKCE state are inaccessible from client SDK
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("platformSecrets").doc("instagram").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("platformSecrets").doc("instagram").set({
      accessToken: "spoofed",
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("oauthStates").doc("st_123").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("socialConnections").get()
  );
});

test("ScheduledPosts enforce approval or explicit autoPublishOptIn, idempotencyKey immutability, and owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Scheduling directly without userApproved or autoPublishOptIn must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("scheduledPosts").doc("post_bad").set({
      userId: ALICE_UID,
      title: "AI Video Launch",
      caption: "Check out our new AI update #ai",
      platforms: ["youtube", "instagram"],
      mediaType: "video",
      mediaId: "vid_1",
      scheduledForEpochMs: Date.now() + 3600000,
      status: "scheduled",
      userApproved: false,
      autoPublishOptIn: false,
      retryCount: 0,
      idempotencyKey: "key_post_bad_1234",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Draft post before approval succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("scheduledPosts").doc("post_1").set({
      userId: ALICE_UID,
      title: "AI Video Draft",
      caption: "Draft caption #ai",
      platforms: ["youtube", "instagram"],
      mediaType: "video",
      mediaId: "vid_1",
      scheduledForEpochMs: Date.now() + 3600000,
      status: "awaiting_approval",
      userApproved: false,
      autoPublishOptIn: false,
      retryCount: 0,
      idempotencyKey: "key_post_1_123456",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner approves and transitions to scheduled
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("scheduledPosts").doc("post_1").update({
      userApproved: true,
      status: "scheduled",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Modifying idempotencyKey must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("scheduledPosts").doc("post_1").update({
      idempotencyKey: "changed_key_12345",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("scheduledPosts").get()
  );
});

test("AutomationCampaigns, AgentWorkflows, and AutomationLogs enforce schemas, anti-spam caps, and owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Anti-spam limit: maxPostsPerDay > 5 must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("automationCampaigns").doc("camp_spam").set({
      userId: ALICE_UID,
      name: "Too Frequent",
      niche: "AI Tech",
      language: "en",
      scheduleType: "daily",
      targetPlatforms: ["x"],
      requireApproval: true,
      autoPublishEnabled: false,
      isActive: true,
      maxPostsPerDay: 25,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("automationCampaigns").doc("camp_1").set({
      userId: ALICE_UID,
      name: "Daily AI Briefing",
      niche: "Artificial Intelligence",
      language: "bn",
      scheduleType: "daily",
      targetPlatforms: ["youtube", "instagram"],
      requireApproval: true,
      autoPublishEnabled: false,
      isActive: true,
      maxPostsPerDay: 2,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("agentWorkflows").doc("wf_1").set({
      userId: ALICE_UID,
      goalPrompt: "Create a 30s AI news reel in Bengali",
      status: "running",
      currentStepIndex: 2,
      stepsJson: "[]",
      language: "bn",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("automationLogs").doc("log_1").set({
      userId: ALICE_UID,
      agentName: "ResearchAgent",
      action: "trend_scan",
      summary: "Scanned AI tech trends cleanly.",
      status: "success",
      createdAt: now,
    })
  );

  // Logs are immutable
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("automationLogs").doc("log_1").update({
      status: "error",
    })
  );

  // Cross-user isolation
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("automationCampaigns").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("agentWorkflows").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("automationLogs").get()
  );
});

