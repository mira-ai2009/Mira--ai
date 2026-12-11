package com.example

import android.content.Intent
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
import com.example.firebase.FirebaseSafeInit
import com.example.firebase.configureAppCheck
import com.example.ui.screens.MiraMainScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.MiraTheme
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.flowOf

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Configure App Check idempotently with launch intent before any UI, ViewModels, or Firebase operations
        configureAppCheck(applicationContext, intent)

        setContent {
            val context = LocalContext.current
            val localPrefs = remember(context) { LocalPreferencesDataStore(context.applicationContext) }
            val themeMode by localPrefs.themeModeFlow.collectAsStateWithLifecycle(initialValue = ThemeMode.DARK)

            MiraTheme(themeMode = themeMode) {
                MiraRootNavigation(localPrefs = localPrefs)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(applicationContext, intent)
    }
}

@Composable
private fun MiraRootNavigation(localPrefs: LocalPreferencesDataStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }
    val auth = remember(context) { FirebaseSafeInit.safeAuth(context) }
    val authFlow = remember(auth) { auth?.authStateFlow() ?: flowOf<FirebaseUser?>(null) }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = auth?.currentUser)
    var hasEnteredApp by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(auth, credentialManager) {
        if (auth != null && auth.currentUser == null && credentialManager != null) {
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
