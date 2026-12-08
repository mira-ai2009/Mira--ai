package com.example.studio

import android.graphics.Bitmap
import android.net.Uri
import com.example.data.model.StudioMediaItem
import com.google.firebase.ai.type.AspectRatio
import java.io.File

enum class StudioMediaType(val code: String, val label: String) {
    IMAGE("image", "Image"),
    VIDEO("video", "Video")
}

enum class ImageGenerationMode(
    val code: String,
    val label: String,
    val description: String,
    val requiresSourceImage: Boolean
) {
    TEXT_TO_IMAGE(
        code = "text_to_image",
        label = "Text to Image",
        description = "Create original artwork or photography from a prompt.",
        requiresSourceImage = false
    ),
    IMAGE_TO_IMAGE(
        code = "image_to_image",
        label = "Image to Image",
        description = "Transform or restyle a reference photo into a new look.",
        requiresSourceImage = true
    ),
    IMAGE_EDIT(
        code = "image_edit",
        label = "Image Edit",
        description = "Add, remove, or modify details inside an existing image.",
        requiresSourceImage = true
    )
}

enum class VideoGenerationMode(
    val code: String,
    val label: String,
    val description: String,
    val requiresSourceImage: Boolean,
    val requiresSourceVideo: Boolean
) {
    TEXT_TO_VIDEO(
        code = "text_to_video",
        label = "Text to Video",
        description = "Generate an MP4 clip directly from a scene description.",
        requiresSourceImage = false,
        requiresSourceVideo = false
    ),
    IMAGE_TO_VIDEO(
        code = "image_to_video",
        label = "Image to Video",
        description = "Animate a still photo into smooth cinematic motion.",
        requiresSourceImage = true,
        requiresSourceVideo = false
    ),
    VIDEO_EDIT(
        code = "video_edit",
        label = "AI Video Edit",
        description = "Restyle, enhance, or edit an existing MP4 clip.",
        requiresSourceImage = false,
        requiresSourceVideo = true
    )
}

enum class StudioStyle(
    val code: String,
    val label: String,
    val promptDirective: String
) {
    PHOTOREALISTIC(
        code = "photorealistic",
        label = "Photorealistic",
        promptDirective = "photorealistic ultra-detailed photography, natural lighting, crisp lens optics"
    ),
    CINEMATIC(
        code = "cinematic",
        label = "Cinematic",
        promptDirective = "cinematic film still, anamorphic depth of field, dramatic color grading"
    ),
    DIGITAL_ART(
        code = "digital_art",
        label = "Digital Art",
        promptDirective = "polished contemporary digital illustration, rich textures, cohesive composition"
    ),
    ANIME(
        code = "anime",
        label = "Anime",
        promptDirective = "high-detail Japanese anime key visual aesthetic, expressive linework, atmospheric lighting"
    ),
    RENDER_3D(
        code = "3d_render",
        label = "3D Render",
        promptDirective = "studio 3D octane render style, physically based materials, soft global illumination"
    ),
    WATERCOLOR(
        code = "watercolor",
        label = "Watercolor",
        promptDirective = "fine watercolor and ink illustration on textured cold-press paper, soft pigment blooms"
    ),
    CYBERPUNK(
        code = "cyberpunk",
        label = "Cyberpunk",
        promptDirective = "futuristic neon cyberpunk atmosphere, wet reflective surfaces, moody cyan and violet highlights"
    ),
    MINIMAL_VECTOR(
        code = "minimal_vector",
        label = "Minimal Vector",
        promptDirective = "clean modern minimalist vector art, bold geometric shapes, balanced negative space"
    );

    companion object {
        fun fromCode(code: String): StudioStyle =
            entries.firstOrNull { it.code == code } ?: PHOTOREALISTIC
    }
}

enum class ImageAspectRatioOption(
    val code: String,
    val label: String,
    val resolutionLabel: String,
    val firebaseAspectRatio: AspectRatio
) {
    SQUARE_1_1("1:1", "1:1 Square", "1024x1024", AspectRatio.SQUARE_1x1),
    LANDSCAPE_16_9("16:9", "16:9 Wide", "1344x768", AspectRatio.LANDSCAPE_16x9),
    PORTRAIT_9_16("9:16", "9:16 Vertical", "768x1344", AspectRatio.PORTRAIT_9x16)
}

enum class ImageModelTier(
    val modelId: String,
    val displayName: String,
    val estimatedUnitUsd: Double,
    val planRequirement: String
) {
    NANO_BANANA_2_1(
        modelId = "gemini-nano-banana-2.1",
        displayName = "Nano Banana 2.1 (Fast)",
        estimatedUnitUsd = 0.039,
        planRequirement = "Firebase Blaze pay-as-you-go required"
    ),
    GEMINI_3_PRO_IMAGE(
        modelId = "gemini-3-pro-image",
        displayName = "Gemini 3 Pro Image (Studio)",
        estimatedUnitUsd = 0.075,
        planRequirement = "Firebase Blaze pay-as-you-go required"
    )
}

enum class VideoDurationOption(val seconds: Int, val label: String) {
    SEC_5(5, "5s"),
    SEC_10(10, "10s"),
    SEC_15(15, "15s"),
    SEC_20(20, "20s"),
    SEC_25(25, "25s"),
    SEC_30(30, "30s")
}

enum class VideoResolutionOption(
    val label: String,
    val width: Int,
    val height: Int,
    val costMultiplier: Double
) {
    RES_240P("240p", 426, 240, 0.45),
    RES_360P("360p", 640, 360, 0.65),
    RES_480P("480p", 854, 480, 0.85),
    RES_720P("720p", 1280, 720, 1.00),
    RES_1080P("1080p", 1920, 1080, 1.45)
}

data class CostQuotaEstimate(
    val providerName: String,
    val tierLabel: String,
    val estimatedCostSummary: String,
    val quotaStatusSummary: String,
    val isAvailableNow: Boolean,
    val requiresPaidPlanOrBackend: Boolean,
    val advisoryMessage: String? = null
)

data class MediaGenerationProgress(
    val stageLabel: String,
    val progressFraction: Float? = null,
    val elapsedSeconds: Int = 0
)

data class ImageGenerationRequest(
    val mode: ImageGenerationMode,
    val prompt: String,
    val style: StudioStyle,
    val aspectRatio: ImageAspectRatioOption,
    val modelTier: ImageModelTier,
    val sourceImageUri: Uri? = null
)

data class VideoGenerationRequest(
    val mode: VideoGenerationMode,
    val prompt: String,
    val style: StudioStyle,
    val duration: VideoDurationOption,
    val resolution: VideoResolutionOption,
    val sourceImageUri: Uri? = null,
    val sourceVideoUri: Uri? = null
)

data class ImageGenerationOutput(
    val bitmap: Bitmap,
    val localPngFile: File,
    val mediaId: String,
    val providerId: String,
    val modelName: String,
    val resolution: String,
    val estimatedCostNote: String
)

data class VideoGenerationOutput(
    val localMp4File: File,
    val remoteVideoUrl: String?,
    val mediaId: String,
    val providerId: String,
    val modelName: String,
    val durationSeconds: Int,
    val resolution: String,
    val estimatedCostNote: String
)

data class StudioDisplayMedia(
    val id: String,
    val mediaType: StudioMediaType,
    val modeCode: String,
    val prompt: String,
    val styleCode: String,
    val providerId: String,
    val modelName: String,
    val resolution: String,
    val durationSeconds: Int,
    val estimatedCostNote: String,
    val localFileUri: String?,
    val downloadUrl: String?,
    val storagePath: String?,
    val isSyncedToCloud: Boolean,
    val createdAtMillis: Long
) {
    fun bestPlaybackOrPreviewUri(): String? =
        localFileUri?.takeIf { it.isNotBlank() } ?: downloadUrl?.takeIf { it.isNotBlank() }

    companion object {
        fun fromFirestore(item: StudioMediaItem): StudioDisplayMedia = StudioDisplayMedia(
            id = item.id,
            mediaType = if (item.mediaType == "video") StudioMediaType.VIDEO else StudioMediaType.IMAGE,
            modeCode = item.mode,
            prompt = item.prompt,
            styleCode = item.style,
            providerId = item.providerId,
            modelName = item.modelName,
            resolution = item.resolution,
            durationSeconds = item.durationSeconds.toInt(),
            estimatedCostNote = item.estimatedCostNote,
            localFileUri = item.localFileUri,
            downloadUrl = item.downloadUrl,
            storagePath = item.storagePath,
            isSyncedToCloud = true,
            createdAtMillis = item.createdAt?.toDate()?.time ?: System.currentTimeMillis()
        )
    }
}

sealed interface StudioGenerationUiState {
    data object Idle : StudioGenerationUiState
    data class Generating(val progress: MediaGenerationProgress) : StudioGenerationUiState
    data class ImageSuccess(
        val media: StudioDisplayMedia,
        val bitmap: Bitmap,
        val storageNote: String? = null
    ) : StudioGenerationUiState

    data class VideoSuccess(
        val media: StudioDisplayMedia,
        val storageNote: String? = null
    ) : StudioGenerationUiState

    data class Error(val message: String) : StudioGenerationUiState
}
