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
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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

/**
 * Modular server-backed ImageGenerationProvider calling the Firebase Cloud Functions v2
 * `miraMediaApi` endpoint (/v1/image/generate) where GEMINI_API_KEY lives strictly server-side.
 */
class BackendImageProvider(
    private val context: Context,
    private val backendConfig: BackendMediaConfig = BackendMediaConfig(context),
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
) : ImageGenerationProvider {

    private val json = Json { ignoreUnknownKeys = true }

    override val providerId: String = "backend_image_proxy"
    override val displayName: String = "MIRA Cloud Functions Backend"
    override val supportedModes: Set<ImageGenerationMode> = setOf(
        ImageGenerationMode.TEXT_TO_IMAGE,
        ImageGenerationMode.IMAGE_TO_IMAGE,
        ImageGenerationMode.IMAGE_EDIT
    )

    override fun isConfigured(): Boolean = backendConfig.isConfigured()

    override fun unavailableReason(): String? =
        if (isConfigured()) null else "Firebase project_id is not configured in google-services.json."

    override fun estimateCost(
        request: ImageGenerationRequest,
        quotaState: SparkQuotaState
    ): CostQuotaEstimate {
        return CostQuotaEstimate(
            providerName = displayName,
            tierLabel = "${request.aspectRatio.resolutionLabel} • ${backendConfig.projectId}",
            estimatedCostSummary = "Server-side Gemini Image API (~$0.039/img via Cloud Functions GEMINI_API_KEY secret)",
            quotaStatusSummary = "Endpoint: ${backendConfig.baseUrl} • Daily guard: ${quotaState.requestsToday}/${quotaState.dailyLimit}",
            isAvailableNow = isConfigured() && !quotaState.isAtLimit,
            requiresPaidPlanOrBackend = true,
            advisoryMessage = "Requires Firebase Cloud Functions deployment ('firebase deploy --only functions') and Blaze plan on project ${backendConfig.projectId}."
        )
    }

    override suspend fun generate(
        request: ImageGenerationRequest,
        onProgress: (MediaGenerationProgress) -> Unit
    ): ImageGenerationOutput {
        val cleanPrompt = request.prompt.trim()
        require(cleanPrompt.isNotEmpty()) { "Please enter an image prompt or edit instruction." }
        if (request.mode.requiresSourceImage && request.sourceImageUri == null) {
            throw IllegalArgumentException("Select a source image for ${request.mode.label}.")
        }

        val mediaId = "img_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val serverModel = when (request.modelTier) {
            ImageModelTier.NANO_BANANA_2_1 -> "gemini-2.5-flash-image"
            ImageModelTier.GEMINI_3_PRO_IMAGE -> "gemini-3-pro-image-preview"
        }

        onProgress(MediaGenerationProgress("Authenticating with MIRA Cloud Backend...", 0.15f, 0))
        val authHeaders = backendConfig.fetchAuthHeaders()
        val sourceB64 = request.sourceImageUri?.let { encodeImageBase64(it) }

        val payload = buildJsonObject {
            put("mode", request.mode.code)
            put("prompt", cleanPrompt)
            put("style", request.style.code)
            put("aspectRatio", request.aspectRatio.code)
            put("model", serverModel)
            if (sourceB64 != null) put("sourceImageBase64", sourceB64)
        }

        return withTimeout(90_000L) {
            onProgress(MediaGenerationProgress("Generating image via server-side Gemini function...", 0.55f, 2))
            val resultJson = withContext(Dispatchers.IO) {
                val builder = Request.Builder()
                    .url("${backendConfig.baseUrl}/v1/image/generate")
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                authHeaders.forEach { (k, v) -> builder.header(k, v) }
                client.newCall(builder.build()).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.code == 404) {
                        throw IllegalStateException(
                            "MIRA Media Backend (miraMediaApi) is not deployed yet on project ${backendConfig.projectId} (HTTP 404). Deploy /functions via 'firebase deploy --only functions'."
                        )
                    }
                    if (!resp.isSuccessful) {
                        val serverErr = runCatching {
                            json.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                        }.getOrNull()
                        throw IllegalStateException(
                            serverErr ?: "Backend image error (HTTP ${resp.code}): ${raw.take(180)}"
                        )
                    }
                    json.parseToJsonElement(raw).jsonObject
                }
            }

            val b64 = resultJson["imageBase64"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("Backend response missing imageBase64.")
            val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                ?: throw IllegalStateException("Backend returned invalid Base64 image data.")
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("Unable to decode image returned from backend.")

            val outFile = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "mira_studio").apply { mkdirs() }
                File(dir, "$mediaId.png").also { file ->
                    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }

            ImageGenerationOutput(
                bitmap = bitmap,
                localPngFile = outFile,
                mediaId = mediaId,
                providerId = providerId,
                modelName = resultJson["model"]?.jsonPrimitive?.contentOrNull ?: serverModel,
                resolution = request.aspectRatio.resolutionLabel,
                estimatedCostNote = "Cloud Functions ($serverModel)"
            )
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
            ByteArrayOutputStream().use { baos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, baos)
                Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            }
        } finally {
            scaled.recycle()
        }
    }
}
