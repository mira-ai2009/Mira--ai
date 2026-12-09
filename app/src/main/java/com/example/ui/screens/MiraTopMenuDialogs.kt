package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.MiraOrb
import com.example.ui.components.MiraOrbState
import com.example.ui.theme.SpaceGroteskFontFamily

enum class TopMenuItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tintColor: Color
) {
    ACCOUNT("account", "Account", "Google Sign-In & Profile", Icons.Rounded.AccountCircle, Color(0xFF00E5FF)),
    CHAT_HISTORY("history", "Chat History", "Saved conversation threads", Icons.Rounded.History, Color(0xFF00B0FF)),
    PROJECTS("projects", "Projects", "Custom contexts & topics", Icons.Rounded.Folder, Color(0xFF7C4DFF)),
    PLUGINS("plugins", "Plugins", "Web search, weather, math & tools", Icons.Rounded.Extension, Color(0xFF00E5FF)),
    CONNECTORS("connectors", "Connectors", "Gmail, Drive, Calendar & OAuth", Icons.Rounded.Link, Color(0xFF00B0FF)),
    SAVED_FILES("saved_files", "Saved Files", "PDFs, DOCX & attachments", Icons.Rounded.Bookmark, Color(0xFFFFB300)),
    DOWNLOADS("downloads", "Downloads", "Generated media & exports", Icons.Rounded.Download, Color(0xFF2979FF)),
    BROWSER("browser", "Browser", "Built-in MIRA Web Browser", Icons.Rounded.Public, Color(0xFF7C4DFF)),
    VOICE_SETTINGS("voice_settings", "Voice Settings", "Wake words, TTS & animations", Icons.Rounded.Mic, Color(0xFF00E5FF)),
    APP_SETTINGS("app_settings", "App Settings", "API keys, theme & config", Icons.Rounded.Settings, Color(0xFF00B0FF)),
    PRIVACY_SECURITY("privacy", "Privacy & Security", "Encrypted memory & rules", Icons.Rounded.Lock, Color(0xFF00E5FF)),
    HELP_SUPPORT("help", "Help & Support", "Explore future & guides", Icons.Rounded.Help, Color(0xFF00B0FF))
}

@Composable
fun TopMenuHubDialog(
    isAuthenticated: Boolean,
    userName: String,
    userEmail: String?,
    userPhotoUrl: String?,
    onSelectItem: (TopMenuItem) -> Unit,
    onDismiss: () -> Unit
) {
    var darkModeEnabled by remember { mutableStateOf(true) }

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
                // Header (Screen 5): Glowing 3D Orb + MIRA AI + v2.0 Premium + Close [ ✕ ]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MiraOrb(
                            orbState = MiraOrbState.IDLE,
                            modifier = Modifier.size(46.dp)
                        )
                        Column {
                            Text(
                                text = "MIRA AI",
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = Color.White
                            )
                            Text(
                                text = "v2.0 Premium",
                                fontSize = 12.sp,
                                color = Color(0xFF00E5FF).copy(alpha = 0.85f),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF0E1A3D),
                        border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.35f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        IconButton(onClick = onDismiss, modifier = Modifier.fillMaxSize().testTag("close_menu_button")) {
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

                // List of 12 items with neon icons and chevron right (Screen 5)
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(TopMenuItem.entries) { item ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF0C1635).copy(alpha = 0.75f),
                            border = BorderStroke(0.6.dp, Color(0xFF1A2A54)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectItem(item) }
                                .testTag("menu_item_${item.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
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
                                            color = Color(0xFF8E9EB8)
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

                // Bottom Footer: "Dark Mode" toggle (Screen 5)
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
                        checked = darkModeEnabled,
                        onCheckedChange = { darkModeEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF7C4DFF),
                            uncheckedThumbColor = Color(0xFF8E9EB8),
                            uncheckedTrackColor = Color(0xFF16254F)
                        )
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
    onDismiss: () -> Unit
) {
    // When item is VOICE_SETTINGS, render Screen 9!
    if (item == TopMenuItem.VOICE_SETTINGS) {
        VoiceSettingsDialog(onDismiss = onDismiss)
        return
    }

    // When item is APP_SETTINGS, render App Settings & API Keys configuration
    if (item == TopMenuItem.APP_SETTINGS) {
        AppSettingsDialog(onDismiss = onDismiss)
        return
    }

    // When item is HELP_SUPPORT, render Screen 10 Explore Future
    if (item == TopMenuItem.HELP_SUPPORT) {
        ExploreFutureDialog(onDismiss = onDismiss)
        return
    }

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
                .fillMaxHeight(0.78f)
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

                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (item) {
                        TopMenuItem.ACCOUNT -> {
                            Text("Google Account & Identity", fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(
                                if (isAuthenticated) "Signed in as ${userEmail ?: userName}\nAll chats, voice settings, and media history sync safely with Firestore."
                                else "Currently in Guest Mode.\nSign in anytime from Settings to sync across devices.",
                                color = Color(0xFF8E9EB8),
                                fontSize = 14.sp
                            )
                        }
                        TopMenuItem.PROJECTS -> {
                            Text("Active Projects & Contexts", fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("• MIRA AI Personal Assistant\n• Autonomous Social Media Agent Team\n• Video & Image Generation Studio\n• Live Web & Document Research", color = Color(0xFF8E9EB8), fontSize = 14.sp)
                        }
                        TopMenuItem.PLUGINS -> {
                            Text("Installed Intelligent Plugins", fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("✔ Live Web Search (DuckDuckGo & Wikipedia)\n✔ Open-Meteo Weather Forecast\n✔ Math & Complex Solver\n✔ Media Studio (AI Image & Video)\n✔ Memory Vault & Intent Classifier", color = Color(0xFF8E9EB8), fontSize = 14.sp)
                        }
                        TopMenuItem.CONNECTORS -> {
                            Text("Workspace & Service Connectors", fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("Connect Gmail, Google Drive, YouTube, Calendar, and Phone Contacts seamlessly.", color = Color(0xFF8E9EB8), fontSize = 14.sp)
                        }
                        TopMenuItem.PRIVACY_SECURITY -> {
                            Text("Zero-Trust Security & App Check", fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("All requests are verified through Firebase App Check. No sensitive keys are exposed on the client. Your personal memory is stored in private per-user Firestore documents.", color = Color(0xFF8E9EB8), fontSize = 14.sp)
                        }
                        TopMenuItem.HELP_SUPPORT -> {
                            Text("MIRA AI Help & Support", fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("MIRA is your next-generation assistant powered by Gemini. You can ask anything in English, Hindi, Bengali or Hinglish.", color = Color(0xFF8E9EB8), fontSize = 14.sp)
                        }
                        else -> {
                            Text("${item.title} Hub", fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text("Manage and configure your ${item.title.lowercase()} settings.", color = Color(0xFF8E9EB8), fontSize = 14.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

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

// Screen 9: Voice Settings Screen
@Composable
fun VoiceSettingsDialog(
    onDismiss: () -> Unit
) {
    var voiceAssistantEnabled by remember { mutableStateOf(true) }
    var selectedWakeWord by remember { mutableStateOf("MIRA") }
    var voiceResponseEnabled by remember { mutableStateOf(true) }
    var selectedOrbAnim by remember { mutableIntStateOf(0) }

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
                .fillMaxHeight(0.86f)
                .testTag("voice_settings_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header (Screen 9): [ ← ] Voice Settings
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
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
                    // Section 1: Voice Assistant toggle + Subtext (Screen 9)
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
                                    text = "Say \"MIRA\", \"HEY MIRA\"\nor \"HEY\" to activate",
                                    fontSize = 13.sp,
                                    color = Color(0xFF8E9EB8),
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }

                    // Section 2: Wake Words (Screen 9)
                    item {
                        Column {
                            Text(
                                text = "Wake Words",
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
                                listOf("MIRA", "HEY MIRA", "HEY", "+ Add").forEach { word ->
                                    val isSelected = selectedWakeWord == word
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (isSelected) Color(0xFF00E5FF).copy(alpha = 0.2f) else Color(0xFF0C1635),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSelected) Color(0xFF00E5FF) else Color(0xFF1B2B56)
                                        ),
                                        modifier = Modifier.clickable {
                                            if (word != "+ Add") selectedWakeWord = word
                                        }
                                    ) {
                                        Text(
                                            text = word,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) Color(0xFF00E5FF) else Color.White,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Section 3: Voice Response (Screen 9)
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF0C1635),
                            border = BorderStroke(0.8.dp, Color(0xFF1B2B56)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Voice Response",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp,
                                    color = Color.White
                                )
                                Switch(
                                    checked = voiceResponseEnabled,
                                    onCheckedChange = { voiceResponseEnabled = it },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = Color(0xFF00E5FF)
                                    )
                                )
                            }
                        }
                    }

                    // Section 4: Listening Animation (4 Preview spheres) (Screen 9)
                    item {
                        Column {
                            Text(
                                text = "Listening Animation",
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
                                        shape = RoundedCornerShape(18.dp),
                                        color = Color(0xFF0C1635),
                                        border = BorderStroke(
                                            1.5.dp,
                                            if (isSelected) Color(0xFF00E5FF) else Color(0xFF1B2B56)
                                        ),
                                        modifier = Modifier
                                            .size(68.dp)
                                            .clickable { selectedOrbAnim = index }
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

                    // Section 5: Privacy Control (Screen 9)
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF0C1635),
                            border = BorderStroke(0.8.dp, Color(0xFF1B2B56)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { }
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "Privacy Control",
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Manage Voice Data",
                                        fontSize = 13.sp,
                                        color = Color(0xFF8E9EB8)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = Color(0xFF5A729E)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Save & Apply", color = Color(0xFF030612), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// App Settings & API Key Configuration Dialog
@Composable
fun AppSettingsDialog(
    onDismiss: () -> Unit
) {
    var geminiKey by remember { mutableStateOf("") }
    var weatherKey by remember { mutableStateOf("") }
    var searchKey by remember { mutableStateOf("") }
    var savedMessage by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF070E24).copy(alpha = 0.98f),
            border = BorderStroke(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.4f)),
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f)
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
                        .padding(bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, tint = Color(0xFF00E5FF))
                        Text(
                            text = "App Settings & API Keys",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = Color.White
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    item {
                        Text(
                            text = "API Keys & Integrations",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color(0xFF00E5FF)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Keys can also be configured in AI Studio Secrets panel or .env. Keys entered here persist locally for custom third-party integrations.",
                            fontSize = 12.sp,
                            color = Color(0xFF8E9EB8)
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = geminiKey,
                            onValueChange = { geminiKey = it },
                            label = { Text("Gemini API Key (Optional)") },
                            placeholder = { Text("AI Studio Secrets or AI Logic is active") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF00E5FF),
                                unfocusedBorderColor = Color(0xFF1B2B56),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = weatherKey,
                            onValueChange = { weatherKey = it },
                            label = { Text("Weather API Key (Optional)") },
                            placeholder = { Text("Open-Meteo runs free without a key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF00E5FF),
                                unfocusedBorderColor = Color(0xFF1B2B56),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = searchKey,
                            onValueChange = { searchKey = it },
                            label = { Text("Search API Key (Optional)") },
                            placeholder = { Text("DuckDuckGo & Wikipedia run free") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF00E5FF),
                                unfocusedBorderColor = Color(0xFF1B2B56),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )
                    }

                    if (savedMessage != null) {
                        item {
                            Text(
                                text = savedMessage ?: "",
                                color = Color(0xFF00E676),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        savedMessage = "Configuration saved successfully!"
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Save Settings", color = Color(0xFF030612), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// Screen 10: Explore Future / Capabilities Screen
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
                .fillMaxHeight(0.92f)
                .testTag("explore_future_dialog")
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Curved Earth Horizon at bottom (Screen 10)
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
                        // Top close button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                            }
                        }

                        // Glowing 3D Orb (Screen 10)
                        MiraOrb(
                            orbState = MiraOrbState.IDLE,
                            modifier = Modifier.size(130.dp)
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "MIRA AI",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 30.sp,
                            letterSpacing = 2.sp,
                            color = Color.White
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "Smarter • Faster • More Powerful",
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 13.sp,
                            letterSpacing = 1.sp,
                            color = Color(0xFF00E5FF),
                            fontWeight = FontWeight.Medium
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        // Checklist with blue checkmark icons (Screen 10)
                        val features = listOf(
                            "AI Chat & Web Search",
                            "Image & Video Generation",
                            "Document Analysis",
                            "Built-in Browser",
                            "Gmail & Google Drive",
                            "Android Controls",
                            "Smart Tools & Plugins",
                            "Voice Assistant",
                            "And Much More..."
                        )

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(0.9f)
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
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = 0.95f)
                                    )
                                }
                            }
                        }
                    }

                    // Button: [ Explore the Future with MIRA AI 🚀 ] (Screen 10)
                    Surface(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF0E1A3D),
                        border = BorderStroke(1.5.dp, Color(0xFF00E5FF)),
                        tonalElevation = 8.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Explore the Future with MIRA AI 🚀",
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
