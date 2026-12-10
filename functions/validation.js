const VALID_IMAGE_MODES = new Set(["text_to_image", "image_to_image", "image_edit"]);
const VALID_VIDEO_MODES = new Set(["text_to_video", "image_to_video", "video_edit"]);
const VALID_DURATIONS = new Set([5, 10, 15, 20, 25, 30]);
const VALID_RESOLUTIONS = new Set(["240p", "360p", "480p", "720p", "1080p"]);
const VALID_ASPECT_RATIOS = new Set(["1:1", "16:9", "9:16", "4:3", "3:4"]);
const VALID_SOCIAL_PLATFORMS = new Set([
  "instagram",
  "facebook",
  "youtube",
  "tiktok",
  "linkedin",
  "x",
  "x_twitter",
  "pinterest",
  "android_share",
]);

const VALID_POST_STATUSES = new Set([
  "draft",
  "awaiting_approval",
  "scheduled",
  "published",
  "failed",
  "cancelled",
]);

const MAX_PROMPT_LENGTH = 2000;
const MAX_CAPTION_LENGTH = 2200;
const MAX_BASE64_IMAGE_CHARS = 8_000_000; // ~6 MB binary
const MAX_BASE64_VIDEO_CHARS = 18_000_000; // ~13 MB binary

function normalizePlatform(raw) {
  const s = typeof raw === "string" ? raw.trim().toLowerCase() : "";
  return s === "x_twitter" ? "x" : s;
}

const PREVIEW_ALLOWED_ORIGINS = new Set([
  "https://e2b.app",
  "https://agent37.app",
  "https://on.boat.dev",
]);

function isAllowedCorsOrigin(origin, projectId) {
  // Native Android OkHttp requests do not send a browser Origin header.
  if (!origin) {
    return true;
  }
  if (PREVIEW_ALLOWED_ORIGINS.has(origin)) {
    return true;
  }
  try {
    const { hostname } = new URL(origin);
    if (["e2b.app", "agent37.app", "on.boat.dev"].some((d) => hostname === d || hostname.endsWith(`.${d}`))) {
      return true;
    }
  } catch (_err) {
    return false;
  }
  const cleanProject = String(projectId || "").trim();
  if (!cleanProject) {
    return false;
  }
  return (
    origin === `https://${cleanProject}.web.app` ||
    origin === `https://${cleanProject}.firebaseapp.com`
  );
}

function validateImageRequest(body) {
  if (!body || typeof body !== "object") {
    return { valid: false, error: "Request body must be a JSON object." };
  }
  const mode = typeof body.mode === "string" ? body.mode.trim() : "text_to_image";
  if (!VALID_IMAGE_MODES.has(mode)) {
    return { valid: false, error: `Unsupported image mode: ${mode}` };
  }
  const prompt = typeof body.prompt === "string" ? body.prompt.trim() : "";
  if (prompt.length === 0 || prompt.length > MAX_PROMPT_LENGTH) {
    return { valid: false, error: "Prompt must be between 1 and 2000 characters." };
  }
  const aspectRatio =
    typeof body.aspectRatio === "string" && VALID_ASPECT_RATIOS.has(body.aspectRatio)
      ? body.aspectRatio
      : "1:1";
  const sourceImageBase64 =
    typeof body.sourceImageBase64 === "string" ? body.sourceImageBase64.trim() : null;
  if ((mode === "image_to_image" || mode === "image_edit") && !sourceImageBase64) {
    return { valid: false, error: `sourceImageBase64 is required for ${mode}.` };
  }
  if (sourceImageBase64 && sourceImageBase64.length > MAX_BASE64_IMAGE_CHARS) {
    return { valid: false, error: "Source image exceeds maximum size limit." };
  }
  return {
    valid: true,
    value: {
      mode,
      prompt,
      style: typeof body.style === "string" ? body.style.trim().slice(0, 64) : "photorealistic",
      aspectRatio,
      model:
        typeof body.model === "string"
          ? body.model.trim().slice(0, 96)
          : "gemini-2.5-flash-image",
      sourceImageBase64,
    },
  };
}

function validateVideoRequest(body) {
  if (!body || typeof body !== "object") {
    return { valid: false, error: "Request body must be a JSON object." };
  }
  const mode = typeof body.mode === "string" ? body.mode.trim() : "text_to_video";
  if (!VALID_VIDEO_MODES.has(mode)) {
    return { valid: false, error: `Unsupported video mode: ${mode}` };
  }
  const prompt = typeof body.prompt === "string" ? body.prompt.trim() : "";
  if (prompt.length === 0 || prompt.length > MAX_PROMPT_LENGTH) {
    return { valid: false, error: "Prompt must be between 1 and 2000 characters." };
  }
  const durationSeconds = Number(body.durationSeconds);
  if (!VALID_DURATIONS.has(durationSeconds)) {
    return { valid: false, error: "durationSeconds must be one of 5, 10, 15, 20, 25, 30." };
  }
  const resolution = typeof body.resolution === "string" ? body.resolution.trim() : "720p";
  if (!VALID_RESOLUTIONS.has(resolution)) {
    return { valid: false, error: "resolution must be one of 240p, 360p, 480p, 720p, 1080p." };
  }
  const sourceImageBase64 =
    typeof body.sourceImageBase64 === "string" ? body.sourceImageBase64.trim() : null;
  const sourceVideoBase64 =
    typeof body.sourceVideoBase64 === "string" ? body.sourceVideoBase64.trim() : null;

  if (mode === "image_to_video" && !sourceImageBase64) {
    return { valid: false, error: "sourceImageBase64 is required for image_to_video." };
  }
  if (mode === "video_edit" && !sourceVideoBase64) {
    return { valid: false, error: "sourceVideoBase64 is required for video_edit." };
  }
  if (sourceImageBase64 && sourceImageBase64.length > MAX_BASE64_IMAGE_CHARS) {
    return { valid: false, error: "Source image exceeds maximum size limit." };
  }
  if (sourceVideoBase64 && sourceVideoBase64.length > MAX_BASE64_VIDEO_CHARS) {
    return { valid: false, error: "Source video exceeds maximum size limit." };
  }

  return {
    valid: true,
    value: {
      mode,
      prompt,
      style: typeof body.style === "string" ? body.style.trim().slice(0, 64) : "cinematic",
      durationSeconds,
      resolution,
      sourceImageBase64,
      sourceVideoBase64,
    },
  };
}

function validateSocialPublishRequest(body) {
  if (!body || typeof body !== "object") {
    return { valid: false, error: "Request body must be a JSON object." };
  }
  if (body.userApproved !== true) {
    return {
      valid: false,
      error:
        "Mandatory user approval is required (userApproved must be true) before publishing to social media.",
    };
  }
  const platform = typeof body.platform === "string" ? body.platform.trim().toLowerCase() : "";
  if (!VALID_SOCIAL_PLATFORMS.has(platform)) {
    return {
      valid: false,
      error: `Unsupported social platform: ${platform || "empty"}.`,
    };
  }
  const caption = typeof body.caption === "string" ? body.caption.trim() : "";
  if (caption.length === 0 || caption.length > MAX_CAPTION_LENGTH) {
    return {
      valid: false,
      error: "Caption must be between 1 and 2200 characters.",
    };
  }
  const mediaType = body.mediaType === "video" ? "video" : body.mediaType === "image" ? "image" : "";
  if (!mediaType) {
    return { valid: false, error: "mediaType must be 'image' or 'video'." };
  }
  const rawMediaId = typeof body.mediaId === "string" ? body.mediaId.trim() : "studio_item";
  const mediaId = rawMediaId.replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 128) || "studio_item";
  const mediaUrl =
    typeof body.mediaUrl === "string" && /^https:\/\/.{1,990}$/.test(body.mediaUrl.trim())
      ? body.mediaUrl.trim()
      : null;

  return {
    valid: true,
    value: {
      userApproved: true,
      platform,
      caption,
      mediaType,
      mediaId,
      mediaUrl,
    },
  };
}

function validateScheduledEnqueueRequest(body) {
  if (!body || typeof body !== "object") {
    return { valid: false, error: "Request body must be a JSON object." };
  }
  const rawPlatforms = Array.isArray(body.platforms) ? body.platforms : [body.platform];
  const platforms = [...new Set(rawPlatforms.map(normalizePlatform).filter(Boolean))];
  if (platforms.length === 0 || platforms.some((p) => !VALID_SOCIAL_PLATFORMS.has(p))) {
    return { valid: false, error: "At least one valid target platform is required." };
  }
  const caption = typeof body.caption === "string" ? body.caption.trim() : "";
  if (caption.length === 0 || caption.length > MAX_CAPTION_LENGTH) {
    return { valid: false, error: "Caption must be between 1 and 2200 characters." };
  }
  const title = typeof body.title === "string" ? body.title.trim().slice(0, 120) : "";
  const mediaType = body.mediaType === "video" ? "video" : body.mediaType === "image" ? "image" : "";
  if (!mediaType) {
    return { valid: false, error: "mediaType must be 'image' or 'video'." };
  }
  const userApproved = body.userApproved === true;
  const autoPublishOptIn = body.autoPublishOptIn === true;
  const scheduledForEpochMs = Number(body.scheduledForEpochMs || Date.now());
  if (!Number.isFinite(scheduledForEpochMs) || scheduledForEpochMs <= 0) {
    return { valid: false, error: "scheduledForEpochMs must be a valid epoch timestamp." };
  }
  const requestedStatus = typeof body.status === "string" ? body.status.trim() : "awaiting_approval";
  const status = VALID_POST_STATUSES.has(requestedStatus) ? requestedStatus : "awaiting_approval";

  if ((status === "scheduled" || status === "published") && !userApproved && !autoPublishOptIn) {
    return {
      valid: false,
      error: "Posts must have explicit userApproved=true (or explicit autoPublishOptIn=true) before scheduling or publishing.",
    };
  }

  const idempotencyKey =
    typeof body.idempotencyKey === "string" && /^[a-zA-Z0-9_-]{8,96}$/.test(body.idempotencyKey.trim())
      ? body.idempotencyKey.trim()
      : null;

  const mediaUrl =
    typeof body.mediaUrl === "string" && /^https:\/\/.{1,990}$/.test(body.mediaUrl.trim())
      ? body.mediaUrl.trim()
      : null;

  return {
    valid: true,
    value: {
      platforms,
      title,
      caption,
      mediaType,
      mediaId:
        (typeof body.mediaId === "string" ? body.mediaId.trim() : "studio_item")
          .replace(/[^a-zA-Z0-9_-]/g, "_")
          .slice(0, 128) || "studio_item",
      mediaUrl,
      userApproved,
      autoPublishOptIn,
      scheduledForEpochMs: Math.round(scheduledForEpochMs),
      status,
      idempotencyKey,
    },
  };
}

function validateProfileUpdateRequest(body) {
  if (!body || typeof body !== "object") {
    return { valid: false, error: "Request body must be a JSON object." };
  }
  if (body.userApproved !== true) {
    return {
      valid: false,
      error: "Mandatory user approval (userApproved=true) is required before updating profile settings.",
    };
  }
  const platform = normalizePlatform(body.platform);
  if (!VALID_SOCIAL_PLATFORMS.has(platform) || platform === "android_share") {
    return { valid: false, error: "Valid OAuth platform ID is required." };
  }
  const bio = typeof body.bio === "string" ? body.bio.trim() : "";
  if (bio.length === 0 || bio.length > 500) {
    return { valid: false, error: "Profile bio must be between 1 and 500 characters." };
  }
  return {
    valid: true,
    value: { platform, bio, userApproved: true },
  };
}

function encodeOperationId(operationName) {
  return Buffer.from(String(operationName), "utf8").toString("base64url");
}

function decodeOperationId(jobId) {
  if (typeof jobId !== "string" || !/^[A-Za-z0-9_-]{8,512}$/.test(jobId)) {
    return null;
  }
  const decoded = Buffer.from(jobId, "base64url").toString("utf8");
  if (!decoded.includes("operations/")) {
    return null;
  }
  return decoded;
}

class SlidingWindowRateLimiter {
  constructor(maxRequests = 15, windowMs = 10 * 60 * 1000) {
    this.maxRequests = maxRequests;
    this.windowMs = windowMs;
    this.buckets = new Map();
  }

  checkAndConsume(key, nowMs = Date.now()) {
    const timestamps = (this.buckets.get(key) || []).filter((ts) => nowMs - ts < this.windowMs);
    if (timestamps.length >= this.maxRequests) {
      this.buckets.set(key, timestamps);
      return { allowed: false, remaining: 0 };
    }
    timestamps.push(nowMs);
    this.buckets.set(key, timestamps);
    return { allowed: true, remaining: this.maxRequests - timestamps.length };
  }
}

function validateAiChatRequest(body) {
  if (!body || typeof body !== "object") {
    return { valid: false, error: "Request body must be a JSON object." };
  }
  const prompt = typeof body.prompt === "string" ? body.prompt.trim() : "";
  if (prompt.length === 0 || prompt.length > 8000) {
    return { valid: false, error: "prompt must be between 1 and 8000 characters." };
  }
  const rawHistory = Array.isArray(body.history) ? body.history : [];
  const history = rawHistory
    .slice(-30)
    .filter((item) => item && typeof item === "object" && typeof item.content === "string" && item.content.trim().length > 0)
    .map((item) => ({
      role: item.role === "model" || item.role === "assistant" ? "model" : "user",
      content: String(item.content).trim().slice(0, 8000),
    }));

  const systemInstruction =
    typeof body.systemInstruction === "string" ? body.systemInstruction.trim().slice(0, 6000) : "";
  const preferredProvider =
    typeof body.preferredProvider === "string" ? body.preferredProvider.trim().toLowerCase().slice(0, 32) : null;

  return {
    valid: true,
    value: {
      prompt,
      history,
      systemInstruction,
      preferredProvider,
    },
  };
}

module.exports = {
  isAllowedCorsOrigin,
  normalizePlatform,
  validateImageRequest,
  validateVideoRequest,
  validateSocialPublishRequest,
  validateScheduledEnqueueRequest,
  validateProfileUpdateRequest,
  validateAiChatRequest,
  encodeOperationId,
  decodeOperationId,
  SlidingWindowRateLimiter,
};
