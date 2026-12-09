const crypto = require("node:crypto");
const { getPlatformClientConfig, normalizePlatformId } = require("./registry");

function createPkcePair() {
  const codeVerifier = crypto.randomBytes(32).toString("base64url");
  const codeChallenge = crypto
    .createHash("sha256")
    .update(codeVerifier)
    .digest("base64url");
  return { codeVerifier, codeChallenge };
}

function buildOAuthAuthorizeUrl({ platformId, state, codeChallenge, redirectUri, env = process.env }) {
  const cfg = getPlatformClientConfig(platformId, env);
  if (!cfg) {
    return { ok: false, status: 400, error: `Unknown social platform: ${platformId}` };
  }
  const def = cfg.definition;
  if (def.id === "android_share") {
    return {
      ok: false,
      status: 400,
      error: "Android Share works directly on device and does not require OAuth login.",
    };
  }
  if (!cfg.configured) {
    return {
      ok: false,
      status: 503,
      setupRequired: true,
      missingEnvVars: cfg.missingEnvVars,
      error: `${def.label} OAuth credentials (${cfg.missingEnvVars.join(", ")}) are not configured in Cloud Functions secrets.`,
    };
  }

  const params = new URLSearchParams();
  if (def.id === "tiktok") {
    params.set("client_key", cfg.clientId);
    params.set("scope", def.scopes.join(","));
  } else {
    params.set("client_id", cfg.clientId);
    params.set("scope", def.scopes.join(" "));
  }
  params.set("response_type", "code");
  params.set("redirect_uri", redirectUri);
  params.set("state", state);

  if (def.id === "youtube") {
    params.set("access_type", "offline");
    params.set("prompt", "consent");
    params.set("include_granted_scopes", "true");
  }
  if (def.usesPkce && codeChallenge) {
    params.set("code_challenge", codeChallenge);
    params.set("code_challenge_method", "S256");
  }

  return {
    ok: true,
    platformId: def.id,
    authorizeUrl: `${def.authUrl}?${params.toString()}`,
    scopes: def.scopes,
  };
}

async function exchangeOAuthCode({ platformId, code, codeVerifier, redirectUri, env = process.env }) {
  const cfg = getPlatformClientConfig(platformId, env);
  if (!cfg || !cfg.configured) {
    return {
      ok: false,
      setupRequired: true,
      error: cfg
        ? `Missing server secrets: ${cfg.missingEnvVars.join(", ")}`
        : "Unsupported platform",
    };
  }
  const def = cfg.definition;
  const form = new URLSearchParams();
  form.set("grant_type", "authorization_code");
  form.set("code", code);
  form.set("redirect_uri", redirectUri);

  const headers = {
    "Content-Type": "application/x-www-form-urlencoded",
    Accept: "application/json",
  };

  if (def.id === "tiktok") {
    form.set("client_key", cfg.clientId);
    form.set("client_secret", cfg.clientSecret);
  } else if (def.id === "x" || def.id === "pinterest") {
    const basic = Buffer.from(`${cfg.clientId}:${cfg.clientSecret}`).toString("base64");
    headers.Authorization = `Basic ${basic}`;
  } else {
    form.set("client_id", cfg.clientId);
    form.set("client_secret", cfg.clientSecret);
  }
  if (def.usesPkce && codeVerifier) {
    form.set("code_verifier", codeVerifier);
  }

  const resp = await fetch(def.tokenUrl, {
    method: "POST",
    headers,
    body: form.toString(),
  });
  const text = await resp.text();
  let json = {};
  try {
    json = JSON.parse(text);
  } catch {
    json = { raw: text };
  }

  if (!resp.ok || json.error) {
    return {
      ok: false,
      error:
        json.error_description ||
        json.error?.message ||
        json.error ||
        `OAuth token exchange failed with HTTP ${resp.status}`,
    };
  }

  const tokenData = json.data && json.data.access_token ? json.data : json;
  if (!tokenData.access_token) {
    return { ok: false, error: "OAuth provider returned no access_token." };
  }

  return {
    ok: true,
    accessToken: String(tokenData.access_token),
    refreshToken: tokenData.refresh_token ? String(tokenData.refresh_token) : null,
    expiresInSeconds: Number(tokenData.expires_in || 3600),
    scope: String(tokenData.scope || def.scopes.join(" ")),
  };
}

async function safeFetchJson(url, options = {}) {
  const resp = await fetch(url, options);
  const raw = await resp.text();
  let data = {};
  try {
    data = JSON.parse(raw);
  } catch {
    data = { raw };
  }
  return { ok: resp.ok, status: resp.status, data };
}

async function fetchPlatformProfile(platformId, accessToken) {
  const platform = normalizePlatformId(platformId);
  if (!accessToken) {
    return { ok: false, setupRequired: true, error: "Not connected via OAuth." };
  }

  switch (platform) {
    case "youtube": {
      const res = await safeFetchJson(
        "https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics&mine=true",
        { headers: { Authorization: `Bearer ${accessToken}` } }
      );
      if (!res.ok) {
        return { ok: false, error: res.data?.error?.message || `YouTube API HTTP ${res.status}` };
      }
      const ch = res.data?.items?.[0];
      if (!ch) {
        return { ok: false, error: "No YouTube channel found on authorized Google account." };
      }
      return {
        ok: true,
        profile: {
          accountId: String(ch.id || ""),
          displayName: String(ch.snippet?.title || "YouTube Channel"),
          handle: String(ch.snippet?.customUrl || ""),
          bio: String(ch.snippet?.description || ""),
          avatarUrl: String(ch.snippet?.thumbnails?.default?.url || ""),
          followersCount: Number(ch.statistics?.subscriberCount || 0),
          viewsCount: Number(ch.statistics?.viewCount || 0),
          postsCount: Number(ch.statistics?.videoCount || 0),
        },
      };
    }

    case "facebook":
    case "instagram": {
      const res = await safeFetchJson(
        `https://graph.facebook.com/v21.0/me/accounts?fields=id,name,about,fan_count,followers_count,instagram_business_account{id,username,name,biography,followers_count,media_count,profile_picture_url}&access_token=${encodeURIComponent(accessToken)}`
      );
      if (!res.ok) {
        return { ok: false, error: res.data?.error?.message || `Meta Graph API HTTP ${res.status}` };
      }
      const pages = Array.isArray(res.data?.data) ? res.data.data : [];
      if (platform === "facebook") {
        const page = pages[0];
        if (!page) {
          return { ok: false, error: "No managed Facebook Page returned by Meta Graph API." };
        }
        return {
          ok: true,
          profile: {
            accountId: String(page.id || ""),
            displayName: String(page.name || "Facebook Page"),
            handle: String(page.id || ""),
            bio: String(page.about || ""),
            avatarUrl: "",
            followersCount: Number(page.followers_count || page.fan_count || 0),
            viewsCount: 0,
            postsCount: 0,
            pageAccessToken: page.access_token || null,
          },
        };
      } else {
        const pageWithIg = pages.find((p) => p.instagram_business_account);
        const ig = pageWithIg?.instagram_business_account;
        if (!ig) {
          return {
            ok: false,
            error: "No Instagram Business/Creator account linked to an authorized Facebook Page.",
          };
        }
        return {
          ok: true,
          profile: {
            accountId: String(ig.id || ""),
            displayName: String(ig.name || ig.username || "Instagram Account"),
            handle: ig.username ? `@${ig.username}` : "",
            bio: String(ig.biography || ""),
            avatarUrl: String(ig.profile_picture_url || ""),
            followersCount: Number(ig.followers_count || 0),
            viewsCount: 0,
            postsCount: Number(ig.media_count || 0),
          },
        };
      }
    }

    case "tiktok": {
      const res = await safeFetchJson(
        "https://open.tiktokapis.com/v2/user/info/?fields=open_id,display_name,username,bio_description,avatar_url,follower_count,likes_count,video_count",
        { headers: { Authorization: `Bearer ${accessToken}` } }
      );
      if (!res.ok || res.data?.error?.code !== "ok") {
        return {
          ok: false,
          error: res.data?.error?.message || `TikTok API HTTP ${res.status}`,
        };
      }
      const user = res.data?.data?.user || {};
      return {
        ok: true,
        profile: {
          accountId: String(user.open_id || ""),
          displayName: String(user.display_name || "TikTok Creator"),
          handle: user.username ? `@${user.username}` : "",
          bio: String(user.bio_description || ""),
          avatarUrl: String(user.avatar_url || ""),
          followersCount: Number(user.follower_count || 0),
          viewsCount: 0,
          postsCount: Number(user.video_count || 0),
          likesCount: Number(user.likes_count || 0),
        },
      };
    }

    case "linkedin": {
      const res = await safeFetchJson("https://api.linkedin.com/v2/userinfo", {
        headers: { Authorization: `Bearer ${accessToken}` },
      });
      if (!res.ok) {
        return { ok: false, error: res.data?.message || `LinkedIn API HTTP ${res.status}` };
      }
      return {
        ok: true,
        profile: {
          accountId: String(res.data?.sub || ""),
          displayName: String(res.data?.name || "LinkedIn Member"),
          handle: String(res.data?.email || ""),
          bio: "",
          avatarUrl: String(res.data?.picture || ""),
          followersCount: 0,
          viewsCount: 0,
          postsCount: 0,
        },
      };
    }

    case "x": {
      const res = await safeFetchJson(
        "https://api.twitter.com/2/users/me?user.fields=description,profile_image_url,public_metrics,username,name",
        { headers: { Authorization: `Bearer ${accessToken}` } }
      );
      if (!res.ok) {
        return { ok: false, error: res.data?.detail || `X API HTTP ${res.status}` };
      }
      const u = res.data?.data || {};
      return {
        ok: true,
        profile: {
          accountId: String(u.id || ""),
          displayName: String(u.name || "X Account"),
          handle: u.username ? `@${u.username}` : "",
          bio: String(u.description || ""),
          avatarUrl: String(u.profile_image_url || ""),
          followersCount: Number(u.public_metrics?.followers_count || 0),
          viewsCount: 0,
          postsCount: Number(u.public_metrics?.tweet_count || 0),
        },
      };
    }

    case "pinterest": {
      const res = await safeFetchJson("https://api.pinterest.com/v5/user_account", {
        headers: { Authorization: `Bearer ${accessToken}` },
      });
      if (!res.ok) {
        return { ok: false, error: res.data?.message || `Pinterest API HTTP ${res.status}` };
      }
      return {
        ok: true,
        profile: {
          accountId: String(res.data?.username || ""),
          displayName: String(res.data?.business_name || res.data?.username || "Pinterest"),
          handle: res.data?.username ? `@${res.data.username}` : "",
          bio: String(res.data?.about || ""),
          avatarUrl: String(res.data?.profile_image || ""),
          followersCount: Number(res.data?.follower_count || 0),
          viewsCount: Number(res.data?.monthly_views || 0),
          postsCount: Number(res.data?.pin_count || 0),
        },
      };
    }

    default:
      return { ok: false, error: `Profile API unsupported for ${platform}` };
  }
}

async function fetchPlatformAnalytics(platformId, accessToken, accountId) {
  const prof = await fetchPlatformProfile(platformId, accessToken);
  if (!prof.ok) {
    return prof;
  }
  const metrics = {
    platform: normalizePlatformId(platformId),
    accountId: prof.profile.accountId || accountId || "",
    displayName: prof.profile.displayName,
    followers: prof.profile.followersCount || 0,
    views: prof.profile.viewsCount || 0,
    postsCount: prof.profile.postsCount || 0,
    watchTimeMinutes: null,
    engagementRatePercent: null,
    source: "official_api",
    fetchedAtIso: new Date().toISOString(),
  };

  if (metrics.platform === "youtube") {
    const end = new Date().toISOString().slice(0, 10);
    const start = new Date(Date.now() - 28 * 86400 * 1000).toISOString().slice(0, 10);
    const ytAnalytics = await safeFetchJson(
      `https://youtubeanalytics.googleapis.com/v2/reports?ids=channel==MINE&startDate=${start}&endDate=${end}&metrics=views,estimatedMinutesWatched,likes,comments`,
      { headers: { Authorization: `Bearer ${accessToken}` } }
    );
    if (ytAnalytics.ok && Array.isArray(ytAnalytics.data?.rows) && ytAnalytics.data.rows.length > 0) {
      const row = ytAnalytics.data.rows[0];
      const periodViews = Number(row[0] || 0);
      const watchMinutes = Number(row[1] || 0);
      const likes = Number(row[2] || 0);
      const comments = Number(row[3] || 0);
      metrics.views = periodViews || metrics.views;
      metrics.watchTimeMinutes = watchMinutes;
      metrics.engagementRatePercent =
        periodViews > 0 ? Number((((likes + comments) / periodViews) * 100).toFixed(2)) : 0;
    }
  }

  return { ok: true, analytics: metrics };
}

async function updatePlatformProfile({
  platformId,
  accessToken,
  accountId,
  bio,
  userApproved,
}) {
  if (userApproved !== true) {
    return {
      ok: false,
      status: 400,
      error: "Mandatory explicit user approval is required before updating a profile.",
    };
  }
  const platform = normalizePlatformId(platformId);
  if (platform !== "facebook") {
    return {
      ok: false,
      status: 400,
      error: `${platform} official API does not permit third-party profile bio/avatar mutations. Edit this profile directly in the official ${platform} app.`,
    };
  }
  if (!accountId || !accessToken) {
    return { ok: false, status: 400, error: "Connected Facebook Page accountId and access token required." };
  }
  const res = await safeFetchJson(
    `https://graph.facebook.com/v21.0/${encodeURIComponent(accountId)}`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        about: String(bio || "").slice(0, 255),
        access_token: accessToken,
      }),
    }
  );
  if (!res.ok) {
    return { ok: false, status: res.status, error: res.data?.error?.message || "Meta profile update failed." };
  }
  return { ok: true, updated: true, message: "Facebook Page About text updated via Meta Graph API." };
}

async function publishToOfficialPlatform({
  platformId,
  accessToken,
  accountId,
  caption,
  mediaUrl,
  mediaType,
}) {
  const platform = normalizePlatformId(platformId);
  if (!accessToken) {
    return {
      ok: false,
      setupRequired: true,
      error: `${platform} is not connected via OAuth. Connect your account in Social Accounts or use Android Share.`,
    };
  }

  if (platform === "linkedin") {
    if (!accountId) {
      return { ok: false, error: "LinkedIn member URN (accountId) missing. Reconnect LinkedIn OAuth." };
    }
    const body = {
      author: `urn:li:person:${accountId}`,
      lifecycleState: "PUBLISHED",
      specificContent: {
        "com.linkedin.ugc.ShareContent": {
          shareCommentary: { text: caption },
          shareMediaCategory: mediaUrl ? "ARTICLE" : "NONE",
          ...(mediaUrl
            ? {
                media: [
                  {
                    status: "READY",
                    originalUrl: mediaUrl,
                  },
                ],
              }
            : {}),
        },
      },
      visibility: { "com.linkedin.ugc.MemberNetworkVisibility": "PUBLIC" },
    };
    const res = await safeFetchJson("https://api.linkedin.com/v2/ugcPosts", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
        "X-Restli-Protocol-Version": "2.0.0",
      },
      body: JSON.stringify(body),
    });
    if (!res.ok) {
      return { ok: false, error: res.data?.message || `LinkedIn publish failed (HTTP ${res.status})` };
    }
    return { ok: true, remotePostId: String(res.data?.id || "linkedin_post"), platform };
  }

  if (platform === "x") {
    const res = await safeFetchJson("https://api.twitter.com/2/tweets", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        text: mediaUrl ? `${caption.slice(0, 250)} ${mediaUrl}`.slice(0, 280) : caption.slice(0, 280),
      }),
    });
    if (!res.ok) {
      return { ok: false, error: res.data?.detail || `X publish failed (HTTP ${res.status})` };
    }
    return { ok: true, remotePostId: String(res.data?.data?.id || "tweet"), platform };
  }

  if (platform === "facebook") {
    if (!accountId) {
      return { ok: false, error: "Facebook Page ID missing. Reconnect Facebook OAuth." };
    }
    const endpoint =
      mediaType === "video" && mediaUrl
        ? `https://graph.facebook.com/v21.0/${encodeURIComponent(accountId)}/videos`
        : `https://graph.facebook.com/v21.0/${encodeURIComponent(accountId)}/feed`;
    const payload =
      mediaType === "video" && mediaUrl
        ? { file_url: mediaUrl, description: caption, access_token: accessToken }
        : { message: caption, ...(mediaUrl ? { link: mediaUrl } : {}), access_token: accessToken };

    const res = await safeFetchJson(endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    });
    if (!res.ok) {
      return { ok: false, error: res.data?.error?.message || `Facebook publish failed (HTTP ${res.status})` };
    }
    return { ok: true, remotePostId: String(res.data?.id || "fb_post"), platform };
  }

  if (platform === "instagram") {
    if (!accountId || !mediaUrl) {
      return {
        ok: false,
        error: "Instagram Graph API direct publish requires an HTTPS media URL and connected Instagram Business ID.",
      };
    }
    const containerParams =
      mediaType === "video"
        ? { media_type: "REELS", video_url: mediaUrl, caption, access_token: accessToken }
        : { image_url: mediaUrl, caption, access_token: accessToken };
    const createRes = await safeFetchJson(
      `https://graph.facebook.com/v21.0/${encodeURIComponent(accountId)}/media`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(containerParams),
      }
    );
    if (!createRes.ok || !createRes.data?.id) {
      return { ok: false, error: createRes.data?.error?.message || "Instagram media container creation failed." };
    }
    const pubRes = await safeFetchJson(
      `https://graph.facebook.com/v21.0/${encodeURIComponent(accountId)}/media_publish`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ creation_id: createRes.data.id, access_token: accessToken }),
      }
    );
    if (!pubRes.ok) {
      return { ok: false, error: pubRes.data?.error?.message || "Instagram publish step failed." };
    }
    return { ok: true, remotePostId: String(pubRes.data?.id || createRes.data.id), platform };
  }

  if (platform === "pinterest") {
    if (!mediaUrl) {
      return { ok: false, error: "Pinterest API v5 requires an HTTPS image/media URL." };
    }
    const boardsRes = await safeFetchJson("https://api.pinterest.com/v5/boards?page_size=1", {
      headers: { Authorization: `Bearer ${accessToken}` },
    });
    const boardId = boardsRes.data?.items?.[0]?.id;
    if (!boardId) {
      return { ok: false, error: "Create at least one Pinterest board before publishing." };
    }
    const res = await safeFetchJson("https://api.pinterest.com/v5/pins", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        board_id: boardId,
        description: caption.slice(0, 500),
        media_source: { source_type: "image_url", url: mediaUrl },
      }),
    });
    if (!res.ok) {
      return { ok: false, error: res.data?.message || `Pinterest publish failed (HTTP ${res.status})` };
    }
    return { ok: true, remotePostId: String(res.data?.id || "pin"), platform };
  }

  // YouTube & TikTok binary video upload require resumable multipart upload from stored MP4 stream or on-device share sheet
  return {
    ok: false,
    error: `Direct server-to-${platform} binary MP4 streaming requires Firebase Storage HTTPS URL and ${platform} app audit completion; use Android Share on the device or upload from Firebase Storage URL once audited.`,
  };
}

module.exports = {
  createPkcePair,
  buildOAuthAuthorizeUrl,
  exchangeOAuthCode,
  fetchPlatformProfile,
  fetchPlatformAnalytics,
  updatePlatformProfile,
  publishToOfficialPlatform,
};
