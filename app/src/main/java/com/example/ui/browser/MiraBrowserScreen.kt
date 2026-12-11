package com.example.ui.browser

import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.launch
import java.net.URLEncoder

data class BookmarkItem(
    val title: String,
    val url: String
)

data class DownloadRecord(
    val filename: String,
    val url: String,
    val timestamp: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiraBrowserScreen(
    onBackToChat: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var isShowingHome by remember { mutableStateOf(true) }
    var loadedUrl by remember { mutableStateOf("https://www.google.com") }
    var urlInput by remember { mutableStateOf("") }
    var googleSearchInput by remember { mutableStateOf("") }
    var pageProgress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var webViewError by remember { mutableStateOf<String?>(null) }

    var bookmarks by remember {
        mutableStateOf(
            listOf(
                BookmarkItem("Google", "https://www.google.com"),
                BookmarkItem("YouTube", "https://www.youtube.com"),
                BookmarkItem("DuckDuckGo", "https://duckduckgo.com"),
                BookmarkItem("Wikipedia", "https://www.wikipedia.org"),
                BookmarkItem("AI Studio", "https://aistudio.google.com")
            )
        )
    }
    var downloadHistory by remember { mutableStateOf<List<DownloadRecord>>(emptyList()) }
    var showBookmarksDrawer by remember { mutableStateOf(false) }
    var showDownloadsSheet by remember { mutableStateOf(false) }
    var webViewInstance by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewInstance?.stopLoading()
                webViewInstance?.destroy()
            }
            webViewInstance = null
        }
    }

    val navigateToUrl: (String) -> Unit = { query ->
        val trimmed = query.trim()
        val target = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else if (trimmed.contains(".") && !trimmed.contains(" ")) {
            "https://$trimmed"
        } else {
            "https://www.google.com/search?q=" + URLEncoder.encode(trimmed, "UTF-8")
        }
        webViewError = null
        loadedUrl = target
        urlInput = target
        isShowingHome = false
        webViewInstance?.loadUrl(target)
    }

    BackHandler {
        if (showBookmarksDrawer) {
            showBookmarksDrawer = false
        } else if (showDownloadsSheet) {
            showDownloadsSheet = false
        } else if (!isShowingHome) {
            if (webViewInstance?.canGoBack() == true) {
                webViewInstance?.goBack()
            } else {
                isShowingHome = true
            }
        } else {
            onBackToChat()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF030718),
                        Color(0xFF070F2B),
                        Color(0xFF091438),
                        Color(0xFF020510)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("mira_browser_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar (Screen 6): Left: Globe icon, Center: "MIRA Browser", Right: Scan icon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF0E1A3D),
                        border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.45f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        IconButton(
                            onClick = onBackToChat,
                            modifier = Modifier.fillMaxSize().testTag("browser_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = "Browser",
                                tint = Color(0xFF00E5FF),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Text(
                        text = "MIRA Browser",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = Color.White
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0E1A3D),
                    border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.35f)),
                    modifier = Modifier.size(38.dp)
                ) {
                    IconButton(
                        onClick = { webViewInstance?.reload() },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CropFree,
                            contentDescription = "Scan / Viewfinder",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Top URL / Search Pill (Screen 6): [ G Search or enter URL    🎤 ]
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = Color(0xFF0A132F).copy(alpha = 0.9f),
                border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "G",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = Color(0xFF4285F4)
                    )

                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        placeholder = {
                            Text(
                                "Search or enter URL",
                                fontSize = 14.sp,
                                color = Color(0xFF8E9EB8)
                            )
                        },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            if (urlInput.isNotBlank()) navigateToUrl(urlInput)
                        }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("browser_main_url_field")
                    )

                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "Voice Search",
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { navigateToUrl("https://www.google.com") }
                    )
                }
            }

            if (pageProgress in 1..99 && !isShowingHome) {
                LinearProgressIndicator(
                    progress = { pageProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = Color(0xFF00E5FF)
                )
            }

            // Main Content Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (isShowingHome) {
                    // Screen 6: Home Dashboard
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Spacer(modifier = Modifier.height(20.dp))

                        // Google Logo (Screen 6)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("G", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4285F4))
                            Text("o", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEA4335))
                            Text("o", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFBBC05))
                            Text("g", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4285F4))
                            Text("l", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color(0xFF34A853))
                            Text("e", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEA4335))
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // Centered Google Search Input (Screen 6)
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = Color(0xFF0C1635),
                            border = BorderStroke(1.dp, Color(0xFF1E2E58)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                OutlinedTextField(
                                    value = googleSearchInput,
                                    onValueChange = { googleSearchInput = it },
                                    placeholder = {
                                        Text(
                                            "Search on Google...",
                                            fontSize = 14.sp,
                                            color = Color(0xFF8E9EB8)
                                        )
                                    },
                                    singleLine = true,
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White
                                    ),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = {
                                        if (googleSearchInput.isNotBlank()) navigateToUrl(googleSearchInput)
                                    }),
                                    modifier = Modifier.weight(1f)
                                )

                                IconButton(
                                    onClick = {
                                        if (googleSearchInput.isNotBlank()) navigateToUrl(googleSearchInput)
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = "Search",
                                        tint = Color(0xFF00E5FF),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(26.dp))

                        // 4 Social Shortcuts (Screen 6: YouTube, Facebook, Instagram, X)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            listOf(
                                Triple("YouTube", Color(0xFFFF0000), "https://www.youtube.com"),
                                Triple("Facebook", Color(0xFF1877F2), "https://www.facebook.com"),
                                Triple("Instagram", Color(0xFFE1306C), "https://www.instagram.com"),
                                Triple("X", Color(0xFF1A1A1A), "https://x.com")
                            ).forEach { (name, color, url) ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.clickable { navigateToUrl(url) }
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = color,
                                        modifier = Modifier.size(50.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            when (name) {
                                                "YouTube" -> Icon(Icons.Rounded.PlayArrow, contentDescription = name, tint = Color.White, modifier = Modifier.size(26.dp))
                                                "Facebook" -> Text("f", fontWeight = FontWeight.Bold, fontSize = 26.sp, color = Color.White)
                                                "Instagram" -> Icon(Icons.Rounded.CameraAlt, contentDescription = name, tint = Color.White, modifier = Modifier.size(24.dp))
                                                else -> Text("𝕏", fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Color.White)
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(name, fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f))
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(26.dp))

                        // Quick Access Section (Screen 6): Bookmarks, Downloads, History, Tabs
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Quick Access",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = Color.White,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                listOf(
                                    Triple("Bookmarks", Icons.Rounded.Star, Color(0xFF00E5FF)),
                                    Triple("Downloads", Icons.Rounded.Download, Color(0xFF00B0FF)),
                                    Triple("History", Icons.Rounded.History, Color(0xFF7C4DFF)),
                                    Triple("Tabs", Icons.Rounded.Tab, Color(0xFF00E5FF))
                                ).forEach { (title, icon, tint) ->
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = Color(0xFF0C1635),
                                        border = BorderStroke(1.dp, Color(0xFF1A2A54)),
                                        modifier = Modifier
                                            .size(76.dp)
                                            .clickable {
                                                when (title) {
                                                    "Bookmarks" -> showBookmarksDrawer = true
                                                    "Downloads" -> showDownloadsSheet = true
                                                    else -> showBookmarksDrawer = true
                                                }
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(24.dp))
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(title, fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f))
                                        }
                                    }
                                }
                            }
                        }

                        // Curved Earth horizon glow at bottom (Screen 6)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            Color(0xFF00E5FF).copy(alpha = 0.25f),
                                            Color(0xFF1976D2).copy(alpha = 0.15f),
                                            Color.Transparent
                                        ),
                                        radius = 350f
                                    )
                                )
                        )
                    }
                } else if (webViewError != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = Color(0xFFFFB300),
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Unable to start built-in WebView",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = webViewError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF8E9EB8)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { webViewError = null }
                            ) {
                                Text("Retry", color = Color.White)
                            }
                            Button(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(loadedUrl)))
                                    }
                                }
                            ) {
                                Text("Open External")
                            }
                        }
                    }
                } else {
                    // Full WebView rendering web page
                    AndroidView(
                        factory = { ctx ->
                            runCatching {
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.loadWithOverviewMode = true
                                    settings.useWideViewPort = true
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                            val url = request?.url?.toString().orEmpty()
                                            if (url.startsWith("http://") || url.startsWith("https://")) {
                                                return false
                                            }
                                            runCatching {
                                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }
                                            return true
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            if (url != null) {
                                                loadedUrl = url
                                                urlInput = url
                                                canGoBack = view?.canGoBack() == true
                                                canGoForward = view?.canGoForward() == true
                                            }
                                        }
                                    }
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            super.onProgressChanged(view, newProgress)
                                            pageProgress = newProgress
                                        }
                                    }
                                    loadUrl(loadedUrl)
                                    webViewInstance = this
                                }
                            }.getOrElse { err ->
                                webViewError = err.localizedMessage ?: "Android System WebView is unavailable."
                                android.widget.FrameLayout(ctx)
                            }
                        },
                        onRelease = { view ->
                            if (view is WebView) {
                                runCatching {
                                    view.stopLoading()
                                    view.destroy()
                                }
                                if (webViewInstance === view) {
                                    webViewInstance = null
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Bottom Browser Navigation Bar (Screen 6): [ < ] [ > ] [ 🏠 ] [ ⛶ ] [ ≡ ]
            Surface(
                color = Color(0xFF060D22).copy(alpha = 0.98f),
                border = BorderStroke(0.6.dp, Color(0xFF17264E)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (!isShowingHome) {
                                if (webViewInstance?.canGoBack() == true) webViewInstance?.goBack() else isShowingHome = true
                            }
                        },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }

                    IconButton(
                        onClick = { if (!isShowingHome) webViewInstance?.goForward() },
                        enabled = canGoForward,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Forward",
                            tint = if (canGoForward) Color.White else Color(0xFF455A7A)
                        )
                    }

                    IconButton(
                        onClick = { isShowingHome = true },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Home,
                            contentDescription = "Home",
                            tint = if (isShowingHome) Color(0xFF00E5FF) else Color.White
                        )
                    }

                    IconButton(
                        onClick = {
                            if (!isShowingHome) webViewInstance?.reload() else isShowingHome = false
                        },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = Color.White)
                    }

                    IconButton(
                        onClick = { showBookmarksDrawer = true },
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Menu", tint = Color.White)
                    }
                }
            }
        }
    }

    if (showBookmarksDrawer) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showBookmarksDrawer = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF080F26),
                border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .height(480.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Bookmarks & History", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        IconButton(onClick = { showBookmarksDrawer = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(bookmarks, key = { idx, b -> "${idx}_${b.url}" }) { _, b ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF0C1635),
                                border = BorderStroke(0.6.dp, Color(0xFF1B2B56)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        navigateToUrl(b.url)
                                        showBookmarksDrawer = false
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(b.title, style = MaterialTheme.typography.titleSmall, color = Color.White)
                                    Text(
                                        b.url,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF00E5FF),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDownloadsSheet) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showDownloadsSheet = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF080F26),
                border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .height(420.dp)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("MIRA Browser Downloads", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        IconButton(onClick = { showDownloadsSheet = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Downloaded media and web files appear here automatically.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF8E9EB8)
                        )
                    }
                }
            }
        }
    }
}
