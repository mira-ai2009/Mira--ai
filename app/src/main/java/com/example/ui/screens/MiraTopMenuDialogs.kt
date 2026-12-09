package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage

enum class TopMenuItem(val id: String, val title: String, val subtitle: String, val icon: ImageVector) {
    ACCOUNT("account", "Account", "Google Sign-In & Sync", Icons.Rounded.AccountCircle),
    CHAT_HISTORY("history", "Chat History", "Saved conversation threads", Icons.Rounded.History),
    PROJECTS("projects", "Projects", "Custom contexts & topics", Icons.Rounded.Apps),
    PLUGINS("plugins", "Plugins", "Web search, weather, math & tools", Icons.Rounded.Extension),
    CONNECTORS("connectors", "Connectors", "Gmail, Drive, Calendar & OAuth", Icons.Rounded.Link),
    SAVED_FILES("saved_files", "Saved Files", "PDFs, DOCX & attachments", Icons.Rounded.Folder),
    DOWNLOADS("downloads", "Downloads", "Generated media & exports", Icons.Rounded.Download),
    BROWSER("browser", "Browser", "Built-in MIRA Web Browser", Icons.Rounded.Web),
    VOICE_SETTINGS("voice_settings", "Voice Settings", "Wake word, TTS & voice selection", Icons.Rounded.Mic),
    APP_SETTINGS("app_settings", "App Settings", "Theme, language & Spark quota", Icons.Rounded.Settings),
    PRIVACY_SECURITY("privacy", "Privacy & Security", "Memory vault & encrypted data", Icons.Rounded.Lock),
    HELP_SUPPORT("help", "Help & Support", "Guides & backend setup", Icons.Rounded.Help)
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
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "M",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Column {
                            Text("MIRA Menu & Hub", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Navigation & integrations center",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close menu")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(TopMenuItem.entries) { item ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectItem(item) }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        item.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
fun SubFeatureDetailDialog(
    item: TopMenuItem,
    isAuthenticated: Boolean,
    userName: String,
    userEmail: String?,
    onDismiss: () -> Unit
) {
    var wakeWordEnabled by remember { mutableStateOf(true) }
    var autoSaveFiles by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.75f)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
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
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(item.title, style = MaterialTheme.typography.titleLarge)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (item) {
                        TopMenuItem.ACCOUNT -> {
                            Text("Google Account Status", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (isAuthenticated) "Signed in as ${userEmail ?: userName}" else "Currently operating in Guest Mode. Sign in with Google to sync history and preferences.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TopMenuItem.PROJECTS -> {
                            Text("Active Projects & Contexts", style = MaterialTheme.typography.titleSmall)
                            Text("• MIRA AI Personal Assistant\n• Social Media Automation Studio\n• Code & Document Analyzer", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TopMenuItem.PLUGINS -> {
                            Text("Active Built-in Plugins", style = MaterialTheme.typography.titleSmall)
                            Text("✔ Live Web Search (DuckDuckGo & Wikipedia)\n✔ Live Weather (Open-Meteo)\n✔ Advanced Math Solver\n✔ Memory Vault & Intent Router", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TopMenuItem.CONNECTORS -> {
                            Text("Service Integrations & Connectors", style = MaterialTheme.typography.titleSmall)
                            Text("Connect Gmail, Google Drive, and Google Calendar via secure OAuth 2.0. OAuth credentials can be provisioned in AI Studio.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TopMenuItem.VOICE_SETTINGS -> {
                            Text("Voice Assistant & Wake Word", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Wake Word Active (\"MIRA\", \"HEY MIRA\")")
                                Switch(checked = wakeWordEnabled, onCheckedChange = { wakeWordEnabled = it })
                            }
                        }
                        TopMenuItem.PRIVACY_SECURITY -> {
                            Text("Privacy & Security Controls", style = MaterialTheme.typography.titleSmall)
                            Text("All user chats, memories, and studio media are secured under zero-trust Firestore security rules and App Check verification.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        else -> {
                            Text("${item.title} Hub", style = MaterialTheme.typography.titleSmall)
                            Text("Manage and configure your ${item.title.lowercase()} preferences securely inside MIRA AI.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Done")
                }
            }
        }
    }
}
