package com.example.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

data class AppCheckDiagnosticStatus(
    val isDebugBuild: Boolean = BuildConfig.DEBUG,
    val intentTokenSupplied: Boolean = false,
    val providerInstalled: Boolean = false,
    val modeLabel: String = "Initializing...",
    val detailMessage: String = ""
)

object AppCheckDiagnostics {
    @Volatile
    var status: AppCheckDiagnosticStatus = AppCheckDiagnosticStatus()
        private set

    internal fun update(next: AppCheckDiagnosticStatus) {
        status = next
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            val hasIntentToken = !debugToken.isNullOrEmpty()
            if (hasIntentToken) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() is required before DebugAppCheckProviderFactory initializes.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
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
                        "Standalone debug APK launched without an injected debug token. Register this device's Logcat debug secret in Firebase Console -> App Check, or sign in with Google for verified Cloud Backend failover."
                    }
                )
            )
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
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
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
        AppCheckDiagnostics.update(
            AppCheckDiagnosticStatus(
                isDebugBuild = BuildConfig.DEBUG,
                providerInstalled = false,
                modeLabel = "App Check Initialization Error",
                detailMessage = e.localizedMessage ?: "Unknown App Check error."
            )
        )
    }
}
