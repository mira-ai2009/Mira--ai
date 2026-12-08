package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlow
import com.example.data.model.ThemeMode
import com.example.data.preferences.LocalPreferencesDataStore
import com.example.firebase.configureAppCheck
import com.example.ui.screens.MiraMainScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.MiraTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before any UI, ViewModels, or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val context = LocalContext.current
            val localPrefs = remember(context) { LocalPreferencesDataStore(context.applicationContext) }
            val themeMode by localPrefs.themeModeFlow.collectAsStateWithLifecycle(initialValue = ThemeMode.DARK)

            MiraTheme(themeMode = themeMode) {
                MiraRootNavigation(localPrefs = localPrefs)
            }
        }
    }
}

@Composable
private fun MiraRootNavigation(localPrefs: LocalPreferencesDataStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var hasEnteredApp by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    if (!hasEnteredApp) {
        WelcomeScreen(
            onGetStarted = { hasEnteredApp = true }
        )
    } else {
        val user = currentUser
        key(user?.uid ?: "guest") {
            MiraMainScreen(
                currentUserId = user?.uid,
                initialDisplayName = user?.displayName ?: "Explorer",
                userEmail = user?.email,
                userPhotoUrl = user?.photoUrl?.toString(),
                localPrefs = localPrefs
            )
        }
    }
}
