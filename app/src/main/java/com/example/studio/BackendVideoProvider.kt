package com.example.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.data.preferences.SparkQuotaState
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val VIDEO_JOB_TIMEOUT_MS = 240_000L
private const val POLL_INTERVAL_MS = 3_000L
private const val MAX_INLINE_CLIP_BYTES = 12 * 1024 * 1024

/**
 * Modular server-backed VideoGenerationProvider calling Firebase Cloud Functions v2 (`miraMediaApi`),
 * automatically configured from Firebase project_id and secured with Firebase App Check + Auth ID tokens.
 */
class BackendVideoProvider(
    private val context: Context,
    private val backendConfig: BackendMediaConfig = BackendMediaConfig(context),
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()
) : VideoGenerationProvider {

    private val json = Json { ignoreUnknownKeys = true }

    override val providerId: String = "backend_video_proxy"
    override val displayName: String = "MIRA Cloud Functions (Veo Backend)"
    override val supportedModes: Set<VideoGenerationMode> = setOf(
        VideoGenerationMode.TEXT_TO_VIDEO,
        VideoGenerationMode.IMAGE_TO_VIDEO,
        VideoGenerationMode.VIDEO_EDIT
    )

    override fun isConfigured(): Boolean = backendConfig.isConfigured()

    override fun unavailableReason(): String? =
        if (isConfigured()) null else "Firebase project_id is not configured in google-services.json."

    override fun estimateCost(
        request: VideoGenerationRequest,
        quotaState: SparkQuotaState
    ): CostQuotaEstimate {
        val estUsd = estimateVideoUsd(request.duration, request.resolution)
        val estText = String.format(Locale.US, "Est. ~$%.2f/clip", estUsd)
        return CostQuotaEstimate(
            providerName = displayName,
            tierLabel = "${request.duration.label} • ${request.resolution.label} MP4",
            estimatedCostSummary = "$estText (billed via Firebase project ${backendConfig.projectId}; never auto-enabled)",
            quotaStatusSummary = "Auto endpoint: ${backendConfig.baseUrl} • Daily guard: ${quotaState.requestsToday}/${quotaState.dailyLimit}",
            isAvailableNow = isConfigured() && !quotaState.isAtLimit,
            requiresPaidPlanOrBackend = true,
            advisoryMessage = "Requires deploying /functions ('firebase deploy --only functions') with server-side GEMINI_API_KEY secret and Firebase Blaze plan."
        )
    }

    override suspend fun generate(
        request: VideoGenerationRequest,
        onProgress: (MediaGenerationProgress) -> Unit
    ): VideoGenerationOutput {
        val reason = unavailableReason()
        if (reason != null) throw IllegalStateException(reason)

        val cleanPrompt = request.prompt.trim()
        require(cleanPrompt.isNotEmpty()) { "Please enter a video prompt or edit instruction." }
        if (request.mode.requiresSourceImage && request.sourceImageUri == null) {
            throw IllegalArgumentException("Select a source image for Image-to-Video.")
        }
        if (request.mode.requiresSourceVideo && request.sourceVideoUri == null) {
            throw IllegalArgumentException("Select a source MP4 video for AI Video Editing.")
        }

        val mediaId = "vid_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val cleanBase = backendConfig.baseUrl

        onProgress(MediaGenerationProgress("Authenticating with MIRA Cloud Backend...", 0.08f, 0))
        val authHeaders = backendConfig.fetchAuthHeaders()

        val sourceImageB64 = request.sourceImageUri?.let { encodeImageBase64(it) }
        val sourceVideoB64 = request.sourceVideoUri?.let { encodeVideoBase64(it) }

        val requestPayload = buildJsonObject {
            put("mode", request.mode.code)
            put("prompt", "$cleanPrompt. Visual style: ${request.style.promptDirective}")
            put("style", request.style.code)
            put("durationSeconds", request.duration.seconds)
            put("resolution", request.resolution.label)
            put("width", request.resolution.width)
            put("height", request.resolution.height)
            if (sourceImageB64 != null) put("sourceImageBase64", sourceImageB64)
            if (sourceVideoB64 != null) put("sourceVideoBase64", sourceVideoB64)
        }

        return withTimeout(VIDEO_JOB_TIMEOUT_MS) {
            onProgress(MediaGenerationProgress("Submitting job to $cleanBase...", 0.16f, 1))
            val submitJson = postJson("$cleanBase/v1/video/jobs", requestPayload.toString(), authHeaders)
            val immediateUrl = submitJson["videoUrl"]?.jsonPrimitive?.contentOrNull
            val modelUsed = submitJson["model"]?.jsonPrimitive?.contentOrNull ?: "veo-2.0-generate-001"

            val resolvedVideoUrl = if (!immediateUrl.isNullOrBlank()) {
                immediateUrl
            } else {
                val jobId = submitJson["jobId"]?.jsonPrimitive?.contentOrNull
                    ?: submitJson["id"]?.jsonPrimitive?.contentOrNull
                    ?: throw IllegalStateException("Backend response did not include a jobId or videoUrl.")
                pollUntilComplete(cleanBase, jobId, onProgress)
            }

            onProgress(MediaGenerationProgress("Downloading rendered MP4 clip...", 0.92f, 0))
            val mp4File = downloadMp4ToCache(resolvedVideoUrl, mediaId)
            val estUsd = String.format(Locale.US, "~$%.2f", estimateVideoUsd(request.duration, request.resolution))

            VideoGenerationOutput(
                localMp4File = mp4File,
                remoteVideoUrl = resolvedVideoUrl,
                mediaId = mediaId,
                providerId = providerId,
                modelName = modelUsed,
                durationSeconds = request.duration.seconds,
                resolution = request.resolution.label,
                estimatedCostNote = "Cloud Functions Video ($estUsd • ${request.duration.label} ${request.resolution.label})"
            )
        }
    }

    private suspend fun pollUntilComplete(
        baseUrl: String,
        jobId: String,
        onProgress: (MediaGenerationProgress) -> Unit
    ): String {
        val startMs = System.currentTimeMillis()
        while (true) {
            val authHeaders = backendConfig.fetchAuthHeaders()
            val statusJson = getJson("$baseUrl/v1/video/jobs/$jobId", authHeaders)
            val status = statusJson["status"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
            val progressVal = statusJson["progress"]?.jsonPrimitive?.floatOrNull
            val statusMsg = statusJson["message"]?.jsonPrimitive?.contentOrNull
            val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()

            when (status) {
                "completed", "succeeded", "done" -> {
                    return statusJson["videoUrl"]?.jsonPrimitive?.contentOrNull
                        ?: throw IllegalStateException("Video job completed without a videoUrl.")
                }
                "failed", "error", "cancelled" -> {
                    val errMsg = statusJson["error"]?.jsonPrimitive?.contentOrNull
                        ?: statusMsg
                        ?: "Video generation job failed ($status)."
                    throw IllegalStateException(errMsg)
                }
                else -> {
                    val clampedPct = progressVal?.coerceIn(0.15f, 0.90f)
                        ?: (0.20f + (elapsedSec / 120f) * 0.65f).coerceAtMost(0.88f)
                    onProgress(
                        MediaGenerationProgress(
                            stageLabel = statusMsg ?: "Rendering cloud video (${elapsedSec}s)...",
                            progressFraction = clampedPct,
                            elapsedSeconds = elapsedSec
                        )
                    )
                    delay(POLL_INTERVAL_MS)
                }
            }
        }
    }

    private suspend fun postJson(
        url: String,
        bodyJson: String,
        headers: Map<String, String>
    ): JsonObject = withContext(Dispatchers.IO) {
        val reqBuilder = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (resp.code == 404) {
                throw IllegalStateException(
                    "MIRA Media Backend (miraMediaApi) is configured for Firebase project ${backendConfig.projectId}, but has not been deployed yet (HTTP 404). Run 'firebase deploy --only functions' to activate it."
                )
            }
            if (!resp.isSuccessful) {
                val errMsg = runCatching {
                    json.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                throw IllegalStateException(errMsg ?: "Video backend error (HTTP ${resp.code}): ${raw.take(200)}")
            }
            json.parseToJsonElement(raw).jsonObject
        }
    }

    private suspend fun getJson(url: String, headers: Map<String, String>): JsonObject =
        withContext(Dispatchers.IO) {
            val reqBuilder = Request.Builder().url(url).get()
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching {
                        json.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                    }.getOrNull()
                    throw IllegalStateException(errMsg ?: "Video status poll failed (HTTP ${resp.code}): ${raw.take(200)}")
                }
                json.parseToJsonElement(raw).jsonObject
            }
        }

    private suspend fun downloadMp4ToCache(url: String, mediaId: String): File {
        val headers = backendConfig.fetchAuthHeaders()
        return withContext(Dispatchers.IO) {
            val reqBuilder = Request.Builder().url(url).get()
            if (url.startsWith(backendConfig.baseUrl)) {
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Failed to download generated MP4 (HTTP ${resp.code}).")
                }
                val bytes = resp.body?.bytes()
                    ?: throw IllegalStateException("Empty MP4 download response.")
                if (bytes.size < 128) {
                    throw IllegalStateException("Downloaded video file appears invalid or empty.")
                }
                val dir = File(context.cacheDir, "mira_studio").apply { mkdirs() }
                val file = File(dir, "$mediaId.mp4")
                FileOutputStream(file).use { it.write(bytes) }
                file
            }
        }
    }

    private suspend fun encodeImageBase64(uri: Uri): String = withContext(Dispatchers.IO) {
        val maxDim = 1280
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        var sampleSize = 1
        if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
            var w = boundsOpts.outWidth
            var h = boundsOpts.outHeight
            while (w / 2 >= maxDim || h / 2 >= maxDim) {
                w /= 2
                h /= 2
                sampleSize *= 2
            }
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: throw IllegalStateException("Unable to read source image.")
        val scaled = if (raw.width <= maxDim && raw.height <= maxDim) raw else {
            val scale = maxDim.toFloat() / maxOf(raw.width, raw.height).toFloat()
            Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true
            ).also {
                if (it !== raw) raw.recycle()
            }
        }
        try {
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, baos)
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        } finally {
            scaled.recycle()
        }
    }

    private suspend fun encodeVideoBase64(uri: Uri): String = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            val buf = ByteArrayOutputStream()
            val chunk = ByteArray(16_384)
            var total = 0
            while (true) {
                val n = stream.read(chunk)
                if (n <= 0) break
                total += n
                if (total > MAX_INLINE_CLIP_BYTES) {
                    throw IllegalStateException("Source video exceeds 12 MB upload limit for AI video editing.")
                }
                buf.write(chunk, 0, n)
            }
            buf.toByteArray()
        } ?: throw IllegalStateException("Unable to read selected video file.")
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    companion object {
        fun estimateVideoUsd(duration: VideoDurationOption, resolution: VideoResolutionOption): Double {
            val basePer5Sec720p = 0.35
            val durationFactor = duration.seconds / 5.0
            return basePer5Sec720p * durationFactor * resolution.costMultiplier
        }
    }
}
