package com.example.ai

import android.util.Log
import com.example.ai.tools.LoadedAttachmentPayload
import com.example.ai.tools.MiraToolEngine
import com.example.data.model.AssistantLanguage
import com.example.data.model.AssistantTone
import com.example.data.model.ChatMessage
import com.example.data.model.MemoryCandidate
import com.example.data.model.PendingAttachment
import com.example.data.model.UserMemory
import com.example.data.model.UserProfile
import com.example.firebase.FirebaseSafeInit
import com.example.studio.BackendMediaConfig
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.auth.auth
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val TAG = "MiraAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val BASE_RETRY_BACKOFF_MS = 350L
private const val MAX_ERROR_LOG_ITEMS = 40

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|502|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
    "timed out",
    "timeout"
)

data class AiTurnResult(
    val text: String,
    val toolsUsed: List<String>,
    val memorySuggestions: List<MemoryCandidate>,
    val providerUsed: String = "Gemini AI Logic",
    val failoverOccurred: Boolean = false
)

private enum class FailureCategory {
    APP_CHECK_INVALID,
    RATE_LIMITED,
    QUOTA_EXHAUSTED,
    TRANSIENT,
    NON_TRANSIENT
}

class MiraAiService(
    private val toolEngine: MiraToolEngine,
    private val backendConfig: BackendMediaConfig? = null,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build(),
    private val appContext: android.content.Context? = null
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _providerStatuses = MutableStateFlow(initialStatuses())
    val providerStatuses: StateFlow<List<AiProviderStatus>> = _providerStatuses.asStateFlow()

    private val _errorLogs = MutableStateFlow<List<AiErrorLogEntry>>(emptyList())
    val errorLogs: StateFlow<List<AiErrorLogEntry>> = _errorLogs.asStateFlow()

    private val _activeProviderLabel = MutableStateFlow("Gemini Primary")
    val activeProviderLabel: StateFlow<String> = _activeProviderLabel.asStateFlow()

    private fun initialStatuses(): List<AiProviderStatus> {
        val hasBackend = backendConfig?.isConfigured() == true
        return listOf(
            AiProviderStatus(
                id = "gemini_ai_logic",
                displayName = "Gemini Primary (AI Logic)",
                modelName = PRIMARY_MODEL,
                state = AiProviderHealthState.HEALTHY
            ),
            AiProviderStatus(
                id = "gemini_flash_lite",
                displayName = "Gemini Backup (Flash Lite)",
                modelName = FALLBACK_MODEL,
                state = AiProviderHealthState.STANDBY
            ),
            AiProviderStatus(
                id = "cloud_backend_router",
                displayName = "Cloud Multi-Provider Router",
                modelName = "Gemini / OpenAI / Claude / Groq / OpenRouter",
                state = if (hasBackend) AiProviderHealthState.STANDBY else AiProviderHealthState.UNCONFIGURED,
                isBackendManaged = true
            )
        )
    }

    private val miraTools: List<Tool> by lazy {
        listOf(
            Tool.functionDeclarations(
                listOf(
                    FunctionDeclaration(
                        name = "web_search",
                        description = "Search the live web (Wikipedia and DuckDuckGo) for up-to-date facts, definitions, people, places, or news.",
                        parameters = mapOf(
                            "query" to Schema.string("Concise web search query")
                        )
                    ),
                    FunctionDeclaration(
                        name = "get_weather",
                        description = "Get live current weather conditions, temperature, humidity, wind speed, and daily high/low for any city or location.",
                        parameters = mapOf(
                            "location" to Schema.string("City or location name, e.g. 'Kolkata', 'New Delhi', 'Tokyo'")
                        )
                    ),
                    FunctionDeclaration(
                        name = "calculate_math",
                        description = "Evaluate a mathematical expression accurately (supports +, -, *, /, ^, %, parentheses, sqrt, sin, cos, tan, log, ln, abs, pi, e).",
                        parameters = mapOf(
                            "expression" to Schema.string("Math expression to evaluate, e.g. '(125 * 4.5) + sqrt(144)'")
                        )
                    ),
                    FunctionDeclaration(
                        name = "get_datetime_info",
                        description = "Get the current real-time date, time, day of week, and ISO timestamp for local or a specific IANA timezone.",
                        parameters = mapOf(
                            "timezone" to Schema.string("Optional IANA timezone ID like 'Asia/Kolkata', 'America/New_York', or 'UTC'")
                        ),
                        optionalParameters = listOf("timezone")
                    ),
                    FunctionDeclaration(
                        name = "suggest_memory",
                        description = "Propose saving an important user preference, language choice, goal, or personal fact to long-term memory for user approval. Only call when the user explicitly shares a lasting preference or asks Mira to remember something.",
                        parameters = mapOf(
                            "content" to Schema.string("Concise statement to remember, max 200 chars"),
                            "category" to Schema.enumeration(
                                values = listOf("preference", "fact", "language", "goal", "work"),
                                description = "Category of the memory"
                            )
                        )
                    )
                )
            )
        )
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String
    ): GenerativeModel {
        appContext?.let { FirebaseSafeInit.ensureInitialized(it) }
        check(FirebaseSafeInit.isDefaultAppInitialized()) {
            FirebaseSafeInit.initializationError ?: "Default FirebaseApp is not initialized."
        }
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(systemInstructionText) },
            tools = miraTools
        )
    }

    private fun classifyFailure(e: Throwable): FailureCategory {
        val msg = e.message.orEmpty().lowercase()
        if ("app check" in msg || "appcheck" in msg) {
            return FailureCategory.APP_CHECK_INVALID
        }
        if (e is QuotaExceededException || "quota" in msg || "resource_exhausted" in msg || "resource exhausted" in msg) {
            return FailureCategory.QUOTA_EXHAUSTED
        }
        if ("429" in msg || "rate limit" in msg || "too many requests" in msg) {
            return FailureCategory.RATE_LIMITED
        }
        if (e is RequestTimeoutException || e is TimeoutCancellationException) {
            return FailureCategory.TRANSIENT
        }
        if (e is ServerException) {
            if (NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return FailureCategory.NON_TRANSIENT
            }
            if (TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
            ) {
                return FailureCategory.TRANSIENT
            }
        }
        return if (TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
            TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        ) {
            FailureCategory.TRANSIENT
        } else {
            FailureCategory.NON_TRANSIENT
        }
    }

    private fun computeBackoffMs(attempt: Int): Long {
        val exp = (BASE_RETRY_BACKOFF_MS * 2.0.pow(attempt.coerceAtLeast(0))).toLong()
        val jitter = Random.nextLong(50L, 220L)
        return min(exp + jitter, 3_500L)
    }

    private fun recordProviderSuccess(providerId: String, latencyMs: Long, label: String) {
        val now = System.currentTimeMillis()
        _activeProviderLabel.value = label
        _providerStatuses.update { list ->
            list.map { item ->
                if (item.id == providerId) {
                    item.copy(
                        state = AiProviderHealthState.HEALTHY,
                        requestsCount = item.requestsCount + 1,
                        successCount = item.successCount + 1,
                        lastLatencyMs = latencyMs,
                        lastError = null,
                        lastUpdatedMs = now
                    )
                } else item
            }
        }
    }

    private fun recordProviderFailure(
        providerId: String,
        category: FailureCategory,
        latencyMs: Long,
        message: String,
        didFailover: Boolean
    ) {
        val now = System.currentTimeMillis()
        val cleanMsg = message.take(220)
        val nextState = when (category) {
            FailureCategory.RATE_LIMITED -> AiProviderHealthState.RATE_LIMITED
            FailureCategory.QUOTA_EXHAUSTED -> AiProviderHealthState.QUOTA_EXHAUSTED
            FailureCategory.APP_CHECK_INVALID, FailureCategory.NON_TRANSIENT -> AiProviderHealthState.DEGRADED
            FailureCategory.TRANSIENT -> AiProviderHealthState.DEGRADED
        }
        _providerStatuses.update { list ->
            list.map { item ->
                if (item.id == providerId) {
                    item.copy(
                        state = nextState,
                        requestsCount = item.requestsCount + 1,
                        failoverCount = item.failoverCount + if (didFailover) 1 else 0,
                        lastLatencyMs = latencyMs,
                        lastError = cleanMsg,
                        lastUpdatedMs = now
                    )
                } else item
            }
        }
        appendErrorLog(
            AiErrorLogEntry(
                timestampMs = now,
                providerId = providerId,
                errorCode = category.name,
                message = cleanMsg
            )
        )
    }

    private fun appendErrorLog(entry: AiErrorLogEntry) {
        _errorLogs.update { current ->
            (listOf(entry) + current).take(MAX_ERROR_LOG_ITEMS)
        }
    }

    suspend fun generateChatTurn(
        userPrompt: String,
        historyMessages: List<ChatMessage>,
        attachment: PendingAttachment?,
        profile: UserProfile?,
        memories: List<UserMemory>,
        failoverSettings: AiFailoverSettings = AiFailoverSettings(),
        onStreamingText: (String) -> Unit,
        onToolStatus: (String?) -> Unit
    ): AiTurnResult {
        val systemInstruction = buildSystemInstruction(profile, memories)
        val chatHistory = buildHistoryContent(historyMessages)
        val loadedAttachment = attachment?.let {
            toolEngine.loadAttachment(
                uriString = it.uriString,
                displayName = it.displayName,
                mimeType = it.mimeType,
                isImage = it.isImage
            )
        }
        val userTurnContent = buildUserTurnContent(userPrompt, loadedAttachment)

        val attemptOrder = buildExecutionPlan(
            preferredPrimary = failoverSettings.preferredPrimaryProvider,
            autoFailover = failoverSettings.autoFailoverEnabled,
            useCloudBackend = failoverSettings.useCloudBackendFailover &&
                backendConfig?.isConfigured() == true &&
                loadedAttachment == null
        )

        val maxRetries = failoverSettings.maxRetriesPerProvider.coerceIn(0, 2)
        val timeoutMs = failoverSettings.requestTimeoutMs.toLong().coerceIn(10_000L, 45_000L)
        var lastException: Exception? = null
        var firstFailedProvider: String? = null
        var appCheckRejected = false

        for ((idx, providerId) in attemptOrder.withIndex()) {
            if (appCheckRejected && providerId != "cloud_backend_router") {
                continue
            }
            if (providerId == "cloud_backend_router" && appCheckRejected && FirebaseSafeInit.safeAuth()?.currentUser == null) {
                continue
            }
            val hasNextProvider = idx < attemptOrder.lastIndex
            if (providerId == "cloud_backend_router") {
                val startedAt = System.currentTimeMillis()
                try {
                    onToolStatus("Routing via Cloud Multi-Provider Failover...")
                    val backendRes = callCloudBackendFailover(
                        prompt = userPrompt,
                        historyMessages = historyMessages,
                        systemInstruction = systemInstruction,
                        skipInvalidAppCheckHeader = appCheckRejected || firstFailedProvider != null
                    )
                    onToolStatus(null)
                    if (backendRes.text.isNotBlank()) {
                        onStreamingText(backendRes.text)
                    }
                    val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    recordProviderSuccess("cloud_backend_router", latency, backendRes.providerUsed)
                    if (firstFailedProvider != null) {
                        appendErrorLog(
                            AiErrorLogEntry(
                                timestampMs = System.currentTimeMillis(),
                                providerId = firstFailedProvider,
                                errorCode = "FAILOVER_RECOVERED",
                                message = "Recovered automatically using ${backendRes.providerUsed}.",
                                recoveredByProviderId = "cloud_backend_router"
                            )
                        )
                    }
                    return backendRes.copy(failoverOccurred = firstFailedProvider != null || backendRes.failoverOccurred)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onToolStatus(null)
                    val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    val category = classifyFailure(e)
                    recordProviderFailure(providerId, category, latency, e.message ?: "Cloud failover error", hasNextProvider)
                    if (firstFailedProvider == null) firstFailedProvider = providerId
                    if (!appCheckRejected) {
                        lastException = e
                    }
                    continue
                }
            }

            val (modelName, thinkingLevel, label) = when (providerId) {
                "gemini_flash_lite" -> Triple(FALLBACK_MODEL, ThinkingLevel.MINIMAL, "Gemini Flash Lite")
                else -> Triple(PRIMARY_MODEL, ThinkingLevel.LOW, "Gemini Primary")
            }

            var retryAttempt = 0
            while (retryAttempt <= maxRetries) {
                val startedAt = System.currentTimeMillis()
                try {
                    val result = withTimeout(timeoutMs) {
                        executeFirebaseModelTurn(
                            model = createModel(modelName, thinkingLevel, systemInstruction),
                            chatHistory = chatHistory,
                            userTurnContent = userTurnContent,
                            memoryConsentGranted = profile?.memoryConsentGranted ?: true,
                            onStreamingText = onStreamingText,
                            onToolStatus = onToolStatus
                        )
                    }
                    val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    recordProviderSuccess(providerId, latency, label)
                    if (firstFailedProvider != null) {
                        appendErrorLog(
                            AiErrorLogEntry(
                                timestampMs = System.currentTimeMillis(),
                                providerId = firstFailedProvider,
                                errorCode = "FAILOVER_RECOVERED",
                                message = "Recovered automatically using $label.",
                                recoveredByProviderId = providerId
                            )
                        )
                    }
                    return result.copy(
                        providerUsed = label,
                        failoverOccurred = firstFailedProvider != null
                    )
                } catch (e: CancellationException) {
                    if (e !is TimeoutCancellationException) throw e
                    currentCoroutineContext().ensureActive()
                    val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    recordProviderFailure(
                        providerId,
                        FailureCategory.TRANSIENT,
                        latency,
                        "Request timed out after ${timeoutMs}ms",
                        didFailover = hasNextProvider && retryAttempt >= maxRetries
                    )
                    if (firstFailedProvider == null) firstFailedProvider = providerId
                    lastException = e
                    if (retryAttempt < maxRetries) {
                        onToolStatus("Timeout — retrying $label...")
                        delay(computeBackoffMs(retryAttempt))
                        retryAttempt++
                        continue
                    }
                    break
                } catch (e: Exception) {
                    val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                    val category = classifyFailure(e)
                    recordProviderFailure(
                        providerId,
                        category,
                        latency,
                        e.localizedMessage ?: e.javaClass.simpleName,
                        didFailover = hasNextProvider && category != FailureCategory.APP_CHECK_INVALID
                    )
                    if (firstFailedProvider == null) firstFailedProvider = providerId
                    lastException = e

                    if (category == FailureCategory.APP_CHECK_INVALID) {
                        appCheckRejected = true
                        break
                    }
                    if (category == FailureCategory.RATE_LIMITED || category == FailureCategory.QUOTA_EXHAUSTED) {
                        // Never retry same provider on 429/quota exhaustion; switch to next independent provider immediately.
                        break
                    }
                    if (category == FailureCategory.TRANSIENT && retryAttempt < maxRetries) {
                        onToolStatus("Temporary issue — retrying $label...")
                        delay(computeBackoffMs(retryAttempt))
                        retryAttempt++
                        continue
                    }
                    if (category == FailureCategory.NON_TRANSIENT) {
                        break
                    }
                    break
                } finally {
                    onToolStatus(null)
                }
            }
        }

        val err = lastException ?: IllegalStateException("No AI provider succeeded.")
        if (appCheckRejected || classifyFailure(err) == FailureCategory.APP_CHECK_INVALID) {
            throw IllegalStateException(
                "Firebase App Check token is invalid for this build. " +
                    "Open More -> Privacy & Security to copy this device's debug token and register it in Firebase Console -> App Check, " +
                    "or sign in with Google + deploy Cloud Functions (miraMediaApi)."
            )
        }
        throw err
    }

    private fun buildExecutionPlan(
        preferredPrimary: String,
        autoFailover: Boolean,
        useCloudBackend: Boolean
    ): List<String> {
        val base = mutableListOf("gemini_ai_logic", "gemini_flash_lite")
        if (useCloudBackend) {
            base.add("cloud_backend_router")
        }
        val ordered = if (preferredPrimary in base) {
            listOf(preferredPrimary) + base.filter { it != preferredPrimary }
        } else {
            base
        }
        return if (autoFailover) ordered else ordered.take(1)
    }

    private suspend fun executeFirebaseModelTurn(
        model: GenerativeModel,
        chatHistory: List<Content>,
        userTurnContent: Content,
        memoryConsentGranted: Boolean,
        onStreamingText: (String) -> Unit,
        onToolStatus: (String?) -> Unit
    ): AiTurnResult {
        val chat = model.startChat(history = chatHistory)
        val accumulatedText = StringBuilder()
        val usedTools = mutableListOf<String>()
        val suggestedMemories = mutableListOf<MemoryCandidate>()

        var pendingInput: Content = userTurnContent
        var round = 0

        while (round < 4) {
            round++
            val roundFunctionCalls = mutableListOf<FunctionCallPart>()

            chat.sendMessageStream(pendingInput).collect { chunk ->
                val calls = chunk.functionCalls
                if (calls.isNotEmpty()) {
                    roundFunctionCalls.addAll(calls)
                }
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulatedText.append(delta)
                    onStreamingText(accumulatedText.toString())
                }
            }

            if (roundFunctionCalls.isEmpty()) {
                break
            }

            val responseParts = mutableListOf<FunctionResponsePart>()
            for (call in roundFunctionCalls) {
                onToolStatus(friendlyToolLabel(call.name))
                val (toolDisplayName, responseJsonObj, candidate) = executeToolCall(
                    call = call,
                    memoryConsentGranted = memoryConsentGranted
                )
                if (toolDisplayName !in usedTools) {
                    usedTools.add(toolDisplayName)
                }
                if (candidate != null) {
                    suggestedMemories.add(candidate)
                }
                responseParts.add(FunctionResponsePart(call.name, responseJsonObj))
            }
            onToolStatus(null)

            pendingInput = content("user") {
                for (part in responseParts) {
                    part(part)
                }
            }
        }

        return AiTurnResult(
            text = accumulatedText.toString().trim(),
            toolsUsed = usedTools,
            memorySuggestions = suggestedMemories
        )
    }

    private suspend fun callCloudBackendFailover(
        prompt: String,
        historyMessages: List<ChatMessage>,
        systemInstruction: String,
        skipInvalidAppCheckHeader: Boolean
    ): AiTurnResult {
        val cfg = backendConfig ?: throw IllegalStateException("Cloud backend is not configured.")
        val authHeaders = cfg.fetchAuthHeaders().toMutableMap()
        if (skipInvalidAppCheckHeader && FirebaseSafeInit.safeAuth()?.currentUser != null && authHeaders.containsKey("Authorization")) {
            authHeaders.remove("X-Firebase-AppCheck")
        }
        if (authHeaders.isEmpty()) {
            throw IllegalStateException("Sign in with Google or enable App Check to use Cloud Multi-Provider Failover.")
        }

        val payload = buildJsonObject {
            put("prompt", prompt)
            put("systemInstruction", systemInstruction)
            put("history", buildJsonArray {
                historyMessages.takeLast(16).forEach { msg ->
                    add(buildJsonObject {
                        put("role", if (msg.role == "model") "model" else "user")
                        put("content", msg.content)
                    })
                }
            })
        }

        return withContext(Dispatchers.IO) {
            val builder = Request.Builder()
                .url("${cfg.baseUrl}/v1/ai/chat")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            authHeaders.forEach { (k, v) -> builder.header(k, v) }

            httpClient.newCall(builder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code == 404) {
                    throw IllegalStateException("Cloud Backend miraMediaApi is not deployed yet (HTTP 404). See BACKEND_SETUP.md to deploy.")
                }
                if (!resp.isSuccessful) {
                    val serverErr = runCatching {
                        json.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                    }.getOrNull()
                    throw IllegalStateException(serverErr ?: "Cloud AI failover HTTP ${resp.code}")
                }

                val obj = json.parseToJsonElement(raw).jsonObject
                val text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                val providerName = obj["providerDisplayName"]?.jsonPrimitive?.contentOrNull ?: "Cloud Backend"
                val modelName = obj["model"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val failoverOccurred = obj["failoverOccurred"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false

                AiTurnResult(
                    text = text,
                    toolsUsed = listOf("Cloud Failover: $providerName"),
                    memorySuggestions = emptyList(),
                    providerUsed = if (modelName.isNotBlank()) "$providerName ($modelName)" else providerName,
                    failoverOccurred = failoverOccurred
                )
            }
        }
    }

    suspend fun refreshBackendProviderStatus(): String? {
        val cfg = backendConfig ?: return "BackendMediaConfig unavailable"
        if (!cfg.isConfigured()) return "Firebase project_id is not configured"
        val authHeaders = cfg.fetchAuthHeaders()
        if (authHeaders.isEmpty()) return "Sign in with Google to query live backend provider status."

        return withContext(Dispatchers.IO) {
            runCatching {
                val builder = Request.Builder().url("${cfg.baseUrl}/v1/ai/providers/status").get()
                authHeaders.forEach { (k, v) -> builder.header(k, v) }
                httpClient.newCall(builder.build()).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.code == 404) {
                        return@use "Cloud Backend not deployed yet (HTTP 404). Local AI Logic providers remain active."
                    }
                    if (!resp.isSuccessful) {
                        return@use "Backend status HTTP ${resp.code}"
                    }
                    val obj = json.parseToJsonElement(raw).jsonObject
                    val backendProviders: JsonArray = obj["providers"]?.jsonArray ?: JsonArray(emptyList())
                    val mapped = backendProviders.mapNotNull { elem ->
                        val p = elem.jsonObject
                        val id = p["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                        val statusStr = p["status"]?.jsonPrimitive?.contentOrNull ?: "unconfigured"
                        AiProviderStatus(
                            id = "backend_$id",
                            displayName = "${p["displayName"]?.jsonPrimitive?.contentOrNull ?: id} (Backend)",
                            modelName = p["model"]?.jsonPrimitive?.contentOrNull ?: "",
                            state = when (statusStr) {
                                "healthy" -> AiProviderHealthState.HEALTHY
                                "rate_limited" -> AiProviderHealthState.RATE_LIMITED
                                "quota_exhausted" -> AiProviderHealthState.QUOTA_EXHAUSTED
                                "degraded" -> AiProviderHealthState.DEGRADED
                                else -> AiProviderHealthState.UNCONFIGURED
                            },
                            isBackendManaged = true,
                            requestsCount = p["requests"]?.jsonPrimitive?.intOrNull ?: 0,
                            successCount = p["successes"]?.jsonPrimitive?.intOrNull ?: 0,
                            failoverCount = p["failoversOut"]?.jsonPrimitive?.intOrNull ?: 0,
                            lastLatencyMs = p["lastLatencyMs"]?.jsonPrimitive?.longOrNull,
                            lastError = p["lastError"]?.jsonPrimitive?.contentOrNull,
                            lastUpdatedMs = p["lastUpdatedMs"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()
                        )
                    }
                    _providerStatuses.update { current ->
                        val localOnly = current.filterNot { it.id.startsWith("backend_") }
                        localOnly + mapped
                    }
                    null
                }
            }.getOrElse { err ->
                err.localizedMessage ?: "Unable to fetch backend provider status."
            }
        }
    }

    private suspend fun executeToolCall(
        call: FunctionCallPart,
        memoryConsentGranted: Boolean
    ): Triple<String, JsonObject, MemoryCandidate?> {
        return when (call.name) {
            "web_search" -> {
                val query = call.args["query"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val res = toolEngine.searchWeb(query)
                Triple("Web Search", parseToJsonObject(res.summaryJson), null)
            }
            "get_weather" -> {
                val location = call.args["location"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val res = toolEngine.getWeather(location)
                Triple("Weather", parseToJsonObject(res.summaryJson), null)
            }
            "calculate_math" -> {
                val expr = call.args["expression"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val res = toolEngine.calculateMath(expr)
                Triple("Calculator", parseToJsonObject(res.summaryJson), null)
            }
            "get_datetime_info" -> {
                val tz = call.args["timezone"]?.jsonPrimitive?.contentOrNull
                val res = toolEngine.getDateTimeInfo(tz)
                Triple("Date & Time", parseToJsonObject(res.summaryJson), null)
            }
            "suggest_memory" -> {
                val memContent = call.args["content"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
                val category = call.args["category"]?.jsonPrimitive?.contentOrNull ?: "preference"
                if (!memoryConsentGranted) {
                    val jsonObj = JsonObject(
                        mapOf(
                            "status" to JsonPrimitive("declined_by_user_setting"),
                            "message" to JsonPrimitive("User has disabled memory saving in settings.")
                        )
                    )
                    Triple("Memory", jsonObj, null)
                } else if (memContent.isNotEmpty()) {
                    val candidate = MemoryCandidate(
                        content = memContent.take(500),
                        category = category
                    )
                    val jsonObj = JsonObject(
                        mapOf(
                            "status" to JsonPrimitive("awaiting_user_approval"),
                            "proposedMemory" to JsonPrimitive(memContent)
                        )
                    )
                    Triple("Memory", jsonObj, candidate)
                } else {
                    val jsonObj = JsonObject(
                        mapOf("status" to JsonPrimitive("ignored_empty"))
                    )
                    Triple("Memory", jsonObj, null)
                }
            }
            else -> {
                val jsonObj = JsonObject(
                    mapOf("error" to JsonPrimitive("Unknown tool: ${call.name}"))
                )
                Triple(call.name, jsonObj, null)
            }
        }
    }

    private fun parseToJsonObject(rawJson: String): JsonObject {
        return runCatching {
            Json.parseToJsonElement(rawJson).jsonObject
        }.getOrElse {
            JsonObject(mapOf("raw" to JsonPrimitive(rawJson)))
        }
    }

    private fun buildUserTurnContent(
        prompt: String,
        attachment: LoadedAttachmentPayload?
    ): Content = content("user") {
        when (attachment) {
            is LoadedAttachmentPayload.ImagePayload -> {
                image(attachment.bitmap)
                text(prompt.ifBlank { "Analyze this image in detail." })
            }
            is LoadedAttachmentPayload.BinaryDocumentPayload -> {
                inlineData(attachment.bytes, attachment.mimeType)
                text(
                    buildString {
                        append("Attached document: ${attachment.displayName}\n\n")
                        append(prompt.ifBlank { "Please analyze and summarize this document clearly." })
                    }
                )
            }
            is LoadedAttachmentPayload.TextDocumentPayload -> {
                text(
                    buildString {
                        append("Attached file (${attachment.displayName}):\n```\n")
                        append(attachment.textContent)
                        append("\n```\n\n")
                        append(prompt.ifBlank { "Please analyze, summarize, or explain this file." })
                    }
                )
            }
            null -> {
                text(prompt)
            }
        }
    }

    private fun buildHistoryContent(messages: List<ChatMessage>): List<Content> {
        return messages.takeLast(16).map { msg ->
            val role = if (msg.role == "model") "model" else "user"
            content(role) {
                text(msg.content)
            }
        }
    }

    private fun buildSystemInstruction(
        profile: UserProfile?,
        memories: List<UserMemory>
    ): String {
        val userName = profile?.displayName?.takeIf { it.isNotBlank() } ?: "Explorer"
        val language = AssistantLanguage.fromCode(profile?.preferredLanguage ?: "auto")
        val tone = AssistantTone.fromCode(profile?.assistantTone ?: "balanced")

        return buildString {
            appendLine("You are MIRA AI, an intelligent, warm, professional, and highly capable personal AI assistant.")
            appendLine("Current user's name: $userName.")
            appendLine(
                when (language) {
                    AssistantLanguage.AUTO ->
                        "Multilingual capability: Fluently understand and respond in the user's language (English, Hindi, Bengali, Hinglish, Spanish, French, etc.). Match Hinglish naturally when the user writes in Hinglish."
                    AssistantLanguage.HINGLISH ->
                        "Language preference: Respond in natural Hinglish (conversational Hindi written in Latin script mixed smoothly with English), unless the user asks for another language."
                    else ->
                        "Preferred language: ${language.displayName}. Respond in ${language.displayName} unless the user explicitly asks to translate or switch languages."
                }
            )
            appendLine(
                when (tone) {
                    AssistantTone.CONCISE -> "Style: Keep answers crisp, structured, and concise."
                    AssistantTone.DETAILED -> "Style: Provide thorough, step-by-step explanations with helpful examples."
                    AssistantTone.CREATIVE -> "Style: Be expressive, imaginative, and engaging while remaining accurate."
                    AssistantTone.BALANCED -> "Style: Give accurate, concise, well-formatted Markdown answers with clean code blocks when writing code."
                }
            )
            appendLine("Tool usage: Only call tools (web_search, get_weather, calculate_math, get_datetime_info, suggest_memory) when actually needed. Never fabricate live weather or web facts.")
            if (profile?.memoryConsentGranted != false) {
                appendLine("Memory rule: If the user shares a lasting preference, personal goal, language preference, or asks you to remember something, call suggest_memory so they can approve saving it.")
            } else {
                appendLine("Memory rule: The user disabled saving new memories. Do not call suggest_memory.")
            }
            if (memories.isNotEmpty()) {
                appendLine("\nSaved user memories (use as subtle personal context):")
                memories.take(15).forEach { mem ->
                    appendLine("- [${mem.category}] ${mem.content}")
                }
            }
        }
    }

    private fun friendlyToolLabel(toolName: String): String = when (toolName) {
        "web_search" -> "Searching the web..."
        "get_weather" -> "Fetching live weather..."
        "calculate_math" -> "Computing math..."
        "get_datetime_info" -> "Checking date & time..."
        "suggest_memory" -> "Preparing memory card..."
        else -> "Running $toolName..."
    }
}
