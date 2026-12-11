package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.AiErrorLogEntry
import com.example.ai.AiFailoverSettings
import com.example.ai.AiProviderHealthState
import com.example.ai.AiProviderStatus
import com.example.ai.VoiceSettingsPrefs
import com.example.auth.GoogleSignInDiagnostics
import com.example.data.model.ThemeMode
import com.example.diagnostics.CrashDiagnostics
import com.example.firebase.AppCheckDiagnostics
import com.example.firebase.FirebaseSafeInit
import com.example.ui.components.MiraOrb
import com.example.ui.components.MiraOrbState
import com.example.ui.theme.SpaceGroteskFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class TopMenuItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tintColor: Color
) {
    ACCOUNT("account", "Account", "Google Sign-In & Profile", Icons.Rounded.AccountCircle, Color(0xFF00E5FF)),
    CHAT_HISTORY("history", "Chat History", "Saved conversation threads", Icons.Rounded.History, Color(0xFF00B0FF)),
    PROJECTS("projects", "Projects", "Custom contexts & workspaces", Icons.Rounded.Folder, Color(0xFF7C4DFF)),
    PLUGINS("plugins", "Plugins", "Web search, weather, math & tools", Icons.Rounded.Extension, Color(0xFF00E5FF)),
    CONNECTORS("connectors", "Connectors", "App launchers, Gmail & Drive", Icons.Rounded.Link, Color(0xFF00B0FF)),
    SAVED_FILES("saved_files", "Saved Files", "Attachments & AI Studio media", Icons.Rounded.Bookmark, Color(0xFFFFB300)),
    DOWNLOADS("downloads", "Downloads & Export", "Export TXT / PDF & Media Studio", Icons.Rounded.Download, Color(0xFF2979FF)),
    BROWSER("browser", "Browser", "Built-in MIRA Web Browser", Icons.Rounded.Public, Color(0xFF7C4DFF)),
    VOICE_SETTINGS("voice_settings", "Voice Settings", "Wake words, TTS & animations", Icons.Rounded.Mic, Color(0xFF00E5FF)),
    APP_SETTINGS("app_settings", "AI Providers & Settings", "Multi-provider failover, status & config", Icons.Rounded.Settings, Color(0xFF00B0FF)),
    PRIVACY_SECURITY("privacy", "Privacy & Security", "App Check diagnostics & Firestore rules", Icons.Rounded.Lock, Color(0xFF00E5FF)),
    HELP_SUPPORT("help", "Help & Support", "Explore capabilities & guide", Icons.Rounded.Help, Color(0xFF00B0FF))
}

@Composable
fun TopMenuHubDialog(
    isAuthenticated: Boolean,
    userName: String,
    userEmail: String?,
    userPhotoUrl: String?,
    themeMode: ThemeMode,
    onToggleTheme: () -> Unit,
    onSelectItem: (TopMenuItem) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = themeMode != ThemeMode.LIGHT

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF080F26).copy(alpha = 0.98f),
            border = BorderStroke(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.35f)),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.92f)
                .testTag("top_menu_hub_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        MiraOrb(
                            orbState = MiraOrbState.IDLE,
                            modifier = Modifier.size(44.dp)
                        )
                        Column {
                            Text(
                                text = "MIRA AI Hub",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp,
                                color = Color.White
                            )
                            Text(
                                text = if (isAuthenticated) (userEmail ?: userName) else "Guest Session • Tap Account to sync",
                                fontSize = 11.sp,
                                color = Color(0xFF00E5FF).copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF0E1A3D),
                        border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.35f)),
                        modifier = Modifier.size(40.dp)
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxSize().testTag("close_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color(0xFF16254F), thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(TopMenuItem.entries) { item ->
                        Surface(
                            onClick = { onSelectItem(item) },
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF0C1635).copy(alpha = 0.78f),
                            border = BorderStroke(0.6.dp, Color(0xFF1A2A54)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("menu_item_${item.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = item.tintColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column {
                                        Text(
                                            text = item.title,
                                            fontFamily = SpaceGroteskFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp,
                                            color = Color.White
                                        )
                                        Text(
                                            text = item.subtitle,
                                            fontSize = 11.sp,
                                            color = Color(0xFF8E9EB8),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = Color(0xFF5A729E),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = Color(0xFF16254F), thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DarkMode,
                            contentDescription = null,
                            tint = Color(0xFFB388FF),
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Dark Mode",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = Color.White
                        )
                    }

                    Switch(
                        checked = isDark,
                        onCheckedChange = { onToggleTheme() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF7C4DFF),
                            uncheckedThumbColor = Color(0xFF8E9EB8),
                            uncheckedTrackColor = Color(0xFF16254F)
                        ),
                        modifier = Modifier.testTag("hub_dark_mode_switch")
                    )
                }
            }
        }
    }
}

@Composable
fun SubFeatureDetailDialog(
    item: TopMenuItem,
    isAuthenticated: Boolean,
    userName: String,
    userEmail: String?,
    voiceSettings: VoiceSettingsPrefs,
    failoverSettings: AiFailoverSettings,
    providerStatuses: List<AiProviderStatus>,
    errorLogs: List<AiErrorLogEntry>,
    onSaveVoiceSettings: (VoiceSettingsPrefs) -> Unit,
    onSaveFailoverSettings: (AiFailoverSettings) -> Unit,
    onRefreshProviderStatus: () -> Unit,
    onOpenGeneralSettings: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenMediaStudio: () -> Unit,
    onRunPrompt: (String) -> Unit,
    onExportTxt: () -> Unit,
    onExportPdf: () -> Unit,
    onDismiss: () -> Unit
) {
    if (item == TopMenuItem.VOICE_SETTINGS) {
        VoiceSettingsDialog(
            voiceSettings = voiceSettings,
            onSaveVoiceSettings = onSaveVoiceSettings,
            onDismiss = onDismiss
        )
        return
    }

    if (item == TopMenuItem.APP_SETTINGS) {
        AppSettingsDialog(
            failoverSettings = failoverSettings,
            providerStatuses = providerStatuses,
            errorLogs = errorLogs,
            onSaveFailoverSettings = onSaveFailoverSettings,
            onRefreshProviderStatus = onRefreshProviderStatus,
            onOpenGeneralSettings = onOpenGeneralSettings,
            onDismiss = onDismiss
        )
        return
    }

    if (item == TopMenuItem.HELP_SUPPORT) {
        ExploreFutureDialog(onDismiss = onDismiss)
        return
    }

    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val appCheckDiag = remember { AppCheckDiagnostics.status }
    val localDebugSecret = remember { AppCheckDiagnostics.readLocalDebugSecret(context) }
    var copiedDebugSecret by remember { mutableStateOf(false) }
    val googleSignInDiag = remember { GoogleSignInDiagnostics.inspect(context) }
    var copiedSha by remember { mutableStateOf(false) }
    var lastCrashReport by remember { mutableStateOf(CrashDiagnostics.readLastCrashReport(context)) }
    var copiedCrashReport by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF080F26).copy(alpha = 0.98f),
            border = BorderStroke(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.35f)),
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.80f)
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = item.tintColor,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = item.title,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = Color.White
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (item) {
                        TopMenuItem.PROJECTS -> {
                            item {
                                Text("Launch a Project Workspace", fontWeight = FontWeight.SemiBold, color = Color.White)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Tap any workspace below to start a focused AI session immediately.", color = Color(0xFF8E9EB8), fontSize = 13.sp)
                            }
                            val projectTemplates = listOf(
                                "Kotlin & Android Architecture" to "Help me design a clean MVVM Android Jetpack Compose feature with StateFlow.",
                                "Content & Social Strategy" to "Create a 7-day social content plan with captions and hooks for my brand.",
                                "Research & Study Assistant" to "Help me break down a complex topic into step-by-step study notes.",
                                "Multilingual Writing Partner" to "Help me draft clear messages in English, Hindi, Bengali, and Hinglish."
                            )
                            items(projectTemplates) { (title, prompt) ->
                                Surface(
                                    onClick = {
                                        onDismiss()
                                        onRunPrompt(prompt)
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF0C1635),
                                    border = BorderStroke(1.dp, Color(0xFF1F3266)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            Text(prompt, color = Color(0xFF8E9EB8), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = Color(0xFF00E5FF))
                                    }
                                }
                            }
                        }

                        TopMenuItem.PLUGINS -> {
                            item {
                                Text("Built-in Intelligent Plugins (Tap to Run)", fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                            val plugins = listOf(
                                Triple("Live Web Search", "DuckDuckGo & Wikipedia lookup", "Search the web for today's top technology updates."),
                                Triple("Weather Forecast", "Open-Meteo real-time telemetry", "What is the current weather in New Delhi and Kolkata?"),
                                Triple("Math Solver", "Precision scientific evaluator", "Calculate (450 * 18) + sqrt(14400) step by step."),
                                Triple("Date & Timezone", "Live IANA clock & conversion", "What is the current date and time in Asia/Kolkata and UTC?")
                            )
                            items(plugins) { (name, desc, samplePrompt) ->
                                Surface(
                                    onClick = {
                                        onDismiss()
                                        onRunPrompt(samplePrompt)
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF0C1635),
                                    border = BorderStroke(1.dp, Color(0xFF1F3266)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(name, color = Color(0xFF00E5FF), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            Text(desc, color = Color(0xFF8E9EB8), fontSize = 12.sp)
                                        }
                                        Text("Run", color = Color(0xFF00E676), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                }
                            }
                        }

                        TopMenuItem.CONNECTORS -> {
                            item {
                                Text("Workspace & Android App Connectors", fontWeight = FontWeight.SemiBold, color = Color.White)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "Launch Gmail, Drive, Calendar, Maps, YouTube, and built-in web tools directly from MIRA Tools.",
                                    color = Color(0xFF8E9EB8),
                                    fontSize = 13.sp
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        onDismiss()
                                        onOpenTools()
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text("Open MIRA Tools & App Connectors", color = Color(0xFF030612), fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onOpenBrowser()
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text("Open MIRA Web Browser", color = Color.White)
                                }
                            }
                        }

                        TopMenuItem.DOWNLOADS, TopMenuItem.SAVED_FILES -> {
                            item {
                                Text("Exports, Documents & Generated Media", fontWeight = FontWeight.SemiBold, color = Color.White)
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    onClick = {
                                        onDismiss()
                                        onExportTxt()
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF0C1635),
                                    border = BorderStroke(1.dp, Color(0xFF1F3266)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, tint = Color(0xFF00E5FF))
                                        Column {
                                            Text("Export Chat as TXT", color = Color.White, fontWeight = FontWeight.SemiBold)
                                            Text("Save conversation transcript to device", color = Color(0xFF8E9EB8), fontSize = 12.sp)
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    onClick = {
                                        onDismiss()
                                        onExportPdf()
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF0C1635),
                                    border = BorderStroke(1.dp, Color(0xFF1F3266)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, tint = Color(0xFFB388FF))
                                        Column {
                                            Text("Export Chat as PDF", color = Color.White, fontWeight = FontWeight.SemiBold)
                                            Text("Generate formatted PDF document", color = Color(0xFF8E9EB8), fontSize = 12.sp)
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Surface(
                                    onClick = {
                                        onDismiss()
                                        onOpenMediaStudio()
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF0C1635),
                                    border = BorderStroke(1.dp, Color(0xFF1F3266)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFF00E676))
                                        Column {
                                            Text("Open AI Image & Video Studio", color = Color.White, fontWeight = FontWeight.SemiBold)
                                            Text("View saved studio renders & generate new ones", color = Color(0xFF8E9EB8), fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }

                        TopMenuItem.PRIVACY_SECURITY -> {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF0C1635),
                                    border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = Color(0xFF00E5FF))
                                            Text("Firebase App Check Diagnostics", color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                        Text(
                                            text = "Status: ${appCheckDiag.modeLabel}",
                                            color = Color(0xFF00E5FF),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = appCheckDiag.detailMessage,
                                            color = Color(0xFF8E9EB8),
                                            fontSize = 12.sp
                                        )
                                        if (appCheckDiag.isDebugBuild && !localDebugSecret.isNullOrBlank()) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = "Device Debug Token:",
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = localDebugSecret,
                                                color = Color(0xFF00E5FF),
                                                fontSize = 11.sp
                                            )
                                            OutlinedButton(
                                                onClick = {
                                                    clipboardManager.setText(AnnotatedString(localDebugSecret))
                                                    copiedDebugSecret = true
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Icon(
                                                    imageVector = if (copiedDebugSecret) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                                    contentDescription = "Copy debug token",
                                                    tint = Color(0xFF00E5FF),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = if (copiedDebugSecret) "Debug Token Copied" else "Copy App Check Debug Token",
                                                    color = Color.White,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF0C1635),
                                    border = BorderStroke(
                                        1.dp,
                                        if (lastCrashReport != null) Color(0xFFFF5252).copy(alpha = 0.55f) else Color(0xFF1F3266)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "Startup & Crash Diagnostics",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                         Text(
                                            text = "Firebase Init: ${if (FirebaseSafeInit.isDefaultAppInitialized()) "Ready" else (FirebaseSafeInit.initializationError ?: "Unavailable")}",
                                            color = Color(0xFF00E5FF),
                                            fontSize = 12.sp
                                        )
                                        Text(
                                            text = "Firebase Auth: ${if (FirebaseSafeInit.safeAuth(context) != null) "Ready" else (FirebaseSafeInit.authInitializationError ?: "Unavailable")}",
                                            color = if (FirebaseSafeInit.safeAuth(context) != null) Color(0xFF00E676) else Color(0xFFFF8A80),
                                            fontSize = 12.sp
                                        )
                                        val startupLogsText = remember(context) {
                                            FirebaseSafeInit.getStartupLogsSnapshot().joinToString("\n")
                                        }
                                        if (startupLogsText.isNotBlank()) {
                                            Text(
                                                text = "Startup Log Buffer:\n$startupLogsText",
                                                color = Color(0xFF8E9EB8),
                                                fontSize = 10.sp,
                                                lineHeight = 13.sp
                                            )
                                        }
                                        val crashLog = lastCrashReport
                                        if (crashLog.isNullOrBlank()) {
                                            Text(
                                                text = "No uncaught crashes recorded on this device.",
                                                color = Color(0xFF8E9EB8),
                                                fontSize = 12.sp
                                            )
                                        } else {
                                            Text(
                                                text = crashLog.take(700),
                                                color = Color(0xFFFFB4AB),
                                                fontSize = 11.sp,
                                                lineHeight = 15.sp
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        clipboardManager.setText(AnnotatedString(crashLog))
                                                        copiedCrashReport = true
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text(
                                                        text = if (copiedCrashReport) "Copied" else "Copy Log",
                                                        color = Color.White,
                                                        fontSize = 12.sp
                                                    )
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        CrashDiagnostics.clearLastCrashReport(context)
                                                        lastCrashReport = null
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text("Clear", color = Color(0xFFFF8A80), fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF0C1635),
                                    border = BorderStroke(1.dp, Color(0xFF1F3266)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text(
                                            text = "Google Sign-In & OAuth Diagnostics",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Package: ${googleSignInDiag.packageName}",
                                            color = Color(0xFF8E9EB8),
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = "Web Client ID: ${googleSignInDiag.webClientIdPreview}",
                                            color = if (googleSignInDiag.webClientIdConfigured) Color(0xFF00E5FF) else Color(0xFFFF8A80),
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = "Credential Manager: ${if (googleSignInDiag.credentialManagerAvailable) "Available" else "Unavailable"}",
                                            color = if (googleSignInDiag.credentialManagerAvailable) Color(0xFF00E676) else Color(0xFFFF8A80),
                                            fontSize = 11.sp
                                        )
                                        googleSignInDiag.apkSha1?.let { sha1 ->
                                            Text(
                                                text = "Active APK SHA-1:\n$sha1",
                                                color = Color(0xFF00E5FF),
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp
                                            )
                                        }
                                        googleSignInDiag.apkSha256?.let { sha256 ->
                                            Text(
                                                text = "Active APK SHA-256:\n$sha256",
                                                color = Color(0xFF8E9EB8),
                                                fontSize = 10.sp,
                                                lineHeight = 13.sp
                                            )
                                        }
                                        if (!googleSignInDiag.apkSha1.isNullOrBlank()) {
                                            OutlinedButton(
                                                onClick = {
                                                    val bundle = buildString {
                                                        appendLine("Package: ${googleSignInDiag.packageName}")
                                                        appendLine("SHA-1: ${googleSignInDiag.apkSha1}")
                                                        googleSignInDiag.apkSha256?.let { appendLine("SHA-256: $it") }
                                                    }.trim()
                                                    clipboardManager.setText(AnnotatedString(bundle))
                                                    copiedSha = true
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = if (copiedSha) "SHA Fingerprints Copied" else "Copy APK SHA-1 / SHA-256",
                                                    color = Color.White,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    "Zero-Trust Architecture:\n" +
                                        "• API credentials live strictly in Firebase Secret Manager on the backend — never inside the Android APK.\n" +
                                        "• Private Firestore data is scoped strictly to request.auth.uid.\n" +
                                        "• Social publishing always requires explicit user approval.",
                                    color = Color(0xFF8E9EB8),
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }

                        else -> {
                            item {
                                Text(
                                    text = if (isAuthenticated) "Signed in as ${userEmail ?: userName}" else "Guest Mode",
                                    color = Color(0xFF8E9EB8),
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Done", color = Color(0xFF030612), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun VoiceSettingsDialog(
    voiceSettings: VoiceSettingsPrefs,
    onSaveVoiceSettings: (VoiceSettingsPrefs) -> Unit,
    onDismiss: () -> Unit
) {
    var voiceAssistantEnabled by remember(voiceSettings.voiceAssistantEnabled) {
        mutableStateOf(voiceSettings.voiceAssistantEnabled)
    }
    var selectedWakeWord by remember(voiceSettings.wakeWord) {
        mutableStateOf(voiceSettings.wakeWord)
    }
    var selectedOrbAnim by remember(voiceSettings.listeningOrbStyle) {
        mutableIntStateOf(voiceSettings.listeningOrbStyle)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF070E24).copy(alpha = 0.98f),
            border = BorderStroke(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.4f)),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f)
                .testTag("voice_settings_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    Text(
                        text = "Voice Settings",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = Color.White
                    )
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF0C1635),
                            border = BorderStroke(0.8.dp, Color(0xFF1B2B56)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Voice Assistant",
                                        fontFamily = SpaceGroteskFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 16.sp,
                                        color = Color.White
                                    )
                                    Switch(
                                        checked = voiceAssistantEnabled,
                                        onCheckedChange = { voiceAssistantEnabled = it },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = Color(0xFF00E5FF)
                                        )
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Say \"$selectedWakeWord\" inside Voice Mode to trigger queries.",
                                    fontSize = 13.sp,
                                    color = Color(0xFF8E9EB8),
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }

                    item {
                        Column {
                            Text(
                                text = "Wake Word",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = Color.White,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("MIRA", "HEY MIRA", "HEY").forEach { word ->
                                    val isSelected = selectedWakeWord == word
                                    Surface(
                                        onClick = { selectedWakeWord = word },
                                        shape = RoundedCornerShape(50),
                                        color = if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.2f) else Color(0xFF0C1635),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSelected) Color(0xFF00E5FF) else Color(0xFF1B2B56)
                                        )
                                    ) {
                                        Text(
                                            text = word,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) Color(0xFF00E5FF) else Color.White,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Column {
                            Text(
                                text = "Listening Orb Style",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = Color.White,
                                modifier = Modifier.padding(bottom = 10.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                (0..3).forEach { index ->
                                    val isSelected = selectedOrbAnim == index
                                    Surface(
                                        onClick = { selectedOrbAnim = index },
                                        shape = RoundedCornerShape(18.dp),
                                        color = Color(0xFF0C1635),
                                        border = BorderStroke(
                                            1.5.dp,
                                            if (isSelected) Color(0xFF00E5FF) else Color(0xFF1B2B56)
                                        ),
                                        modifier = Modifier.size(68.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            MiraOrb(
                                                orbState = if (isSelected) MiraOrbState.LISTENING else MiraOrbState.IDLE,
                                                modifier = Modifier.size(52.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = {
                        onSaveVoiceSettings(
                            VoiceSettingsPrefs(
                                voiceAssistantEnabled = voiceAssistantEnabled,
                                wakeWord = selectedWakeWord,
                                listeningOrbStyle = selectedOrbAnim
                            )
                        )
                        onDismiss()
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_voice_settings_button")
                ) {
                    Text("Save & Apply", color = Color(0xFF030612), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppSettingsDialog(
    failoverSettings: AiFailoverSettings,
    providerStatuses: List<AiProviderStatus>,
    errorLogs: List<AiErrorLogEntry>,
    onSaveFailoverSettings: (AiFailoverSettings) -> Unit,
    onRefreshProviderStatus: () -> Unit,
    onOpenGeneralSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    var primaryProvider by remember(failoverSettings.preferredPrimaryProvider) {
        mutableStateOf(failoverSettings.preferredPrimaryProvider)
    }
    var autoFailover by remember(failoverSettings.autoFailoverEnabled) {
        mutableStateOf(failoverSettings.autoFailoverEnabled)
    }
    var useCloudFailover by remember(failoverSettings.useCloudBackendFailover) {
        mutableStateOf(failoverSettings.useCloudBackendFailover)
    }
    var maxRetries by remember(failoverSettings.maxRetriesPerProvider) {
        mutableIntStateOf(failoverSettings.maxRetriesPerProvider)
    }
    var timeoutMs by remember(failoverSettings.requestTimeoutMs) {
        mutableIntStateOf(failoverSettings.requestTimeoutMs)
    }

    val appCheckDiag = remember { AppCheckDiagnostics.status }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF070E24).copy(alpha = 0.98f),
            border = BorderStroke(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.4f)),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.90f)
                .testTag("app_settings_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = Color(0xFF00E5FF))
                        Column {
                            Text(
                                text = "AI Providers & Failover",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 19.sp,
                                color = Color.White
                            )
                            Text(
                                text = "Backend Secret Manager + Automatic Failover Monitor",
                                fontSize = 11.sp,
                                color = Color(0xFF8E9EB8)
                            )
                        }
                    }
                    IconButton(onClick = onRefreshProviderStatus, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh provider status", tint = Color(0xFF00E5FF))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF0C1635),
                            border = BorderStroke(1.dp, Color(0xFF1B2B56)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Security Guarantee", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF00E5FF))
                                Text(
                                    "All backup provider keys (Gemini, OpenAI, Anthropic, Groq, OpenRouter) live exclusively on Firebase Cloud Functions Secret Manager. Zero API keys are stored in this APK.",
                                    fontSize = 12.sp,
                                    color = Color(0xFF8E9EB8)
                                )
                                Text(
                                    "App Check: ${appCheckDiag.modeLabel}",
                                    fontSize = 12.sp,
                                    color = Color.White,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    item {
                        Text("Live Provider Health & Usage", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                    }

                    itemsIndexed(providerStatuses, key = { idx, s -> "${idx}_${s.id}" }) { _, status ->
                        val badgeColor = when (status.state) {
                            AiProviderHealthState.HEALTHY -> Color(0xFF00E676)
                            AiProviderHealthState.STANDBY -> Color(0xFF00B0FF)
                            AiProviderHealthState.RATE_LIMITED, AiProviderHealthState.QUOTA_EXHAUSTED -> Color(0xFFFFB300)
                            AiProviderHealthState.DEGRADED -> Color(0xFFFF5252)
                            AiProviderHealthState.UNCONFIGURED -> Color(0xFF64748B)
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF0C1635),
                            border = BorderStroke(0.8.dp, Color(0xFF1B2B56)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = status.displayName,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = Color.White,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = badgeColor.copy(alpha = 0.18f),
                                        border = BorderStroke(0.8.dp, badgeColor.copy(alpha = 0.6f))
                                    ) {
                                        Text(
                                            text = status.state.label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeColor,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Model: ${status.modelName} • Req: ${status.requestsCount} • OK: ${status.successCount} • Failovers: ${status.failoverCount}" +
                                        (status.lastLatencyMs?.let { " • ${it}ms" } ?: ""),
                                    fontSize = 11.sp,
                                    color = Color(0xFF8E9EB8)
                                )
                                if (!status.lastError.isNullOrBlank()) {
                                    Text(
                                        text = "Last note: ${status.lastError}",
                                        fontSize = 11.sp,
                                        color = Color(0xFFFF8A80)
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF0C1635),
                            border = BorderStroke(0.8.dp, Color(0xFF1B2B56)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Failover Routing Policy", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)

                                Text("Primary Provider", fontSize = 12.sp, color = Color(0xFF8E9EB8))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        "gemini_ai_logic" to "Gemini Primary",
                                        "gemini_flash_lite" to "Gemini Backup",
                                        "cloud_backend_router" to "Cloud Multi-Provider"
                                    ).forEach { (id, label) ->
                                        FilterChip(
                                            selected = primaryProvider == id,
                                            onClick = { primaryProvider = id },
                                            label = { Text(label, fontSize = 12.sp) }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Automatic Failover", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        Text("Switch provider on 429, 503, quota or timeout", color = Color(0xFF8E9EB8), fontSize = 11.sp)
                                    }
                                    Switch(checked = autoFailover, onCheckedChange = { autoFailover = it })
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Cloud Backend Failover (/v1/ai/chat)", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        Text("Route to backend multi-provider secrets when needed", color = Color(0xFF8E9EB8), fontSize = 11.sp)
                                    }
                                    Switch(checked = useCloudFailover, onCheckedChange = { useCloudFailover = it })
                                }

                                Text("Transient Retries per Provider: $maxRetries (Exponential Backoff)", color = Color.White, fontSize = 12.sp)
                                Slider(
                                    value = maxRetries.toFloat(),
                                    onValueChange = { maxRetries = it.roundToInt().coerceIn(0, 2) },
                                    valueRange = 0f..2f,
                                    steps = 1
                                )

                                Text("Attempt Timeout: ${timeoutMs / 1000}s", color = Color.White, fontSize = 12.sp)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(15_000, 25_000, 35_000).forEach { ms ->
                                        FilterChip(
                                            selected = timeoutMs == ms,
                                            onClick = { timeoutMs = ms },
                                            label = { Text("${ms / 1000}s") }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (errorLogs.isNotEmpty()) {
                        item {
                            Text("Recent Failover & Error Logs", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                        }
                        itemsIndexed(
                            errorLogs.take(8),
                            key = { idx, log -> "${idx}_${log.timestampMs}_${log.providerId}_${log.errorCode}" }
                        ) { _, log ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF0A1228),
                                border = BorderStroke(0.6.dp, Color(0xFF1B2B56)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "${timeFormatter.format(Date(log.timestampMs))} • ${log.providerId} • ${log.errorCode}",
                                        fontSize = 11.sp,
                                        color = Color(0xFF00E5FF),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = log.message,
                                        fontSize = 11.sp,
                                        color = Color(0xFFCBD5E1)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenGeneralSettings()
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Account & Lang", color = Color.White, maxLines = 1)
                    }
                    Button(
                        onClick = {
                            onSaveFailoverSettings(
                                AiFailoverSettings(
                                    preferredPrimaryProvider = primaryProvider,
                                    autoFailoverEnabled = autoFailover,
                                    maxRetriesPerProvider = maxRetries,
                                    requestTimeoutMs = timeoutMs,
                                    useCloudBackendFailover = useCloudFailover
                                )
                            )
                            onDismiss()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_failover_settings_button")
                    ) {
                        Text("Save Failover", color = Color(0xFF030612), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun ExploreFutureDialog(
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF030718).copy(alpha = 0.98f),
            border = BorderStroke(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.45f)),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.90f)
                .testTag("explore_future_dialog")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(140.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF00E5FF).copy(alpha = 0.35f),
                                    Color(0xFF1976D2).copy(alpha = 0.20f),
                                    Color.Transparent
                                ),
                                radius = 450f
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                            }
                        }

                        MiraOrb(
                            orbState = MiraOrbState.IDLE,
                            modifier = Modifier.size(120.dp)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "MIRA AI",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 28.sp,
                            letterSpacing = 2.sp,
                            color = Color.White
                        )

                        Text(
                            text = "Multi-Provider Resilient AI Assistant",
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 13.sp,
                            color = Color(0xFF00E5FF),
                            fontWeight = FontWeight.Medium
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        val features = listOf(
                            "AI Chat & Automatic Multi-Provider Failover",
                            "Image & Veo Video Generation Studio",
                            "Document & Photo Analysis (PDF/DOCX/TXT)",
                            "Built-in MIRA Web Browser",
                            "Multilingual (English, Hindi, Bengali, Hinglish)",
                            "Live Voice Mode & TTS Read-Aloud",
                            "Smart Android App Tools & Connectors"
                        )

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(0.92f)
                        ) {
                            features.forEach { feat ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFF00B0FF),
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = feat,
                                        fontFamily = SpaceGroteskFontFamily,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = 0.95f)
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF0E1A3D),
                        border = BorderStroke(1.5.dp, Color(0xFF00E5FF)),
                        tonalElevation = 8.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Continue with MIRA AI",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}
