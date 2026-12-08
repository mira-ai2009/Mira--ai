package com.example.studio

import com.example.data.preferences.SparkQuotaState

/**
 * Modular contract for plugging in any Cloud Text-to-Image / Image-to-Image / Image-Edit API.
 */
interface ImageGenerationProvider {
    val providerId: String
    val displayName: String
    val supportedModes: Set<ImageGenerationMode>

    fun isConfigured(): Boolean
    fun unavailableReason(): String?
    fun estimateCost(request: ImageGenerationRequest, quotaState: SparkQuotaState): CostQuotaEstimate

    suspend fun generate(
        request: ImageGenerationRequest,
        onProgress: (MediaGenerationProgress) -> Unit
    ): ImageGenerationOutput
}

/**
 * Modular contract for plugging in any Cloud Text-to-Video / Image-to-Video / Video-Edit API.
 */
interface VideoGenerationProvider {
    val providerId: String
    val displayName: String
    val supportedModes: Set<VideoGenerationMode>

    fun isConfigured(): Boolean
    fun unavailableReason(): String?
    fun estimateCost(request: VideoGenerationRequest, quotaState: SparkQuotaState): CostQuotaEstimate

    suspend fun generate(
        request: VideoGenerationRequest,
        onProgress: (MediaGenerationProgress) -> Unit
    ): VideoGenerationOutput
}

/**
 * Central registry allowing additional cloud image/video providers to be registered dynamically
 * without changing Studio ViewModel or Compose UI code.
 */
class MediaProviderRegistry(
    initialImageProviders: List<ImageGenerationProvider> = emptyList(),
    initialVideoProviders: List<VideoGenerationProvider> = emptyList()
) {
    private val imageProviders = LinkedHashMap<String, ImageGenerationProvider>()
    private val videoProviders = LinkedHashMap<String, VideoGenerationProvider>()

    init {
        initialImageProviders.forEach { registerImageProvider(it) }
        initialVideoProviders.forEach { registerVideoProvider(it) }
    }

    fun registerImageProvider(provider: ImageGenerationProvider) {
        imageProviders[provider.providerId] = provider
    }

    fun registerVideoProvider(provider: VideoGenerationProvider) {
        videoProviders[provider.providerId] = provider
    }

    fun listImageProviders(): List<ImageGenerationProvider> = imageProviders.values.toList()

    fun listVideoProviders(): List<VideoGenerationProvider> = videoProviders.values.toList()

    fun getImageProvider(providerId: String?): ImageGenerationProvider? =
        providerId?.let { imageProviders[it] } ?: imageProviders.values.firstOrNull()

    fun getVideoProvider(providerId: String?): VideoGenerationProvider? =
        providerId?.let { videoProviders[it] } ?: videoProviders.values.firstOrNull()
}
