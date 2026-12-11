package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.ChatMessage
import com.example.data.model.Conversation
import com.example.data.model.StudioMediaItem
import com.example.data.model.UserMemory
import com.example.data.model.UserProfile
import com.example.firebase.FirebaseSafeInit
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MiraFirestoreRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth? = FirebaseSafeInit.safeAuth()
) {
    constructor(context: Context) : this(
        FirebaseSafeInit.safeFirestore(
            context.applicationContext,
            runCatching { context.applicationContext.getString(R.string.firestore_database_id) }.getOrDefault("")
        ),
        FirebaseSafeInit.safeAuth(context.applicationContext)
    )

    private fun requireDb(): FirebaseFirestore {
        return db ?: throw IllegalStateException("Cloud database is not initialized on this device.")
    }

    private fun requireUserId(): String {
        return auth?.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val database = db
        if (database == null) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        database.collection("users").document(userId)
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.GET, path, userId)
                throw error
            }
            .collect { emit(it) }
    }

    suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            val docRef = database.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = displayName.trim().ifBlank { "Explorer" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "preferredLanguage" to "auto",
                    "voiceEnabled" to false,
                    "memoryConsentGranted" to true,
                    "assistantTone" to "balanced",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserPreferences(
        userId: String,
        displayName: String,
        preferredLanguage: String,
        voiceEnabled: Boolean,
        memoryConsentGranted: Boolean,
        assistantTone: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            val safeName = displayName.trim().ifBlank { "Explorer" }.take(80)
            val safeLang = preferredLanguage.takeIf {
                it in setOf("auto", "en", "hi", "bn", "hinglish", "es", "fr", "other")
            } ?: "auto"
            val safeTone = assistantTone.takeIf {
                it in setOf("balanced", "concise", "detailed", "creative")
            } ?: "balanced"
            database.collection("users").document(uid).update(
                mapOf(
                    "displayName" to safeName,
                    "preferredLanguage" to safeLang,
                    "voiceEnabled" to voiceEnabled,
                    "memoryConsentGranted" to memoryConsentGranted,
                    "assistantTone" to safeTone,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        val database = db
        if (database == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/conversations"
        database.collection("users").document(userId).collection("conversations")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    Conversation::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                throw error
            }
            .collect { emit(it) }
    }

    suspend fun createConversation(
        userId: String,
        title: String,
        lastMessagePreview: String,
        languageHint: String
    ): Result<String> {
        var path = "users/$userId/conversations"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            val docRef = database.collection("users").document(uid)
                .collection("conversations").document()
            path = docRef.path
            val safeTitle = title.trim().ifBlank { "New Conversation" }.take(120)
            val safePreview = lastMessagePreview.trim().take(240)
            val safeLang = languageHint.trim().ifBlank { "auto" }.take(32)
            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "lastMessagePreview" to safePreview,
                "languageHint" to safeLang,
                "messageCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateConversationMeta(
        userId: String,
        conversationId: String,
        title: String? = null,
        lastMessagePreview: String,
        languageHint: String,
        messageCount: Long
    ): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank" }
            val updates = mutableMapOf<String, Any>(
                "lastMessagePreview" to lastMessagePreview.trim().take(240),
                "languageHint" to languageHint.trim().ifBlank { "auto" }.take(32),
                "messageCount" to messageCount.coerceIn(0L, 10_000L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!title.isNullOrBlank()) {
                updates["title"] = title.trim().take(120)
            }
            database.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit> {
        val path = "users/$userId/conversations/$conversationId"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank" }
            val convRef = database.collection("users").document(uid)
                .collection("conversations").document(conversationId)
            val messagesSnap = convRef.collection("messages").get().await()
            val chunks = messagesSnap.documents.chunked(400)
            for (chunk in chunks) {
                val batch = database.batch()
                for (doc in chunk) {
                    batch.delete(doc.reference)
                }
                batch.commit().await()
            }
            convRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> = flow {
        val database = db
        if (database == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/conversations/$conversationId/messages"
        database.collection("users").document(userId)
            .collection("conversations").document(conversationId)
            .collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    ChatMessage::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                throw error
            }
            .collect { emit(it) }
    }

    suspend fun addMessage(
        userId: String,
        conversationId: String,
        role: String,
        content: String,
        attachmentType: String = "none",
        attachmentName: String? = null,
        toolsUsed: List<String> = emptyList()
    ): Result<Unit> {
        var path = "users/$userId/conversations/$conversationId/messages"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            require(conversationId.isNotBlank()) { "Conversation ID cannot be blank" }
            val safeContent = content.trim().ifBlank { "(Empty response)" }.take(32_000)
            val safeRole = if (role == "model") "model" else "user"
            val safeAttachmentType = attachmentType.takeIf {
                it in setOf("none", "image", "document")
            } ?: "none"
            val safeAttachmentName = attachmentName?.trim()?.take(160)?.takeIf { it.isNotEmpty() }
            val safeTools = toolsUsed.map { it.trim().take(64) }.filter { it.isNotEmpty() }.take(10)

            val docRef = database.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .collection("messages").document()
            path = docRef.path

            val rawPayload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "role" to safeRole,
                "content" to safeContent,
                "attachmentType" to safeAttachmentType,
                "attachmentName" to safeAttachmentName,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (safeTools.isNotEmpty()) {
                rawPayload["toolsUsed"] = safeTools
            }
            val cleanPayload = rawPayload.filterValues { it != null }
            docRef.set(cleanPayload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeMemories(userId: String): Flow<List<UserMemory>> = flow {
        val database = db
        if (database == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/memories"
        database.collection("users").document(userId).collection("memories")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    UserMemory::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                throw error
            }
            .collect { emit(it) }
    }

    suspend fun addMemory(
        userId: String,
        content: String,
        category: String = "preference",
        source: String = "user_approved"
    ): Result<Unit> {
        var path = "users/$userId/memories"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            val safeContent = content.trim().take(500)
            require(safeContent.isNotEmpty()) { "Memory content cannot be empty" }
            val safeCategory = category.takeIf {
                it in setOf("preference", "fact", "language", "goal", "work")
            } ?: "preference"
            val safeSource = source.takeIf { it in setOf("user_approved", "manual") } ?: "user_approved"

            val docRef = database.collection("users").document(uid)
                .collection("memories").document()
            path = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "content" to safeContent,
                "category" to safeCategory,
                "source" to safeSource,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val path = "users/$userId/memories/$memoryId"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            require(memoryId.isNotBlank()) { "Memory ID cannot be blank" }
            database.collection("users").document(uid)
                .collection("memories").document(memoryId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeStudioMedia(userId: String): Flow<List<StudioMediaItem>> = flow {
        val database = db
        if (database == null) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/studioMedia"
        database.collection("users").document(userId).collection("studioMedia")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    StudioMediaItem::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                throw error
            }
            .collect { emit(it) }
    }

    suspend fun saveStudioMedia(
        userId: String,
        mediaId: String,
        mediaType: String,
        mode: String,
        prompt: String,
        style: String,
        providerId: String,
        modelName: String,
        storagePath: String?,
        downloadUrl: String?,
        localFileUri: String?,
        durationSeconds: Int,
        resolution: String,
        estimatedCostNote: String
    ): Result<String> {
        val safeId = mediaId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifBlank { "media_item" }
        val path = "users/$userId/studioMedia/$safeId"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }

            val safeMediaType = if (mediaType == "video") "video" else "image"
            val safeMode = mode.takeIf {
                it in setOf(
                    "text_to_image",
                    "image_to_image",
                    "image_edit",
                    "text_to_video",
                    "image_to_video",
                    "video_edit"
                )
            } ?: if (safeMediaType == "video") "text_to_video" else "text_to_image"
            val safePrompt = prompt.trim().ifBlank { "Studio generation" }.take(2000)
            val safeStyle = style.trim().ifBlank { "photorealistic" }.take(64)
            val safeProvider = providerId.trim().ifBlank { "unknown" }.take(64)
            val safeModel = modelName.trim().ifBlank { "unknown" }.take(96)
            val safeDuration = durationSeconds.takeIf { it in setOf(0, 5, 10, 15, 20, 25, 30) } ?: 0
            val safeRes = resolution.trim().ifBlank { "1024x1024" }.take(32)
            val safeCost = estimatedCostNote.trim().take(160)

            val rawPayload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "mediaType" to safeMediaType,
                "mode" to safeMode,
                "prompt" to safePrompt,
                "style" to safeStyle,
                "providerId" to safeProvider,
                "modelName" to safeModel,
                "storagePath" to storagePath?.trim()?.take(300)?.takeIf { it.isNotEmpty() },
                "downloadUrl" to downloadUrl?.trim()?.take(1000)?.takeIf { it.isNotEmpty() },
                "localFileUri" to localFileUri?.trim()?.take(400)?.takeIf { it.isNotEmpty() },
                "durationSeconds" to safeDuration.toLong(),
                "resolution" to safeRes,
                "estimatedCostNote" to safeCost,
                "createdAt" to FieldValue.serverTimestamp()
            )
            val cleanPayload = rawPayload.filterValues { it != null }
            database.collection("users").document(uid)
                .collection("studioMedia").document(safeId)
                .set(cleanPayload)
                .await()
            Result.success(safeId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteStudioMedia(userId: String, mediaId: String): Result<Unit> {
        val path = "users/$userId/studioMedia/$mediaId"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            require(mediaId.isNotBlank()) { "Media ID cannot be blank" }
            database.collection("users").document(uid)
                .collection("studioMedia").document(mediaId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveSocialApproval(
        userId: String,
        mediaId: String,
        mediaType: String,
        platform: String,
        caption: String,
        mediaUrl: String?,
        userApproved: Boolean
    ): Result<String> {
        require(userApproved) { "Explicit user approval is required before logging social share." }
        val safeMediaId = mediaId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifBlank { "media_item" }
        var path = "users/$userId/socialApprovals"
        return try {
            val database = requireDb()
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            val safeMediaType = if (mediaType == "video") "video" else "image"
            val safePlatform = platform.trim().lowercase().takeIf {
                it in setOf("instagram", "youtube", "x_twitter", "linkedin", "tiktok", "android_share")
            } ?: "android_share"
            val safeCaption = caption.trim().ifBlank { "Created with MIRA AI" }.take(2200)

            val docRef = database.collection("users").document(uid)
                .collection("socialApprovals").document()
            path = docRef.path

            val rawPayload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "mediaId" to safeMediaId,
                "mediaType" to safeMediaType,
                "platform" to safePlatform,
                "caption" to safeCaption,
                "mediaUrl" to mediaUrl?.trim()?.take(1000)?.takeIf { it.startsWith("https://") },
                "userApproved" to true,
                "dispatchMethod" to "android_share_intent",
                "createdAt" to FieldValue.serverTimestamp()
            )
            val cleanPayload = rawPayload.filterValues { it != null }
            docRef.set(cleanPayload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth?.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
