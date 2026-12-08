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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val TAG = "MiraAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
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
    "deadline exceeded"
)

data class AiTurnResult(
    val text: String,
    val toolsUsed: List<String>,
    val memorySuggestions: List<MemoryCandidate>
)

class MiraAiService(
    private val toolEngine: MiraToolEngine
) {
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
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemInstructionText) },
        tools = miraTools
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        systemInstructionText: String,
        block: suspend (GenerativeModel) -> T
    ): T {
        val primary = createModel(PRIMARY_MODEL, ThinkingLevel.LOW, systemInstructionText)
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        val fallback = createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstructionText)
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun generateChatTurn(
        userPrompt: String,
        historyMessages: List<ChatMessage>,
        attachment: PendingAttachment?,
        profile: UserProfile?,
        memories: List<UserMemory>,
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

        return runWithFallback(systemInstruction) { model ->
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
                        memoryConsentGranted = profile?.memoryConsentGranted ?: true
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

            AiTurnResult(
                text = accumulatedText.toString().trim(),
                toolsUsed = usedTools,
                memorySuggestions = suggestedMemories
            )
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
                    val json = JsonObject(
                        mapOf(
                            "status" to JsonPrimitive("declined_by_user_setting"),
                            "message" to JsonPrimitive("User has disabled memory saving in settings.")
                        )
                    )
                    Triple("Memory", json, null)
                } else if (memContent.isNotEmpty()) {
                    val candidate = MemoryCandidate(
                        content = memContent.take(500),
                        category = category
                    )
                    val json = JsonObject(
                        mapOf(
                            "status" to JsonPrimitive("awaiting_user_approval"),
                            "proposedMemory" to JsonPrimitive(memContent)
                        )
                    )
                    Triple("Memory", json, candidate)
                } else {
                    val json = JsonObject(
                        mapOf("status" to JsonPrimitive("ignored_empty"))
                    )
                    Triple("Memory", json, null)
                }
            }
            else -> {
                val json = JsonObject(
                    mapOf("error" to JsonPrimitive("Unknown tool: ${call.name}"))
                )
                Triple(call.name, json, null)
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
        // Keep recent 16 turns to preserve rich context while avoiding token bloat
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
