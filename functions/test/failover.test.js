const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  MultiProviderAiRouter,
  classifyProviderError,
  computeBackoffMs,
  resolveProviderOrder,
  sanitizeErrorMessage,
} = require("../ai/multiProviderRouter");
const { validateAiChatRequest } = require("../validation");

test("validateAiChatRequest sanitizes conversation history and rejects empty prompts", () => {
  assert.equal(validateAiChatRequest({ prompt: "" }).valid, false);
  const ok = validateAiChatRequest({
    prompt: "Summarize this conversation",
    history: [
      { role: "user", content: "My favorite color is cyan" },
      { role: "assistant", content: "Noted!" },
    ],
    preferredProvider: "openai",
  });
  assert.equal(ok.valid, true);
  assert.equal(ok.value.history.length, 2);
  assert.equal(ok.value.history[1].role, "model");
  assert.equal(ok.value.preferredProvider, "openai");
});

test("MultiProviderAiRouter switches to independent backup on HTTP 429 without retrying rate-limited provider", async () => {
  const calls = [];
  const secrets = {
    GEMINI_API_KEY: "gem-secret",
    OPENAI_API_KEY: "openai-secret",
  };
  let now = 1_000_000;

  const router = new MultiProviderAiRouter({
    getSecret: (k) => secrets[k] || "",
    nowImpl: () => (now += 25),
    sleepImpl: async () => {},
    geminiFactory: () => ({
      models: {
        async generateContent() {
          calls.push("gemini");
          const err = new Error("429 Too Many Requests: rate limit reached");
          err.status = 429;
          throw err;
        },
      },
    }),
    fetchImpl: async (url, init) => {
      calls.push(url);
      const body = JSON.parse(init.body);
      assert.equal(body.messages.length, 4); // system + 2 history + prompt
      assert.equal(body.messages[1].content, "Remember alpha");
      return {
        ok: true,
        status: 200,
        async json() {
          return {
            choices: [{ message: { content: "Backup OpenAI response preserving context" } }],
          };
        },
      };
    },
  });

  const res = await router.executeChatWithFailover({
    prompt: "What was the code word?",
    history: [
      { role: "user", content: "Remember alpha" },
      { role: "model", content: "Saved." },
    ],
    systemInstruction: "You are MIRA AI",
  });

  assert.equal(res.providerId, "openai");
  assert.equal(res.failoverOccurred, true);
  assert.equal(res.text, "Backup OpenAI response preserving context");
  // Rate-limited Gemini was attempted once (no quota-bypass retries/rotation), then switched cleanly
  assert.deepEqual(calls, ["gemini", "https://api.openai.com/v1/chat/completions"]);

  const snapshot = router.getStatusSnapshot();
  const gemStatus = snapshot.providers.find((p) => p.id === "gemini");
  const oaiStatus = snapshot.providers.find((p) => p.id === "openai");
  assert.equal(gemStatus.status, "rate_limited");
  assert.equal(gemStatus.failoversOut, 1);
  assert.equal(oaiStatus.status, "healthy");
  assert.equal(oaiStatus.successes, 1);
  assert.ok(snapshot.recentErrors.length >= 2);
});

test("MultiProviderAiRouter retries transient 503 with exponential backoff up to limit, then fails over to Groq", async () => {
  const sleepDurations = [];
  const callLog = [];
  const router = new MultiProviderAiRouter({
    getSecret: (k) => (k === "GEMINI_API_KEY" ? "g-key" : k === "GROQ_API_KEY" ? "gr-key" : ""),
    maxRetriesPerProvider: 1,
    baseBackoffMs: 200,
    randomFn: () => 0,
    sleepImpl: async (ms) => {
      sleepDurations.push(ms);
    },
    geminiFactory: () => ({
      models: {
        async generateContent() {
          callLog.push("gemini");
          const err = new Error("503 Service Unavailable");
          err.status = 503;
          throw err;
        },
      },
    }),
    fetchImpl: async (url) => {
      callLog.push(url);
      return {
        ok: true,
        status: 200,
        async json() {
          return { choices: [{ message: { content: "Groq backup reply" } }] };
        },
      };
    },
  });

  const result = await router.executeChatWithFailover({
    prompt: "Hello",
    history: [],
    systemInstruction: "",
  });

  assert.equal(result.providerId, "groq");
  assert.deepEqual(sleepDurations, [200]);
  assert.deepEqual(callLog, ["gemini", "gemini", "https://api.groq.com/openai/v1/chat/completions"]);
});

test("Error classifier, backoff bounds, provider ordering, and secret redaction behave safely", () => {
  assert.equal(classifyProviderError({ status: 429, message: "rate limit" }).retryableSameProvider, false);
  assert.equal(classifyProviderError({ status: 503, message: "overloaded" }).retryableSameProvider, true);
  assert.equal(computeBackoffMs(0, 300, () => 0), 300);
  assert.equal(computeBackoffMs(2, 300, () => 0), 1200);
  assert.deepEqual(resolveProviderOrder("groq", "gemini,openai"), [
    "groq",
    "gemini",
    "openai",
    "anthropic",
    "openrouter",
  ]);
  const cleaned = sanitizeErrorMessage("Failed with key AIzaSy123456789012345678901 and Bearer eyJhbGciOi");
  assert.equal(cleaned.includes("AIzaSy"), false);
  assert.equal(cleaned.includes("eyJhbGciOi"), false);
});
