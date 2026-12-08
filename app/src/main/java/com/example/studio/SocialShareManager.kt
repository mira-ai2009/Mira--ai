package com.example.studio

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.repository.MiraFirestoreRepository
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

enum class SocialPlatform(
    val code: String,
    val label: String,
    val packageHint: String?
) {
    INSTAGRAM("instagram", "Instagram", "com.instagram.android"),
    YOUTUBE("youtube", "YouTube", "com.google.android.youtube"),
    X_TWITTER("x_twitter", "X (Twitter)", "com.twitter.android"),
    LINKEDIN("linkedin", "LinkedIn", "com.linkedin.android"),
    TIKTOK("tiktok", "TikTok", "com.zhiliaoapp.musically"),
    ANDROID_SHARE("android_share", "Other App", null)
}

data class SocialPublishOutcome(
    val shareIntent: Intent,
    val statusMessage: String,
    val approvalAuditId: String?
)

/**
 * Coordinates mandatory user-approved social media publishing:
 * 1. Never dispatches without `userApproved == true`.
 * 2. Records signed-in approval via Firebase Cloud Functions `/v1/social/approve-publish`
 *    (or direct Firestore `socialApprovals` fallback when Cloud Functions aren't deployed yet).
 * 3. Materializes a safe `FileProvider` URI for generated PNG/MP4 media and builds a real Android Share Intent.
 */
class SocialShareManager(
    private val context: Context,
    private val backendConfig: BackendMediaConfig,
    private val repository: MiraFirestoreRepository,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun approveAndPrepareShareIntent(
        item: StudioDisplayMedia,
        bitmapFallback: Bitmap?,
        platform: SocialPlatform,
        caption: String,
        userApproved: Boolean,
        currentUserId: String?
    ): SocialPublishOutcome {
        require(userApproved) {
            "You must explicitly approve publishing before sharing to social media."
        }
        val cleanCaption = caption.trim()
        require(cleanCaption.isNotEmpty()) {
            "Enter a caption or description before publishing."
        }

        val shareFile = ensureShareableCacheFile(item, bitmapFallback)
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            shareFile
        )

        var auditId: String? = null
        var auditNote = "Approved locally"

        if (!currentUserId.isNullOrBlank()) {
            val serverResult = tryRecordApprovalViaBackend(
                item = item,
                platform = platform,
                caption = cleanCaption
            )
            if (serverResult.isSuccess) {
                auditId = serverResult.getOrNull()
                auditNote = "Approved & verified via MIRA Backend ($auditId)"
            } else {
                val firestoreRes = repository.saveSocialApproval(
                    userId = currentUserId,
                    mediaId = item.id,
                    mediaType = item.mediaType.code,
                    platform = platform.code,
                    caption = cleanCaption,
                    mediaUrl = item.downloadUrl,
                    userApproved = true
                )
                if (firestoreRes.isSuccess) {
                    auditId = firestoreRes.getOrNull()
                    auditNote = "Approved & saved to Firestore ($auditId)"
                } else {
                    auditNote = "Approved locally (cloud log offline)"
                }
            }
        }

        val mimeType = if (item.mediaType == StudioMediaType.VIDEO) "video/mp4" else "image/png"
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TEXT, cleanCaption)
            putExtra(Intent.EXTRA_SUBJECT, "Shared from MIRA Media Studio")
            clipData = ClipData.newRawUri("MIRA Studio Media", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val targetPackage = platform.packageHint?.takeIf { isPackageInstalled(it) }
        val finalIntent = if (targetPackage != null) {
            baseIntent.setPackage(targetPackage)
        } else {
            Intent.createChooser(baseIntent, "Publish approved media to ${platform.label}")
        }

        return SocialPublishOutcome(
            shareIntent = finalIntent,
            statusMessage = auditNote,
            approvalAuditId = auditId
        )
    }

    private suspend fun tryRecordApprovalViaBackend(
        item: StudioDisplayMedia,
        platform: SocialPlatform,
        caption: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!backendConfig.isConfigured()) {
            return@withContext Result.failure(IllegalStateException("Backend not configured"))
        }
        runCatching {
            val authHeaders = backendConfig.fetchAuthHeaders()
            if (!authHeaders.containsKey("Authorization")) {
                error("Missing Auth ID token")
            }
            val payload = buildJsonObject {
                put("userApproved", true)
                put("platform", platform.code)
                put("caption", caption)
                put("mediaType", item.mediaType.code)
                put("mediaId", item.id)
                val remote = item.downloadUrl?.takeIf { it.startsWith("https://") }
                if (remote != null) put("mediaUrl", remote)
            }
            val builder = Request.Builder()
                .url("${backendConfig.baseUrl}/v1/social/approve-publish")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            authHeaders.forEach { (k, v) -> builder.header(k, v) }

            client.newCall(builder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val serverErr = runCatching {
                        json.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                    }.getOrNull()
                    error(serverErr ?: "HTTP ${resp.code}")
                }
                val parsed = json.parseToJsonElement(raw).jsonObject
                parsed["approvalId"]?.jsonPrimitive?.contentOrNull ?: "approved"
            }
        }
    }

    private suspend fun ensureShareableCacheFile(
        item: StudioDisplayMedia,
        bitmapFallback: Bitmap?
    ): File = withContext(Dispatchers.IO) {
        val studioDir = File(context.cacheDir, "mira_studio").apply { mkdirs() }
        val ext = if (item.mediaType == StudioMediaType.VIDEO) "mp4" else "png"
        val existingPath = item.localFileUri?.let { Uri.parse(it).path }
        val existingFile = existingPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }

        if (existingFile != null && existingFile.parentFile?.canonicalPath == studioDir.canonicalPath) {
            return@withContext existingFile
        }

        val targetFile = File(studioDir, "share_${item.id.take(16)}.$ext")
        if (existingFile != null) {
            existingFile.copyTo(targetFile, overwrite = true)
            return@withContext targetFile
        }

        if (item.mediaType == StudioMediaType.IMAGE && bitmapFallback != null) {
            FileOutputStream(targetFile).use { bitmapFallback.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return@withContext targetFile
        }

        val remoteUrl = item.downloadUrl?.takeIf { it.startsWith("http") }
            ?: error("Media file is not cached locally and has no HTTPS download URL.")
        val reqBuilder = Request.Builder().url(remoteUrl).get()
        if (remoteUrl.startsWith(backendConfig.baseUrl)) {
            val headers = backendConfig.fetchAuthHeaders()
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Could not fetch media for sharing (HTTP ${resp.code}).")
            }
            val bytes = resp.body?.bytes() ?: error("Empty media payload.")
            FileOutputStream(targetFile).use { it.write(bytes) }
        }
        targetFile
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            true
        }.getOrElse {
            runCatching {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
                true
            }.getOrDefault(false)
        }
    }
}
