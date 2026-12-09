const crypto = require("node:crypto");
const {
  listPlatformDescriptors,
  getPlatformClientConfig,
  normalizePlatformId,
} = require("../platforms/registry");
const {
  createPkcePair,
  buildOAuthAuthorizeUrl,
  exchangeOAuthCode,
  fetchPlatformProfile,
  fetchPlatformAnalytics,
  updatePlatformProfile,
  publishToOfficialPlatform,
} = require("../platforms/adapters");
const {
  validateScheduledEnqueueRequest,
  validateProfileUpdateRequest,
} = require("../validation");

function buildCallbackUrl(req) {
  const proto = req.header("x-forwarded-proto") || req.protocol || "https";
  const host = req.header("x-forwarded-host") || req.get("host");
  const prefix = req.baseUrl || "";
  return `${proto}://${host}${prefix}/v1/social/oauth/callback`;
}

function registerSocialAutomationRoutes(
  app,
  { db, FieldValue, requireVerifiedMiraClient, requireAuthenticatedUser }
) {
  // 1. List all official social platforms, setup status, scopes, and current user's connections
  app.get(
    "/v1/social/platforms",
    requireVerifiedMiraClient,
    requireAuthenticatedUser,
    async (req, res) => {
      const uid = req.miraCaller.uid;
      try {
        const descriptors = listPlatformDescriptors(process.env);
        const connSnap = await db
          .collection("users")
          .doc(uid)
          .collection("socialConnections")
          .get();
        const connMap = new Map();
        connSnap.forEach((doc) => {
          connMap.set(doc.id, doc.data());
        });

        const platforms = descriptors.map((item) => {
          const saved = connMap.get(item.platformId);
          return {
            ...item,
            connected: saved?.status === "connected" && item.configured,
            connectionStatus: saved?.status || (item.setupRequired ? "setup_required" : "disconnected"),
            accountId: saved?.accountId || "",
            accountName: saved?.accountName || "",
            handle: saved?.handle || "",
            avatarUrl: saved?.avatarUrl || "",
            followersCount: Number(saved?.followersCount || 0),
          };
        });

        return res.json({ platforms });
      } catch (err) {
        return res.status(500).json({ error: err?.message || "Failed to list platforms." });
      }
    }
  );

  // 2. Start OAuth 2.0 flow (returns real official OAuth URL or Setup Required status)
  app.post(
    "/v1/social/oauth/start",
    requireVerifiedMiraClient,
    requireAuthenticatedUser,
    async (req, res) => {
      const uid = req.miraCaller.uid;
      const platformId = normalizePlatformId(req.body?.platform);
      const cfg = getPlatformClientConfig(platformId, process.env);
      if (!cfg) {
        return res.status(400).json({ error: `Unknown platform '${platformId}'.` });
      }
      if (!cfg.configured) {
        return res.status(503).json({
          setupRequired: true,
          platformId: cfg.definition.id,
          missingEnvVars: cfg.missingEnvVars,
          error: `${cfg.definition.label} OAuth requires configuring ${cfg.missingEnvVars.join(", ")} in Cloud Functions secrets.`,
        });
      }

      const state = `st_${crypto.randomBytes(18).toString("base64url")}`;
      const { codeVerifier, codeChallenge } = createPkcePair();
      const redirectUri = buildCallbackUrl(req);
      const urlResult = buildOAuthAuthorizeUrl({
        platformId,
        state,
        codeChallenge,
        redirectUri,
        env: process.env,
      });

      if (!urlResult.ok) {
        return res.status(urlResult.status || 400).json(urlResult);
      }

      try {
        await db
          .collection("users")
          .doc(uid)
          .collection("oauthStates")
          .doc(state)
          .set({
            userId: uid,
            platformId,
            codeVerifier,
            redirectUri,
            createdAtMs: Date.now(),
            expiresAtMs: Date.now() + 15 * 60 * 1000,
          });

        return res.json({
          platformId,
          authorizeUrl: urlResult.authorizeUrl,
          redirectUri,
          scopes: urlResult.scopes,
        });
      } catch (err) {
        return res.status(500).json({ error: err?.message || "Failed to initiate OAuth state." });
      }
    }
  );

  // 3. OAuth 2.0 Callback -> verifies state, exchanges token server-side, stores secret privately, redirects to Android app
  app.get("/v1/social/oauth/callback", async (req, res) => {
    const state = typeof req.query.state === "string" ? req.query.state.trim() : "";
    const code = typeof req.query.code === "string" ? req.query.code.trim() : "";
    const oauthError = typeof req.query.error === "string" ? req.query.error.trim() : "";

    const appRedirect = (platform, status, message) => {
      const qs = new URLSearchParams({
        platform: platform || "unknown",
        status,
        message: message || "",
      });
      return res.redirect(`miraai://oauth-callback?${qs.toString()}`);
    };

    if (!state) {
      return appRedirect("unknown", "error", "Missing OAuth state parameter.");
    }

    try {
      const stateQuery = await db.collectionGroup("oauthStates").where("createdAtMs", ">", 0).get();
      const matchedDoc = stateQuery.docs.find((d) => d.id === state);
      if (!matchedDoc) {
        return appRedirect("unknown", "error", "OAuth session expired or invalid state.");
      }

      const stateData = matchedDoc.data();
      const uid = stateData.userId;
      const platformId = stateData.platformId;
      await matchedDoc.ref.delete().catch(() => {});

      if (oauthError) {
        return appRedirect(platformId, "error", `Authorization declined: ${oauthError}`);
      }
      if (!code) {
        return appRedirect(platformId, "error", "Authorization code missing.");
      }
      if (Date.now() > Number(stateData.expiresAtMs || 0)) {
        return appRedirect(platformId, "error", "OAuth authorization session expired.");
      }

      const tokenRes = await exchangeOAuthCode({
        platformId,
        code,
        codeVerifier: stateData.codeVerifier,
        redirectUri: stateData.redirectUri,
        env: process.env,
      });
      if (!tokenRes.ok) {
        return appRedirect(platformId, "error", tokenRes.error || "OAuth token exchange failed.");
      }

      const profRes = await fetchPlatformProfile(platformId, tokenRes.accessToken);
      const profile = profRes.ok ? profRes.profile : {};

      // Store sensitive OAuth tokens strictly in server-only collection (rules disallow client access)
      await db
        .collection("users")
        .doc(uid)
        .collection("platformSecrets")
        .doc(platformId)
        .set({
          userId: uid,
          platformId,
          accessToken: profile.pageAccessToken || tokenRes.accessToken,
          refreshToken: tokenRes.refreshToken || null,
          accountId: profile.accountId || "",
          expiresAtMs: Date.now() + (tokenRes.expiresInSeconds || 3600) * 1000,
          updatedAt: FieldValue.serverTimestamp(),
        });

      // Store non-sensitive connection display metadata for Android app
      await db
        .collection("users")
        .doc(uid)
        .collection("socialConnections")
        .doc(platformId)
        .set({
          userId: uid,
          platformId,
          status: "connected",
          accountId: String(profile.accountId || ""),
          accountName: String(profile.displayName || platformId),
          handle: String(profile.handle || ""),
          bio: String(profile.bio || "").slice(0, 500),
          avatarUrl: String(profile.avatarUrl || ""),
          followersCount: Number(profile.followersCount || 0),
          scopes: tokenRes.scope.split(/\s+/).filter(Boolean).slice(0, 12),
          updatedAt: FieldValue.serverTimestamp(),
        });

      return appRedirect(platformId, "connected", "Connected successfully.");
    } catch (err) {
      return appRedirect("unknown", "error", err?.message || "OAuth callback failed.");
    }
  });

  // 4. Disconnect platform (deletes server token & resets metadata)
  app.post(
    "/v1/social/disconnect",
    requireVerifiedMiraClient,
    requireAuthenticatedUser,
    async (req, res) => {
      const uid = req.miraCaller.uid;
      const platformId = normalizePlatformId(req.body?.platform);
      if (!platformId) {
        return res.status(400).json({ error: "platform is required." });
      }
      try {
        await db
          .collection("users")
          .doc(uid)
          .collection("platformSecrets")
          .doc(platformId)
          .delete()
          .catch(() => {});
        await db
          .collection("users")
          .doc(uid)
          .collection("socialConnections")
          .doc(platformId)
          .delete()
          .catch(() => {});
        return res.json({ ok: true, platformId, status: "disconnected" });
      } catch (err) {
        return res.status(500).json({ error: err?.message || "Failed to disconnect platform." });
      }
    }
  );

  // 5. Real Social Analytics (queries connected official APIs; marks disconnected ones as Setup Required)
  app.get(
    "/v1/social/analytics",
    requireVerifiedMiraClient,
    requireAuthenticatedUser,
    async (req, res) => {
      const uid = req.miraCaller.uid;
      try {
        const secretsSnap = await db
          .collection("users")
          .doc(uid)
          .collection("platformSecrets")
          .get();

        const results = [];
        for (const doc of secretsSnap.docs) {
          const sec = doc.data();
          const metricsRes = await fetchPlatformAnalytics(
            doc.id,
            sec.accessToken,
            sec.accountId
          );
          if (metricsRes.ok) {
            results.push(metricsRes.analytics);
          } else {
            results.push({
              platform: doc.id,
              error: metricsRes.error,
              setupRequired: Boolean(metricsRes.setupRequired),
            });
          }
        }
        return res.json({ analytics: results });
      } catch (err) {
        return res.status(500).json({ error: err?.message || "Analytics query failed." });
      }
    }
  );

  // 6. Profile Manager: Update supported profile field ONLY when userApproved === true
  app.post(
    "/v1/social/profiles/update",
    requireVerifiedMiraClient,
    requireAuthenticatedUser,
    async (req, res) => {
      const checked = validateProfileUpdateRequest(req.body);
      if (!checked.valid) {
        return res.status(400).json({ error: checked.error });
      }
      const uid = req.miraCaller.uid;
      const { platform, bio, userApproved } = checked.value;
      try {
        const secretDoc = await db
          .collection("users")
          .doc(uid)
          .collection("platformSecrets")
          .doc(platform)
          .get();
        if (!secretDoc.exists) {
          return res.status(400).json({
            setupRequired: true,
            error: `Connect ${platform} via OAuth before updating its profile.`,
          });
        }
        const sec = secretDoc.data();
        const upd = await updatePlatformProfile({
          platformId: platform,
          accessToken: sec.accessToken,
          accountId: sec.accountId,
          bio,
          userApproved,
        });
        if (!upd.ok) {
          return res.status(upd.status || 400).json({ error: upd.error });
        }
        await db
          .collection("users")
          .doc(uid)
          .collection("socialConnections")
          .doc(platform)
          .set({ bio, updatedAt: FieldValue.serverTimestamp() }, { merge: true });
        return res.json(upd);
      } catch (err) {
        return res.status(500).json({ error: err?.message || "Profile update failed." });
      }
    }
  );

  // 7. Enqueue / Schedule Post (with idempotencyKey + approval gate)
  app.post(
    "/v1/publishing/enqueue",
    requireVerifiedMiraClient,
    requireAuthenticatedUser,
    async (req, res) => {
      const checked = validateScheduledEnqueueRequest(req.body);
      if (!checked.valid) {
        return res.status(400).json({ error: checked.error });
      }
      const uid = req.miraCaller.uid;
      const val = checked.value;
      const docId =
        val.idempotencyKey || `post_${crypto.randomUUID().replace(/-/g, "").slice(0, 16)}`;

      try {
        const ref = db
          .collection("users")
          .doc(uid)
          .collection("scheduledPosts")
          .doc(docId);
        const existing = await ref.get();
        if (existing.exists) {
          return res.status(200).json({
            deduplicated: true,
            postId: docId,
            data: existing.data(),
          });
        }
        const record = {
          userId: uid,
          title: val.title || "MIRA Scheduled Post",
          caption: val.caption,
          platforms: val.platforms,
          mediaType: val.mediaType,
          mediaId: val.mediaId,
          ...(val.mediaUrl ? { mediaUrl: val.mediaUrl } : {}),
          scheduledForEpochMs: val.scheduledForEpochMs,
          status: val.status,
          userApproved: val.userApproved,
          autoPublishOptIn: val.autoPublishOptIn,
          retryCount: 0,
          idempotencyKey: docId,
          createdAt: FieldValue.serverTimestamp(),
          updatedAt: FieldValue.serverTimestamp(),
        };
        await ref.set(record);
        return res.status(201).json({ postId: docId, status: val.status });
      } catch (err) {
        return res.status(500).json({ error: err?.message || "Failed to enqueue post." });
      }
    }
  );

  // 8. Dispatch or Retry a Scheduled Post safely (idempotent; checks userApproved/autoPublishOptIn & official OAuth)
  app.post(
    "/v1/publishing/dispatch/:postId",
    requireVerifiedMiraClient,
    requireAuthenticatedUser,
    async (req, res) => {
      const uid = req.miraCaller.uid;
      const postId = String(req.params.postId || "").replace(/[^a-zA-Z0-9_-]/g, "");
      if (!postId) {
        return res.status(400).json({ error: "Invalid postId." });
      }

      try {
        const ref = db
          .collection("users")
          .doc(uid)
          .collection("scheduledPosts")
          .doc(postId);
        const snap = await ref.get();
        if (!snap.exists) {
          return res.status(404).json({ error: "Scheduled post not found." });
        }
        const post = snap.data();
        if (post.status === "published") {
          return res.json({
            alreadyPublished: true,
            postId,
            message: "Post already published; skipped duplicate submission.",
          });
        }
        if (!post.userApproved && !post.autoPublishOptIn) {
          return res.status(403).json({
            error: "Post requires explicit user approval before publishing.",
          });
        }

        const results = [];
        let allOk = true;
        for (const platform of post.platforms || []) {
          if (platform === "android_share") {
            results.push({ platform, ok: true, method: "android_share_intent" });
            continue;
          }
          const secretSnap = await db
            .collection("users")
            .doc(uid)
            .collection("platformSecrets")
            .doc(platform)
            .get();
          const sec = secretSnap.exists ? secretSnap.data() : null;
          const pub = await publishToOfficialPlatform({
            platformId: platform,
            accessToken: sec?.accessToken || "",
            accountId: sec?.accountId || "",
            caption: post.caption,
            mediaUrl: post.mediaUrl || null,
            mediaType: post.mediaType,
          });
          if (!pub.ok) {
            allOk = false;
          }
          results.push({ platform, ...pub });
        }

        const nextStatus = allOk ? "published" : "failed";
        const firstErr = results.find((r) => !r.ok)?.error || null;
        await ref.set(
          {
            status: nextStatus,
            retryCount: Number(post.retryCount || 0) + (allOk ? 0 : 1),
            ...(firstErr ? { lastError: String(firstErr).slice(0, 500) } : {}),
            updatedAt: FieldValue.serverTimestamp(),
          },
          { merge: true }
        );

        return res.json({
          postId,
          status: nextStatus,
          results,
        });
      } catch (err) {
        return res.status(500).json({ error: err?.message || "Failed to dispatch scheduled post." });
      }
    }
  );
}

module.exports = { registerSocialAutomationRoutes };
