package com.example

import com.example.data.preferences.SparkQuotaState
import com.example.studio.BackendMediaConfig
import com.example.studio.BackendVideoProvider
import com.example.studio.CostQuotaEstimate
import com.example.studio.FirebaseImageProvider
import com.example.studio.ImageAspectRatioOption
import com.example.studio.ImageGenerationMode
import com.example.studio.ImageGenerationOutput
import com.example.studio.ImageGenerationProvider
import com.example.studio.ImageGenerationRequest
import com.example.studio.ImageModelTier
import com.example.studio.MediaGenerationProgress
import com.example.studio.MediaProviderRegistry
import com.example.studio.SocialPlatform
import com.example.studio.StudioStyle
import com.example.studio.VideoDurationOption
import com.example.studio.VideoGenerationMode
import com.example.studio.VideoResolutionOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioModelsTest {

    @Test
    fun `video duration and resolution options match exact studio specs`() {
        assertEquals(
            listOf(5, 10, 15, 20, 25, 30),
            VideoDurationOption.entries.map { it.seconds }
        )
        assertEquals(
            listOf("240p", "360p", "480p", "720p", "1080p"),
            VideoResolutionOption.entries.map { it.label }
        )
    }

    @Test
    fun `backend functions endpoint auto-derives from Firebase project id`() {
        assertEquals("", BackendMediaConfig.buildFunctionsBaseUrl("   "))
        assertEquals(
            "https://us-central1-gen-lang-client-0615091721.cloudfunctions.net/miraMediaApi",
            BackendMediaConfig.buildFunctionsBaseUrl("gen-lang-client-0615091721")
        )
    }

    @Test
    fun `video cost scales monotonically with duration and resolution`() {
        val cost5s240p = BackendVideoProvider.estimateVideoUsd(VideoDurationOption.SEC_5, VideoResolutionOption.RES_240P)
        val cost15s720p = BackendVideoProvider.estimateVideoUsd(VideoDurationOption.SEC_15, VideoResolutionOption.RES_720P)
        val cost30s1080p = BackendVideoProvider.estimateVideoUsd(VideoDurationOption.SEC_30, VideoResolutionOption.RES_1080P)
        assertTrue(cost5s240p < cost15s720p)
        assertTrue(cost15s720p < cost30s1080p)
    }

    @Test
    fun `styled image prompt includes mode and style directive`() {
        val req = ImageGenerationRequest(
            mode = ImageGenerationMode.IMAGE_EDIT,
            prompt = "Replace background with aurora borealis",
            style = StudioStyle.CINEMATIC,
            aspectRatio = ImageAspectRatioOption.LANDSCAPE_16_9,
            modelTier = ImageModelTier.NANO_BANANA_2_1
        )
        val prompt = FirebaseImageProvider.buildStyledImageInstruction(req)
        assertTrue(prompt.contains("aurora borealis"))
        assertTrue(prompt.contains("cinematic", ignoreCase = true))
        assertTrue(prompt.contains("Edit", ignoreCase = true))
    }

    @Test
    fun `modular provider registry allows registering future providers`() {
        val customProvider = object : ImageGenerationProvider {
            override val providerId = "custom_flux_api"
            override val displayName = "Custom Flux API"
            override val supportedModes = setOf(ImageGenerationMode.TEXT_TO_IMAGE)
            override fun isConfigured() = true
            override fun unavailableReason(): String? = null
            override fun estimateCost(request: ImageGenerationRequest, quotaState: SparkQuotaState) =
                CostQuotaEstimate(displayName, "Custom", "Custom", "OK", true, false)

            override suspend fun generate(
                request: ImageGenerationRequest,
                onProgress: (MediaGenerationProgress) -> Unit
            ): ImageGenerationOutput = error("Not executed in unit test")
        }

        val registry = MediaProviderRegistry()
        registry.registerImageProvider(customProvider)
        assertEquals(1, registry.listImageProviders().size)
        assertEquals("Custom Flux API", registry.getImageProvider("custom_flux_api")?.displayName)
    }

    @Test
    fun `social platform codes match backend and Firestore security allowlist`() {
        assertEquals(
            setOf("instagram", "youtube", "x_twitter", "linkedin", "tiktok", "android_share"),
            SocialPlatform.entries.map { it.code }.toSet()
        )
    }
}
