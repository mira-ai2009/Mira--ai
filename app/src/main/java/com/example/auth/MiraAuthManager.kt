package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.lifecycleScope
import com.example.R
import com.example.firebase.FirebaseSafeInit
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val AUTH_TAG = "Auth"

data class GoogleSignInConfigStatus(
    val packageName: String,
    val firebaseReady: Boolean,
    val webClientIdConfigured: Boolean,
    val webClientIdPreview: String,
    val credentialManagerAvailable: Boolean,
    val apkSha1: String?,
    val apkSha256: String?
)

const val PROVISIONED_WEB_CLIENT_ID = "159986736474-a678ggptvpa78f6qhc57umt579vq3anj.apps.googleusercontent.com"

fun resolveWebClientId(context: Context): String {
    val appContext = context.applicationContext ?: context
    // 1. Try R.string.default_web_client_id
    val fromRes = runCatching { appContext.getString(R.string.default_web_client_id).trim() }.getOrNull()
    if (!fromRes.isNullOrBlank()) return fromRes

    // 2. Try reflection on com.example.R$string
    val fromReflection = runCatching {
        val rClass = Class.forName("com.example.R\$string")
        val field = rClass.getField("default_web_client_id")
        val id = field.getInt(null)
        if (id != 0) appContext.getString(id).trim() else null
    }.getOrNull()
    if (!fromReflection.isNullOrBlank()) return fromReflection

    // 3. Try getIdentifier
    val idFromPkg = runCatching {
        appContext.resources.getIdentifier("default_web_client_id", "string", "com.example")
            .takeIf { it != 0 }
            ?: appContext.resources.getIdentifier("default_web_client_id", "string", appContext.packageName)
    }.getOrDefault(0)
    if (idFromPkg != 0) {
        val fromId = runCatching { appContext.getString(idFromPkg).trim() }.getOrNull()
        if (!fromId.isNullOrBlank()) return fromId
    }

    // 4. Return provisioned Web Client ID from google-services.json
    return PROVISIONED_WEB_CLIENT_ID
}

object GoogleSignInDiagnostics {
    @Suppress("DEPRECATION")
    fun readApkSigningFingerprints(context: Context): Pair<String?, String?> {
        return runCatching {
            val pm = context.packageManager
            val pkgName = context.packageName
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                val sig = if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners.firstOrNull()
                } else {
                    signingInfo?.signingCertificateHistory?.firstOrNull()
                        ?: signingInfo?.apkContentsSigners?.firstOrNull()
                }
                sig?.toByteArray()
            } else {
                val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
                info.signatures?.firstOrNull()?.toByteArray()
            }
            if (certBytes == null) {
                null to null
            } else {
                digestHex(certBytes, "SHA-1") to digestHex(certBytes, "SHA-256")
            }
        }.getOrDefault(null to null)
    }

    fun inspect(context: Context): GoogleSignInConfigStatus {
        val appContext = context.applicationContext ?: context
        val firebaseReady = FirebaseSafeInit.ensureInitialized(appContext) &&
            FirebaseSafeInit.isDefaultAppInitialized()
        val rawClientId = resolveWebClientId(appContext)
        val webClientConfigured = rawClientId.isNotBlank() &&
            rawClientId.endsWith(".apps.googleusercontent.com")
        val preview = if (rawClientId.isBlank()) {
            "Missing default_web_client_id"
        } else if (rawClientId.length > 28) {
            "${rawClientId.take(14)}...${rawClientId.takeLast(14)}"
        } else {
            rawClientId
        }
        val credAvailable = runCatching { CredentialManager.create(appContext) }.isSuccess
        val (sha1, sha256) = readApkSigningFingerprints(appContext)
        return GoogleSignInConfigStatus(
            packageName = appContext.packageName,
            firebaseReady = firebaseReady,
            webClientIdConfigured = webClientConfigured,
            webClientIdPreview = preview,
            credentialManagerAvailable = credAvailable,
            apkSha1 = sha1,
            apkSha256 = sha256
        )
    }

    private fun digestHex(bytes: ByteArray, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(bytes)
        return digest.joinToString(":") { b -> "%02X".format(b) }
    }
}

fun mapFirebaseAuthErrorCode(errorCode: String, fallbackMessage: String? = null): String = when (errorCode) {
    "ERROR_OPERATION_NOT_ALLOWED" ->
        "Google Sign-In provider is disabled in Firebase Console. Enable Google under Authentication -> Sign-in method."
    "ERROR_INVALID_CREDENTIAL" ->
        "Google ID token was rejected by Firebase Auth. Verify default_web_client_id and SHA-1/SHA-256 OAuth configuration."
    "ERROR_USER_DISABLED" ->
        "This Google account has been disabled in Firebase Authentication."
    "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
        "An account already exists with this email using a different sign-in provider."
    "ERROR_NETWORK_REQUEST_FAILED" ->
        "Network error contacting Firebase Authentication. Check your internet connection and try again."
    "ERROR_TOO_MANY_REQUESTS" ->
        "Too many sign-in attempts. Please wait a moment and try again."
    else ->
        "Firebase Auth error ($errorCode): ${fallbackMessage?.takeIf { it.isNotBlank() } ?: "Sign-in failed."}"
}

fun mapAuthErrorMessage(throwable: Throwable): String {
    val authEx = generateSequence(throwable) { it.cause }
        .filterIsInstance<FirebaseAuthException>()
        .firstOrNull()
    if (authEx != null) {
        return mapFirebaseAuthErrorCode(authEx.errorCode, authEx.localizedMessage)
    }

    return when (throwable) {
        is GetCredentialCancellationException ->
            "Google Sign-In did not complete. If you selected an account and returned immediately, ensure this APK's SHA-1/SHA-256 signing fingerprint is registered in Firebase Authentication & OAuth."
        is NoCredentialException ->
            "No Google account credential found on this device. Add a Google account in device Settings or update Google Play Services."
        is GetCredentialProviderConfigurationException ->
            "Google Sign-In provider is misconfigured. Verify Google Play Services, Web Client ID, and APK SHA-1/SHA-256 in Firebase Console."
        is GetCredentialInterruptedException ->
            "Google Sign-In was interrupted. Please tap Continue with Google again."
        is GetCredentialUnsupportedException ->
            "Google Sign-In is unavailable on this device (Credential Manager unsupported)."
        is GoogleIdTokenParsingException ->
            "Unable to read Google ID token from the selected account."
        is GetCredentialException ->
            throwable.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Google Sign-In failed (${throwable.type}). Please try again."
        else ->
            throwable.localizedMessage?.takeIf { it.isNotBlank() }
                ?: throwable.message?.takeIf { it.isNotBlank() }
                ?: "Google Sign-In failed. Please try again."
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private val interactiveSignInBusy = AtomicBoolean(false)

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    val auth = FirebaseSafeInit.safeAuth(context) ?: run {
        onUnauthenticated()
        return
    }
    if (auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = resolveWebClientId(context)
    if (clientId.isBlank()) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    val launchScope = (context.findActivity() as? ComponentActivity)?.lifecycleScope ?: scope
    launchScope.launch {
        try {
            val credContext = context.findActivity() ?: context
            val cred = credentialManager.getCredential(credContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                if (token.isBlank()) {
                    withContext(Dispatchers.Main.immediate) { onUnauthenticated() }
                    return@launch
                }
                val result = withContext(NonCancellable) {
                    auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(token, null)
                    ).await()
                }
                withContext(Dispatchers.Main.immediate) {
                    if (result.user != null) onAuthSuccess() else onUnauthenticated()
                }
            } else {
                withContext(Dispatchers.Main.immediate) { onUnauthenticated() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(AUTH_TAG, "Silent auto sign-in skipped: ${e.message}")
            withContext(Dispatchers.Main.immediate) { onUnauthenticated() }
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager?,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: (String) -> Unit = {}
) {
    val auth = FirebaseSafeInit.safeAuth(context) ?: run {
        val reason = FirebaseSafeInit.authInitializationError
            ?: FirebaseSafeInit.initializationError
            ?: "Default FirebaseApp failed to initialize."
        onAuthError("Firebase Authentication is not initialized on this device ($reason).")
        return
    }
    if (credentialManager == null) {
        onAuthError("Google Credential Manager is unavailable on this device.")
        return
    }
    val clientId = resolveWebClientId(context)
    if (clientId.isBlank()) {
        onAuthError("Google Sign-In configuration is blank. Ensure google-services.json is configured.")
        return
    }
    val activityContext = context.findActivity() ?: run {
        onAuthError("Sign-in requires an active Activity window.")
        return
    }

    if (!interactiveSignInBusy.compareAndSet(false, true)) {
        Log.w(AUTH_TAG, "Interactive Google Sign-In already in progress; ignoring duplicate click.")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    val launchScope = (activityContext as? ComponentActivity)?.lifecycleScope ?: scope
    launchScope.launch {
        try {
            val response = credentialManager.getCredential(activityContext, request)
            val cred = response.credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                val token = googleCred.idToken
                if (token.isBlank()) {
                    withContext(Dispatchers.Main.immediate) {
                        onAuthError("Google returned an empty ID token. Please try another account.")
                    }
                    return@launch
                }
                val authResult = withContext(NonCancellable) {
                    auth.signInWithCredential(
                        GoogleAuthProvider.getCredential(token, null)
                    ).await()
                }
                if (authResult.user == null) {
                    withContext(Dispatchers.Main.immediate) {
                        onAuthError("Firebase Authentication completed without a user session.")
                    }
                    return@launch
                }
                Log.i(AUTH_TAG, "Firebase Google Sign-In succeeded for uid=${authResult.user?.uid}")
                withContext(Dispatchers.Main.immediate) {
                    onAuthSuccess()
                }
            } else {
                Log.w(AUTH_TAG, "Unexpected credential type=${cred.type}")
                withContext(Dispatchers.Main.immediate) {
                    onAuthError("Unexpected credential type received (${cred.type}).")
                }
            }
        } catch (e: GetCredentialCancellationException) {
            val (sha1, _) = GoogleSignInDiagnostics.readApkSigningFingerprints(context)
            Log.w(
                AUTH_TAG,
                "Google Sign-In cancelled/rejected (type=${e.type}, msg=${e.errorMessage}, apkSha1=$sha1)",
                e
            )
            val baseMsg = mapAuthErrorMessage(e)
            val fullMsg = if (!sha1.isNullOrBlank()) {
                "$baseMsg\nActive APK SHA-1: $sha1"
            } else {
                baseMsg
            }
            withContext(Dispatchers.Main.immediate) {
                onAuthCancelled(fullMsg)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(AUTH_TAG, "Google Sign-In failed: ${e::class.java.simpleName}: ${e.message}", e)
            val friendly = mapAuthErrorMessage(e)
            withContext(Dispatchers.Main.immediate) {
                onAuthError(friendly)
            }
        } finally {
            interactiveSignInBusy.set(false)
        }
    }
}

fun signOut(
    credentialManager: CredentialManager?,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager?.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(AUTH_TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                runCatching { FirebaseSafeInit.safeAuth()?.signOut() }
                withContext(Dispatchers.Main.immediate) {
                    onSignOutComplete()
                }
            }
        }
    }
}
