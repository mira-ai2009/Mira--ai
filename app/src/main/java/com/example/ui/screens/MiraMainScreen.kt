package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ai.MiraAiService
import com.example.ai.tools.MiraToolEngine
import com.example.auth.signOut
import com.example.data.model.AssistantLanguage
import com.example.data.model.ThemeMode
import com.example.data.model.UiState
import com.example.data.network.NetworkConnectivityMonitor
import com.example.data.preferences.LocalPreferencesDataStore
import com.example.data.preferences.SparkQuotaTracker
import com.example.data.repository.MiraFirestoreRepository
import com.example.data.storage.OptionalStorageSync
import com.example.export.ConversationExporter
import com.example.firebase.FirebaseSafeInit
import com.example.studio.BackendMediaConfig
import com.example.ui.MiraViewModel
import com.example.ui.browser.MiraBrowserScreen
import com.example.ui.components.MiraOrb
import com.example.ui.components.MiraOrbState
import com.example.ui.studio.MediaStudioScreen
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.voice.VoiceAssistantManager
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestoreSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MiraWorkspaceTab {
    HOME,
    BROWSER,
    TOOLS
}

@Composable
fun MiraMainScreen(
    currentUserId: String?,
    initialDisplayName: String,
    userEmail: String?,
    userPhotoUrl: String?,
    localPrefs: LocalPreferencesDataStore
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    val viewModel: MiraViewModel = viewModel(
        key = currentUserId ?: "guest",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = runCatching { app.getString(R.string.firestore_database_id) }.getOrDefault("")
                val db = FirebaseSafeInit.safeFirestore(app, dbId)?.apply {
                    runCatching {
                        firestoreSettings = firestoreSettings {
                            setLocalCacheSettings(
                                PersistentCacheSettings.newBuilder()
                                    .setSizeBytes(40L * 1024L * 1024L)
                                    .build()
                            )
                        }
                    }
                }
                val authInstance = FirebaseSafeInit.safeAuth(app)
                val repo = MiraFirestoreRepository(db, authInstance)
                val toolEngine = MiraToolEngine(app)
                val backendConfig = BackendMediaConfig(app)
                val aiService = MiraAiService(toolEngine, backendConfig, appContext = app)
                val voiceManager = VoiceAssistantManager(app)
                val quotaTracker = SparkQuotaTracker(app)
                val storageSync = OptionalStorageSync(quotaTracker, app)
                val networkMonitor = NetworkConnectivityMonitor(app)
                MiraViewModel(
                    repository = repo,
                    aiService = aiService,
                    toolEngine = toolEngine,
                    voiceManager = voiceManager,
                    localPrefs = localPrefs,
                    storageSync = storageSync,
                    quotaTracker = quotaTracker,
                    networkMonitor = networkMonitor,
                    currentUserId = currentUserId,
                    initialDisplayName = initialDisplayName
                )
            }
        }
    )

    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversations.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memories.collectAsStateWithLifecycle()
    val messagesState by viewModel.messages.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val composerText by viewModel.composerText.collectAsStateWithLifecycle()
    val pendingAttachment by viewModel.pendingAttachment.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val streamingText by viewModel.streamingText.collectAsStateWithLifecycle()
    val activeToolStatus by viewModel.activeToolStatus.collectAsStateWithLifecycle()
    val chatError by viewModel.chatError.collectAsStateWithLifecycle()
    val statusToast by viewModel.statusToast.collectAsStateWithLifecycle()
    val memorySuggestions by viewModel.memorySuggestions.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val isVoiceModeOpen by viewModel.isVoiceModeOpen.collectAsStateWithLifecycle()
    val signInPromptReason by viewModel.signInPromptReason.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val quotaState by viewModel.quotaState.collectAsStateWithLifecycle()
    val storageStatusNote by viewModel.storageStatusNote.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val voiceLevel by viewModel.voiceLevel.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val aiProviderStatuses by viewModel.aiProviderStatuses.collectAsStateWithLifecycle()
    val aiErrorLogs by viewModel.aiErrorLogs.collectAsStateWithLifecycle()
    val activeProviderLabel by viewModel.activeProviderLabel.collectAsStateWithLifecycle()
    val aiFailoverSettings by viewModel.aiFailoverSettings.collectAsStateWithLifecycle()
    val voiceSettings by viewModel.voiceSettings.collectAsStateWithLifecycle()

    var showMemoryVault by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showQuotaDialog by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showMediaStudio by rememberSaveable { mutableStateOf(false) }
    var activeTab by rememberSaveable { mutableStateOf(MiraWorkspaceTab.HOME) }
    var showTopMenuHub by rememberSaveable { mutableStateOf(false) }
    var selectedTopMenuItem by remember { mutableStateOf<TopMenuItem?>(null) }
    var activeSpokenText by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val activeTitle = remember(conversationsState, activeConversationId) {
        val list = (conversationsState as? UiState.Success)?.data.orEmpty()
        list.firstOrNull { it.id == activeConversationId }?.title ?: "MIRA AI"
    }

    LaunchedEffect(isSpeaking) {
        if (!isSpeaking) activeSpokenText = null
    }

    LaunchedEffect(statusToast) {
        val msg = statusToast
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.attachImage(uri)
            }
        }
    )

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.attachDocument(uri, "video/mp4")
            }
        }
    )

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview(),
        onResult = { bitmap ->
            if (bitmap != null) {
                scope.launch {
                    val uriResult = withContext(Dispatchers.IO) {
                        runCatching {
                            val dir = java.io.File(context.cacheDir, "camera_photos").apply { mkdirs() }
                            val file = java.io.File(dir, "camera_${System.currentTimeMillis()}.jpg")
                            file.outputStream().use { out ->
                                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
                            }
                            androidx.core.content.FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                file
                            )
                        }
                    }
                    uriResult.onSuccess { uri ->
                        viewModel.attachImage(uri)
                    }.onFailure { err ->
                        viewModel.showToast("Camera photo failed: ${err.localizedMessage ?: "Storage error"}")
                    }
                }
            }
        }
    )

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                viewModel.attachDocument(uri, mime)
            }
        }
    )

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "audio/mpeg"
                viewModel.attachDocument(uri, mime)
            }
        }
    )

    val exportTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
        onResult = { uri ->
            if (uri != null) {
                val msgs = (messagesState as? UiState.Success)?.data.orEmpty()
                scope.launch {
                    val outcome = withContext(Dispatchers.IO) {
                        runCatching {
                            val txt = viewModel.buildExportTxt(activeTitle, msgs)
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(txt.toByteArray(Charsets.UTF_8))
                            } ?: error("Unable to open output file")
                        }
                    }
                    viewModel.showToast(
                        if (outcome.isSuccess) "Conversation exported as TXT"
                        else "Export failed: ${outcome.exceptionOrNull()?.localizedMessage}"
                    )
                }
            }
        }
    )

    val exportPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
        onResult = { uri ->
            if (uri != null) {
                val msgs = (messagesState as? UiState.Success)?.data.orEmpty()
                scope.launch {
                    val outcome = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                viewModel.writeExportPdf(out, activeTitle, msgs)
                            } ?: error("Unable to open output PDF")
                        }
                    }
                    viewModel.showToast(
                        if (outcome.isSuccess) "Conversation exported as PDF"
                        else "PDF export failed: ${outcome.exceptionOrNull()?.localizedMessage}"
                    )
                }
            }
        }
    )

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                viewModel.setVoiceModeOpen(true)
            } else {
                scope.launch {
                    snackbarHostState.showSnackbar("Microphone permission is needed for Voice Mode.")
                }
            }
        }
    )

    val safeLaunch: (String, () -> Unit) -> Unit = { fallbackMessage, action ->
        runCatching { action() }.onFailure { err ->
            viewModel.showToast("$fallbackMessage: ${err.localizedMessage ?: "Unsupported on this device"}")
        }
    }

    val openVoiceMode: () -> Unit = {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            viewModel.setVoiceModeOpen(true)
        } else {
            safeLaunch("Unable to request microphone permission") {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val memoryCount = (memoriesState as? UiState.Success)?.data?.size ?: 0
    val guestMsgCount = if (viewModel.isAuthenticated) 0 else ((messagesState as? UiState.Success)?.data?.size ?: 0)
    val displayName = userProfile?.displayName ?: initialDisplayName
    val currentLanguage = AssistantLanguage.fromCode(userProfile?.preferredLanguage ?: "auto")

    BackHandler(
        enabled = drawerState.isOpen || showMemoryVault || showSettings || showQuotaDialog ||
            isVoiceModeOpen || !signInPromptReason.isNullOrBlank() || showMediaStudio ||
            activeTab != MiraWorkspaceTab.HOME || showTopMenuHub || selectedTopMenuItem != null
    ) {
        when {
            !signInPromptReason.isNullOrBlank() -> viewModel.dismissSignInPrompt()
            isVoiceModeOpen -> viewModel.setVoiceModeOpen(false)
            showQuotaDialog -> showQuotaDialog = false
            showMemoryVault -> showMemoryVault = false
            showSettings -> showSettings = false
            showTopMenuHub -> showTopMenuHub = false
            selectedTopMenuItem != null -> selectedTopMenuItem = null
            activeTab != MiraWorkspaceTab.HOME -> activeTab = MiraWorkspaceTab.HOME
            drawerState.isOpen -> scope.launch { drawerState.close() }
            showMediaStudio -> showMediaStudio = false
        }
    }

    val sidebarContent: @Composable (Boolean) -> Unit = { closeOnAction ->
        MiraSidebarContent(
            conversationsState = conversationsState,
            activeConversationId = activeConversationId,
            memoryCount = memoryCount,
            isAuthenticated = viewModel.isAuthenticated,
            guestMessageCount = guestMsgCount,
            userName = displayName,
            userEmail = userEmail,
            userPhotoUrl = userPhotoUrl,
            themeMode = themeMode,
            onNewChat = {
                viewModel.startNewChat()
                showMediaStudio = false
                activeTab = MiraWorkspaceTab.HOME
                if (closeOnAction) scope.launch { drawerState.close() }
            },
            onOpenStudio = {
                showMediaStudio = true
                if (closeOnAction) scope.launch { drawerState.close() }
            },
            onSelectConversation = { convId ->
                viewModel.selectConversation(convId)
                showMediaStudio = false
                activeTab = MiraWorkspaceTab.HOME
                if (closeOnAction) scope.launch { drawerState.close() }
            },
            onDeleteConversation = { convId -> viewModel.deleteConversation(convId) },
            onOpenMemories = {
                if (viewModel.isAuthenticated) {
                    showMemoryVault = true
                } else {
                    viewModel.requestSignInPrompt("Sign in with Google to view and save private memories securely across devices.")
                }
                if (closeOnAction) scope.launch { drawerState.close() }
            },
            onOpenSettings = {
                showSettings = true
                if (closeOnAction) scope.launch { drawerState.close() }
            },
            onToggleTheme = {
                val next = if (themeMode == ThemeMode.LIGHT) ThemeMode.DARK else ThemeMode.LIGHT
                viewModel.setThemeMode(next)
            },
            onSignInClick = {
                if (closeOnAction) scope.launch { drawerState.close() }
                viewModel.requestSignInPrompt("Sign in with Google to save chat history, memories, and preferences.")
            },
            onSignOut = {
                viewModel.stopGeneration()
                viewModel.stopSpeaking()
                viewModel.clearGuestSessionOnSignOut()
                signOut(credentialManager, scope)
            },
            modifier = Modifier.width(300.dp)
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedScreen = maxWidth >= 840.dp

        val mainWorkspace: @Composable () -> Unit = {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (!isExpandedScreen) {
                                    IconButton(
                                        onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("open_drawer_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Menu,
                                            contentDescription = "Open chat history"
                                        )
                                    }
                                }
                                MiraOrb(
                                    orbState = when {
                                        isGenerating -> MiraOrbState.THINKING
                                        isSpeaking -> MiraOrbState.SPEAKING
                                        isListening -> MiraOrbState.LISTENING
                                        else -> MiraOrbState.IDLE
                                    },
                                    voiceLevel = voiceLevel,
                                    modifier = Modifier.size(30.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { showQuotaDialog = true }
                                        .testTag("quota_status_button")
                                ) {
                                    Text(
                                        text = activeTitle,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = SpaceGroteskFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .background(
                                                    color = if (isOnline) Color(0xFF00E676) else MaterialTheme.colorScheme.error,
                                                    shape = CircleShape
                                                )
                                        )
                                        Text(
                                            text = if (isOnline) activeProviderLabel else "Offline",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Text(
                                                text = "${quotaState.requestsToday}/${quotaState.dailyLimit}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { viewModel.startNewChat() },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("topbar_new_chat_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "New chat"
                                    )
                                }
                                Box {
                                    IconButton(
                                        onClick = { showTopMenuHub = true },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("topbar_menu_hub_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "Open MIRA menu",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showExportMenu,
                                        onDismissRequest = { showExportMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Export as TXT") },
                                            onClick = {
                                                showExportMenu = false
                                                safeLaunch("Unable to open TXT file saver") {
                                                    exportTxtLauncher.launch(
                                                        ConversationExporter.buildExportFilename(activeTitle, "txt")
                                                    )
                                                }
                                            },
                                            modifier = Modifier.testTag("export_txt_option")
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Export as PDF") },
                                            onClick = {
                                                showExportMenu = false
                                                safeLaunch("Unable to open PDF file saver") {
                                                    exportPdfLauncher.launch(
                                                        ConversationExporter.buildExportFilename(activeTitle, "pdf")
                                                    )
                                                }
                                            },
                                            modifier = Modifier.testTag("export_pdf_option")
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        tonalElevation = 4.dp
                    ) {
                        NavigationBarItem(
                            selected = activeTab == MiraWorkspaceTab.HOME && !showTopMenuHub,
                            onClick = { activeTab = MiraWorkspaceTab.HOME },
                            icon = { Icon(Icons.Rounded.Home, contentDescription = "Home") },
                            label = { Text("Home") },
                            modifier = Modifier.testTag("nav_tab_home")
                        )
                        NavigationBarItem(
                            selected = activeTab == MiraWorkspaceTab.BROWSER,
                            onClick = { activeTab = MiraWorkspaceTab.BROWSER },
                            icon = { Icon(Icons.Rounded.Public, contentDescription = "Browser") },
                            label = { Text("Browser") },
                            modifier = Modifier.testTag("nav_tab_browser")
                        )
                        NavigationBarItem(
                            selected = activeTab == MiraWorkspaceTab.TOOLS,
                            onClick = { activeTab = MiraWorkspaceTab.TOOLS },
                            icon = { Icon(Icons.Rounded.Widgets, contentDescription = "Tools") },
                            label = { Text("Tools") },
                            modifier = Modifier.testTag("nav_tab_tools")
                        )
                        NavigationBarItem(
                            selected = showTopMenuHub,
                            onClick = { showTopMenuHub = true },
                            icon = { Icon(Icons.Rounded.Apps, contentDescription = "More") },
                            label = { Text("More") },
                            modifier = Modifier.testTag("nav_tab_more")
                        )
                    }
                }
            ) { innerPadding ->
                val listState = rememberLazyListState()
                val loadedMessages = (messagesState as? UiState.Success)?.data.orEmpty()

                LaunchedEffect(loadedMessages.size, streamingText?.length, isGenerating) {
                    if (loadedMessages.isNotEmpty() || isGenerating) {
                        val total = loadedMessages.size + (if (isGenerating) 1 else 0) + memorySuggestions.size
                        if (total > 0) {
                            runCatching {
                                listState.animateScrollToItem((total - 1).coerceAtLeast(0))
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.background,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.04f),
                                    MaterialTheme.colorScheme.background
                                )
                            )
                        )
                        .padding(innerPadding)
                        .imePadding()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 820.dp)
                            .align(Alignment.Center)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            when (val state = messagesState) {
                                is UiState.Loading -> {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                                is UiState.Error -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = state.message,
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                    }
                                }
                                is UiState.Success -> {
                                    if (state.data.isEmpty() && !isGenerating) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState()),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            MiraWelcomeHero(
                                                userName = displayName,
                                                onQuickPromptClick = { prompt ->
                                                    viewModel.sendMessage(overrideText = prompt)
                                                },
                                                onOpenImageStudio = { showMediaStudio = true },
                                                onOpenVideoStudio = { showMediaStudio = true },
                                                onOpenBrowser = { activeTab = MiraWorkspaceTab.BROWSER },
                                                onOpenTools = { activeTab = MiraWorkspaceTab.TOOLS }
                                            )
                                        }
                                    } else {
                                        LazyColumn(
                                            state = listState,
                                            contentPadding = PaddingValues(vertical = 10.dp),
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            itemsIndexed(
                                                state.data,
                                                key = { idx, msg -> "${idx}_${msg.id.ifBlank { "msg" }}" }
                                            ) { _, msg ->
                                                ChatMessageBubble(
                                                    message = msg,
                                                    isSpeakingThis = isSpeaking && activeSpokenText == msg.content,
                                                    onSpeakClick = {
                                                        activeSpokenText = msg.content
                                                        viewModel.speakText(msg.content)
                                                    },
                                                    onStopSpeakClick = {
                                                        viewModel.stopSpeaking()
                                                    }
                                                )
                                            }
                                            if (isGenerating) {
                                                item(key = "streaming_card") {
                                                    StreamingMessageCard(
                                                        streamingText = streamingText.orEmpty(),
                                                        activeToolStatus = activeToolStatus,
                                                        onStopClick = { viewModel.stopGeneration() }
                                                    )
                                                }
                                            }
                                            itemsIndexed(
                                                memorySuggestions,
                                                key = { idx, candidate -> "${idx}_${candidate.content.hashCode()}" }
                                            ) { _, candidate ->
                                                MemorySuggestionCard(
                                                    candidate = candidate,
                                                    onApprove = { viewModel.approveMemorySuggestion(candidate) },
                                                    onDismiss = { viewModel.dismissMemorySuggestion(candidate) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!viewModel.isAuthenticated && loadedMessages.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 3.dp)
                                    .clickable {
                                        viewModel.requestSignInPrompt("Sign in with Google to save this chat history and sync across devices.")
                                    }
                                    .testTag("guest_save_chat_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Guest chat (unsaved) • Tap to save with Google",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Save",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        if (!isOnline) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 3.dp)
                                    .clickable { showQuotaDialog = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Offline mode: Cached chats, Calculator, Date/Time & TXT/PDF export work.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        val storageNote = storageStatusNote
                        if (!storageNote.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = storageNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { viewModel.clearStorageStatusNote() },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Dismiss storage note",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }

                        val activeChatError = chatError
                        if (!activeChatError.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = activeChatError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (activeChatError.contains("App Check", ignoreCase = true)) {
                                        TextButton(
                                            onClick = { selectedTopMenuItem = TopMenuItem.PRIVACY_SECURITY },
                                            modifier = Modifier.testTag("error_security_button")
                                        ) {
                                            Text("Fix")
                                        }
                                    }
                                    TextButton(
                                        onClick = { viewModel.retryLastFailedPrompt() },
                                        modifier = Modifier.testTag("error_retry_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Retry")
                                    }
                                    IconButton(
                                        onClick = { viewModel.clearChatError() },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Dismiss error",
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        MiraComposerBar(
                            text = composerText,
                            onTextChange = viewModel::updateComposerText,
                            pendingAttachment = pendingAttachment,
                            onClearAttachment = viewModel::clearAttachment,
                            onPickImage = {
                                safeLaunch("Photo picker unavailable") {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            },
                            onPickVideo = {
                                safeLaunch("Video picker unavailable") {
                                    videoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                    )
                                }
                            },
                            onTakeCameraPhoto = {
                                safeLaunch("Camera unavailable on this device") {
                                    cameraLauncher.launch(null)
                                }
                            },
                            onPickDocument = {
                                safeLaunch("Document picker unavailable") {
                                    docPickerLauncher.launch(
                                        arrayOf(
                                            "application/pdf",
                                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                            "text/plain",
                                            "text/markdown",
                                            "text/csv",
                                            "application/json",
                                            "text/*"
                                        )
                                    )
                                }
                            },
                            onPickAudio = {
                                safeLaunch("Audio picker unavailable") {
                                    audioPickerLauncher.launch(arrayOf("audio/*"))
                                }
                            },
                            onOpenStudio = { showMediaStudio = true },
                            onOpenBrowser = { activeTab = MiraWorkspaceTab.BROWSER },
                            onExportChat = {
                                val hasMsgs = (messagesState as? UiState.Success)?.data?.isNotEmpty() == true
                                if (hasMsgs) {
                                    showExportMenu = true
                                } else {
                                    viewModel.showToast("Start a conversation before exporting.")
                                }
                            },
                            onVoiceModeClick = openVoiceMode,
                            onSendClick = { viewModel.sendMessage() },
                            onStopClick = { viewModel.stopGeneration() },
                            isGenerating = isGenerating,
                            isSpeaking = isSpeaking,
                            onStopSpeaking = { viewModel.stopSpeaking() }
                        )
                    }
                }
            }
        }

        if (showMediaStudio) {
            MediaStudioScreen(
                currentUserId = currentUserId,
                onBackToChat = { showMediaStudio = false },
                onRequestSignIn = { reason -> viewModel.requestSignInPrompt(reason) }
            )
        } else if (activeTab == MiraWorkspaceTab.BROWSER) {
            MiraBrowserScreen(
                onBackToChat = { activeTab = MiraWorkspaceTab.HOME }
            )
        } else if (activeTab == MiraWorkspaceTab.TOOLS) {
            MiraToolsScreen(
                onClose = { activeTab = MiraWorkspaceTab.HOME },
                onOpenMediaStudio = {
                    activeTab = MiraWorkspaceTab.HOME
                    showMediaStudio = true
                },
                onOpenBrowser = { activeTab = MiraWorkspaceTab.BROWSER },
                onToolPrompt = { prompt ->
                    activeTab = MiraWorkspaceTab.HOME
                    viewModel.sendMessage(overrideText = prompt)
                }
            )
        } else if (isExpandedScreen) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
                        sidebarContent(false)
                    }
                },
                content = mainWorkspace
            )
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
                        sidebarContent(true)
                    }
                },
                content = mainWorkspace
            )
        }
    }

    if (showTopMenuHub) {
        TopMenuHubDialog(
            isAuthenticated = viewModel.isAuthenticated,
            userName = displayName,
            userEmail = userEmail,
            userPhotoUrl = userPhotoUrl,
            themeMode = themeMode,
            onToggleTheme = {
                val next = if (themeMode == ThemeMode.LIGHT) ThemeMode.DARK else ThemeMode.LIGHT
                viewModel.setThemeMode(next)
            },
            onSelectItem = { item ->
                showTopMenuHub = false
                when (item) {
                    TopMenuItem.BROWSER -> activeTab = MiraWorkspaceTab.BROWSER
                    TopMenuItem.CHAT_HISTORY -> {
                        activeTab = MiraWorkspaceTab.HOME
                        scope.launch { drawerState.open() }
                    }
                    TopMenuItem.ACCOUNT -> {
                        if (viewModel.isAuthenticated) {
                            showSettings = true
                        } else {
                            viewModel.requestSignInPrompt("Sign in with Google to sync account, history, and backend failover.")
                        }
                    }
                    else -> selectedTopMenuItem = item
                }
            },
            onDismiss = { showTopMenuHub = false }
        )
    }

    selectedTopMenuItem?.let { activeMenuItem ->
        SubFeatureDetailDialog(
            item = activeMenuItem,
            isAuthenticated = viewModel.isAuthenticated,
            userName = displayName,
            userEmail = userEmail,
            voiceSettings = voiceSettings,
            failoverSettings = aiFailoverSettings,
            providerStatuses = aiProviderStatuses,
            errorLogs = aiErrorLogs,
            onSaveVoiceSettings = viewModel::updateVoiceSettings,
            onSaveFailoverSettings = viewModel::updateAiFailoverSettings,
            onRefreshProviderStatus = viewModel::refreshBackendProviderStatus,
            onOpenGeneralSettings = { showSettings = true },
            onOpenTools = { activeTab = MiraWorkspaceTab.TOOLS },
            onOpenBrowser = { activeTab = MiraWorkspaceTab.BROWSER },
            onOpenMediaStudio = { showMediaStudio = true },
            onRunPrompt = { prompt ->
                activeTab = MiraWorkspaceTab.HOME
                viewModel.sendMessage(overrideText = prompt)
            },
            onExportTxt = {
                val hasMsgs = (messagesState as? UiState.Success)?.data?.isNotEmpty() == true
                if (hasMsgs) {
                    safeLaunch("Unable to open TXT file saver") {
                        exportTxtLauncher.launch(ConversationExporter.buildExportFilename(activeTitle, "txt"))
                    }
                } else {
                    viewModel.showToast("Start a conversation before exporting.")
                }
            },
            onExportPdf = {
                val hasMsgs = (messagesState as? UiState.Success)?.data?.isNotEmpty() == true
                if (hasMsgs) {
                    safeLaunch("Unable to open PDF file saver") {
                        exportPdfLauncher.launch(ConversationExporter.buildExportFilename(activeTitle, "pdf"))
                    }
                } else {
                    viewModel.showToast("Start a conversation before exporting.")
                }
            },
            onDismiss = { selectedTopMenuItem = null }
        )
    }

    if (showMemoryVault) {
        MemoryVaultDialog(
            memoriesState = memoriesState,
            onAddMemory = viewModel::addManualMemory,
            onDeleteMemory = viewModel::deleteMemory,
            onDismiss = { showMemoryVault = false }
        )
    }

    if (showSettings) {
        SettingsProfileDialog(
            profile = userProfile,
            isAuthenticated = viewModel.isAuthenticated,
            userEmail = userEmail,
            themeMode = themeMode,
            quotaState = quotaState,
            onThemeChange = viewModel::setThemeMode,
            onUpdateDailyLimit = viewModel::updateDailyQuotaLimit,
            onSavePreferences = viewModel::updateSettings,
            onSignInClick = {
                showSettings = false
                viewModel.requestSignInPrompt("Sign in with Google to save chat history, memories, and preferences.")
            },
            onSignOut = {
                showSettings = false
                viewModel.stopGeneration()
                viewModel.stopSpeaking()
                viewModel.clearGuestSessionOnSignOut()
                signOut(credentialManager, scope)
            },
            onDismiss = { showSettings = false }
        )
    }

    val promptReason = signInPromptReason
    if (!promptReason.isNullOrBlank()) {
        GoogleSignInPromptDialog(
            reason = promptReason,
            onAuthSuccess = { viewModel.dismissSignInPrompt() },
            onDismiss = { viewModel.dismissSignInPrompt() }
        )
    }

    if (showQuotaDialog) {
        QuotaAndOfflineDialog(
            isOnline = isOnline,
            quotaState = quotaState,
            onClearQuotaNote = { viewModel.clearCloudQuotaNote() },
            onOpenSettings = { selectedTopMenuItem = TopMenuItem.APP_SETTINGS },
            onDismiss = { showQuotaDialog = false }
        )
    }

    if (isVoiceModeOpen) {
        VoiceInteractionDialog(
            isListening = isListening,
            isSpeaking = isSpeaking,
            isGenerating = isGenerating,
            voiceLevel = voiceLevel,
            partialTranscript = partialTranscript,
            languageLabel = currentLanguage.displayName,
            voiceError = voiceError,
            onToggleListening = {
                if (isListening) {
                    viewModel.stopVoiceListening()
                } else {
                    viewModel.startVoiceListening(autoSend = true)
                }
            },
            onStopSpeaking = { viewModel.stopSpeaking() },
            onDismiss = {
                viewModel.clearVoiceError()
                viewModel.setVoiceModeOpen(false)
            }
        )
    }
}
