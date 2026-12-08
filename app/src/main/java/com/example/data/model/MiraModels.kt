package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Explorer",
    val preferredLanguage: String = "auto",
    val voiceEnabled: Boolean = false,
    val memoryConsentGranted: Boolean = true,
    val assistantTone: String = "balanced",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Conversation",
    val lastMessagePreview: String = "",
    val languageHint: String = "auto",
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val content: String = "",
    val attachmentType: String = "none",
    val attachmentName: String? = null,
    val toolsUsed: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val content: String = "",
    val category: String = "preference",
    val source: String = "user_approved",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudioMediaItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val mediaType: String = "image",
    val mode: String = "text_to_image",
    val prompt: String = "",
    val style: String = "photorealistic",
    val providerId: String = "firebase_ai_image",
    val modelName: String = "gemini-nano-banana-2.1",
    val storagePath: String? = null,
    val downloadUrl: String? = null,
    val localFileUri: String? = null,
    val durationSeconds: Long = 0L,
    val resolution: String = "1024x1024",
    val estimatedCostNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light")
}

enum class AssistantLanguage(val code: String, val displayName: String, val bcp47: String) {
    AUTO("auto", "Auto-Detect", "en-US"),
    ENGLISH("en", "English", "en-US"),
    HINDI("hi", "Hindi (हिन्दी)", "hi-IN"),
    BENGALI("bn", "Bengali (বাংলা)", "bn-IN"),
    HINGLISH("hinglish", "Hinglish", "en-IN"),
    SPANISH("es", "Spanish (Español)", "es-ES"),
    FRENCH("fr", "French (Français)", "fr-FR");

    companion object {
        fun fromCode(code: String): AssistantLanguage =
            entries.firstOrNull { it.code == code } ?: AUTO
    }
}

enum class AssistantTone(val code: String, val displayName: String) {
    BALANCED("balanced", "Balanced"),
    CONCISE("concise", "Concise"),
    DETAILED("detailed", "Detailed"),
    CREATIVE("creative", "Creative");

    companion object {
        fun fromCode(code: String): AssistantTone =
            entries.firstOrNull { it.code == code } ?: BALANCED
    }
}

enum class MemoryCategory(val code: String, val label: String) {
    PREFERENCE("preference", "Preference"),
    FACT("fact", "Personal Fact"),
    LANGUAGE("language", "Language"),
    GOAL("goal", "Goal"),
    WORK("work", "Work & Study");

    companion object {
        fun fromCode(code: String): MemoryCategory =
            entries.firstOrNull { it.code == code } ?: PREFERENCE
    }
}

data class PendingAttachment(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val isImage: Boolean,
    val byteSize: Long = 0L
)

data class MemoryCandidate(
    val content: String,
    val category: String
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
