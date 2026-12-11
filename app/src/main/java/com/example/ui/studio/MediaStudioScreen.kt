package com.example.ui.studio

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.example.R
import com.example.data.network.NetworkConnectivityMonitor
import com.example.data.preferences.SparkQuotaTracker
import com.example.data.repository.MiraFirestoreRepository
import com.example.data.storage.OptionalStorageSync
import com.example.firebase.FirebaseSafeInit
import com.example.studio.BackendHealthResult
import com.example.studio.BackendImageProvider
import com.example.studio.BackendMediaConfig
import com.example.studio.BackendVideoProvider
import com.example.studio.CostQuotaEstimate
import com.example.studio.FirebaseImageProvider
import com.example.studio.ImageAspectRatioOption
import com.example.studio.ImageGenerationMode
import com.example.studio.ImageModelTier
import com.example.studio.MediaProviderRegistry
import com.example.studio.SocialPlatform
import com.example.studio.StudioDisplayMedia
import com.example.studio.StudioGenerationUiState
import com.example.studio.StudioMediaType
import com.example.studio.StudioStyle
import com.example.studio.VideoDurationOption
import com.example.studio.VideoGenerationMode
import com.example.studio.VideoResolutionOption
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaStudioScreen(
    currentUserId: String?,
    onBackToChat: () -> Unit,
    onRequestSignIn: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: MediaStudioViewModel = viewModel(
        key = "studio_${currentUserId ?: "guest"}",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = runCatching { app.getString(R.string.firestore_database_id) }.getOrDefault("")
                val db = FirebaseSafeInit.safeFirestore(app, dbId)
                val authInstance = FirebaseSafeInit.safeAuth(app)
                val repo = MiraFirestoreRepository(db, authInstance)
                val quotaTracker = SparkQuotaTracker(app)
                val storageSync = OptionalStorageSync(quotaTracker, app)
                val networkMonitor = NetworkConnectivityMonitor(app)
                val backendConfig = BackendMediaConfig(app)
                val registry = MediaProviderRegistry(
                    initialImageProviders = listOf(
                        FirebaseImageProvider(app),
                        BackendImageProvider(app, backendConfig)
                    ),
                    initialVideoProviders = listOf(
                        BackendVideoProvider(app, backendConfig)
                    )
                )
                MediaStudioViewModel(
                    appContext = app,
                    backendConfig = backendConfig,
                    providerRegistry = registry,
                    repository = repo,
                    storageSync = storageSync,
                    quotaTracker = quotaTracker,
                    networkMonitor = networkMonitor,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val imageMode by viewModel.imageMode.collectAsStateWithLifecycle()
    val imagePrompt by viewModel.imagePrompt.collectAsStateWithLifecycle()
    val imageStyle by viewModel.imageStyle.collectAsStateWithLifecycle()
    val imageAspectRatio by viewModel.imageAspectRatio.collectAsStateWithLifecycle()
    val imageModelTier by viewModel.imageModelTier.collectAsStateWithLifecycle()
    val imageSourceUri by viewModel.imageSourceUri.collectAsStateWithLifecycle()
    val imageCostEstimate by viewModel.imageCostEstimate.collectAsStateWithLifecycle()

    val videoMode by viewModel.videoMode.collectAsStateWithLifecycle()
    val videoPrompt by viewModel.videoPrompt.collectAsStateWithLifecycle()
    val videoStyle by viewModel.videoStyle.collectAsStateWithLifecycle()
    val videoDuration by viewModel.videoDuration.collectAsStateWithLifecycle()
    val videoResolution by viewModel.videoResolution.collectAsStateWithLifecycle()
    val videoSourceImageUri by viewModel.videoSourceImageUri.collectAsStateWithLifecycle()
    val videoSourceVideoUri by viewModel.videoSourceVideoUri.collectAsStateWithLifecycle()
    val videoCostEstimate by viewModel.videoCostEstimate.collectAsStateWithLifecycle()

    val generationState by viewModel.generationState.collectAsStateWithLifecycle()
    val historyItems by viewModel.historyItems.collectAsStateWithLifecycle()
    val studioToast by viewModel.studioToast.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val selectedImageProviderId by viewModel.selectedImageProviderId.collectAsStateWithLifecycle()
    val backendHealth by viewModel.backendHealth.collectAsStateWithLifecycle()
    val isCheckingBackend by viewModel.isCheckingBackend.collectAsStateWithLifecycle()

    var pendingDownloadItem by remember { mutableStateOf<Pair<StudioDisplayMedia, android.graphics.Bitmap?>?>(null) }
    var pendingSocialPublishItem by remember { mutableStateOf<Pair<StudioDisplayMedia, android.graphics.Bitmap?>?>(null) }
    var previewModalItem by remember { mutableStateOf<StudioDisplayMedia?>(null) }
    var historyFilter by remember { mutableStateOf<StudioMediaType?>(null) }

    val clipboardManager = LocalClipboardManager.current
    val onCopyResultUrl: (String) -> Unit = { url ->
        clipboardManager.setText(AnnotatedString(url))
        scope.launch {
            snackbarHostState.showSnackbar("Result URL copied to clipboard")
        }
    }

    BackHandler {
        if (pendingSocialPublishItem != null) {
            pendingSocialPublishItem = null
        } else if (previewModalItem != null) {
            previewModalItem = null
        } else {
            onBackToChat()
        }
    }

    LaunchedEffect(studioToast) {
        val msg = studioToast
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    val imageSourcePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                if (activeTab == StudioTab.IMAGE) {
                    viewModel.setImageSourceUri(uri)
                } else {
                    viewModel.setVideoSourceImageUri(uri)
                }
            }
        }
    )

    val videoSourcePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.setVideoSourceVideoUri(uri)
            }
        }
    )

    val exportPngLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png"),
        onResult = { uri ->
            val target = pendingDownloadItem
            pendingDownloadItem = null
            if (uri != null && target != null) {
                scope.launch {
                    val outcome = runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            viewModel.writeMediaToOutputStream(target.first, target.second, out).getOrThrow()
                        } ?: error("Cannot write PNG file")
                    }
                    snackbarHostState.showSnackbar(
                        if (outcome.isSuccess) "Image saved as PNG"
                        else "PNG export failed: ${outcome.exceptionOrNull()?.localizedMessage}"
                    )
                }
            }
        }
    )

    val exportMp4Launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4"),
        onResult = { uri ->
            val target = pendingDownloadItem
            pendingDownloadItem = null
            if (uri != null && target != null) {
                scope.launch {
                    val outcome = runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            viewModel.writeMediaToOutputStream(target.first, null, out).getOrThrow()
                        } ?: error("Cannot write MP4 file")
                    }
                    snackbarHostState.showSnackbar(
                        if (outcome.isSuccess) "Video exported as MP4"
                        else "MP4 export failed: ${outcome.exceptionOrNull()?.localizedMessage}"
                    )
                }
            }
        }
    )

    val safeStudioLaunch: (String, () -> Unit) -> Unit = { fallbackMessage, action ->
        runCatching { action() }.onFailure { err ->
            scope.launch {
                snackbarHostState.showSnackbar("$fallbackMessage: ${err.localizedMessage ?: "Unsupported on this device"}")
            }
        }
    }

    val triggerDownload: (StudioDisplayMedia, android.graphics.Bitmap?) -> Unit = { item, bmp ->
        pendingDownloadItem = item to bmp
        val base = "mira_${item.id.take(12)}"
        if (item.mediaType == StudioMediaType.IMAGE) {
            safeStudioLaunch("Unable to open PNG saver") {
                exportPngLauncher.launch("$base.png")
            }
        } else {
            safeStudioLaunch("Unable to open MP4 saver") {
                exportMp4Launcher.launch("$base.mp4")
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBackToChat,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("studio_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to Mira Chat"
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "MIRA Media Studio",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isOnline) "Cloud Image & Video Generation" else "Offline — Internet Required",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        }
                        if (!viewModel.isAuthenticated) {
                            OutlinedButton(
                                onClick = {
                                    onRequestSignIn("Sign in with Google to save generated images & videos in Firebase Storage and Firestore history.")
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .height(40.dp)
                                    .testTag("studio_sign_in_button")
                            ) {
                                Text("Cloud Sync", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    TabRow(selectedTabIndex = activeTab.ordinal) {
                        StudioTab.entries.forEach { tab ->
                            Tab(
                                selected = activeTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                text = {
                                    Text(
                                        text = when (tab) {
                                            StudioTab.IMAGE -> "Image"
                                            StudioTab.VIDEO -> "Video"
                                            StudioTab.HISTORY -> "History (${historyItems.size})"
                                        },
                                        maxLines = 1
                                    )
                                },
                                icon = {
                                    Icon(
                                        imageVector = when (tab) {
                                            StudioTab.IMAGE -> Icons.Rounded.Image
                                            StudioTab.VIDEO -> Icons.Rounded.Movie
                                            StudioTab.HISTORY -> Icons.Rounded.History
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                modifier = Modifier.testTag("studio_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.05f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 920.dp)
                    .align(Alignment.Center)
            ) {
                val isWide = maxWidth >= 640.dp

                when (activeTab) {
                    StudioTab.IMAGE -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text("Creation Mode", style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ImageGenerationMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = imageMode == mode,
                                        onClick = { viewModel.setImageMode(mode) },
                                        label = { Text(mode.label) },
                                        modifier = Modifier.testTag("image_mode_${mode.code}")
                                    )
                                }
                            }
                            Text(
                                text = imageMode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (imageMode.requiresSourceImage) {
                                SourceMediaPickerCard(
                                    label = if (imageMode == ImageGenerationMode.IMAGE_EDIT) {
                                        "Source Image to Edit"
                                    } else {
                                        "Reference Image"
                                    },
                                    selectedUri = imageSourceUri,
                                    isVideo = false,
                                    onPickClick = {
                                        safeStudioLaunch("Photo picker unavailable") {
                                            imageSourcePicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                    },
                                    onClearClick = { viewModel.setImageSourceUri(null) }
                                )
                            }

                            OutlinedTextField(
                                value = imagePrompt,
                                onValueChange = viewModel::updateImagePrompt,
                                label = {
                                    Text(
                                        if (imageMode == ImageGenerationMode.IMAGE_EDIT) {
                                            "Edit instruction (e.g. 'Change sky to golden sunset')"
                                        } else {
                                            "Describe the image you want to create"
                                        }
                                    )
                                },
                                placeholder = { Text("A bioluminescent glass conservatory in misty mountains...") },
                                minLines = 3,
                                maxLines = 5,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_image_prompt_input")
                            )

                            Text("Visual Style", style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                StudioStyle.entries.forEach { style ->
                                    FilterChip(
                                        selected = imageStyle == style,
                                        onClick = { viewModel.setImageStyle(style) },
                                        label = { Text(style.label, style = MaterialTheme.typography.labelMedium) }
                                    )
                                }
                            }

                            Text("Aspect Ratio & Model Tier", style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ImageAspectRatioOption.entries.forEach { ratio ->
                                    FilterChip(
                                        selected = imageAspectRatio == ratio,
                                        onClick = { viewModel.setImageAspectRatio(ratio) },
                                        label = { Text(ratio.label) }
                                    )
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ImageModelTier.entries.forEach { tier ->
                                    FilterChip(
                                        selected = imageModelTier == tier,
                                        onClick = { viewModel.setImageModelTier(tier) },
                                        label = { Text(tier.displayName) }
                                    )
                                }
                            }

                            Text("AI Backend Provider", style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                viewModel.listImageProviders().forEach { provider ->
                                    FilterChip(
                                        selected = selectedImageProviderId == provider.providerId,
                                        onClick = { viewModel.selectImageProvider(provider.providerId) },
                                        label = { Text(provider.displayName) },
                                        modifier = Modifier.testTag("image_provider_${provider.providerId}")
                                    )
                                }
                            }

                            if (selectedImageProviderId == "backend_image_proxy") {
                                BackendEndpointStatusCard(
                                    projectId = viewModel.backendProjectId,
                                    endpointUrl = viewModel.backendEndpointUrl,
                                    health = backendHealth,
                                    isChecking = isCheckingBackend,
                                    onCheckHealth = viewModel::checkBackendHealth
                                )
                            }

                            CostAndQuotaCard(estimate = imageCostEstimate)

                            val isBusy = generationState is StudioGenerationUiState.Generating
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.generateImage() },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("studio_generate_image_button")
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isBusy) "Generating..." else "Generate Image")
                                }
                                if (isBusy) {
                                    OutlinedButton(
                                        onClick = { viewModel.cancelGeneration() },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.height(50.dp)
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                            }

                            GenerationOutcomeSection(
                                state = generationState,
                                expectedMediaType = StudioMediaType.IMAGE,
                                onDownload = triggerDownload,
                                onEditImage = viewModel::sendGeneratedImageToEdit,
                                onAnimateToVideo = viewModel::sendGeneratedImageToVideo,
                                onShareToSocial = { item, bmp -> pendingSocialPublishItem = item to bmp },
                                onCopyUrl = onCopyResultUrl,
                                onDismissError = viewModel::clearErrorOrResult
                            )
                        }
                    }

                    StudioTab.VIDEO -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text("Video Creation Mode", style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                VideoGenerationMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = videoMode == mode,
                                        onClick = { viewModel.setVideoMode(mode) },
                                        label = { Text(mode.label) },
                                        modifier = Modifier.testTag("video_mode_${mode.code}")
                                    )
                                }
                            }
                            Text(
                                text = videoMode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (videoMode.requiresSourceImage) {
                                SourceMediaPickerCard(
                                    label = "Source Still Image to Animate",
                                    selectedUri = videoSourceImageUri,
                                    isVideo = false,
                                    onPickClick = {
                                        safeStudioLaunch("Photo picker unavailable") {
                                            imageSourcePicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        }
                                    },
                                    onClearClick = { viewModel.setVideoSourceImageUri(null) }
                                )
                            }

                            if (videoMode.requiresSourceVideo) {
                                SourceMediaPickerCard(
                                    label = "Source MP4 Video to Edit",
                                    selectedUri = videoSourceVideoUri,
                                    isVideo = true,
                                    onPickClick = {
                                        safeStudioLaunch("Video picker unavailable") {
                                            videoSourcePicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                            )
                                        }
                                    },
                                    onClearClick = { viewModel.setVideoSourceVideoUri(null) }
                                )
                            }

                            OutlinedTextField(
                                value = videoPrompt,
                                onValueChange = viewModel::updateVideoPrompt,
                                label = {
                                    Text(
                                        if (videoMode == VideoGenerationMode.VIDEO_EDIT) {
                                            "AI video edit instruction"
                                        } else {
                                            "Describe the motion, camera movement & scene"
                                        }
                                    )
                                },
                                placeholder = { Text("Slow drone orbit around a glowing futuristic city over ocean waves...") },
                                minLines = 3,
                                maxLines = 5,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("studio_video_prompt_input")
                            )

                            Text("Duration (Seconds)", style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                VideoDurationOption.entries.forEach { dur ->
                                    FilterChip(
                                        selected = videoDuration == dur,
                                        onClick = { viewModel.setVideoDuration(dur) },
                                        label = { Text(dur.label) },
                                        modifier = Modifier.testTag("video_duration_${dur.seconds}")
                                    )
                                }
                            }

                            Text("Resolution", style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                VideoResolutionOption.entries.forEach { res ->
                                    FilterChip(
                                        selected = videoResolution == res,
                                        onClick = { viewModel.setVideoResolution(res) },
                                        label = { Text(res.label) },
                                        modifier = Modifier.testTag("video_resolution_${res.label}")
                                    )
                                }
                            }

                            Text("Visual Style", style = MaterialTheme.typography.titleSmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                StudioStyle.entries.forEach { style ->
                                    FilterChip(
                                        selected = videoStyle == style,
                                        onClick = { viewModel.setVideoStyle(style) },
                                        label = { Text(style.label, style = MaterialTheme.typography.labelMedium) }
                                    )
                                }
                            }

                            BackendEndpointStatusCard(
                                projectId = viewModel.backendProjectId,
                                endpointUrl = viewModel.backendEndpointUrl,
                                health = backendHealth,
                                isChecking = isCheckingBackend,
                                onCheckHealth = viewModel::checkBackendHealth
                            )

                            CostAndQuotaCard(estimate = videoCostEstimate)

                            val isBusy = generationState is StudioGenerationUiState.Generating
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.generateVideo() },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("studio_generate_video_button")
                                ) {
                                    Icon(Icons.Rounded.Movie, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isBusy) "Rendering..." else "Generate MP4 Video")
                                }
                                if (isBusy) {
                                    OutlinedButton(
                                        onClick = { viewModel.cancelGeneration() },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.height(50.dp)
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                            }

                            GenerationOutcomeSection(
                                state = generationState,
                                expectedMediaType = StudioMediaType.VIDEO,
                                onDownload = triggerDownload,
                                onEditImage = viewModel::sendGeneratedImageToEdit,
                                onAnimateToVideo = viewModel::sendGeneratedImageToVideo,
                                onShareToSocial = { item, bmp -> pendingSocialPublishItem = item to bmp },
                                onCopyUrl = onCopyResultUrl,
                                onDismissError = viewModel::clearErrorOrResult
                            )
                        }
                    }

                    StudioTab.HISTORY -> {
                        val filtered = remember(historyItems, historyFilter) {
                            when (historyFilter) {
                                null -> historyItems
                                else -> historyItems.filter { it.mediaType == historyFilter }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = historyFilter == null,
                                    onClick = { historyFilter = null },
                                    label = { Text("All (${historyItems.size})") }
                                )
                                FilterChip(
                                    selected = historyFilter == StudioMediaType.IMAGE,
                                    onClick = { historyFilter = StudioMediaType.IMAGE },
                                    label = { Text("Images") }
                                )
                                FilterChip(
                                    selected = historyFilter == StudioMediaType.VIDEO,
                                    onClick = { historyFilter = StudioMediaType.VIDEO },
                                    label = { Text("Videos") }
                                )
                            }

                            if (filtered.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (viewModel.isAuthenticated) {
                                            "Your generated images and videos will appear here and sync with Firebase Storage & Firestore."
                                        } else {
                                            "Generate an image or video to see it here. Sign in with Google anytime to persist studio history in the cloud."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(if (isWide) 2 else 1),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    itemsIndexed(
                                        filtered,
                                        key = { idx, item -> "${idx}_${item.id.ifBlank { "media" }}" }
                                    ) { _, item ->
                                        StudioHistoryCard(
                                            item = item,
                                            onPreview = { previewModalItem = item },
                                            onDownload = { triggerDownload(item, null) },
                                            onShare = { pendingSocialPublishItem = item to null },
                                            onCopyUrl = onCopyResultUrl,
                                            onReuse = { viewModel.reuseHistoryItem(item) },
                                            onDelete = { viewModel.deleteHistoryItem(item) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewModalItem?.let { item ->
        Dialog(
            onDismissRequest = { previewModalItem = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth(0.94f)
                    .fillMaxHeight(0.86f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (item.mediaType == StudioMediaType.IMAGE) "Image Preview" else "Video Preview (${item.durationSeconds}s • ${item.resolution})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        IconButton(onClick = { previewModalItem = null }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close preview")
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        val previewUri = item.bestPlaybackOrPreviewUri()
                        if (previewUri == null) {
                            Text("Preview source unavailable.")
                        } else if (item.mediaType == StudioMediaType.IMAGE) {
                            AsyncImage(
                                model = previewUri,
                                contentDescription = item.prompt,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            StudioVideoPlayer(videoUriString = previewUri, autoPlay = true)
                        }
                    }

                    Text(
                        text = item.prompt,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    ResultUrlBadge(
                        downloadUrl = item.downloadUrl,
                        localFileUri = item.localFileUri,
                        onCopyUrl = onCopyResultUrl
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = { triggerDownload(item, null) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (item.mediaType == StudioMediaType.IMAGE) "Download PNG" else "Download MP4")
                        }
                        OutlinedButton(
                            onClick = { pendingSocialPublishItem = item to null },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("preview_share_social_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share")
                        }
                        if (item.mediaType == StudioMediaType.IMAGE) {
                            OutlinedButton(
                                onClick = {
                                    previewModalItem = null
                                    viewModel.sendGeneratedImageToEdit(item)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit")
                            }
                        }
                    }
                }
            }
        }
    }

    pendingSocialPublishItem?.let { (item, bmp) ->
        SocialPublishApprovalDialog(
            item = item,
            bitmap = bmp,
            isAuthenticated = viewModel.isAuthenticated,
            onDismiss = { pendingSocialPublishItem = null },
            onApproveAndPublish = { platform, caption, approved ->
                viewModel.prepareApprovedSocialPublish(
                    item = item,
                    bitmapFallback = bmp,
                    platform = platform,
                    caption = caption,
                    userApproved = approved
                )
            },
            onLaunchIntent = { outcome ->
                pendingSocialPublishItem = null
                runCatching {
                    context.startActivity(outcome.shareIntent)
                    scope.launch {
                        snackbarHostState.showSnackbar(outcome.statusMessage)
                    }
                }.onFailure { err ->
                    scope.launch {
                        snackbarHostState.showSnackbar("No compatible app found to share: ${err.localizedMessage ?: ""}".trim())
                    }
                }
            }
        )
    }
}

@Composable
private fun SourceMediaPickerCard(
    label: String,
    selectedUri: Uri?,
    isVideo: Boolean,
    onPickClick: () -> Unit,
    onClearClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (selectedUri != null && !isVideo) {
                AsyncImage(
                    model = selectedUri,
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isVideo) Icons.Rounded.VideoLibrary else Icons.Rounded.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = if (selectedUri != null) selectedUri.lastPathSegment ?: "Selected" else "Tap Choose to pick media",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onPickClick,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(44.dp)
            ) {
                Text(if (selectedUri == null) "Choose" else "Change")
            }

            if (selectedUri != null) {
                IconButton(onClick = onClearClick, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear selected source")
                }
            }
        }
    }
}

@Composable
private fun BackendEndpointStatusCard(
    projectId: String,
    endpointUrl: String,
    health: BackendHealthResult?,
    isChecking: Boolean,
    onCheckHealth: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studio_backend_status_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Firebase Project Backend ($projectId)",
                    style = MaterialTheme.typography.labelLarge
                )
                OutlinedButton(
                    onClick = onCheckHealth,
                    enabled = !isChecking,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(36.dp)
                        .testTag("check_backend_health_button")
                ) {
                    Text(if (isChecking) "Checking..." else "Check Live", style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(
                text = endpointUrl,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            val statusText = when (health) {
                null -> "Auto-configured from google-services.json • App Check + Google Auth protected. Tap 'Check Live' to verify deployment."
                is BackendHealthResult.Online -> "Live and verified! Connected to Cloud Functions miraMediaApi."
                is BackendHealthResult.NotDeployed -> health.message
                is BackendHealthResult.Error -> health.message
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = when (health) {
                    is BackendHealthResult.Online -> MaterialTheme.colorScheme.tertiary
                    is BackendHealthResult.NotDeployed, is BackendHealthResult.Error -> MaterialTheme.colorScheme.error
                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun CostAndQuotaCard(estimate: CostQuotaEstimate) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (estimate.isAvailableNow) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f)
        },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studio_cost_quota_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${estimate.providerName} • ${estimate.tierLabel}",
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Text(
                text = estimate.estimatedCostSummary,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
            if (estimate.quotaStatusSummary.isNotBlank()) {
                Text(
                    text = estimate.quotaStatusSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!estimate.advisoryMessage.isNullOrBlank()) {
                Text(
                    text = estimate.advisoryMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenerationOutcomeSection(
    state: StudioGenerationUiState,
    expectedMediaType: StudioMediaType,
    onDownload: (StudioDisplayMedia, android.graphics.Bitmap?) -> Unit,
    onEditImage: (StudioDisplayMedia) -> Unit,
    onAnimateToVideo: (StudioDisplayMedia) -> Unit,
    onShareToSocial: (StudioDisplayMedia, android.graphics.Bitmap?) -> Unit,
    onCopyUrl: (String) -> Unit,
    onDismissError: () -> Unit
) {
    when (state) {
        StudioGenerationUiState.Idle -> Unit
        is StudioGenerationUiState.Generating -> {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_progress_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = state.progress.stageLabel,
                        style = MaterialTheme.typography.titleSmall
                    )
                    val pct = state.progress.progressFraction
                    if (pct != null) {
                        LinearProgressIndicator(
                            progress = { pct.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        text = "Real cloud synthesis in progress (${state.progress.elapsedSeconds}s elapsed)...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        is StudioGenerationUiState.ImageSuccess -> {
            if (expectedMediaType == StudioMediaType.IMAGE) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("studio_image_result_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            bitmap = state.bitmap.asImageBitmap(),
                            contentDescription = state.media.prompt,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Text(
                            text = "${state.media.modelName} • ${state.media.resolution} • ${StudioStyle.fromCode(state.media.styleCode).label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        ResultUrlBadge(
                            downloadUrl = state.media.downloadUrl,
                            localFileUri = state.media.localFileUri,
                            onCopyUrl = onCopyUrl
                        )
                        if (!state.storageNote.isNullOrBlank()) {
                            Text(
                                text = state.storageNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                onClick = { onDownload(state.media, state.bitmap) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Download PNG")
                            }
                            OutlinedButton(
                                onClick = { onShareToSocial(state.media, state.bitmap) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("image_result_share_social_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share to Social")
                            }
                            OutlinedButton(
                                onClick = { onEditImage(state.media) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Brush, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Edit Image")
                            }
                            OutlinedButton(
                                onClick = { onAnimateToVideo(state.media) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Movie, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Animate Video")
                            }
                        }
                    }
                }
            }
        }
        is StudioGenerationUiState.VideoSuccess -> {
            if (expectedMediaType == StudioMediaType.VIDEO) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("studio_video_result_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val playUri = state.media.bestPlaybackOrPreviewUri()
                        if (playUri != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                StudioVideoPlayer(videoUriString = playUri, autoPlay = true)
                            }
                        }
                        Text(
                            text = "${state.media.durationSeconds}s • ${state.media.resolution} MP4 • ${state.media.modelName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        ResultUrlBadge(
                            downloadUrl = state.media.downloadUrl,
                            localFileUri = state.media.localFileUri,
                            onCopyUrl = onCopyUrl
                        )
                        if (!state.storageNote.isNullOrBlank()) {
                            Text(
                                text = state.storageNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                onClick = { onDownload(state.media, null) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Download MP4")
                            }
                            OutlinedButton(
                                onClick = { onShareToSocial(state.media, null) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("video_result_share_social_button")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share to Social")
                            }
                        }
                    }
                }
            }
        }
        is StudioGenerationUiState.Error -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_error_card")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissError, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss error",
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultUrlBadge(
    downloadUrl: String?,
    localFileUri: String?,
    onCopyUrl: (String) -> Unit
) {
    val displayUrl = downloadUrl?.takeIf { it.isNotBlank() } ?: localFileUri?.takeIf { it.isNotBlank() }
    if (displayUrl.isNullOrBlank()) return
    val isRemote = displayUrl.startsWith("http")
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studio_result_url_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isRemote) "Result URL" else "Local File URI",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = displayUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { onCopyUrl(displayUrl) },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("copy_result_url_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copy result URL"
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SocialPublishApprovalDialog(
    item: StudioDisplayMedia,
    bitmap: android.graphics.Bitmap?,
    isAuthenticated: Boolean,
    onDismiss: () -> Unit,
    onApproveAndPublish: suspend (SocialPlatform, String, Boolean) -> Result<com.example.studio.SocialPublishOutcome>,
    onLaunchIntent: (com.example.studio.SocialPublishOutcome) -> Unit
) {
    val scope = rememberCoroutineScope()
    var selectedPlatform by remember { mutableStateOf(SocialPlatform.INSTAGRAM) }
    var caption by remember(item.id) {
        mutableStateOf("${item.prompt.take(160)}\n\nCreated with #MIRAAI")
    }
    var userApproved by remember(item.id) { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth(0.94f)
                .testTag("social_approval_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Review & Approve Social Publish",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(
                        onClick = { if (!isSubmitting) onDismiss() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close social review")
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val previewUri = item.bestPlaybackOrPreviewUri()
                    if (item.mediaType == StudioMediaType.IMAGE && (bitmap != null || previewUri != null)) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = item.prompt,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        } else {
                            AsyncImage(
                                model = previewUri,
                                contentDescription = item.prompt,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(68.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Movie,
                                    contentDescription = "Video ready for share",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (item.mediaType == StudioMediaType.IMAGE) "PNG Image" else "${item.durationSeconds}s ${item.resolution} MP4",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isAuthenticated) {
                                "Approval will be verified & logged to your Firebase account before opening ${selectedPlatform.label}."
                            } else {
                                "Local review only. Sign in with Google anytime to record publish approvals in Firestore."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text("Target Social Platform", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SocialPlatform.entries.forEach { platform ->
                        FilterChip(
                            selected = selectedPlatform == platform,
                            onClick = { selectedPlatform = platform },
                            label = { Text(platform.label) },
                            modifier = Modifier.testTag("social_platform_${platform.code}")
                        )
                    }
                }

                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it.take(2200) },
                    label = { Text("Caption & Hashtags") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("social_caption_input")
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(
                        1.dp,
                        if (userApproved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { userApproved = !userApproved }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = userApproved,
                            onCheckedChange = { userApproved = it },
                            modifier = Modifier.testTag("social_approval_checkbox")
                        )
                        Text(
                            text = "I have reviewed this media and caption and explicitly approve sharing it to ${selectedPlatform.label}.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSubmitting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                isSubmitting = true
                                errorMessage = null
                                val result = onApproveAndPublish(selectedPlatform, caption, userApproved)
                                isSubmitting = false
                                result.onSuccess { outcome ->
                                    onLaunchIntent(outcome)
                                }.onFailure { err ->
                                    errorMessage = err.localizedMessage ?: "Failed to prepare social share."
                                }
                            }
                        },
                        enabled = userApproved && caption.isNotBlank() && !isSubmitting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("confirm_social_publish_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isSubmitting) "Verifying..." else "Approve & Publish")
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioHistoryCard(
    item: StudioDisplayMedia,
    onPreview: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onReuse: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPreview)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val previewUri = item.bestPlaybackOrPreviewUri()
                if (item.mediaType == StudioMediaType.IMAGE && previewUri != null) {
                    AsyncImage(
                        model = previewUri,
                        contentDescription = item.prompt,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircle,
                            contentDescription = "Preview video",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${item.durationSeconds}s • ${item.resolution} MP4",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${if (item.mediaType == StudioMediaType.IMAGE) "IMAGE" else "VIDEO"} • ${StudioStyle.fromCode(item.styleCode).label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (item.isSyncedToCloud) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = "Synced to Firebase",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Text(
                text = item.prompt,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${item.resolution} • ${item.modelName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            ResultUrlBadge(
                downloadUrl = item.downloadUrl,
                localFileUri = null,
                onCopyUrl = onCopyUrl
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onDownload, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Download, contentDescription = "Download media")
                    }
                    IconButton(onClick = onShare, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share to social media")
                    }
                    IconButton(onClick = onReuse, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Replay, contentDescription = "Reuse prompt")
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete history item",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
