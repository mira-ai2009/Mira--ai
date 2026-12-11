package com.example.data.storage

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.preferences.SparkQuotaState
import com.example.data.preferences.SparkQuotaTracker
import com.example.firebase.FirebaseSafeInit
import com.google.firebase.Firebase
import com.google.firebase.storage.storage
import com.google.firebase.storage.storageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.UUID

sealed interface StorageUploadStatus {
    data class Uploaded(val storagePath: String) : StorageUploadStatus
    data class SkippedLocalOnly(val reason: String) : StorageUploadStatus
}

sealed interface StudioMediaUploadResult {
    data class Uploaded(val storagePath: String, val downloadUrl: String) : StudioMediaUploadResult
    data class LocalFallbackOnly(val reason: String) : StudioMediaUploadResult
}

class OptionalStorageSync(
    private val quotaTracker: SparkQuotaTracker,
    private val context: Context? = null
) {
    suspend fun tryBackupAttachment(
        userId: String,
        uriString: String,
        displayName: String,
        byteSize: Long
    ): StorageUploadStatus {
        if (byteSize > SparkQuotaState.MAX_STORAGE_FILE_BYTES) {
            return StorageUploadStatus.SkippedLocalOnly(
                "File exceeds 5 MB Spark Storage sync limit; processed locally."
            )
        }
        if (!quotaTracker.canUploadStorageBytes(byteSize)) {
            return StorageUploadStatus.SkippedLocalOnly(
                "Daily 20 MB Spark Storage cap reached; processed locally."
            )
        }

        return try {
            context?.let { FirebaseSafeInit.ensureInitialized(it) }
            check(FirebaseSafeInit.isDefaultAppInitialized()) {
                FirebaseSafeInit.initializationError ?: "Default FirebaseApp is not initialized."
            }
            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80)
            val path = "users/$userId/attachments/${UUID.randomUUID()}_$safeName"
            val ref = Firebase.storage.reference.child(path)
            val uri = Uri.parse(uriString)
            ref.putFile(uri).await()
            quotaTracker.recordStorageUpload(byteSize)
            StorageUploadStatus.Uploaded(path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("OptionalStorageSync", "Cloud storage upload skipped (falling back to local processing): ${e.message}")
            StorageUploadStatus.SkippedLocalOnly(
                "Processed locally (Firebase Storage optional backup unavailable)."
            )
        }
    }

    suspend fun tryUploadStudioMediaFile(
        userId: String,
        mediaId: String,
        file: File,
        mimeType: String,
        extension: String
    ): StudioMediaUploadResult {
        val byteSize = file.length()
        if (!file.exists() || byteSize <= 0L) {
            return StudioMediaUploadResult.LocalFallbackOnly("Media file missing on disk.")
        }
        if (byteSize > SparkQuotaState.MAX_STORAGE_FILE_BYTES) {
            return StudioMediaUploadResult.LocalFallbackOnly(
                "Media exceeds 5 MB Spark Storage upload guard; metadata saved & file kept locally."
            )
        }
        if (!quotaTracker.canUploadStorageBytes(byteSize)) {
            return StudioMediaUploadResult.LocalFallbackOnly(
                "Daily 20 MB Spark Storage upload cap reached; metadata saved & file kept locally."
            )
        }

        return try {
            context?.let { FirebaseSafeInit.ensureInitialized(it) }
            check(FirebaseSafeInit.isDefaultAppInitialized()) {
                FirebaseSafeInit.initializationError ?: "Default FirebaseApp is not initialized."
            }
            val safeMediaId = mediaId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(80)
            val path = "users/$userId/studio/${safeMediaId}.$extension"
            val ref = Firebase.storage.reference.child(path)
            val meta = storageMetadata { contentType = mimeType }
            ref.putFile(Uri.fromFile(file), meta).await()
            val url = ref.downloadUrl.await().toString()
            quotaTracker.recordStorageUpload(byteSize)
            StudioMediaUploadResult.Uploaded(storagePath = path, downloadUrl = url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("OptionalStorageSync", "Studio media upload failed: ${e.message}")
            StudioMediaUploadResult.LocalFallbackOnly(
                "Saved locally (Firebase Storage upload unavailable: ${e.localizedMessage ?: "check bucket setup"})."
            )
        }
    }
}
