const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  isAllowedCorsOrigin,
  validateImageRequest,
  validateVideoRequest,
  validateSocialPublishRequest,
  validateScheduledEnqueueRequest,
  validateProfileUpdateRequest,
  encodeOperationId,
  decodeOperationId,
  SlidingWindowRateLimiter,
} = require("../validation");
const { listPlatformDescriptors, getPlatformClientConfig } = require("../platforms/registry");
const { buildOAuthAuthorizeUrl } = require("../platforms/adapters");

test("isAllowedCorsOrigin permits native Android clients and hosted project domains only", () => {
  assert.equal(isAllowedCorsOrigin(undefined, "gen-lang-client-0615091721"), true);
  assert.equal(
    isAllowedCorsOrigin("https://gen-lang-client-0615091721.web.app", "gen-lang-client-0615091721"),
    true
  );
  assert.equal(
    isAllowedCorsOrigin("https://gen-lang-client-0615091721.firebaseapp.com", "gen-lang-client-0615091721"),
    true
  );
  assert.equal(
    isAllowedCorsOrigin("https://evil.example.com", "gen-lang-client-0615091721"),
    false
  );
});

test("validateImageRequest validates prompt and sourceImageBase64 requirements", () => {
  assert.equal(validateImageRequest({ mode: "text_to_image", prompt: "" }).valid, false);
  assert.equal(
    validateImageRequest({ mode: "image_edit", prompt: "Add sunset" }).valid,
    false
  );
  const ok = validateImageRequest({
    mode: "image_edit",
    prompt: "Add golden hour lighting",
    aspectRatio: "16:9",
    sourceImageBase64: "AQID",
  });
  assert.equal(ok.valid, true);
  assert.equal(ok.value.aspectRatio, "16:9");
});

test("validateVideoRequest enforces 5-30s durations and 240p-1080p resolutions", () => {
  assert.equal(
    validateVideoRequest({
      mode: "text_to_video",
      prompt: "Ocean waves",
      durationSeconds: 12,
      resolution: "720p",
    }).valid,
    false
  );
  assert.equal(
    validateVideoRequest({
      mode: "text_to_video",
      prompt: "Ocean waves",
      durationSeconds: 15,
      resolution: "4k",
    }).valid,
    false
  );
  const ok = validateVideoRequest({
    mode: "text_to_video",
    prompt: "Slow aerial ocean flight",
    durationSeconds: 30,
    resolution: "1080p",
  });
  assert.equal(ok.valid, true);
  assert.equal(ok.value.durationSeconds, 30);
  assert.equal(ok.value.resolution, "1080p");
});

test("validateSocialPublishRequest rejects unapproved requests and invalid platforms", () => {
  assert.equal(
    validateSocialPublishRequest({
      userApproved: false,
      platform: "instagram",
      caption: "Hello world",
      mediaType: "image",
    }).valid,
    false
  );
  assert.equal(
    validateSocialPublishRequest({
      userApproved: "true",
      platform: "instagram",
      caption: "Hello world",
      mediaType: "image",
    }).valid,
    false
  );
  assert.equal(
    validateSocialPublishRequest({
      userApproved: true,
      platform: "unknown_net",
      caption: "Hello world",
      mediaType: "image",
    }).valid,
    false
  );
  const ok = validateSocialPublishRequest({
    userApproved: true,
    platform: "instagram",
    caption: "Created with MIRA AI #generativeart",
    mediaType: "image",
    mediaId: "img_1234",
    mediaUrl: "https://firebasestorage.googleapis.com/v0/b/test/o/img.png",
  });
  assert.equal(ok.valid, true);
  assert.equal(ok.value.platform, "instagram");
  assert.equal(ok.value.userApproved, true);
});

test("encodeOperationId and decodeOperationId round-trip Veo operation names safely", () => {
  const op = "models/veo-2.0-generate-001/operations/abc123xyz";
  const encoded = encodeOperationId(op);
  assert.equal(decodeOperationId(encoded), op);
  assert.equal(decodeOperationId("bad"), null);
});

test("SlidingWindowRateLimiter enforces per-caller request quota", () => {
  const limiter = new SlidingWindowRateLimiter(2, 60_000);
  assert.equal(limiter.checkAndConsume("uid:alice", 1000).allowed, true);
  assert.equal(limiter.checkAndConsume("uid:alice", 2000).allowed, true);
  assert.equal(limiter.checkAndConsume("uid:alice", 3000).allowed, false);
  assert.equal(limiter.checkAndConsume("uid:alice", 65_000).allowed, true);
});

test("platform registry reports Setup Required honestly when env credentials are absent", () => {
  const emptyEnv = {};
  const list = listPlatformDescriptors(emptyEnv);
  const yt = list.find((p) => p.platformId === "youtube");
  const share = list.find((p) => p.platformId === "android_share");
  assert.ok(yt);
  assert.equal(yt.configured, false);
  assert.equal(yt.setupRequired, true);
  assert.deepEqual(yt.missingEnvVars, ["YOUTUBE_CLIENT_ID", "YOUTUBE_CLIENT_SECRET"]);
  assert.equal(share.configured, true);
  assert.equal(share.setupRequired, false);

  const ytConfigured = getPlatformClientConfig("youtube", {
    YOUTUBE_CLIENT_ID: "cid",
    YOUTUBE_CLIENT_SECRET: "csec",
  });
  assert.equal(ytConfigured.configured, true);
  const urlRes = buildOAuthAuthorizeUrl({
    platformId: "youtube",
    state: "st_12345678",
    codeChallenge: "ch_abc",
    redirectUri: "https://example.com/callback",
    env: { YOUTUBE_CLIENT_ID: "cid", YOUTUBE_CLIENT_SECRET: "csec" },
  });
  assert.equal(urlRes.ok, true);
  assert.ok(urlRes.authorizeUrl.includes("code_challenge=ch_abc"));
});

test("validateScheduledEnqueueRequest enforces approval/autoPublishOptIn and normalizes platforms", () => {
  assert.equal(
    validateScheduledEnqueueRequest({
      platforms: ["instagram", "youtube"],
      caption: "AI future clip #tech",
      mediaType: "video",
      status: "scheduled",
      userApproved: false,
      autoPublishOptIn: false,
    }).valid,
    false
  );
  const ok = validateScheduledEnqueueRequest({
    platforms: ["instagram", "x_twitter"],
    caption: "Launching MIRA 2.0",
    mediaType: "video",
    status: "scheduled",
    userApproved: true,
    idempotencyKey: "key_12345678",
  });
  assert.equal(ok.valid, true);
  assert.deepEqual(ok.value.platforms, ["instagram", "x"]);
  assert.equal(ok.value.idempotencyKey, "key_12345678");
});

test("validateProfileUpdateRequest rejects requests without explicit userApproved=true", () => {
  assert.equal(
    validateProfileUpdateRequest({
      platform: "facebook",
      bio: "Official AI Studio",
      userApproved: false,
    }).valid,
    false
  );
  assert.equal(
    validateProfileUpdateRequest({
      platform: "facebook",
      bio: "Official AI Studio",
      userApproved: true,
    }).valid,
    true
  );
});
