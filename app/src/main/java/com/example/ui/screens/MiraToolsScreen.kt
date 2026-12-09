package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.MiraOrb
import com.example.ui.components.MiraOrbState
import com.example.ui.theme.*

data class MiraToolItem(
    val title: String,
    val icon: ImageVector,
    val iconColor: Color,
    val bgTint: Color,
    val packageName: String?,
    val fallbackPrompt: String
)

@Composable
fun MiraToolsScreen(
    onClose: () -> Unit,
    onOpenMediaStudio: () -> Unit,
    onOpenBrowser: () -> Unit,
    onToolPrompt: (String) -> Unit
) {
    val context = LocalContext.current

    val tools = remember {
        listOf(
            MiraToolItem("Gmail", Icons.Rounded.Email, Color(0xFFEA4335), Color(0x33EA4335), "com.google.android.gm", "Open Gmail and check new emails"),
            MiraToolItem("Drive", Icons.Rounded.Cloud, Color(0xFF34A853), Color(0x3334A853), "com.google.android.apps.docs", "Open Google Drive and search files"),
            MiraToolItem("Calendar", Icons.Rounded.CalendarMonth, Color(0xFF4285F4), Color(0x334285F4), "com.google.android.calendar", "Show my calendar events for today"),
            MiraToolItem("Contacts", Icons.Rounded.AccountBox, Color(0xFF00BCD4), Color(0x3300BCD4), "com.google.android.contacts", "Search my phone contacts"),
            MiraToolItem("Maps", Icons.Rounded.Place, Color(0xFFFF5252), Color(0x33FF5252), "com.google.android.apps.maps", "Open Maps and show nearby places"),
            MiraToolItem("Play Store", Icons.Rounded.PlayArrow, Color(0xFF00E676), Color(0x3300E676), "com.android.vending", "Open Google Play Store"),
            MiraToolItem("Settings", Icons.Rounded.Settings, Color(0xFF90A4AE), Color(0x3390A4AE), null, "Open device settings"),
            MiraToolItem("Phone", Icons.Rounded.Phone, Color(0xFF00E676), Color(0x3300E676), null, "Open dialer or call a contact"),
            MiraToolItem("YouTube", Icons.Rounded.SmartDisplay, Color(0xFFFF1744), Color(0x33FF1744), "com.google.android.youtube", "Search trending videos on YouTube"),
            MiraToolItem("Calculator", Icons.Rounded.Calculate, Color(0xFF00B0FF), Color(0x3300B0FF), "com.google.android.calculator", "Calculate mathematical expression"),
            MiraToolItem("Translate", Icons.Rounded.Translate, Color(0xFF2979FF), Color(0x332979FF), "com.google.android.apps.translate", "Translate text to English, Hindi or Bengali"),
            MiraToolItem("More", Icons.Rounded.Apps, Color(0xFFB388FF), Color(0x33B388FF), null, "Show all available tools and AI plugins")
        )
    }

    val handleToolClick: (MiraToolItem) -> Unit = { tool ->
        when (tool.title) {
            "Settings" -> {
                try {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    })
                } catch (e: Exception) {
                    onToolPrompt(tool.fallbackPrompt)
                }
            }
            "Phone" -> {
                try {
                    context.startActivity(Intent(Intent.ACTION_DIAL).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    })
                } catch (e: Exception) {
                    onToolPrompt(tool.fallbackPrompt)
                }
            }
            "More" -> {
                onToolPrompt("What smart tools and plugins can you run?")
            }
            else -> {
                var launched = false
                if (tool.packageName != null) {
                    try {
                        val launchIntent = context.packageManager.getLaunchIntentForPackage(tool.packageName)
                        if (launchIntent != null) {
                            launchIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                            context.startActivity(launchIntent)
                            launched = true
                        }
                    } catch (_: Exception) { }
                }
                if (!launched) {
                    onToolPrompt(tool.fallbackPrompt)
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
                        Color(0xFF040816),
                        Color(0xFF08102B),
                        Color(0xFF060B1F),
                        Color(0xFF02040B)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag("mira_tools_screen")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                // Header (Screen 7): "MIRA Tools ✨" with close button [ ✕ ]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "MIRA Tools",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = Color.White
                        )
                        Text(text = "✨", fontSize = 20.sp)
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF0D1735),
                        border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.35f)),
                        modifier = Modifier.size(40.dp)
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.fillMaxSize().testTag("tools_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close tools",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Quick MIRA Workspace Launchers (AI Studio & Built-in Browser)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = onOpenMediaStudio,
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF101C3E),
                        border = BorderStroke(1.dp, Color(0xFF7C4DFF).copy(alpha = 0.55f)),
                        modifier = Modifier.weight(1f).testTag("tools_open_studio_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFFB388FF), modifier = Modifier.size(18.dp))
                            Text("AI Studio", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                    Surface(
                        onClick = onOpenBrowser,
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF101C3E),
                        border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.55f)),
                        modifier = Modifier.weight(1f).testTag("tools_open_browser_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp))
                            Text("Web Browser", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }

                // 3x4 Grid of vibrant icons on glossy rounded dark squares (Screen 7)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(tools) { tool ->
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = Color(0xFF0C142B).copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, Color(0xFF1E2E55)),
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clickable { handleToolClick(tool) }
                                .testTag("tool_${tool.title.lowercase().replace(" ", "_")}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = tool.bgTint,
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = tool.icon,
                                            contentDescription = tool.title,
                                            tint = tool.iconColor,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = tool.title,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White.copy(alpha = 0.9f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Assistant Card (Screen 7): Glowing "M" Orb + "Ask me to open any app or do any task!"
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = Color(0xFF08122D).copy(alpha = 0.9f),
                border = BorderStroke(1.2.dp, Color(0xFF00E5FF).copy(alpha = 0.45f)),
                tonalElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .clickable {
                        onToolPrompt("What apps can you launch and control for me?")
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    MiraOrb(
                        orbState = MiraOrbState.IDLE,
                        modifier = Modifier.size(54.dp)
                    )

                    Text(
                        text = "Ask me to open\nany app or do any task!",
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}
