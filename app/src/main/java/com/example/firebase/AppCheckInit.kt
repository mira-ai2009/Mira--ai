package com.example.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.concurrent.CopyOnWriteArrayList

private const val TAG = "FirebaseInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val MAX_STARTUP_LOGS = 24

data class AppCheckDiagnosticStatus(
    val isDebugBuild: Boolean = BuildConfig.DEBUG,
    val intentTokenSupplied: Boolean = false,
    val providerInstalled: Boolean = false,
    val modeLabel: String = "Initializing...",
    val detailMessage: String = ""
)

object FirebaseSafeInit {
    private val initLock = Any()
    private val startupLogs = CopyOnWriteArrayList<String>()

    @Volatile
    var initializationError: String? = null
        private set

    @Volatile
    var authInitializationError: String? = null
        private set

    private fun recordLog(message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e(TAG, message, throwable)
        } else {
            Log.i(TAG, message)
        }
        val entry = if (throwable != null) {
            "$message (${throwable::class.java.simpleName}: ${throwable.message ?: "no detail"})"
        } else {
            message
        }
        startupLogs.add(entry)
        while (startupLogs.size > MAX_STARTUP_LOGS) {
            startupLogs.removeAt(0)
        }
    }

    fun getStartupLogsSnapshot(): List<String> = startupLogs.toList()

    internal fun buildFirebaseOptionsOrNull(
        googleAppId: String,
        googleApiKey: String,
        projectId: String?,
        gcmSenderId: String?,
        storageBucket: String?,
        recaptchaSiteKey: String? = null
    ): FirebaseOptions? {
        val cleanAppId = googleAppId.trim()
        val cleanApiKey = googleApiKey.trim()
        if (cleanAppId.isEmpty() || cleanApiKey.isEmpty()) return null

        return FirebaseOptions.Builder()
            .setApplicationId(cleanAppId)
            .setApiKey(cleanApiKey)
            .apply {
                projectId?.trim()?.takeIf { it.isNotEmpty() }?.let { setProjectId(it) }
                gcmSenderId?.trim()?.takeIf { it.isNotEmpty() }?.let { setGcmSenderId(it) }
                storageBucket?.trim()?.takeIf { it.isNotEmpty() }?.let { setStorageBucket(it) }
                recaptchaSiteKey?.trim()?.takeIf { it.isNotEmpty() }?.let { setGaTrackingId(null) }
            }
            .build()
    }

    // Provisioned project configuration from google-services.json for com.aistudio.miraai.kx7vqp
    const val PROVISIONED_APP_ID = "1:159986736474:android:7824a69e60cbeb03996763"
    const val PROVISIONED_API_KEY = "AIzaSyALPQz7oY8eQda9eJ15LHBIISKGM8ftt0k"
    const val PROVISIONED_PROJECT_ID = "gen-lang-client-0615091721"
    const val PROVISIONED_SENDER_ID = "159986736474"
    const val PROVISIONED_STORAGE_BUCKET = "gen-lang-client-0615091721.firebasestorage.app"

    private fun getResourceString(context: Context, name: String): String {
        // 1. Reflection on com.example.R$string
        runCatching {
            val rStringClass = Class.forName("com.example.R\$string")
            val field = rStringClass.getField(name)
            val resId = field.getInt(null)
            if (resId != 0) {
                val str = context.getString(resId).trim()
                if (str.isNotEmpty()) return str
            }
        }

        // 2. Resources getIdentifier with namespace com.example
        var resId = runCatching {
            context.resources.getIdentifier(name, "string", "com.example")
        }.getOrDefault(0)

        // 3. Resources getIdentifier with context.packageName
        if (resId == 0) {
            resId = runCatching {
                context.resources.getIdentifier(name, "string", context.packageName)
            }.getOrDefault(0)
        }

        // 4. Resources getIdentifier with entry path
        if (resId == 0) {
            resId = runCatching {
                context.resources.getIdentifier("${context.packageName}:string/$name", null, null)
            }.getOrDefault(0)
        }

        if (resId != 0) {
            val str = runCatching { context.getString(resId).trim() }.getOrDefault("")
            if (str.isNotEmpty()) return str
        }

        // 5. Fallback to provisioned project configuration
        return when (name) {
            "google_app_id" -> PROVISIONED_APP_ID
            "google_api_key" -> PROVISIONED_API_KEY
            "project_id" -> PROVISIONED_PROJECT_ID
            "gcm_defaultSenderId" -> PROVISIONED_SENDER_ID
            "google_storage_bucket" -> PROVISIONED_STORAGE_BUCKET
            else -> ""
        }
    }

    private fun buildOptionsFromCompiledResources(context: Context): FirebaseOptions? {
        val googleAppId = getResourceString(context, "google_app_id")
        val googleApiKey = getResourceString(context, "google_api_key")
        val projectId = getResourceString(context, "project_id").takeIf { it.isNotBlank() }
        val gcmSenderId = getResourceString(context, "gcm_defaultSenderId").takeIf { it.isNotBlank() }
        val storageBucket = getResourceString(context, "google_storage_bucket").takeIf { it.isNotBlank() }
        return buildFirebaseOptionsOrNull(
            googleAppId = googleAppId,
            googleApiKey = googleApiKey,
            projectId = projectId,
            gcmSenderId = gcmSenderId,
            storageBucket = storageBucket
        )
    }

    fun ensureInitialized(context: Context): Boolean {
        val appContext = context.applicationContext ?: context
        synchronized(initLock) {
            return try {
                if (isDefaultAppInitialized()) {
                    val opts = FirebaseApp.getInstance().options
                    initializationError = null
                    if (startupLogs.isEmpty()) {
                        recordLog(
                            "Default FirebaseApp active (projectId=${opts.projectId}, appId=${opts.applicationId})"
                        )
                    }
                    true
                } else {
                    recordLog("Default FirebaseApp not active yet; starting explicit initialization...")

                    // 1. Standard resource-based initialization
                    val fromDefault = runCatching { FirebaseApp.initializeApp(appContext) }
                        .onFailure { recordLog("FirebaseApp.initializeApp(context) failed", it) }
                        .getOrNull()

                    if (fromDefault != null && isDefaultAppInitialized()) {
                        val opts = fromDefault.options
                        initializationError = null
                        recordLog("FirebaseApp.initializeApp(context) succeeded (projectId=${opts.projectId})")
                        return true
                    }

                    // 2. Explicit FirebaseOptions.fromResource fallback
                    val resourceOptions = runCatching { FirebaseOptions.fromResource(appContext) }
                        .onFailure { recordLog("FirebaseOptions.fromResource failed", it) }
                        .getOrNull()
                    if (resourceOptions != null) {
                        val fromResource = runCatching {
                            if (isDefaultAppInitialized()) FirebaseApp.getInstance()
                            else FirebaseApp.initializeApp(appContext, resourceOptions)
                        }.onFailure { recordLog("FirebaseApp.initializeApp(context, fromResource) failed", it) }
                            .getOrNull()
                        if (fromResource != null && isDefaultAppInitialized()) {
                            initializationError = null
                            recordLog("FirebaseApp initialized via FirebaseOptions.fromResource (projectId=${fromResource.options.projectId})")
                            return true
                        }
                    }

                    // 3. Compiled R.string fallback (resilient to StringResourceValueReader package lookup issues)
                    val compiledOptions = buildOptionsFromCompiledResources(appContext)
                    if (compiledOptions != null) {
                        val fromCompiled = runCatching {
                            if (isDefaultAppInitialized()) FirebaseApp.getInstance()
                            else FirebaseApp.initializeApp(appContext, compiledOptions)
                        }.onFailure { recordLog("FirebaseApp.initializeApp(context, R.string) failed", it) }
                            .getOrNull()
                        if (fromCompiled != null && isDefaultAppInitialized()) {
                            initializationError = null
                            recordLog("FirebaseApp initialized via compiled R.string fallback (projectId=${fromCompiled.options.projectId})")
                            return true
                        }
                    }

                    val reason = "FirebaseApp initialization returned null (google_app_id=${compiledOptions?.applicationId ?: "missing"})."
                    initializationError = reason
                    recordLog(reason)
                    false
                }
            } catch (t: Throwable) {
                if (isDefaultAppInitialized()) {
                    initializationError = null
                    true
                } else {
                    val reason = "${t::class.java.simpleName}: ${t.localizedMessage ?: "Firebase init error"}"
                    initializationError = reason
                    recordLog("Firebase initialization failed cleanly", t)
                    false
                }
            }
        }
    }

    fun isDefaultAppInitialized(): Boolean {
        return runCatching {
            FirebaseApp.getInstance()
            true
        }.getOrDefault(false)
    }

    fun safeAuth(context: Context? = null): FirebaseAuth? {
        if (context != null && !ensureInitialized(context)) {
            authInitializationError = initializationError ?: "Default FirebaseApp is not initialized."
            return null
        }
        val app = runCatching { FirebaseApp.getInstance() }
            .onFailure {
                val msg = "Default FirebaseApp missing before FirebaseAuth: ${it.localizedMessage ?: it::class.java.simpleName}"
                authInitializationError = msg
                recordLog(msg, it)
            }
            .getOrNull() ?: return null

        return runCatching { FirebaseAuth.getInstance(app) }
            .onSuccess { authInitializationError = null }
            .onFailure {
                val msg = "FirebaseAuth.getInstance failed: ${it.localizedMessage ?: it::class.java.simpleName}"
                authInitializationError = msg
                recordLog(msg, it)
            }
            .getOrNull()
    }

    fun safeFirestore(context: Context, dbId: String): FirebaseFirestore? {
        if (!ensureInitialized(context)) return null
        val app = runCatching { FirebaseApp.getInstance() }.getOrNull() ?: return null
        val cleanDbId = dbId.trim()
        if (cleanDbId.isNotEmpty()) {
            val named = runCatching { FirebaseFirestore.getInstance(app, cleanDbId) }
                .onFailure { recordLog("Named Firestore '$cleanDbId' unavailable; trying default DB", it) }
                .getOrNull()
            if (named != null) return named
        }
        return runCatching { FirebaseFirestore.getInstance(app) }
            .onFailure { recordLog("Default FirebaseFirestore.getInstance failed", it) }
            .getOrNull()
    }

    fun safeAppCheck(context: Context? = null): FirebaseAppCheck? {
        if (context != null && !ensureInitialized(context)) return null
        val app = runCatching { FirebaseApp.getInstance() }.getOrNull() ?: return null
        return runCatching { FirebaseAppCheck.getInstance(app) }
            .onFailure { recordLog("FirebaseAppCheck.getInstance failed", it) }
            .getOrNull()
    }
}

object AppCheckDiagnostics {
    @Volatile
    var status: AppCheckDiagnosticStatus = AppCheckDiagnosticStatus()
        private set

    internal fun update(next: AppCheckDiagnosticStatus) {
        status = next
    }

    fun readLocalDebugSecret(context: Context): String? {
        if (!BuildConfig.DEBUG) return null
        val appContext = context.applicationContext ?: context
        if (!FirebaseSafeInit.ensureInitialized(appContext)) return null
        return runCatching {
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            val prefs = appContext.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            prefs.getString(DEBUG_SECRET_KEY, null)?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}

private val appCheckLock = Any()

@Volatile
private var appCheckProviderConfigured = false

@Volatile
private var appliedIntentToken: String? = null

fun configureAppCheck(context: Context, intent: Intent?) {
    val appContext = context.applicationContext ?: context
    synchronized(appCheckLock) {
        try {
            if (!FirebaseSafeInit.ensureInitialized(appContext)) {
                AppCheckDiagnostics.update(
                    AppCheckDiagnosticStatus(
                        isDebugBuild = BuildConfig.DEBUG,
                        providerInstalled = false,
                        modeLabel = "Firebase Initialization Unavailable",
                        detailMessage = FirebaseSafeInit.initializationError
                            ?: "Default FirebaseApp failed to initialize. Offline tools and Guest Mode remain usable."
                    )
                )
                return
            }

            if (BuildConfig.DEBUG) {
                val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.takeIf { it.isNotBlank() }
                val newTokenArrived = debugToken != null && debugToken != appliedIntentToken
                if (newTokenArrived && debugToken != null) {
                    val persistenceKey = FirebaseApp.getInstance().persistenceKey
                    val prefs = appContext.getSharedPreferences(
                        "$DEBUG_STORE_PREFIX$persistenceKey",
                        Context.MODE_PRIVATE
                    )
                    // Synchronous commit() is required before DebugAppCheckProviderFactory initializes.
                    prefs.edit()
                        .putString(DEBUG_SECRET_KEY, debugToken)
                        .commit()
                    appliedIntentToken = debugToken
                    Log.d(TAG, "App Check debug secret configured successfully.")
                } else if (!appCheckProviderConfigured) {
                    Log.d(TAG, "No debug token supplied via Launch Intent.")
                }

                if (!appCheckProviderConfigured || newTokenArrived) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                    appCheckProviderConfigured = true
                    Log.i(TAG, "DebugAppCheckProviderFactory installed.")
                }

                val hasIntentToken = appliedIntentToken != null
                AppCheckDiagnostics.update(
                    AppCheckDiagnosticStatus(
                        isDebugBuild = true,
                        intentTokenSupplied = hasIntentToken,
                        providerInstalled = true,
                        modeLabel = if (hasIntentToken) {
                            "Debug App Check (AI Studio Verified)"
                        } else {
                            "Debug App Check (Sideloaded APK)"
                        },
                        detailMessage = if (hasIntentToken) {
                            "Launch intent provided a verified App Check debug token."
                        } else {
                            "Standalone debug APK launched without an injected debug token. Copy the device debug token below and register it in Firebase Console -> App Check -> Manage debug tokens, or sign in with Google for verified Cloud Backend failover."
                        }
                    )
                )
            } else {
                if (appCheckProviderConfigured) return
                val resId = appContext.resources.getIdentifier(
                    RECAPTCHA_SITE_KEY_RES,
                    "string",
                    appContext.packageName
                )
                if (resId != 0) {
                    val siteKey = appContext.getString(resId)
                    if (siteKey.isNotBlank()) {
                        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                            RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                        )
                        appCheckProviderConfigured = true
                        Log.i(TAG, "RecaptchaAppCheckProviderFactory installed.")
                        AppCheckDiagnostics.update(
                            AppCheckDiagnosticStatus(
                                isDebugBuild = false,
                                intentTokenSupplied = false,
                                providerInstalled = true,
                                modeLabel = "Release App Check (reCAPTCHA)",
                                detailMessage = "reCAPTCHA App Check provider is active for release builds."
                            )
                        )
                    } else {
                        Log.e(TAG, "recaptcha_site_key resource string is blank.")
                        AppCheckDiagnostics.update(
                            AppCheckDiagnosticStatus(
                                isDebugBuild = false,
                                providerInstalled = false,
                                modeLabel = "Release App Check Missing Site Key",
                                detailMessage = "recaptcha_site_key resource string is blank."
                            )
                        )
                    }
                } else {
                    Log.e(TAG, "recaptcha_site_key string resource not found in package.")
                    AppCheckDiagnostics.update(
                        AppCheckDiagnosticStatus(
                            isDebugBuild = false,
                            providerInstalled = false,
                            modeLabel = "Release App Check Missing Resource",
                            detailMessage = "recaptcha_site_key string resource not found in package."
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize Firebase App Check", t)
            AppCheckDiagnostics.update(
                AppCheckDiagnosticStatus(
                    isDebugBuild = BuildConfig.DEBUG,
                    providerInstalled = false,
                    modeLabel = "App Check Initialization Error",
                    detailMessage = t.localizedMessage ?: "Unknown App Check error."
                )
            )
        }
    }
}
