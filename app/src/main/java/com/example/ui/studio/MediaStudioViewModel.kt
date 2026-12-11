package com.example.ui.studio

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.network.NetworkConnectivityMonitor
import com.example.data.preferences.QuotaCheckResult
import com.example.data.preferences.SparkQuotaState
import com.example.data.preferences.SparkQuotaTracker
import com.example.data.repository.MiraFirestoreRepository
import com.example.data.storage.OptionalStorageSync
import com.example.data.storage.StudioMediaUploadResult
import com.example.studio.BackendHealthResult
import com.example.studio.BackendMediaConfig
import com.example.studio.CostQuotaEstimate
import com.example.studio.ImageAspectRatioOption
import com.example.studio.ImageGenerationMode
import com.example.studio.ImageGenerationRequest
import com.example.studio.ImageModelTier
import com.example.studio.MediaGenerationProgress
import com.example.studio.MediaProviderRegistry
import com.example.studio.SocialPlatform
import com.example.studio.SocialPublishOutcome
import com.example.studio.SocialShareManager
import com.example.studio.StudioDisplayMedia
import com.example.studio.StudioGenerationUiState
import com.example.studio.StudioMediaType
import com.example.studio.StudioStyle
import com.example.studio.VideoDurationOption
import com.example.studio.VideoGenerationMode
import com.example.studio.VideoGenerationRequest
import com.example.studio.VideoResolutionOption
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

private const val TAG = "MediaStudioViewModel"

enum class StudioTab(val label: String) {
    IMAGE("Image Studio"),
    VIDEO("Video Studio"),
    HISTORY("History")
}

class MediaStudioViewModel(
    private val appContext: Context,
    private val backendConfig: BackendMediaConfig,
    private val providerRegistry: MediaProviderRegistry,
    private val repository: MiraFirestoreRepository,
    private val storageSync: OptionalStorageSync,
    private val quotaTracker: SparkQuotaTracker,
    private val networkMonitor: NetworkConnectivityMonitor,
    private val currentUserId: String?,
    private val socialShareManager: SocialShareManager = SocialShareManager(
        appContext,
        backendConfig,
        repository
    )
) : ViewModel() {

    val backendEndpointUrl: String get() = backendConfig.baseUrl
    val backendProjectId: String get() = backendConfig.projectId

    val isAuthenticated: Boolean get() = !currentUserId.isNullOrBlank()
    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline

    private val _activeTab = MutableStateFlow(StudioTab.IMAGE)
    val activeTab: StateFlow<StudioTab> = _activeTab.asStateFlow()

    // Image Studio State
    private val _imageMode = MutableStateFlow(ImageGenerationMode.TEXT_TO_IMAGE)
    val imageMode: StateFlow<ImageGenerationMode> = _imageMode.asStateFlow()

    private val _imagePrompt = MutableStateFlow("")
    val imagePrompt: StateFlow<String> = _imagePrompt.asStateFlow()

    private val _imageStyle = MutableStateFlow(StudioStyle.PHOTOREALISTIC)
    val imageStyle: StateFlow<StudioStyle> = _imageStyle.asStateFlow()

    private val _imageAspectRatio = MutableStateFlow(ImageAspectRatioOption.SQUARE_1_1)
    val imageAspectRatio: StateFlow<ImageAspectRatioOption> = _imageAspectRatio.asStateFlow()

    private val _imageModelTier = MutableStateFlow(ImageModelTier.NANO_BANANA_2_1)
    val imageModelTier: StateFlow<ImageModelTier> = _imageModelTier.asStateFlow()

    private val _imageSourceUri = MutableStateFlow<Uri?>(null)
    val imageSourceUri: StateFlow<Uri?> = _imageSourceUri.asStateFlow()

    private val _selectedImageProviderId = MutableStateFlow(
        providerRegistry.listImageProviders().firstOrNull()?.providerId ?: "firebase_ai_image"
    )
    val selectedImageProviderId: StateFlow<String> = _selectedImageProviderId.asStateFlow()

    // Video Studio State
    private val _videoMode = MutableStateFlow(VideoGenerationMode.TEXT_TO_VIDEO)
    val videoMode: StateFlow<VideoGenerationMode> = _videoMode.asStateFlow()

    private val _videoPrompt = MutableStateFlow("")
    val videoPrompt: StateFlow<String> = _videoPrompt.asStateFlow()

    private val _videoStyle = MutableStateFlow(StudioStyle.CINEMATIC)
    val videoStyle: StateFlow<StudioStyle> = _videoStyle.asStateFlow()

    private val _videoDuration = MutableStateFlow(VideoDurationOption.SEC_5)
    val videoDuration: StateFlow<VideoDurationOption> = _videoDuration.asStateFlow()

    private val _videoResolution = MutableStateFlow(VideoResolutionOption.RES_720P)
    val videoResolution: StateFlow<VideoResolutionOption> = _videoResolution.asStateFlow()

    private val _videoSourceImageUri = MutableStateFlow<Uri?>(null)
    val videoSourceImageUri: StateFlow<Uri?> = _videoSourceImageUri.asStateFlow()

    private val _videoSourceVideoUri = MutableStateFlow<Uri?>(null)
    val videoSourceVideoUri: StateFlow<Uri?> = _videoSourceVideoUri.asStateFlow()

    private val _selectedVideoProviderId = MutableStateFlow(
        providerRegistry.listVideoProviders().firstOrNull()?.providerId ?: "backend_video_proxy"
    )
    val selectedVideoProviderId: StateFlow<String> = _selectedVideoProviderId.asStateFlow()

    private val _generationState = MutableStateFlow<StudioGenerationUiState>(StudioGenerationUiState.Idle)
    val generationState: StateFlow<StudioGenerationUiState> = _generationState.asStateFlow()

    private val _studioToast = MutableStateFlow<String?>(null)
    val studioToast: StateFlow<String?> = _studioToast.asStateFlow()

    private val _backendHealth = MutableStateFlow<BackendHealthResult?>(null)
    val backendHealth: StateFlow<BackendHealthResult?> = _backendHealth.asStateFlow()

    private val _isCheckingBackend = MutableStateFlow(false)
    val isCheckingBackend: StateFlow<Boolean> = _isCheckingBackend.asStateFlow()

    private val _sessionHistory = MutableStateFlow<List<StudioDisplayMedia>>(emptyList())

    val quotaState: StateFlow<SparkQuotaState> = quotaTracker.quotaState.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SparkQuotaState()
    )

    private val cloudHistory: StateFlow<List<StudioDisplayMedia>> = if (currentUserId != null) {
        repository.observeStudioMedia(currentUserId)
            .map { list -> list.map { StudioDisplayMedia.fromFirestore(it) } }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing studio history", error)
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())
    } else {
        MutableStateFlow(emptyList())
    }

    val historyItems: StateFlow<List<StudioDisplayMedia>> = combine(
        cloudHistory,
        _sessionHistory
    ) { cloud, session ->
        val cloudIds = cloud.map { it.id }.toSet()
        (session.filter { it.id !in cloudIds } + cloud).sortedByDescending { it.createdAtMillis }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val imageCostEstimate: StateFlow<CostQuotaEstimate> = combine(
        _imageMode,
        _imageStyle,
        _imageAspectRatio,
        _imageModelTier,
        _selectedImageProviderId,
        quotaState
    ) { arr ->
        val mode = arr[0] as ImageGenerationMode
        val style = arr[1] as StudioStyle
        val ratio = arr[2] as ImageAspectRatioOption
        val tier = arr[3] as ImageModelTier
        val providerId = arr[4] as String
        val quota = arr[5] as SparkQuotaState
        val provider = providerRegistry.getImageProvider(providerId)
        provider?.estimateCost(
            ImageGenerationRequest(mode, _imagePrompt.value, style, ratio, tier, _imageSourceUri.value),
            quota
        ) ?: CostQuotaEstimate(
            providerName = "Unregistered",
            tierLabel = "N/A",
            estimatedCostSummary = "No image provider registered",
            quotaStatusSummary = "Unavailable",
            isAvailableNow = false,
            requiresPaidPlanOrBackend = false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CostQuotaEstimate("Firebase AI Studio", "Nano Banana 2.1", "Est. ~$0.039/img", "", true, true)
    )

    val videoCostEstimate: StateFlow<CostQuotaEstimate> = combine(
        _videoMode,
        _videoStyle,
        _videoDuration,
        _videoResolution,
        _selectedVideoProviderId,
        quotaState
    ) { arr ->
        val mode = arr[0] as VideoGenerationMode
        val style = arr[1] as StudioStyle
        val duration = arr[2] as VideoDurationOption
        val res = arr[3] as VideoResolutionOption
        val providerId = arr[4] as String
        val quota = arr[5] as SparkQuotaState
        val provider = providerRegistry.getVideoProvider(providerId)
        provider?.estimateCost(
            VideoGenerationRequest(mode, _videoPrompt.value, style, duration, res, null, null),
            quota
        ) ?: CostQuotaEstimate(
            providerName = "Unregistered",
            tierLabel = "N/A",
            estimatedCostSummary = "No video provider registered",
            quotaStatusSummary = "Unavailable",
            isAvailableNow = false,
            requiresPaidPlanOrBackend = false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CostQuotaEstimate("Secure Cloud Video Backend", "5s • 720p MP4", "Configure backend", "", false, true)
    )

    private var activeJob: Job? = null

    fun selectTab(tab: StudioTab) {
        _activeTab.value = tab
    }

    fun setImageMode(mode: ImageGenerationMode) {
        _imageMode.value = mode
    }

    fun updateImagePrompt(text: String) {
        _imagePrompt.value = text.take(2000)
    }

    fun setImageStyle(style: StudioStyle) {
        _imageStyle.value = style
    }

    fun setImageAspectRatio(ratio: ImageAspectRatioOption) {
        _imageAspectRatio.value = ratio
    }

    fun setImageModelTier(tier: ImageModelTier) {
        _imageModelTier.value = tier
    }

    fun setImageSourceUri(uri: Uri?) {
        _imageSourceUri.value = uri
    }

    fun setVideoMode(mode: VideoGenerationMode) {
        _videoMode.value = mode
    }

    fun updateVideoPrompt(text: String) {
        _videoPrompt.value = text.take(2000)
    }

    fun setVideoStyle(style: StudioStyle) {
        _videoStyle.value = style
    }

    fun setVideoDuration(duration: VideoDurationOption) {
        _videoDuration.value = duration
    }

    fun setVideoResolution(resolution: VideoResolutionOption) {
        _videoResolution.value = resolution
    }

    fun setVideoSourceImageUri(uri: Uri?) {
        _videoSourceImageUri.value = uri
    }

    fun setVideoSourceVideoUri(uri: Uri?) {
        _videoSourceVideoUri.value = uri
    }

    fun listImageProviders() = providerRegistry.listImageProviders()
    fun listVideoProviders() = providerRegistry.listVideoProviders()

    fun selectImageProvider(providerId: String) {
        _selectedImageProviderId.value = providerId
    }

    fun selectVideoProvider(providerId: String) {
        _selectedVideoProviderId.value = providerId
    }

    fun checkBackendHealth() {
        if (_isCheckingBackend.value) return
        viewModelScope.launch {
            _isCheckingBackend.value = true
            try {
                _backendHealth.value = backendConfig.checkHealth()
            } finally {
                _isCheckingBackend.value = false
            }
        }
    }

    fun clearErrorOrResult() {
        _generationState.value = StudioGenerationUiState.Idle
    }

    fun clearToast() {
        _studioToast.value = null
    }

    fun cancelGeneration() {
        activeJob?.cancel()
        activeJob = null
        _generationState.value = StudioGenerationUiState.Idle
    }

    fun generateImage() {
        if (activeJob?.isActive == true) return
        val prompt = _imagePrompt.value.trim()
        val mode = _imageMode.value
        val sourceUri = _imageSourceUri.value

        if (prompt.isEmpty()) {
            _generationState.value = StudioGenerationUiState.Error("Enter a prompt describing the image or edit.")
            return
        }
        if (mode.requiresSourceImage && sourceUri == null) {
            _generationState.value = StudioGenerationUiState.Error("Select a source image first for ${mode.label}.")
            return
        }
        if (!isOnline.value) {
            _generationState.value = StudioGenerationUiState.Error("Internet connection is required for cloud AI image generation.")
            return
        }

        val provider = providerRegistry.getImageProvider(_selectedImageProviderId.value)
        if (provider == null || !provider.isConfigured()) {
            _generationState.value = StudioGenerationUiState.Error(
                provider?.unavailableReason() ?: "No configured image provider is available."
            )
            return
        }

        activeJob = viewModelScope.launch {
            when (val quota = quotaTracker.checkCanMakeAiRequest()) {
                is QuotaCheckResult.CooldownActive -> {
                    _studioToast.value = "Please wait ${quota.waitSeconds}s before the next generation."
                    return@launch
                }
                is QuotaCheckResult.DailyLimitReached -> {
                    _generationState.value = StudioGenerationUiState.Error(quota.reason)
                    return@launch
                }
                QuotaCheckResult.Allowed -> Unit
            }

            _generationState.value = StudioGenerationUiState.Generating(
                MediaGenerationProgress("Initializing ${provider.displayName}...", 0.05f, 0)
            )
            try {
                quotaTracker.recordAiRequest()
                val req = ImageGenerationRequest(
                    mode = mode,
                    prompt = prompt,
                    style = _imageStyle.value,
                    aspectRatio = _imageAspectRatio.value,
                    modelTier = _imageModelTier.value,
                    sourceImageUri = sourceUri
                )
                val output = provider.generate(req) { prog ->
                    _generationState.value = StudioGenerationUiState.Generating(prog)
                }

                val localUri = Uri.fromFile(output.localPngFile).toString()
                var storagePath: String? = null
                var downloadUrl: String? = null
                var note: String? = null
                var synced = false

                val uid = currentUserId
                if (!uid.isNullOrBlank()) {
                    _generationState.value = StudioGenerationUiState.Generating(
                        MediaGenerationProgress("Saving to Firebase Storage & Firestore...", 0.98f, 0)
                    )
                    when (
                        val uploadRes = storageSync.tryUploadStudioMediaFile(
                            userId = uid,
                            mediaId = output.mediaId,
                            file = output.localPngFile,
                            mimeType = "image/png",
                            extension = "png"
                        )
                    ) {
                        is StudioMediaUploadResult.Uploaded -> {
                            storagePath = uploadRes.storagePath
                            downloadUrl = uploadRes.downloadUrl
                        }
                        is StudioMediaUploadResult.LocalFallbackOnly -> {
                            note = uploadRes.reason
                        }
                    }

                    val dbSave = repository.saveStudioMedia(
                        userId = uid,
                        mediaId = output.mediaId,
                        mediaType = StudioMediaType.IMAGE.code,
                        mode = mode.code,
                        prompt = prompt,
                        style = _imageStyle.value.code,
                        providerId = output.providerId,
                        modelName = output.modelName,
                        storagePath = storagePath,
                        downloadUrl = downloadUrl,
                        localFileUri = localUri,
                        durationSeconds = 0,
                        resolution = output.resolution,
                        estimatedCostNote = output.estimatedCostNote
                    )
                    synced = dbSave.isSuccess
                    if (dbSave.isFailure && note == null) {
                        note = dbSave.exceptionOrNull()?.localizedMessage
                    }
                } else {
                    note = "Guest mode: sign in with Google to save images to Firebase Storage & cloud history."
                }

                val displayItem = StudioDisplayMedia(
                    id = output.mediaId,
                    mediaType = StudioMediaType.IMAGE,
                    modeCode = mode.code,
                    prompt = prompt,
                    styleCode = _imageStyle.value.code,
                    providerId = output.providerId,
                    modelName = output.modelName,
                    resolution = output.resolution,
                    durationSeconds = 0,
                    estimatedCostNote = output.estimatedCostNote,
                    localFileUri = localUri,
                    downloadUrl = downloadUrl,
                    storagePath = storagePath,
                    isSyncedToCloud = synced,
                    createdAtMillis = System.currentTimeMillis()
                )
                _sessionHistory.value = listOf(displayItem) + _sessionHistory.value
                _generationState.value = StudioGenerationUiState.ImageSuccess(displayItem, output.bitmap, note)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image studio generation failed", e)
                _generationState.value = StudioGenerationUiState.Error(
                    e.localizedMessage ?: "Image generation failed."
                )
            }
        }
    }

    fun generateVideo() {
        if (activeJob?.isActive == true) return
        val prompt = _videoPrompt.value.trim()
        val mode = _videoMode.value
        val sourceImg = _videoSourceImageUri.value
        val sourceVid = _videoSourceVideoUri.value

        if (prompt.isEmpty()) {
            _generationState.value = StudioGenerationUiState.Error("Enter a prompt describing the video scene or edit.")
            return
        }
        if (mode.requiresSourceImage && sourceImg == null) {
            _generationState.value = StudioGenerationUiState.Error("Select a source image first for Image-to-Video.")
            return
        }
        if (mode.requiresSourceVideo && sourceVid == null) {
            _generationState.value = StudioGenerationUiState.Error("Select an MP4 clip first for AI Video Edit.")
            return
        }
        if (!isOnline.value) {
            _generationState.value = StudioGenerationUiState.Error("Internet connection is required for cloud AI video generation.")
            return
        }

        val provider = providerRegistry.getVideoProvider(_selectedVideoProviderId.value)
        if (provider == null || !provider.isConfigured()) {
            _generationState.value = StudioGenerationUiState.Error(
                provider?.unavailableReason() ?: "No configured cloud video backend is available."
            )
            return
        }

        activeJob = viewModelScope.launch {
            when (val quota = quotaTracker.checkCanMakeAiRequest()) {
                is QuotaCheckResult.CooldownActive -> {
                    _studioToast.value = "Please wait ${quota.waitSeconds}s before the next generation."
                    return@launch
                }
                is QuotaCheckResult.DailyLimitReached -> {
                    _generationState.value = StudioGenerationUiState.Error(quota.reason)
                    return@launch
                }
                QuotaCheckResult.Allowed -> Unit
            }

            _generationState.value = StudioGenerationUiState.Generating(
                MediaGenerationProgress("Connecting to ${provider.displayName}...", 0.05f, 0)
            )
            try {
                quotaTracker.recordAiRequest()
                val req = VideoGenerationRequest(
                    mode = mode,
                    prompt = prompt,
                    style = _videoStyle.value,
                    duration = _videoDuration.value,
                    resolution = _videoResolution.value,
                    sourceImageUri = sourceImg,
                    sourceVideoUri = sourceVid
                )
                val output = provider.generate(req) { prog ->
                    _generationState.value = StudioGenerationUiState.Generating(prog)
                }

                val localUri = Uri.fromFile(output.localMp4File).toString()
                var storagePath: String? = null
                var downloadUrl: String? = output.remoteVideoUrl
                var note: String? = null
                var synced = false

                val uid = currentUserId
                if (!uid.isNullOrBlank()) {
                    _generationState.value = StudioGenerationUiState.Generating(
                        MediaGenerationProgress("Saving video to Firebase Storage & Firestore...", 0.98f, 0)
                    )
                    when (
                        val uploadRes = storageSync.tryUploadStudioMediaFile(
                            userId = uid,
                            mediaId = output.mediaId,
                            file = output.localMp4File,
                            mimeType = "video/mp4",
                            extension = "mp4"
                        )
                    ) {
                        is StudioMediaUploadResult.Uploaded -> {
                            storagePath = uploadRes.storagePath
                            downloadUrl = uploadRes.downloadUrl
                        }
                        is StudioMediaUploadResult.LocalFallbackOnly -> {
                            note = uploadRes.reason
                        }
                    }

                    val dbSave = repository.saveStudioMedia(
                        userId = uid,
                        mediaId = output.mediaId,
                        mediaType = StudioMediaType.VIDEO.code,
                        mode = mode.code,
                        prompt = prompt,
                        style = _videoStyle.value.code,
                        providerId = output.providerId,
                        modelName = output.modelName,
                        storagePath = storagePath,
                        downloadUrl = downloadUrl,
                        localFileUri = localUri,
                        durationSeconds = output.durationSeconds,
                        resolution = output.resolution,
                        estimatedCostNote = output.estimatedCostNote
                    )
                    synced = dbSave.isSuccess
                    if (dbSave.isFailure && note == null) {
                        note = dbSave.exceptionOrNull()?.localizedMessage
                    }
                } else {
                    note = "Guest mode: sign in with Google to save video metadata & backups to cloud history."
                }

                val displayItem = StudioDisplayMedia(
                    id = output.mediaId,
                    mediaType = StudioMediaType.VIDEO,
                    modeCode = mode.code,
                    prompt = prompt,
                    styleCode = _videoStyle.value.code,
                    providerId = output.providerId,
                    modelName = output.modelName,
                    resolution = output.resolution,
                    durationSeconds = output.durationSeconds,
                    estimatedCostNote = output.estimatedCostNote,
                    localFileUri = localUri,
                    downloadUrl = downloadUrl,
                    storagePath = storagePath,
                    isSyncedToCloud = synced,
                    createdAtMillis = System.currentTimeMillis()
                )
                _sessionHistory.value = listOf(displayItem) + _sessionHistory.value
                _generationState.value = StudioGenerationUiState.VideoSuccess(displayItem, note)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Video studio generation failed", e)
                _generationState.value = StudioGenerationUiState.Error(
                    e.localizedMessage ?: "Video generation failed."
                )
            }
        }
    }

    fun sendGeneratedImageToEdit(item: StudioDisplayMedia) {
        val uriStr = item.localFileUri ?: item.downloadUrl ?: return
        _imageSourceUri.value = Uri.parse(uriStr)
        _imageMode.value = ImageGenerationMode.IMAGE_EDIT
        _imageStyle.value = StudioStyle.fromCode(item.styleCode)
        _imagePrompt.value = ""
        _activeTab.value = StudioTab.IMAGE
        _generationState.value = StudioGenerationUiState.Idle
    }

    fun sendGeneratedImageToVideo(item: StudioDisplayMedia) {
        val uriStr = item.localFileUri ?: item.downloadUrl ?: return
        _videoSourceImageUri.value = Uri.parse(uriStr)
        _videoMode.value = VideoGenerationMode.IMAGE_TO_VIDEO
        _videoStyle.value = StudioStyle.fromCode(item.styleCode)
        _videoPrompt.value = "Smooth cinematic camera motion bringing this scene to life"
        _activeTab.value = StudioTab.VIDEO
        _generationState.value = StudioGenerationUiState.Idle
    }

    fun reuseHistoryItem(item: StudioDisplayMedia) {
        if (item.mediaType == StudioMediaType.IMAGE) {
            _imagePrompt.value = item.prompt
            _imageStyle.value = StudioStyle.fromCode(item.styleCode)
            _activeTab.value = StudioTab.IMAGE
        } else {
            _videoPrompt.value = item.prompt
            _videoStyle.value = StudioStyle.fromCode(item.styleCode)
            _activeTab.value = StudioTab.VIDEO
        }
    }

    fun deleteHistoryItem(item: StudioDisplayMedia) {
        _sessionHistory.value = _sessionHistory.value.filterNot { it.id == item.id }
        val uid = currentUserId ?: return
        if (item.isSyncedToCloud) {
            viewModelScope.launch {
                val res = repository.deleteStudioMedia(uid, item.id)
                if (res.isFailure) {
                    _studioToast.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to remove item"
                }
            }
        }
    }

    suspend fun writeMediaToOutputStream(
        item: StudioDisplayMedia,
        bitmapFallback: Bitmap?,
        out: OutputStream
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val localPath = item.localFileUri?.let { Uri.parse(it).path }
            val localFile = localPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
            if (localFile != null) {
                localFile.inputStream().use { input -> input.copyTo(out) }
                return@runCatching
            }
            if (item.mediaType == StudioMediaType.IMAGE && bitmapFallback != null) {
                bitmapFallback.compress(Bitmap.CompressFormat.PNG, 100, out)
                return@runCatching
            }
            val remote = item.downloadUrl?.takeIf { it.startsWith("http") }
                ?: error("Media file is no longer cached locally and has no download URL.")
            val req = Request.Builder().url(remote).get().build()
            OkHttpClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code})")
                val stream = resp.body?.byteStream() ?: error("Empty download body")
                stream.use { it.copyTo(out) }
            }
            Unit
        }
    }

    suspend fun prepareApprovedSocialPublish(
        item: StudioDisplayMedia,
        bitmapFallback: Bitmap?,
        platform: SocialPlatform,
        caption: String,
        userApproved: Boolean
    ): Result<SocialPublishOutcome> = runCatching {
        socialShareManager.approveAndPrepareShareIntent(
            item = item,
            bitmapFallback = bitmapFallback,
            platform = platform,
            caption = caption,
            userApproved = userApproved,
            currentUserId = currentUserId
        )
    }

    override fun onCleared() {
        super.onCleared()
        activeJob?.cancel()
        networkMonitor.release()
    }
}
