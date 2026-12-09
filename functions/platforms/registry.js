const PLATFORM_DEFINITIONS = {
  instagram: {
    id: "instagram",
    label: "Instagram",
    apiProvider: "Instagram Graph API (Meta)",
    authUrl: "https://www.facebook.com/v21.0/dialog/oauth",
    tokenUrl: "https://graph.facebook.com/v21.0/oauth/access_token",
    scopes: [
      "instagram_basic",
      "instagram_content_publish",
      "instagram_manage_insights",
      "pages_show_list",
    ],
    requiredEnvVars: ["META_APP_ID", "META_APP_SECRET"],
    supportsDirectPublish: true,
    supportsAnalytics: true,
    supportsProfileRead: true,
    supportsProfileUpdate: false,
    usesPkce: false,
    appReviewNote:
      "Requires a Meta Developer App with Instagram Graph API App Review approved and an Instagram Business/Creator account linked to a Facebook Page.",
    mediaConstraints: {
      supportedAspectRatios: ["9:16", "1:1", "4:5"],
      maxVideoDurationSeconds: 90,
      maxCaptionLength: 2200,
    },
  },
  facebook: {
    id: "facebook",
    label: "Facebook Pages",
    apiProvider: "Meta Graph API",
    authUrl: "https://www.facebook.com/v21.0/dialog/oauth",
    tokenUrl: "https://graph.facebook.com/v21.0/oauth/access_token",
    scopes: [
      "pages_show_list",
      "pages_read_engagement",
      "pages_manage_posts",
    ],
    requiredEnvVars: ["META_APP_ID", "META_APP_SECRET"],
    supportsDirectPublish: true,
    supportsAnalytics: true,
    supportsProfileRead: true,
    supportsProfileUpdate: true,
    usesPkce: false,
    appReviewNote:
      "Requires Meta App Review for pages_manage_posts and pages_read_engagement on managed Facebook Pages.",
    mediaConstraints: {
      supportedAspectRatios: ["16:9", "9:16", "1:1"],
      maxVideoDurationSeconds: 240,
      maxCaptionLength: 5000,
    },
  },
  youtube: {
    id: "youtube",
    label: "YouTube",
    apiProvider: "YouTube Data API v3 & Analytics API",
    authUrl: "https://accounts.google.com/o/oauth2/v2/auth",
    tokenUrl: "https://oauth2.googleapis.com/token",
    scopes: [
      "https://www.googleapis.com/auth/youtube.upload",
      "https://www.googleapis.com/auth/youtube.readonly",
      "https://www.googleapis.com/auth/yt-analytics.readonly",
    ],
    requiredEnvVars: ["YOUTUBE_CLIENT_ID", "YOUTUBE_CLIENT_SECRET"],
    supportsDirectPublish: true,
    supportsAnalytics: true,
    supportsProfileRead: true,
    supportsProfileUpdate: false,
    usesPkce: true,
    appReviewNote:
      "Requires Google OAuth verification (youtube.upload uploads as Private until Google API Services audit passes).",
    mediaConstraints: {
      supportedAspectRatios: ["16:9", "9:16"],
      maxVideoDurationSeconds: 180,
      maxCaptionLength: 5000,
    },
  },
  tiktok: {
    id: "tiktok",
    label: "TikTok",
    apiProvider: "TikTok Content Posting API v2",
    authUrl: "https://www.tiktok.com/v2/auth/authorize/",
    tokenUrl: "https://open.tiktokapis.com/v2/oauth/token/",
    scopes: ["user.info.basic", "user.info.stats", "video.publish", "video.list"],
    requiredEnvVars: ["TIKTOK_CLIENT_KEY", "TIKTOK_CLIENT_SECRET"],
    supportsDirectPublish: true,
    supportsAnalytics: true,
    supportsProfileRead: true,
    supportsProfileUpdate: false,
    usesPkce: true,
    appReviewNote:
      "Requires TikTok Developer Portal app audit for Content Posting API direct publish; unaudited apps publish to creator inbox/private only.",
    mediaConstraints: {
      supportedAspectRatios: ["9:16"],
      maxVideoDurationSeconds: 180,
      maxCaptionLength: 2200,
    },
  },
  linkedin: {
    id: "linkedin",
    label: "LinkedIn",
    apiProvider: "LinkedIn Marketing / Share API v2",
    authUrl: "https://www.linkedin.com/oauth/v2/authorization",
    tokenUrl: "https://www.linkedin.com/oauth/v2/accessToken",
    scopes: ["openid", "profile", "w_member_social"],
    requiredEnvVars: ["LINKEDIN_CLIENT_ID", "LINKEDIN_CLIENT_SECRET"],
    supportsDirectPublish: true,
    supportsAnalytics: false,
    supportsProfileRead: true,
    supportsProfileUpdate: false,
    usesPkce: false,
    appReviewNote:
      "Member Share on LinkedIn product grants w_member_social; organization follower analytics require Advertising/Community Management API approval.",
    mediaConstraints: {
      supportedAspectRatios: ["16:9", "1:1", "9:16"],
      maxVideoDurationSeconds: 180,
      maxCaptionLength: 3000,
    },
  },
  x: {
    id: "x",
    label: "X (Twitter)",
    apiProvider: "X API v2 (OAuth 2.0 PKCE)",
    authUrl: "https://twitter.com/i/oauth2/authorize",
    tokenUrl: "https://api.twitter.com/2/oauth2/token",
    scopes: ["tweet.read", "tweet.write", "users.read", "offline.access"],
    requiredEnvVars: ["X_CLIENT_ID", "X_CLIENT_SECRET"],
    supportsDirectPublish: true,
    supportsAnalytics: true,
    supportsProfileRead: true,
    supportsProfileUpdate: false,
    usesPkce: true,
    appReviewNote:
      "Requires X Developer Portal OAuth 2.0 confidential client credentials with Read and Write permissions enabled.",
    mediaConstraints: {
      supportedAspectRatios: ["16:9", "1:1", "9:16"],
      maxVideoDurationSeconds: 140,
      maxCaptionLength: 280,
    },
  },
  pinterest: {
    id: "pinterest",
    label: "Pinterest",
    apiProvider: "Pinterest API v5",
    authUrl: "https://www.pinterest.com/oauth/",
    tokenUrl: "https://api.pinterest.com/v5/oauth/token",
    scopes: ["boards:read", "pins:read", "pins:write", "user_accounts:read"],
    requiredEnvVars: ["PINTEREST_APP_ID", "PINTEREST_APP_SECRET"],
    supportsDirectPublish: true,
    supportsAnalytics: true,
    supportsProfileRead: true,
    supportsProfileUpdate: false,
    usesPkce: false,
    appReviewNote:
      "Requires Pinterest Standard Access approval for public pin creation; Trial Access pins remain private/sandboxed.",
    mediaConstraints: {
      supportedAspectRatios: ["9:16", "2:3", "1:1"],
      maxVideoDurationSeconds: 60,
      maxCaptionLength: 500,
    },
  },
  android_share: {
    id: "android_share",
    label: "Other App (Android Share)",
    apiProvider: "Android FileProvider Intent",
    authUrl: null,
    tokenUrl: null,
    scopes: [],
    requiredEnvVars: [],
    supportsDirectPublish: false,
    supportsAnalytics: false,
    supportsProfileRead: false,
    supportsProfileUpdate: false,
    usesPkce: false,
    appReviewNote:
      "Uses Android system Share Sheet directly on device — no OAuth secrets or app review needed.",
    mediaConstraints: {
      supportedAspectRatios: ["9:16", "16:9", "1:1"],
      maxVideoDurationSeconds: 300,
      maxCaptionLength: 2200,
    },
  },
};

function normalizePlatformId(platformId) {
  const raw = String(platformId || "").trim().toLowerCase();
  if (raw === "x_twitter" || raw === "twitter") return "x";
  return raw;
}

function getMissingEnvVars(def, env = process.env) {
  if (!def || !Array.isArray(def.requiredEnvVars)) return [];
  return def.requiredEnvVars.filter((key) => {
    const val = env[key];
    return typeof val !== "string" || val.trim().length === 0;
  });
}

function getPlatformClientConfig(platformId, env = process.env) {
  const normalized = normalizePlatformId(platformId);
  const def = PLATFORM_DEFINITIONS[normalized];
  if (!def) return null;
  const missing = getMissingEnvVars(def, env);
  const clientIdKey = def.requiredEnvVars[0];
  const clientSecretKey = def.requiredEnvVars[1];
  return {
    definition: def,
    configured: def.id === "android_share" || missing.length === 0,
    setupRequired: def.id !== "android_share" && missing.length > 0,
    missingEnvVars: missing,
    clientId: clientIdKey ? String(env[clientIdKey] || "").trim() : "",
    clientSecret: clientSecretKey ? String(env[clientSecretKey] || "").trim() : "",
  };
}

function listPlatformDescriptors(env = process.env) {
  return Object.values(PLATFORM_DEFINITIONS).map((def) => {
    const missing = getMissingEnvVars(def, env);
    const configured = def.id === "android_share" || missing.length === 0;
    return {
      platformId: def.id,
      label: def.label,
      apiProvider: def.apiProvider,
      scopes: def.scopes,
      configured,
      setupRequired: def.id !== "android_share" && !configured,
      missingEnvVars: missing,
      supportsDirectPublish: def.supportsDirectPublish,
      supportsAnalytics: def.supportsAnalytics,
      supportsProfileRead: def.supportsProfileRead,
      supportsProfileUpdate: def.supportsProfileUpdate,
      appReviewNote: def.appReviewNote,
      mediaConstraints: def.mediaConstraints,
    };
  });
}

module.exports = {
  PLATFORM_DEFINITIONS,
  normalizePlatformId,
  getMissingEnvVars,
  getPlatformClientConfig,
  listPlatformDescriptors,
};
