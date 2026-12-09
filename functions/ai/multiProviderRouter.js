const DEFAULT_PROVIDER_ORDER = ["gemini", "openai", "anthropic", "groq", "openrouter"];
const DEFAULT_TIMEOUT_MS = 22_000;
const DEFAULT_MAX_RETRIES_PER_PROVIDER = 1;
const DEFAULT_BASE_BACKOFF_MS = 350;
const RATE_LIMIT_COOLDOWN_MS = 60_000;
const QUOTA_COOLDOWN_MS = 5 * 60_000;
const MAX_ERROR_LOGS = 50;

const PROVIDER_METADATA = {
  gemini: {
    id: "gemini",
    displayName: "Google Gemini",
    envKey: "GEMINI_API_KEY",
    defaultModel: "gemini-2.5-flash",
    modelEnvKey: "MIRA_GEMINI_MODEL",
  },
  openai: {
    id: "openai",
    displayName: "OpenAI",
    envKey: "OPENAI_API_KEY",
    defaultModel: "gpt-4o-mini",
    modelEnvKey: "MIRA_OPENAI_MODEL",
  },
  anthropic: {
    id: "anthropic",
    displayName: "Anthropic Claude",
    envKey: "ANTHROPIC_API_KEY",
    defaultModel: "claude-3-5-haiku-latest",
    modelEnvKey: "MIRA_ANTHROPIC_MODEL",
  },
  groq: {
    id: "groq",
    displayName: "Groq Cloud",
    envKey: "GROQ_API_KEY",
    defaultModel: "llama-3.3-70b-versatile",
    modelEnvKey: "MIRA_GROQ_MODEL",
  },
  openrouter: {
    id: "openrouter",
    displayName: "OpenRouter",
    envKey: "OPENROUTER_API_KEY",
    defaultModel: "google/gemini-2.5-flash",
    modelEnvKey: "MIRA_OPENROUTER_MODEL",
  },
};

function sanitizeErrorMessage(rawMessage) {
  const msg = String(rawMessage || "Unknown provider error")
    .replace(/AIza[0-9A-Za-z_-]{20,}/g, "[REDACTED_KEY]")
    .replace(/sk-[0-9A-Za-z_-]{16,}/g, "[REDACTED_KEY]")
    .replace(/gsk_[0-9A-Za-z_-]{16,}/g, "[REDACTED_KEY]")
    .replace(/Bearer\s+[0-9A-Za-z._-]+/gi, "Bearer [REDACTED]");
  return msg.slice(0, 320);
}

function classifyProviderError(err) {
  const status = Number(err?.status || err?.statusCode || err?.code || 0);
  const msg = String(err?.message || err || "").toLowerCase();

  if (err?.name === "AbortError" || status === 408 || status === 504 || msg.includes("timeout") || msg.includes("timed out")) {
    return { kind: "transient", retryableSameProvider: true, cooldownMs: 15_000, status: status || 504 };
  }
  if (
    msg.includes("insufficient_quota") ||
    msg.includes("quota exceeded") ||
    msg.includes("resource_exhausted") ||
    msg.includes("resource exhausted") ||
    msg.includes("billing") ||
    status === 402
  ) {
    return { kind: "quota_exhausted", retryableSameProvider: false, cooldownMs: QUOTA_COOLDOWN_MS, status: status || 429 };
  }
  if (status === 429 || msg.includes("rate limit") || msg.includes("too many requests")) {
    return { kind: "rate_limit", retryableSameProvider: false, cooldownMs: RATE_LIMIT_COOLDOWN_MS, status: 429 };
  }
  if (status === 401 || status === 403 || msg.includes("invalid api key") || msg.includes("unauthorized")) {
    return { kind: "auth_error", retryableSameProvider: false, cooldownMs: QUOTA_COOLDOWN_MS, status: status || 401 };
  }
  if (status === 400 && !msg.includes("model")) {
    return { kind: "bad_request", retryableSameProvider: false, cooldownMs: 0, status: 400 };
  }
  if (
    status === 500 ||
    status === 502 ||
    status === 503 ||
    msg.includes("unavailable") ||
    msg.includes("overloaded") ||
    msg.includes("fetch failed") ||
    msg.includes("econnreset")
  ) {
    return { kind: "transient", retryableSameProvider: true, cooldownMs: 20_000, status: status || 503 };
  }
  return { kind: "provider_error", retryableSameProvider: false, cooldownMs: 30_000, status: status || 502 };
}

function computeBackoffMs(attemptIndex, baseMs = DEFAULT_BASE_BACKOFF_MS, randomFn = Math.random) {
  const exp = baseMs * Math.pow(2, Math.max(0, attemptIndex));
  const jitter = Math.floor(randomFn() * Math.min(250, exp * 0.4));
  return Math.min(exp + jitter, 5_000);
}

function resolveProviderOrder(preferredProvider, envOrder) {
  const configuredOrder = String(envOrder || "")
    .split(",")
    .map((s) => s.trim().toLowerCase())
    .filter((id) => PROVIDER_METADATA[id]);

  const baseOrder = configuredOrder.length > 0 ? configuredOrder : DEFAULT_PROVIDER_ORDER;
  const fullOrder = [...new Set([...baseOrder, ...DEFAULT_PROVIDER_ORDER])];

  const cleanPreferred = typeof preferredProvider === "string" ? preferredProvider.trim().toLowerCase() : "";
  if (cleanPreferred && PROVIDER_METADATA[cleanPreferred]) {
    return [cleanPreferred, ...fullOrder.filter((id) => id !== cleanPreferred)];
  }
  return fullOrder;
}

function defaultSleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

class MultiProviderAiRouter {
  constructor(options = {}) {
    this.getSecret = options.getSecret || ((envKey) => process.env[envKey] || "");
    this.getEnv = options.getEnv || ((key) => process.env[key] || "");
    this.fetchImpl = options.fetchImpl || ((url, init) => fetch(url, init));
    this.geminiFactory =
      options.geminiFactory ||
      ((apiKey) => {
        const { GoogleGenAI } = require("@google/genai");
        return new GoogleGenAI({ apiKey });
      });
    this.sleepImpl = options.sleepImpl || defaultSleep;
    this.nowImpl = options.nowImpl || (() => Date.now());
    this.randomFn = options.randomFn || Math.random;
    this.timeoutMs = Number(options.timeoutMs) || DEFAULT_TIMEOUT_MS;
    this.maxRetriesPerProvider =
      Number.isFinite(options.maxRetriesPerProvider)
        ? Math.max(0, Math.min(2, options.maxRetriesPerProvider))
        : DEFAULT_MAX_RETRIES_PER_PROVIDER;
    this.baseBackoffMs = Number(options.baseBackoffMs) || DEFAULT_BASE_BACKOFF_MS;

    this.stats = new Map();
    for (const id of Object.keys(PROVIDER_METADATA)) {
      this.stats.set(id, {
        requests: 0,
        successes: 0,
        failures: 0,
        failoversOut: 0,
        lastLatencyMs: null,
        lastError: null,
        lastErrorKind: null,
        cooldownUntilMs: 0,
        lastUpdatedMs: null,
      });
    }
    this.errorLogs = [];
  }

  isProviderConfigured(providerId) {
    const meta = PROVIDER_METADATA[providerId];
    if (!meta) return false;
    const key = String(this.getSecret(meta.envKey) || "").trim();
    return key.length > 0;
  }

  getProviderModel(providerId) {
    const meta = PROVIDER_METADATA[providerId];
    if (!meta) return "";
    const override = String(this.getEnv(meta.modelEnvKey) || "").trim();
    return override || meta.defaultModel;
  }

  getStatusSnapshot() {
    const now = this.nowImpl();
    const providers = Object.keys(PROVIDER_METADATA).map((id) => {
      const meta = PROVIDER_METADATA[id];
      const st = this.stats.get(id);
      const configured = this.isProviderConfigured(id);
      const inCooldown = st.cooldownUntilMs > now;
      let status = "unconfigured";
      if (configured) {
        if (inCooldown) {
          status = st.lastErrorKind === "quota_exhausted"
            ? "quota_exhausted"
            : st.lastErrorKind === "auth_error"
              ? "degraded"
              : "rate_limited";
        } else {
          status = "healthy";
        }
      }
      return {
        id,
        displayName: meta.displayName,
        model: this.getProviderModel(id),
        configured,
        status,
        cooldownRemainingSec: inCooldown ? Math.ceil((st.cooldownUntilMs - now) / 1000) : 0,
        requests: st.requests,
        successes: st.successes,
        failures: st.failures,
        failoversOut: st.failoversOut,
        lastLatencyMs: st.lastLatencyMs,
        lastError: st.lastError,
        lastUpdatedMs: st.lastUpdatedMs,
      };
    });

    return {
      updatedAtMs: now,
      providers,
      recentErrors: [...this.errorLogs],
    };
  }

  recordErrorLog(entry) {
    this.errorLogs.unshift(entry);
    if (this.errorLogs.length > MAX_ERROR_LOGS) {
      this.errorLogs.length = MAX_ERROR_LOGS;
    }
  }

  async invokeProvider(providerId, { prompt, history, systemInstruction }) {
    const meta = PROVIDER_METADATA[providerId];
    const apiKey = String(this.getSecret(meta.envKey) || "").trim();
    if (!apiKey) {
      const err = new Error(`${meta.displayName} credential (${meta.envKey}) is not configured on backend.`);
      err.status = 401;
      throw err;
    }

    const model = this.getProviderModel(providerId);
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), this.timeoutMs);

    try {
      if (providerId === "gemini") {
        const ai = this.geminiFactory(apiKey);
        const contents = [
          ...(history || []).map((msg) => ({
            role: msg.role === "model" || msg.role === "assistant" ? "model" : "user",
            parts: [{ text: String(msg.content || "") }],
          })),
          { role: "user", parts: [{ text: prompt }] },
        ];
        const response = await Promise.race([
          ai.models.generateContent({
            model,
            contents,
            config: systemInstruction
              ? { systemInstruction }
              : undefined,
          }),
          new Promise((_, reject) => {
            controller.signal.addEventListener("abort", () => {
              const abortErr = new Error(`Gemini request timed out after ${this.timeoutMs}ms`);
              abortErr.name = "AbortError";
              abortErr.status = 504;
              reject(abortErr);
            });
          }),
        ]);
        const text = response?.text || response?.candidates?.[0]?.content?.parts?.map((p) => p.text || "").join("") || "";
        if (!String(text).trim()) {
          throw new Error("Gemini returned an empty response.");
        }
        return { text: String(text).trim(), model };
      }

      if (providerId === "anthropic") {
        const messages = [
          ...(history || []).map((msg) => ({
            role: msg.role === "model" || msg.role === "assistant" ? "assistant" : "user",
            content: String(msg.content || ""),
          })),
          { role: "user", content: prompt },
        ];
        const resp = await this.fetchImpl("https://api.anthropic.com/v1/messages", {
          method: "POST",
          signal: controller.signal,
          headers: {
            "Content-Type": "application/json",
            "x-api-key": apiKey,
            "anthropic-version": "2023-06-01",
          },
          body: JSON.stringify({
            model,
            max_tokens: 1536,
            ...(systemInstruction ? { system: systemInstruction } : {}),
            messages,
          }),
        });
        const data = await resp.json().catch(() => ({}));
        if (!resp.ok) {
          const err = new Error(data?.error?.message || `Anthropic HTTP ${resp.status}`);
          err.status = resp.status;
          throw err;
        }
        const text = (data?.content || []).map((c) => c.text || "").join("").trim();
        if (!text) throw new Error("Anthropic returned an empty response.");
        return { text, model };
      }

      // OpenAI-compatible endpoints: OpenAI, Groq, OpenRouter
      const endpointUrl =
        providerId === "openai"
          ? "https://api.openai.com/v1/chat/completions"
          : providerId === "groq"
            ? "https://api.groq.com/openai/v1/chat/completions"
            : "https://openrouter.ai/api/v1/chat/completions";

      const messages = [];
      if (systemInstruction) {
        messages.push({ role: "system", content: systemInstruction });
      }
      for (const msg of history || []) {
        messages.push({
          role: msg.role === "model" || msg.role === "assistant" ? "assistant" : "user",
          content: String(msg.content || ""),
        });
      }
      messages.push({ role: "user", content: prompt });

      const headers = {
        "Content-Type": "application/json",
        Authorization: `Bearer ${apiKey}`,
      };
      if (providerId === "openrouter") {
        headers["X-Title"] = "MIRA AI";
      }

      const resp = await this.fetchImpl(endpointUrl, {
        method: "POST",
        signal: controller.signal,
        headers,
        body: JSON.stringify({
          model,
          messages,
          temperature: 0.7,
        }),
      });
      const data = await resp.json().catch(() => ({}));
      if (!resp.ok) {
        const err = new Error(data?.error?.message || `${meta.displayName} HTTP ${resp.status}`);
        err.status = resp.status;
        throw err;
      }
      const text = String(data?.choices?.[0]?.message?.content || "").trim();
      if (!text) throw new Error(`${meta.displayName} returned an empty response.`);
      return { text, model };
    } finally {
      clearTimeout(timer);
    }
  }

  async executeChatWithFailover({ prompt, history = [], systemInstruction = "", preferredProvider = null }) {
    const orderedIds = resolveProviderOrder(preferredProvider, this.getEnv("MIRA_AI_PROVIDER_ORDER"));
    const configuredIds = orderedIds.filter((id) => this.isProviderConfigured(id));

    if (configuredIds.length === 0) {
      const err = new Error(
        "No AI provider credentials configured on backend Secret Manager. Set GEMINI_API_KEY (and optional OPENAI_API_KEY / ANTHROPIC_API_KEY / GROQ_API_KEY / OPENROUTER_API_KEY)."
      );
      err.status = 503;
      throw err;
    }

    const now = this.nowImpl();
    const healthyFirst = configuredIds.filter((id) => (this.stats.get(id)?.cooldownUntilMs || 0) <= now);
    const coolingDown = configuredIds.filter((id) => (this.stats.get(id)?.cooldownUntilMs || 0) > now);
    const candidates = healthyFirst.length > 0 ? [...healthyFirst, ...coolingDown] : configuredIds;

    const attempts = [];
    let lastError = null;

    for (let idx = 0; idx < candidates.length; idx++) {
      const providerId = candidates[idx];
      const st = this.stats.get(providerId);
      let attempt = 0;

      while (attempt <= this.maxRetriesPerProvider) {
        const startedAt = this.nowImpl();
        st.requests += 1;
        st.lastUpdatedMs = startedAt;

        try {
          const result = await this.invokeProvider(providerId, { prompt, history, systemInstruction });
          const latencyMs = Math.max(1, this.nowImpl() - startedAt);
          st.successes += 1;
          st.lastLatencyMs = latencyMs;
          st.cooldownUntilMs = 0;
          st.lastError = null;
          st.lastErrorKind = null;
          st.lastUpdatedMs = this.nowImpl();

          attempts.push({
            providerId,
            model: result.model,
            status: "success",
            attempt: attempt + 1,
            latencyMs,
          });

          if (attempts.length > 1) {
            this.recordErrorLog({
              timestampMs: this.nowImpl(),
              providerId: attempts[0].providerId,
              kind: "failover_recovered",
              message: `Recovered via ${providerId} (${result.model}) after ${attempts.length - 1} failed attempt(s).`,
              recoveredByProviderId: providerId,
            });
          }

          return {
            text: result.text,
            providerId,
            providerDisplayName: PROVIDER_METADATA[providerId].displayName,
            model: result.model,
            latencyMs,
            failoverOccurred: attempts.length > 1,
            attempts,
          };
        } catch (err) {
          const latencyMs = Math.max(1, this.nowImpl() - startedAt);
          const classified = classifyProviderError(err);
          const cleanMsg = sanitizeErrorMessage(err?.message || err);

          st.failures += 1;
          st.lastLatencyMs = latencyMs;
          st.lastError = cleanMsg;
          st.lastErrorKind = classified.kind;
          st.lastUpdatedMs = this.nowImpl();
          if (classified.cooldownMs > 0) {
            st.cooldownUntilMs = this.nowImpl() + classified.cooldownMs;
          }

          attempts.push({
            providerId,
            model: this.getProviderModel(providerId),
            status: classified.kind,
            httpStatus: classified.status,
            attempt: attempt + 1,
            error: cleanMsg,
            latencyMs,
          });

          this.recordErrorLog({
            timestampMs: this.nowImpl(),
            providerId,
            kind: classified.kind,
            httpStatus: classified.status,
            message: cleanMsg,
            recoveredByProviderId: null,
          });

          lastError = err;

          if (classified.kind === "bad_request") {
            const clientErr = new Error(cleanMsg);
            clientErr.status = 400;
            clientErr.attempts = attempts;
            throw clientErr;
          }

          if (classified.retryableSameProvider && attempt < this.maxRetriesPerProvider) {
            const backoffMs = computeBackoffMs(attempt, this.baseBackoffMs, this.randomFn);
            attempt += 1;
            await this.sleepImpl(backoffMs);
            continue;
          }

          if (idx < candidates.length - 1) {
            st.failoversOut += 1;
          }
          break;
        }
      }
    }

    const finalErr = new Error(
      `All configured AI providers failed (${candidates.join(", ")}): ${sanitizeErrorMessage(lastError?.message)}`
    );
    finalErr.status = classifyProviderError(lastError).status || 503;
    finalErr.attempts = attempts;
    throw finalErr;
  }
}

module.exports = {
  MultiProviderAiRouter,
  PROVIDER_METADATA,
  classifyProviderError,
  computeBackoffMs,
  resolveProviderOrder,
  sanitizeErrorMessage,
};
