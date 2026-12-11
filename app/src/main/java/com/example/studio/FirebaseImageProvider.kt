package com.example.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.data.preferences.SparkQuotaState
import com.example.firebase.FirebaseSafeInit
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val TAG = "FirebaseImageProvider"

/**
 * Cloud image generation & editing powered by Firebase AI Logic (`gemini-nano-banana-2.1` and `gemini-3-pro-image`).
 * Uses App Check attestation with zero client-side Gemini API keys.
 */
class FirebaseImageProvider(
    private val context: Context
) : ImageGenerationProvider {

    override val providerId: String = "firebase_ai_image"
    override val displayName: String = "Firebase AI Studio (Gemini Image)"
    override val supportedModes: Set<ImageGenerationMode> = setOf(
        ImageGenerationMode.TEXT_TO_IMAGE,
        ImageGenerationMode.IMAGE_TO_IMAGE,
        ImageGenerationMode.IMAGE_EDIT
    )

    override fun isConfigured(): Boolean = true

    override fun unavailableReason(): String? = null

    override fun estimateCost(
        request: ImageGenerationRequest,
        quotaState: SparkQuotaState
    ): CostQuotaEstimate {
        val unitCost = String.format(Locale.US, "$%.3f", request.modelTier.estimatedUnitUsd)
        return CostQuotaEstimate(
            providerName = displayName,
            tierLabel = "${request.modelTier.displayName} • ${request.aspectRatio.resolutionLabel}",
            estimatedCostSummary = "Est. ~$unitCost/image (${request.modelTier.planRequirement})",
            quotaStatusSummary = "Local daily guard: ${quotaState.requestsToday}/${quotaState.dailyLimit} requests used",
            isAvailableNow = !quotaState.isAtLimit,
            requiresPaidPlanOrBackend = true,
            advisoryMessage = "Image models require Firebase Blaze billing enabled in your Firebase Console; Spark-only projects will return a quota/billing error cleanly without auto-upgrading."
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
        onProgress(MediaGenerationProgress("Preparing ${request.modelTier.displayName}...", 0.1f, 0))

        val sourceBitmap = if (request.mode.requiresSourceImage && request.sourceImageUri != null) {
            onProgress(MediaGenerationProgress("Loading & optimizing source image...", 0.2f, 1))
            loadBoundedBitmap(request.sourceImageUri)
                ?: throw IllegalStateException("Could not decode the selected input image.")
        } else {
            null
        }

        val styledInstruction = buildStyledImageInstruction(request)
        val timeoutMs = if (request.modelTier == ImageModelTier.GEMINI_3_PRO_IMAGE) 75_000L else 60_000L

        val outputBitmap = try {
            withTimeout(timeoutMs) {
                coroutineScope {
                    val ticker = launch {
                        var elapsed = 1
                        while (isActive) {
                            val pct = (0.25f + (elapsed.toFloat() / 45f) * 0.65f).coerceAtMost(0.92f)
                            onProgress(
                                MediaGenerationProgress(
                                    stageLabel = "Synthesizing ${request.style.label} image (${elapsed}s)...",
                                    progressFraction = pct,
                                    elapsedSeconds = elapsed
                                )
                            )
                            delay(1_000L)
                            elapsed++
                        }
                    }
                    try {
                        val config = generationConfig {
                            responseModalities = listOf(ResponseModality.IMAGE)
                            imageConfig = ImageConfig.builder()
                                .setAspectRatio(request.aspectRatio.firebaseAspectRatio)
                                .setImageSize(ImageSize.SIZE_1K)
                                .build()
                        }
                        check(FirebaseSafeInit.ensureInitialized(context)) {
                            FirebaseSafeInit.initializationError ?: "Default FirebaseApp is not initialized."
                        }
                        val model = Firebase.ai.generativeModel(
                            modelName = request.modelTier.modelId,
                            generationConfig = config
                        )
                        val response = if (sourceBitmap != null) {
                            model.generateContent(
                                content {
                                    image(sourceBitmap)
                                    text(styledInstruction)
                                }
                            )
                        } else {
                            model.generateContent(styledInstruction)
                        }
                        response.candidates.firstOrNull()
                            ?.content?.parts
                            ?.filterIsInstance<ImagePart>()
                            ?.firstOrNull()
                            ?.image
                            ?: throw IllegalStateException(
                                "Model did not return an image. It may have been blocked by safety filters or the prompt needs more detail."
                            )
                    } finally {
                        ticker.cancel()
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            throw IllegalStateException("Image generation timed out after ${timeoutMs / 1000}s. Try again or use a simpler prompt.")
        } catch (e: QuotaExceededException) {
            Log.w(TAG, "Quota / billing error during image generation", e)
            throw IllegalStateException(
                "Image generation quota or Blaze billing limit reached: ${e.localizedMessage ?: "Upgrade Firebase project to Blaze or try again later."}"
            )
        } catch (e: ServerException) {
            Log.e(TAG, "Firebase AI server error", e)
            throw IllegalStateException(e.localizedMessage ?: "Cloud image service returned a server error.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image generation error", e)
            throw IllegalStateException(e.localizedMessage ?: "Image generation failed.")
        }

        onProgress(MediaGenerationProgress("Saving high-res PNG preview...", 0.96f, 0))
        val outFile = saveBitmapToCachePng(outputBitmap, mediaId)
        val unitCost = String.format(Locale.US, "~$%.3f/img", request.modelTier.estimatedUnitUsd)

        return ImageGenerationOutput(
            bitmap = outputBitmap,
            localPngFile = outFile,
            mediaId = mediaId,
            providerId = providerId,
            modelName = request.modelTier.modelId,
            resolution = request.aspectRatio.resolutionLabel,
            estimatedCostNote = "${request.modelTier.displayName} ($unitCost)"
        )
    }

    private suspend fun loadBoundedBitmap(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val maxDim = 1536
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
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
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext null
            if (raw.width <= maxDim && raw.height <= maxDim) {
                raw
            } else {
                val scale = maxDim.toFloat() / maxOf(raw.width, raw.height).toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * scale).toInt().coerceAtLeast(1),
                    (raw.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== raw) raw.recycle()
                scaled
            }
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun saveBitmapToCachePng(bitmap: Bitmap, mediaId: String): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "mira_studio").apply { mkdirs() }
        val file = File(dir, "$mediaId.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        file
    }

    companion object {
        fun buildStyledImageInstruction(request: ImageGenerationRequest): String {
            val basePrompt = request.prompt.trim()
            val styleNote = request.style.promptDirective
            return when (request.mode) {
                ImageGenerationMode.TEXT_TO_IMAGE ->
                    "$basePrompt. Visual style: $styleNote."
                ImageGenerationMode.IMAGE_TO_IMAGE ->
                    "Transform and reimagine this reference image according to: $basePrompt. Apply visual style: $styleNote."
                ImageGenerationMode.IMAGE_EDIT ->
                    "Edit the provided image strictly following these instructions: $basePrompt. Maintain consistent lighting and apply $styleNote aesthetic where appropriate."
            }
        }
    }
}
