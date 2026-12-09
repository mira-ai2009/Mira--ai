const { onRequest } = require("firebase-functions/v2/https");
const { defineSecret } = require("firebase-functions/params");
const admin = require("firebase-admin");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const express = require("express");
const cors = require("cors");
const crypto = require("node:crypto");
const { GoogleGenAI } = require("@google/genai");
const {
  isAllowedCorsOrigin,
  validateImageRequest,
  validateVideoRequest,
  validateSocialPublishRequest,
  validateProfileUpdateRequest,
  validateAiChatRequest,
  encodeOperationId,
  decodeOperationId,
  SlidingWindowRateLimiter,
} = require("./validation");
const { registerSocialAutomationRoutes } = require("./routes/socialRoutes");
const { MultiProviderAiRouter } = require("./ai/multiProviderRouter");

if (!admin.apps.length) {
  admin.initializeApp();
}

const geminiApiKey = defineSecret("GEMINI_API_KEY");
const PROJECT_ID = process.env.GCLOUD_PROJECT || "gen-lang-client-0615091721";
const FIRESTORE_DATABASE_ID =
  process.env.MIRA_FIRESTORE_DB_ID ||
  "ai-studio-android-miraai-3ece5ae1-6917-4861-88f2-cff9d68dbe4a";
const DAILY_USER_MEDIA_LIMIT = 25;

const db = getFirestore(admin.app(), FIRESTORE_DATABASE_ID);

const ALLOWED_IMAGE_MODELS = new Set([
  "gemini-2.5-flash-image",
  "gemini-3-pro-image-preview",
]);

const rateLimiter = new SlidingWindowRateLimiter(15, 10 * 60 * 1000);
const aiChatRateLimiter = new SlidingWindowRateLimiter(30, 10 * 60 * 1000);

const aiRouter = new MultiProviderAiRouter({
  getSecret(envKey) {
    if (envKey === "GEMINI_API_KEY") {
      try {
        return geminiApiKey.value() || process.env.GEMINI_API_KEY || "";
      } catch (_err) {
        return process.env.GEMINI_API_KEY || "";
      }
    }
    return process.env[envKey] || "";
  },
  getEnv(key) {
    return process.env[key] || "";
  },
});

const app = express();

app.use(
  cors({
    origin(origin, callback) {
      if (isAllowedCorsOrigin(origin, PROJECT_ID)) {
        return callback(null, true);
      }
      return callback(new Error("Origin not allowed by MIRA Media Backend CORS policy."));
    },
  })
);
app.use(express.json({ limit: "20mb" }));

function todayKey() {
  return new Date().toISOString().slice(0, 10);
}

/**
 * Verifies Firebase App Check and/or Firebase Auth ID token so only
 * authorized MIRA AI Android clients can consume generation endpoints.
 */
async function requireVerifiedMiraClient(req, res, next) {
  try {
    const appCheckToken = req.header("X-Firebase-AppCheck");
    const authHeader = req.header("Authorization");
    const idToken =
      authHeader && authHeader.startsWith("Bearer ")
        ? authHeader.slice("Bearer ".length).trim()
        : null;

    let callerKey = null;
    let verifiedUid = null;

    if (idToken) {
      try {
        const decodedAuth = await admin.auth().verifyIdToken(idToken);
        verifiedUid = decodedAuth.uid;
        callerKey = `uid:${verifiedUid}`;
      } catch (_err) {
        return res.status(401).json({ error: "Invalid Firebase Auth token." });
      }
    }

    if (appCheckToken) {
      try {
        const appCheckClaims = await admin.appCheck().verifyToken(appCheckToken);
        if (!callerKey) {
          callerKey = `app:${appCheckClaims.appId || "verified"}`;
        }
      } catch (_err) {
        return res.status(401).json({ error: "Invalid Firebase App Check token." });
      }
    }

    if (!callerKey) {
      return res.status(401).json({
        error: "Missing Firebase App Check or Firebase Auth credentials.",
      });
    }

    const rate = rateLimiter.checkAndConsume(callerKey);
    if (!rate.allowed) {
      return res.status(429).json({
        error:
          "Rate limit exceeded (15 media requests per 10 minutes). Please try again shortly.",
      });
    }

    req.miraCaller = { uid: verifiedUid, key: callerKey };
    return next();
  } catch (_err) {
    return res.status(500).json({ error: "Authentication verification failed." });
  }
}

/**
 * Requires an authenticated Firebase Auth user UID for user-owned data writes
 * (e.g., usage counters and social publish approval audit logs).
 */
function requireAuthenticatedUser(req, res, next) {
  if (!req.miraCaller || !req.miraCaller.uid) {
    return res.status(401).json({
      error: "Google Sign-In (Firebase Auth ID token) is required for this action.",
    });
  }
  return next();
}

async function checkAndConsumeDailyServerQuota(uid, kind) {
  if (!uid) {
    return { allowed: true, usedToday: 0, dailyLimit: DAILY_USER_MEDIA_LIMIT };
  }
  const day = todayKey();
  const docRef = db.collection("users").doc(uid).collection("studioUsage").doc(day);
  try {
    const result = await db.runTransaction(async (tx) => {
      const snap = await tx.get(docRef);
      const data = snap.exists ? snap.data() : {};
      const currentTotal = Number(data.totalRequests || 0);
      if (currentTotal >= DAILY_USER_MEDIA_LIMIT) {
        return {
          allowed: false,
          usedToday: currentTotal,
          dailyLimit: DAILY_USER_MEDIA_LIMIT,
        };
      }
      const nextImage = Number(data.imageRequests || 0) + (kind === "image" ? 1 : 0);
      const nextVideo = Number(data.videoRequests || 0) + (kind === "video" ? 1 : 0);
      tx.set(
        docRef,
        {
          userId: uid,
          dateKey: day,
          totalRequests: currentTotal + 1,
          imageRequests: nextImage,
          videoRequests: nextVideo,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      return {
        allowed: true,
        usedToday: currentTotal + 1,
        dailyLimit: DAILY_USER_MEDIA_LIMIT,
      };
    });
    return result;
  } catch (_err) {
    // Graceful fallback to in-memory sliding window limiter if Firestore usage collection is unavailable
    return { allowed: true, usedToday: 0, dailyLimit: DAILY_USER_MEDIA_LIMIT };
  }
}

app.get("/health", (_req, res) => {
  res.json({
    ok: true,
    service: "miraMediaApi",
    projectId: PROJECT_ID,
    firestoreDatabaseId: FIRESTORE_DATABASE_ID,
    capabilities: [
      "text_to_image",
      "image_to_image",
      "image_edit",
      "text_to_video",
      "image_to_video",
      "video_edit",
      "social_publish_approval",
      "social_oauth",
      "social_analytics",
      "publishing_queue",
      "multi_provider_ai_failover",
    ],
  });
});

app.get(
  "/v1/ai/providers/status",
  requireVerifiedMiraClient,
  async (_req, res) => {
    return res.json(aiRouter.getStatusSnapshot());
  }
);

app.post(
  "/v1/ai/chat",
  requireVerifiedMiraClient,
  async (req, res) => {
    const rate = aiChatRateLimiter.checkAndConsume(req.miraCaller.key);
    if (!rate.allowed) {
      return res.status(429).json({
        error: "AI chat backend rate limit reached (30 requests per 10 minutes). Wait briefly before retrying.",
      });
    }

    const checked = validateAiChatRequest(req.body);
    if (!checked.valid) {
      return res.status(400).json({ error: checked.error });
    }

    try {
      const result = await aiRouter.executeChatWithFailover(checked.value);

      if (req.miraCaller.uid) {
        const logId = `ai_${crypto.randomUUID().replace(/-/g, "").slice(0, 16)}`;
        db.collection("users")
          .doc(req.miraCaller.uid)
          .collection("aiProviderLogs")
          .doc(logId)
          .set({
            userId: req.miraCaller.uid,
            providerId: result.providerId,
            model: result.model,
            latencyMs: result.latencyMs,
            failoverOccurred: result.failoverOccurred,
            attemptCount: result.attempts.length,
            createdAt: FieldValue.serverTimestamp(),
          })
          .catch(() => {});
      }

      return res.json(result);
    } catch (err) {
      const status = Number.isInteger(err?.status) ? err.status : 502;
      return res.status(status).json({
        error: err?.message || "All configured AI providers failed.",
        attempts: err?.attempts || [],
      });
    }
  }
);

app.get(
  "/v1/usage/summary",
  requireVerifiedMiraClient,
  requireAuthenticatedUser,
  async (req, res) => {
    const day = todayKey();
    try {
      const snap = await db
        .collection("users")
        .doc(req.miraCaller.uid)
        .collection("studioUsage")
        .doc(day)
        .get();
      const data = snap.exists ? snap.data() : {};
      const usedToday = Number(data.totalRequests || 0);
      return res.json({
        dateKey: day,
        usedToday,
        dailyLimit: DAILY_USER_MEDIA_LIMIT,
        remainingToday: Math.max(0, DAILY_USER_MEDIA_LIMIT - usedToday),
        imageRequests: Number(data.imageRequests || 0),
        videoRequests: Number(data.videoRequests || 0),
      });
    } catch (err) {
      return res.status(500).json({
        error: err?.message || "Failed to read daily usage summary.",
      });
    }
  }
);

app.post("/v1/image/generate", requireVerifiedMiraClient, async (req, res) => {
  const checked = validateImageRequest(req.body);
  if (!checked.valid) {
    return res.status(400).json({ error: checked.error });
  }

  const daily = await checkAndConsumeDailyServerQuota(req.miraCaller.uid, "image");
  if (!daily.allowed) {
    return res.status(429).json({
      error: `Daily server media quota reached (${daily.usedToday}/${daily.dailyLimit}). Try again tomorrow.`,
    });
  }

  const { mode, prompt, style, aspectRatio, model, sourceImageBase64 } = checked.value;
  const resolvedModel = ALLOWED_IMAGE_MODELS.has(model) ? model : "gemini-2.5-flash-image";

  try {
    const ai = new GoogleGenAI({ apiKey: geminiApiKey.value() });
    const parts = [];
    if (sourceImageBase64) {
      parts.push({
        inlineData: {
          mimeType: "image/jpeg",
          data: sourceImageBase64,
        },
      });
    }
    const instruction =
      mode === "image_edit"
        ? `Edit this image strictly following these instructions: ${prompt}. Style aesthetic: ${style}.`
        : mode === "image_to_image"
          ? `Transform this reference image according to: ${prompt}. Visual style: ${style}.`
          : `${prompt}. Visual style: ${style}.`;

    parts.push({ text: instruction });

    const response = await ai.models.generateContent({
      model: resolvedModel,
      contents: [{ role: "user", parts }],
      config: {
        responseModalities: ["IMAGE"],
        imageConfig: {
          aspectRatio,
        },
      },
    });

    const candidateParts = response?.candidates?.[0]?.content?.parts || [];
    const imagePart = candidateParts.find((p) => p.inlineData && p.inlineData.data);
    if (!imagePart) {
      return res.status(422).json({
        error:
          "Gemini image model did not return an image. Check safety filters or prompt wording.",
      });
    }

    return res.json({
      model: resolvedModel,
      mimeType: imagePart.inlineData.mimeType || "image/png",
      imageBase64: imagePart.inlineData.data,
      dailyQuotaUsed: daily.usedToday,
      dailyQuotaLimit: daily.dailyLimit,
    });
  } catch (err) {
    const status = err?.status && Number.isInteger(err.status) ? err.status : 500;
    return res.status(status).json({
      error: err?.message || "Server-side image generation failed.",
    });
  }
});

app.post("/v1/video/jobs", requireVerifiedMiraClient, async (req, res) => {
  const checked = validateVideoRequest(req.body);
  if (!checked.valid) {
    return res.status(400).json({ error: checked.error });
  }

  const daily = await checkAndConsumeDailyServerQuota(req.miraCaller.uid, "video");
  if (!daily.allowed) {
    return res.status(429).json({
      error: `Daily server media quota reached (${daily.usedToday}/${daily.dailyLimit}). Try again tomorrow.`,
    });
  }

  const { mode, prompt, style, durationSeconds, resolution, sourceImageBase64, sourceVideoBase64 } =
    checked.value;

  try {
    const ai = new GoogleGenAI({ apiKey: geminiApiKey.value() });
    const aspectRatio = req.body.aspectRatio === "9:16" ? "9:16" : "16:9";
    // Veo 2 accepts 5..8 second clips natively per call; note requested duration in metadata
    const veoDuration = Math.min(Math.max(Number(durationSeconds) || 5, 5), 8);

    const requestObj = {
      model: "veo-2.0-generate-001",
      prompt: `${prompt}. Style: ${style}. Target resolution: ${resolution}. Target duration: ${durationSeconds}s.`,
      config: {
        aspectRatio,
        durationSeconds: veoDuration,
      },
    };

    if (mode === "image_to_video" && sourceImageBase64) {
      requestObj.image = {
        imageBytes: sourceImageBase64,
        mimeType: "image/jpeg",
      };
    }

    if (mode === "video_edit" && sourceVideoBase64) {
      requestObj.video = {
        videoBytes: sourceVideoBase64,
        mimeType: "video/mp4",
      };
    }

    const operation = await ai.models.generateVideos(requestObj);
    if (!operation || !operation.name) {
      return res.status(502).json({
        error: "Video generation provider did not return an operation identifier.",
      });
    }

    return res.status(202).json({
      jobId: encodeOperationId(operation.name),
      status: "running",
      model: "veo-2.0-generate-001",
      message: `Veo job queued (${durationSeconds}s target • ${resolution})`,
    });
  } catch (err) {
    const status = err?.status && Number.isInteger(err.status) ? err.status : 500;
    return res.status(status).json({
      error: err?.message || "Server-side video generation request failed.",
    });
  }
});

app.get("/v1/video/jobs/:jobId", requireVerifiedMiraClient, async (req, res) => {
  const opName = decodeOperationId(req.params.jobId);
  if (!opName) {
    return res.status(400).json({ error: "Invalid jobId." });
  }

  try {
    const ai = new GoogleGenAI({ apiKey: geminiApiKey.value() });
    const operation = await ai.operations.getVideosOperation({
      operation: { name: opName },
    });

    if (operation.error) {
      return res.json({
        status: "failed",
        error: operation.error.message || "Veo video generation failed.",
      });
    }

    if (!operation.done) {
      return res.json({
        status: "running",
        progress: 0.55,
        message: "Veo is rendering video frames on Google Cloud...",
      });
    }

    const generated = operation.response?.generatedVideos?.[0]?.video?.uri;
    if (!generated) {
      return res.json({
        status: "failed",
        error: "Veo operation completed without returning a downloadable video URI.",
      });
    }

    const proto = req.header("x-forwarded-proto") || req.protocol || "https";
    const host = req.header("x-forwarded-host") || req.get("host");
    const prefix = req.baseUrl || "";
    const downloadUrl = `${proto}://${host}${prefix}/v1/video/download/${req.params.jobId}`;

    return res.json({
      status: "completed",
      progress: 1.0,
      model: "veo-2.0-generate-001",
      videoUrl: downloadUrl,
    });
  } catch (err) {
    const status = err?.status && Number.isInteger(err.status) ? err.status : 500;
    return res.status(status).json({
      error: err?.message || "Failed to query video generation status.",
    });
  }
});

app.get("/v1/video/download/:jobId", requireVerifiedMiraClient, async (req, res) => {
  const opName = decodeOperationId(req.params.jobId);
  if (!opName) {
    return res.status(400).json({ error: "Invalid jobId." });
  }

  try {
    const ai = new GoogleGenAI({ apiKey: geminiApiKey.value() });
    const operation = await ai.operations.getVideosOperation({
      operation: { name: opName },
    });
    const videoUri = operation.response?.generatedVideos?.[0]?.video?.uri;
    if (!operation.done || !videoUri) {
      return res.status(404).json({ error: "Rendered MP4 is not ready yet." });
    }

    const upstream = await fetch(videoUri, {
      headers: {
        "x-goog-api-key": geminiApiKey.value(),
      },
    });
    if (!upstream.ok) {
      return res.status(upstream.status).json({
        error: `Upstream MP4 fetch failed with HTTP ${upstream.status}`,
      });
    }

    const buffer = Buffer.from(await upstream.arrayBuffer());
    res.setHeader("Content-Type", "video/mp4");
    res.setHeader("Content-Length", String(buffer.length));
    return res.status(200).send(buffer);
  } catch (err) {
    return res.status(500).json({
      error: err?.message || "Failed to stream rendered MP4 clip.",
    });
  }
});

/**
 * Mandatory User Approval Gate for Social Media Publishing:
 * Rejects any request without userApproved === true and verified Firebase Auth UID,
 * logs an immutable approval audit record under users/{uid}/socialApprovals,
 * and returns the verified dispatch payload for Android's Share Intent.
 */
app.post(
  "/v1/social/approve-publish",
  requireVerifiedMiraClient,
  requireAuthenticatedUser,
  async (req, res) => {
    const checked = validateSocialPublishRequest(req.body);
    if (!checked.valid) {
      return res.status(400).json({ error: checked.error });
    }

    const uid = req.miraCaller.uid;
    const { platform, caption, mediaType, mediaId, mediaUrl } = checked.value;
    const approvalId = `soc_${crypto.randomUUID().replace(/-/g, "").slice(0, 16)}`;

    try {
      const record = {
        userId: uid,
        mediaId,
        mediaType,
        platform,
        caption,
        userApproved: true,
        dispatchMethod: "android_share_intent",
        createdAt: FieldValue.serverTimestamp(),
      };
      if (mediaUrl) {
        record.mediaUrl = mediaUrl;
      }

      await db
        .collection("users")
        .doc(uid)
        .collection("socialApprovals")
        .doc(approvalId)
        .set(record);

      return res.status(201).json({
        approved: true,
        approvalId,
        platform,
        caption,
        dispatchMethod: "android_share_intent",
        message: "Social publish approval recorded securely. Ready to open share sheet.",
      });
    } catch (err) {
      return res.status(500).json({
        error: err?.message || "Failed to record social publish approval.",
      });
    }
  }
);

registerSocialAutomationRoutes(app, {
  db,
  FieldValue,
  requireVerifiedMiraClient,
  requireAuthenticatedUser,
});

exports.miraMediaApi = onRequest(
  {
    region: "us-central1",
    timeoutSeconds: 300,
    memory: "1GiB",
    secrets: [geminiApiKey],
  },
  app
);
