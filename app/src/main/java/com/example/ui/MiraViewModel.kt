package com.example.ui

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiErrorLogEntry
import com.example.ai.AiFailoverSettings
import com.example.ai.AiProviderStatus
import com.example.ai.MiraAiService
import com.example.ai.VoiceSettingsPrefs
import com.example.ai.tools.MiraToolEngine
import com.example.data.model.AssistantLanguage
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.MemoryCandidate
import com.example.data.model.PendingAttachment
import com.example.data.model.ThemeMode
import com.example.data.model.UiState
import com.example.data.model.UserMemory
import com.example.data.model.UserProfile
import com.example.data.network.NetworkConnectivityMonitor
import com.example.data.preferences.LocalPreferencesDataStore
import com.example.data.preferences.QuotaCheckResult
import com.example.data.preferences.SparkQuotaState
import com.example.data.preferences.SparkQuotaTracker
import com.example.data.repository.MiraFirestoreRepository
import com.example.data.storage.OptionalStorageSync
import com.example.data.storage.StorageUploadStatus
import com.example.export.ConversationExporter
import com.example.voice.VoiceAssistantManager
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "MiraViewModel"
private const val STOP_TIMEOUT_MS = 5_000L

object GuestSessionBuffer {
    private var pendingTitle: String? = null
    private var pendingMessages: List<ChatMessage> = emptyList()
    private var pendingMemory: MemoryCandidate? = null

    @Synchronized
    fun saveChat(title: String?, messages: List<ChatMessage>) {
        pendingTitle = title
        pendingMessages = messages.toList()
    }

    @Synchronized
    fun consumeChat(): Pair<String?, List<ChatMessage>>? {
        if (pendingMessages.isEmpty()) return null
        val snapshot = pendingTitle to pendingMessages.toList()
        pendingTitle = null
        pendingMessages = emptyList()
        return snapshot
    }

    @Synchronized
    fun savePendingMemory(candidate: MemoryCandidate) {
        pendingMemory = candidate
    }

    @Synchronized
    fun consumePendingMemory(): MemoryCandidate? {
        val item = pendingMemory
        pendingMemory = null
        return item
    }

    @Synchronized
    fun clearAll() {
        pendingTitle = null
        pendingMessages = emptyList()
        pendingMemory = null
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MiraViewModel(
    private val repository: MiraFirestoreRepository,
    private val aiService: MiraAiService,
    private val toolEngine: MiraToolEngine,
    private val voiceManager: VoiceAssistantManager,
    private val localPrefs: LocalPreferencesDataStore,
    private val storageSync: OptionalStorageSync,
    private val quotaTracker: SparkQuotaTracker,
    private val networkMonitor: NetworkConnectivityMonitor,
    private val currentUserId: String?,
    private val initialDisplayName: String
) : ViewModel() {

    val isAuthenticated: Boolean get() = !currentUserId.isNullOrBlank()

    private val _guestProfile = MutableStateFlow(
        UserProfile(
            displayName = initialDisplayName,
            preferredLanguage = "auto",
            voiceEnabled = false,
            memoryConsentGranted = true,
            assistantTone = "balanced"
        )
    )

    private val _guestMessages = MutableStateFlow<List<ChatMessage>>(emptyList())

    val userProfile: StateFlow<UserProfile?> = if (currentUserId != null) {
        repository.observeUserProfile(currentUserId)
            .catch { error ->
                unwrapFirestoreCancellationOrThrow(error)
                Log.w(TAG, "Error observing profile", error)
                emit(null)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = null
            )
    } else {
        _guestProfile.asStateFlow()
    }

    val conversations: StateFlow<UiState<List<Conversation>>> = if (currentUserId != null) {
        repository.observeConversations(currentUserId)
            .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreCancellationOrThrow(error)
                Log.w(TAG, "Error observing conversations", root)
                emit(UiState.Error(root.message ?: "Failed to load conversations"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )
    } else {
        MutableStateFlow<UiState<List<Conversation>>>(UiState.Success(emptyList())).asStateFlow()
    }

    val memories: StateFlow<UiState<List<UserMemory>>> = if (currentUserId != null) {
        repository.observeMemories(currentUserId)
            .map<List<UserMemory>, UiState<List<UserMemory>>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreCancellationOrThrow(error)
                Log.w(TAG, "Error observing memories", root)
                emit(UiState.Error(root.message ?: "Failed to load memories"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )
    } else {
        MutableStateFlow<UiState<List<UserMemory>>>(UiState.Success(emptyList())).asStateFlow()
    }

    val themeMode: StateFlow<ThemeMode> = localPrefs.themeModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ThemeMode.DARK
        )

    val aiFailoverSettings: StateFlow<AiFailoverSettings> = localPrefs.aiFailoverSettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = AiFailoverSettings()
        )

    val voiceSettings: StateFlow<VoiceSettingsPrefs> = localPrefs.voiceSettingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = VoiceSettingsPrefs()
        )

    val aiProviderStatuses: StateFlow<List<AiProviderStatus>> = aiService.providerStatuses
    val aiErrorLogs: StateFlow<List<AiErrorLogEntry>> = aiService.errorLogs
    val activeProviderLabel: StateFlow<String> = aiService.activeProviderLabel

    private var lastAttemptedPrompt: String? = null

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    val messages: StateFlow<UiState<List<ChatMessage>>> = if (currentUserId != null) {
        _activeConversationId
            .flatMapLatest { convId ->
                if (convId.isNullOrBlank()) {
                    flowOf(UiState.Success(emptyList()))
                } else {
                    repository.observeMessages(currentUserId, convId)
                        .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                        .catch { error ->
                            val root = unwrapFirestoreCancellationOrThrow(error)
                            Log.w(TAG, "Error observing messages", root)
                            emit(UiState.Error(root.message ?: "Failed to load messages"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Success(emptyList())
            )
    } else {
        _guestMessages
            .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Success(emptyList())
            )
    }

    private val _composerText = MutableStateFlow("")
    val composerText: StateFlow<String> = _composerText.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<PendingAttachment?>(null)
    val pendingAttachment: StateFlow<PendingAttachment?> = _pendingAttachment.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _streamingText = MutableStateFlow<String?>(null)
    val streamingText: StateFlow<String?> = _streamingText.asStateFlow()

    private val _activeToolStatus = MutableStateFlow<String?>(null)
    val activeToolStatus: StateFlow<String?> = _activeToolStatus.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    private val _memorySuggestions = MutableStateFlow<List<MemoryCandidate>>(emptyList())
    val memorySuggestions: StateFlow<List<MemoryCandidate>> = _memorySuggestions.asStateFlow()

    private val _isVoiceModeOpen = MutableStateFlow(false)
    val isVoiceModeOpen: StateFlow<Boolean> = _isVoiceModeOpen.asStateFlow()

    private val _signInPromptReason = MutableStateFlow<String?>(null)
    val signInPromptReason: StateFlow<String?> = _signInPromptReason.asStateFlow()

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline

    val quotaState: StateFlow<SparkQuotaState> = quotaTracker.quotaState
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = SparkQuotaState()
        )

    private val _storageStatusNote = MutableStateFlow<String?>(null)
    val storageStatusNote: StateFlow<String?> = _storageStatusNote.asStateFlow()

    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val partialTranscript: StateFlow<String> = voiceManager.partialTranscript
    val voiceLevel: StateFlow<Float> = voiceManager.voiceLevel
    val voiceError: StateFlow<String?> = voiceManager.voiceError
    val isSpeechAvailable: Boolean get() = voiceManager.isSpeechRecognitionAvailable

    private var activeGenerationJob: Job? = null

    init {
        if (currentUserId != null) {
            viewModelScope.launch {
                val profileResult = repository.ensureUserProfile(currentUserId, initialDisplayName)
                if (profileResult.isFailure) {
                    val errMsg = profileResult.exceptionOrNull()?.localizedMessage
                        ?: "Could not sync user profile to Firestore."
                    Log.e(TAG, "ensureUserProfile failed for uid=$currentUserId: $errMsg", profileResult.exceptionOrNull())
                    _statusToast.value = "Signed in, but profile sync failed: $errMsg"
                }
                val guestChat = GuestSessionBuffer.consumeChat()
                if (guestChat != null) {
                    val (guestTitle, guestMsgs) = guestChat
                    val title = guestTitle ?: deriveConversationTitle(
                        guestMsgs.firstOrNull()?.content.orEmpty(),
                        null
                    )
                    val preview = guestMsgs.lastOrNull()?.content?.replace("\n", " ")?.take(200).orEmpty()
                    val created = repository.createConversation(
                        userId = currentUserId,
                        title = title,
                        lastMessagePreview = preview,
                        languageHint = "auto"
                    )
                    if (created.isSuccess) {
                        val convId = created.getOrThrow()
                        guestMsgs.forEach { msg ->
                            repository.addMessage(
                                userId = currentUserId,
                                conversationId = convId,
                                role = msg.role,
                                content = msg.content,
                                attachmentType = msg.attachmentType,
                                attachmentName = msg.attachmentName,
                                toolsUsed = msg.toolsUsed
                            )
                        }
                        repository.updateConversationMeta(
                            userId = currentUserId,
                            conversationId = convId,
                            title = title,
                            lastMessagePreview = preview,
                            languageHint = "auto",
                            messageCount = guestMsgs.size.toLong()
                        )
                        _activeConversationId.value = convId
                        _statusToast.value = "Chat history saved to your Google account"
                    } else {
                        Log.w(TAG, "Guest chat migration failed", created.exceptionOrNull())
                    }
                } else if (profileResult.isSuccess) {
                    val safeName = initialDisplayName.takeIf { it.isNotBlank() } ?: "Google account"
                    _statusToast.value = "Signed in as $safeName"
                }
                val pendingMem = GuestSessionBuffer.consumePendingMemory()
                if (pendingMem != null) {
                    val res = repository.addMemory(
                        userId = currentUserId,
                        content = pendingMem.content,
                        category = pendingMem.category,
                        source = "user_approved"
                    )
                    if (res.isSuccess) {
                        _statusToast.value = "Memory saved to your Google account"
                    }
                }
            }
        }
    }

    fun requestSignInPrompt(reason: String) {
        if (!isAuthenticated) {
            _signInPromptReason.value = reason
        }
    }

    fun dismissSignInPrompt() {
        _signInPromptReason.value = null
    }

    fun clearGuestSessionOnSignOut() {
        GuestSessionBuffer.clearAll()
    }

    fun updateComposerText(text: String) {
        _composerText.value = text
    }

    fun startNewChat() {
        stopGeneration()
        _activeConversationId.value = null
        _guestMessages.value = emptyList()
        GuestSessionBuffer.clearAll()
        _chatError.value = null
        _streamingText.value = null
        _activeToolStatus.value = null
        _memorySuggestions.value = emptyList()
    }

    fun selectConversation(conversationId: String) {
        if (_activeConversationId.value == conversationId) return
        stopGeneration()
        _activeConversationId.value = conversationId
        _chatError.value = null
        _streamingText.value = null
        _activeToolStatus.value = null
        _memorySuggestions.value = emptyList()
    }

    fun deleteConversation(conversationId: String) {
        val uid = currentUserId ?: return
        viewModelScope.launch {
            if (_activeConversationId.value == conversationId) {
                startNewChat()
            }
            val result = repository.deleteConversation(uid, conversationId)
            if (result.isFailure) {
                _statusToast.value = result.exceptionOrNull()?.localizedMessage ?: "Failed to delete chat"
            }
        }
    }

    fun attachImage(uri: Uri) {
        val (name, size) = toolEngine.resolveFileMetadata(uri, "Image attachment")
        if (size > 19L * 1024L * 1024L) {
            _statusToast.value = "Image exceeds 19 MB limit."
            return
        }
        _pendingAttachment.value = PendingAttachment(
            uriString = uri.toString(),
            displayName = name,
            mimeType = "image/*",
            isImage = true,
            byteSize = size
        )
    }

    fun attachDocument(uri: Uri, mimeType: String?) {
        val (name, size) = toolEngine.resolveFileMetadata(uri, "Document")
        if (size > 18L * 1024L * 1024L) {
            _statusToast.value = "Document exceeds 18 MB limit."
            return
        }
        _pendingAttachment.value = PendingAttachment(
            uriString = uri.toString(),
            displayName = name,
            mimeType = mimeType ?: "application/pdf",
            isImage = false,
            byteSize = size
        )
    }

    fun clearAttachment() {
        _pendingAttachment.value = null
    }

    fun sendMessage(overrideText: String? = null, fromVoice: Boolean = false) {
        sendMessageInternal(
            overrideText = overrideText,
            fromVoice = fromVoice,
            reuseTrailingUserMessage = false
        )
    }

    private fun sendMessageInternal(
        overrideText: String? = null,
        fromVoice: Boolean = false,
        reuseTrailingUserMessage: Boolean = false
    ) {
        if (_isGenerating.value || activeGenerationJob?.isActive == true) return
        val rawPrompt = (overrideText ?: _composerText.value).trim()
        val attachment = _pendingAttachment.value
        if (rawPrompt.isEmpty() && attachment == null) return

        val promptToSend = rawPrompt.ifEmpty {
            if (attachment?.isImage == true) "Analyze this image." else "Summarize and explain this document."
        }
        lastAttemptedPrompt = promptToSend

        val rawHistorySnapshot = (messages.value as? UiState.Success)?.data.orEmpty()
        val lastTrailingUserMatch = reuseTrailingUserMessage &&
            attachment == null &&
            rawHistorySnapshot.lastOrNull()?.let { it.role == "user" && it.content == promptToSend } == true
        val historySnapshot = if (lastTrailingUserMatch) rawHistorySnapshot.dropLast(1) else rawHistorySnapshot
        val profileSnapshot = userProfile.value
        val memorySnapshot = (memories.value as? UiState.Success)?.data.orEmpty()
        val failoverSnapshot = aiFailoverSettings.value

        activeGenerationJob = viewModelScope.launch {
            val online = isOnline.value
            val quotaCheck = quotaTracker.checkCanMakeAiRequest()

            if (online && quotaCheck is QuotaCheckResult.CooldownActive) {
                _statusToast.value = "Please wait ${quotaCheck.waitSeconds}s before next request (Spark free-tier rate guard)."
                return@launch
            }

            val offlineToolReply = if (!online || quotaCheck is QuotaCheckResult.DailyLimitReached) {
                if (attachment == null) toolEngine.tryLocalOfflineToolReply(promptToSend) else null
            } else null

            if (!online && offlineToolReply == null) {
                _chatError.value = "You are offline. Gemini AI chat, web search, weather, and document/image analysis require internet access. Offline tools available: Calculator (e.g. '24*7'), Date/Time, Read-Aloud, and TXT/PDF Export."
                return@launch
            }

            if (quotaCheck is QuotaCheckResult.DailyLimitReached && offlineToolReply == null) {
                _chatError.value = "${quotaCheck.reason} Paid billing is never enabled automatically. Offline Calculator, Date/Time, and TXT/PDF Export remain available."
                return@launch
            }

            if (overrideText == null) {
                _composerText.value = ""
            }
            _pendingAttachment.value = null
            _chatError.value = null
            _storageStatusNote.value = null
            _isGenerating.value = true
            _streamingText.value = if (offlineToolReply == null) "" else null
            _activeToolStatus.value = null

            try {
                val langCode = profileSnapshot?.preferredLanguage ?: "auto"
                val attType = when {
                    attachment == null -> "none"
                    attachment.isImage -> "image"
                    else -> "document"
                }

                var convId = _activeConversationId.value
                var isFirstTurn = false

                if (currentUserId != null) {
                    if (convId.isNullOrBlank()) {
                        isFirstTurn = true
                        val title = deriveConversationTitle(promptToSend, attachment?.displayName)
                        val created = repository.createConversation(
                            userId = currentUserId,
                            title = title,
                            lastMessagePreview = promptToSend.take(200),
                            languageHint = langCode
                        )
                        if (created.isFailure) {
                            _chatError.value = created.exceptionOrNull()?.localizedMessage
                                ?: "Could not start conversation in database."
                            return@launch
                        }
                        convId = created.getOrThrow()
                        _activeConversationId.value = convId
                    }

                    if (!lastTrailingUserMatch) {
                        val saveUserMsg = repository.addMessage(
                            userId = currentUserId,
                            conversationId = convId,
                            role = "user",
                            content = promptToSend,
                            attachmentType = attType,
                            attachmentName = attachment?.displayName
                        )
                        if (saveUserMsg.isFailure) {
                            _chatError.value = saveUserMsg.exceptionOrNull()?.localizedMessage
                                ?: "Failed to save message."
                            return@launch
                        }
                    }
                } else {
                    if (!lastTrailingUserMatch) {
                        val userMsg = ChatMessage(
                            id = UUID.randomUUID().toString(),
                            role = "user",
                            content = promptToSend,
                            attachmentType = attType,
                            attachmentName = attachment?.displayName
                        )
                        val updated = _guestMessages.value + userMsg
                        _guestMessages.value = updated
                        GuestSessionBuffer.saveChat(
                            deriveConversationTitle(updated.firstOrNull()?.content ?: promptToSend, attachment?.displayName),
                            updated
                        )
                    }
                }

                if (offlineToolReply != null) {
                    val (toolName, localText) = offlineToolReply
                    if (currentUserId != null && convId != null) {
                        repository.addMessage(
                            userId = currentUserId,
                            conversationId = convId,
                            role = "model",
                            content = localText,
                            toolsUsed = listOf(toolName)
                        )
                        val newCount = historySnapshot.size.toLong() + 2L
                        repository.updateConversationMeta(
                            userId = currentUserId,
                            conversationId = convId,
                            title = if (isFirstTurn) deriveConversationTitle(promptToSend, null) else null,
                            lastMessagePreview = localText.replace("\n", " ").take(200),
                            languageHint = langCode,
                            messageCount = newCount
                        )
                    } else {
                        val modelMsg = ChatMessage(
                            id = UUID.randomUUID().toString(),
                            role = "model",
                            content = localText,
                            toolsUsed = listOf(toolName)
                        )
                        val updated = _guestMessages.value + modelMsg
                        _guestMessages.value = updated
                        GuestSessionBuffer.saveChat(
                            deriveConversationTitle(updated.firstOrNull()?.content ?: promptToSend, null),
                            updated
                        )
                    }
                    if (fromVoice || (profileSnapshot?.voiceEnabled == true)) {
                        voiceManager.speak(localText, AssistantLanguage.fromCode(langCode).bcp47)
                    }
                    return@launch
                }

                if (attachment != null) {
                    if (currentUserId != null) {
                        launch {
                            when (
                                val status = storageSync.tryBackupAttachment(
                                    userId = currentUserId,
                                    uriString = attachment.uriString,
                                    displayName = attachment.displayName,
                                    byteSize = attachment.byteSize
                                )
                            ) {
                                is StorageUploadStatus.Uploaded -> {
                                    _storageStatusNote.value = "Attachment backed up to Spark Storage."
                                }
                                is StorageUploadStatus.SkippedLocalOnly -> {
                                    _storageStatusNote.value = status.reason
                                }
                            }
                        }
                    } else {
                        _storageStatusNote.value = "Processed locally (sign in with Google to enable cloud backup)."
                    }
                }

                quotaTracker.recordAiRequest()

                val aiResult = aiService.generateChatTurn(
                    userPrompt = promptToSend,
                    historyMessages = historySnapshot,
                    attachment = attachment,
                    profile = profileSnapshot,
                    memories = memorySnapshot,
                    failoverSettings = failoverSnapshot,
                    onStreamingText = { partial ->
                        _streamingText.value = partial
                    },
                    onToolStatus = { status ->
                        _activeToolStatus.value = status
                    }
                )

                val replyText = aiResult.text
                if (replyText.isBlank()) {
                    _chatError.value = "Mira AI returned an empty response. Please try again."
                    return@launch
                }

                quotaTracker.clearCloudQuotaNote()

                if (currentUserId != null && convId != null) {
                    repository.addMessage(
                        userId = currentUserId,
                        conversationId = convId,
                        role = "model",
                        content = replyText,
                        toolsUsed = aiResult.toolsUsed
                    )

                    val newCount = historySnapshot.size.toLong() + 2L
                    repository.updateConversationMeta(
                        userId = currentUserId,
                        conversationId = convId,
                        title = if (isFirstTurn) deriveConversationTitle(promptToSend, attachment?.displayName) else null,
                        lastMessagePreview = replyText.replace("\n", " ").take(200),
                        languageHint = langCode,
                        messageCount = newCount
                    )
                } else {
                    val modelMsg = ChatMessage(
                        id = UUID.randomUUID().toString(),
                        role = "model",
                        content = replyText,
                        toolsUsed = aiResult.toolsUsed
                    )
                    val updated = _guestMessages.value + modelMsg
                    _guestMessages.value = updated
                    GuestSessionBuffer.saveChat(
                        deriveConversationTitle(updated.firstOrNull()?.content ?: promptToSend, attachment?.displayName),
                        updated
                    )
                }

                if (aiResult.memorySuggestions.isNotEmpty()) {
                    _memorySuggestions.value =
                        (_memorySuggestions.value + aiResult.memorySuggestions).distinctBy { it.content }
                }

                val shouldSpeak = fromVoice || (profileSnapshot?.voiceEnabled == true)
                if (shouldSpeak) {
                    val bcp47 = AssistantLanguage.fromCode(langCode).bcp47
                    voiceManager.speak(replyText, bcp47)
                }
            } catch (e: QuotaExceededException) {
                Log.w(TAG, "Spark Gemini quota exceeded", e)
                val msg = "Gemini Spark free-plan rate or quota limit reached. Paid billing will never be enabled automatically. Try again later or use offline tools."
                quotaTracker.recordCloudQuotaExceeded(msg)
                _chatError.value = msg
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI generation timed out", e)
                _chatError.value = "Response timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI generation failed", e)
                val lowerErr = e.message.orEmpty().lowercase()
                if ("429" in lowerErr || "quota" in lowerErr || "resource_exhausted" in lowerErr || "resource exhausted" in lowerErr) {
                    val msg = "Gemini Spark free-plan rate limit reached. Paid billing is never enabled automatically. Wait briefly or try offline tools."
                    quotaTracker.recordCloudQuotaExceeded(msg)
                    _chatError.value = msg
                } else {
                    _chatError.value = e.localizedMessage ?: "Mira AI could not complete this request."
                }
            } finally {
                _isGenerating.value = false
                _streamingText.value = null
                _activeToolStatus.value = null
            }
        }
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _isGenerating.value = false
        _streamingText.value = null
        _activeToolStatus.value = null
    }

    fun approveMemorySuggestion(candidate: MemoryCandidate) {
        val uid = currentUserId
        if (uid == null) {
            GuestSessionBuffer.savePendingMemory(candidate)
            _memorySuggestions.value = _memorySuggestions.value.filterNot { it == candidate }
            _signInPromptReason.value = "Sign in with Google to save \"${candidate.content.take(70)}\" to your Memory Vault and sync across devices."
            return
        }
        viewModelScope.launch {
            val res = repository.addMemory(
                userId = uid,
                content = candidate.content,
                category = candidate.category,
                source = "user_approved"
            )
            _memorySuggestions.value = _memorySuggestions.value.filterNot { it == candidate }
            _statusToast.value = if (res.isSuccess) {
                "Saved to Mira's memory"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Could not save memory"
            }
        }
    }

    fun dismissMemorySuggestion(candidate: MemoryCandidate) {
        _memorySuggestions.value = _memorySuggestions.value.filterNot { it == candidate }
    }

    fun addManualMemory(content: String, category: String) {
        if (content.isBlank()) return
        val uid = currentUserId
        if (uid == null) {
            GuestSessionBuffer.savePendingMemory(MemoryCandidate(content = content, category = category))
            _signInPromptReason.value = "Sign in with Google to save private memories and sync them securely."
            return
        }
        viewModelScope.launch {
            val res = repository.addMemory(
                userId = uid,
                content = content,
                category = category,
                source = "manual"
            )
            _statusToast.value = if (res.isSuccess) {
                "Memory saved"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to save memory"
            }
        }
    }

    fun deleteMemory(memoryId: String) {
        val uid = currentUserId ?: return
        viewModelScope.launch {
            val res = repository.deleteMemory(uid, memoryId)
            if (res.isFailure) {
                _statusToast.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to delete memory"
            }
        }
    }

    fun updateSettings(
        displayName: String,
        preferredLanguage: String,
        voiceEnabled: Boolean,
        memoryConsentGranted: Boolean,
        assistantTone: String
    ) {
        val uid = currentUserId
        if (uid == null) {
            _guestProfile.value = _guestProfile.value.copy(
                displayName = displayName,
                preferredLanguage = preferredLanguage,
                voiceEnabled = voiceEnabled,
                memoryConsentGranted = memoryConsentGranted,
                assistantTone = assistantTone
            )
            _statusToast.value = "Preferences updated for this session"
            return
        }
        viewModelScope.launch {
            val res = repository.updateUserPreferences(
                userId = uid,
                displayName = displayName,
                preferredLanguage = preferredLanguage,
                voiceEnabled = voiceEnabled,
                memoryConsentGranted = memoryConsentGranted,
                assistantTone = assistantTone
            )
            _statusToast.value = if (res.isSuccess) {
                "Preferences updated"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to update settings"
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            localPrefs.setThemeMode(mode)
        }
    }

    fun updateAiFailoverSettings(settings: AiFailoverSettings) {
        viewModelScope.launch {
            localPrefs.saveAiFailoverSettings(settings)
            _statusToast.value = "AI Failover preferences saved"
        }
    }

    fun updateVoiceSettings(settings: VoiceSettingsPrefs) {
        viewModelScope.launch {
            localPrefs.saveVoiceSettings(settings)
            _statusToast.value = "Voice settings saved"
        }
    }

    fun refreshBackendProviderStatus() {
        viewModelScope.launch {
            val note = aiService.refreshBackendProviderStatus()
            _statusToast.value = note ?: "AI provider health refreshed"
        }
    }

    fun retryLastFailedPrompt() {
        val retryText = lastAttemptedPrompt ?: return
        _chatError.value = null
        sendMessageInternal(
            overrideText = retryText,
            fromVoice = false,
            reuseTrailingUserMessage = true
        )
    }

    fun setVoiceModeOpen(open: Boolean) {
        _isVoiceModeOpen.value = open
        if (!open) {
            voiceManager.stopListening()
        }
    }

    fun startVoiceListening(autoSend: Boolean = true) {
        val langCode = userProfile.value?.preferredLanguage ?: "auto"
        val bcp47 = AssistantLanguage.fromCode(langCode).bcp47
        voiceManager.startListening(bcp47) { transcript ->
            if (autoSend) {
                sendMessage(overrideText = transcript, fromVoice = true)
            } else {
                _composerText.value = if (_composerText.value.isBlank()) {
                    transcript
                } else {
                    "${_composerText.value.trim()} $transcript"
                }
            }
        }
    }

    fun stopVoiceListening() {
        voiceManager.stopListening()
    }

    fun speakText(text: String) {
        val langCode = userProfile.value?.preferredLanguage ?: "auto"
        val bcp47 = AssistantLanguage.fromCode(langCode).bcp47
        voiceManager.speak(text, bcp47)
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
    }

    fun updateDailyQuotaLimit(limit: Int) {
        viewModelScope.launch {
            quotaTracker.setDailyLimit(limit)
        }
    }

    fun clearCloudQuotaNote() {
        viewModelScope.launch {
            quotaTracker.clearCloudQuotaNote()
        }
    }

    fun clearStorageStatusNote() {
        _storageStatusNote.value = null
    }

    fun buildExportTxt(title: String, messages: List<ChatMessage>): String =
        ConversationExporter.formatAsTxt(title, messages)

    fun writeExportPdf(outputStream: OutputStream, title: String, messages: List<ChatMessage>) {
        ConversationExporter.writeAsPdf(outputStream, title, messages)
    }

    fun showToast(message: String) {
        _statusToast.value = message
    }

    fun clearVoiceError() {
        voiceManager.clearError()
    }

    fun clearToast() {
        _statusToast.value = null
    }

    fun clearChatError() {
        _chatError.value = null
    }

    override fun onCleared() {
        super.onCleared()
        activeGenerationJob?.cancel()
        voiceManager.release()
        networkMonitor.release()
    }

    private fun deriveConversationTitle(prompt: String, attachmentName: String?): String {
        val cleaned = prompt.replace("\n", " ").trim()
        return when {
            cleaned.isNotBlank() -> cleaned.take(48)
            !attachmentName.isNullOrBlank() -> "File: ${attachmentName.take(40)}"
            else -> "New Conversation"
        }
    }

    private fun unwrapFirestoreCancellationOrThrow(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) {
            throw error
        }
        return firestoreError ?: error
    }
}
