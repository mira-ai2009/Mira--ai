package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.MiraOrb
import com.example.ui.components.MiraOrbState
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun WelcomeScreen(
    onGetStarted: () -> Unit
) {
    var hasProceeded by remember { mutableStateOf(false) }
    val contentAlpha = remember { Animatable(0f) }
    val orbScale = remember { Animatable(0.85f) }

    val triggerProceed: () -> Unit = {
        if (!hasProceeded) {
            hasProceeded = true
            onGetStarted()
        }
    }

    LaunchedEffect(Unit) {
        contentAlpha.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing)
        )
    }

    LaunchedEffect(Unit) {
        orbScale.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing)
        )
    }

    LaunchedEffect(Unit) {
        delay(3200L)
        triggerProceed()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF020614),
                        Color(0xFF060D24),
                        Color(0xFF0A153A),
                        Color(0xFF040A1C)
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = triggerProceed
            )
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 24.dp)
            .testTag("welcome_screen_root"),
        contentAlignment = Alignment.Center
    ) {
        // Glowing curved Earth horizon at the bottom (as in Screenshot Screen 1)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(140.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            CyanGlow.copy(alpha = 0.35f),
                            Color(0xFF1976D2).copy(alpha = 0.20f),
                            Color.Transparent
                        ),
                        radius = 450f
                    )
                )
        )

        Column(
            modifier = Modifier
                .alpha(contentAlpha.value)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            MiraOrb(
                orbState = MiraOrbState.IDLE,
                modifier = Modifier
                    .size(230.dp)
                    .scale(orbScale.value)
                    .testTag("welcome_orb")
            )

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = "MIRA AI",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 38.sp,
                letterSpacing = 3.sp,
                color = StarlightText,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Your Smart AI Assistant",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                letterSpacing = 1.2.sp,
                color = CyanGlow,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Glowing "HEY, I'M MIRA" badge button as shown in reference Screenshot Screen 1
            Surface(
                onClick = triggerProceed,
                shape = RoundedCornerShape(50),
                color = Color(0xFF0E1A3D),
                border = BorderStroke(1.5.dp, CyanGlow),
                tonalElevation = 6.dp,
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("welcome_hey_mira_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "HEY, I'M MIRA",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp
                        ),
                        color = Color.White
                    )
                }
            }
        }

        // Bottom: "Powered by Gemini ✨" with sleek light line
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
                .alpha(contentAlpha.value),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(180.dp)
                    .height(2.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                CyanGlow,
                                VioletNeural,
                                Color.Transparent
                            )
                        )
                    )
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Powered by Gemini ✨",
                style = MaterialTheme.typography.bodySmall,
                color = MutedSlateDark.copy(alpha = 0.85f),
                letterSpacing = 0.8.sp
            )
        }
    }
}
