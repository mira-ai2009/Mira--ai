package com.example.data.storage

import android.net.Uri
import android.util.Log
import com.example.data.preferences.SparkQuotaState
import com.example.data.preferences.SparkQuotaTracker
import com.google.firebase.Firebase
import com.google.firebase.storage.storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.UUID

sealed interface StorageUploadStatus {
    data class Uploaded(val storagePath: String) : StorageUploadStatus
    data class SkippedLocalOnly(val reason: String) : StorageUploadStatus
}

class OptionalStorageSync(
    private val quotaTracker: SparkQuotaTracker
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
}
