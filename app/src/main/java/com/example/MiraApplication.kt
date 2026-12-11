package com.example

import android.app.Application
import android.os.Build
import android.util.Log
import android.webkit.WebView
import com.example.diagnostics.CrashDiagnostics
import com.example.firebase.FirebaseSafeInit
import com.example.firebase.configureAppCheck

class MiraApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        // Capture any uncaught startup/runtime exception details before initializing SDKs
        CrashDiagnostics.install(this)

        // Guard Android P+ WebView multi-process data directory conflicts if a secondary process runs
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val processName = runCatching { getProcessName() }.getOrNull()
            if (!processName.isNullOrBlank() && processName != packageName) {
                val safeSuffix = processName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                runCatching {
                    WebView.setDataDirectorySuffix(safeSuffix)
                }.onFailure { err ->
                    Log.w(TAG, "Unable to set WebView data directory suffix for $processName", err)
                }
            }
        }

        val appCtx = applicationContext ?: this
        val firebaseReady = FirebaseSafeInit.ensureInitialized(appCtx)
        if (firebaseReady) {
            configureAppCheck(appCtx, null)
            val authReady = FirebaseSafeInit.safeAuth(appCtx) != null
            if (authReady) {
                Log.i(TAG, "Firebase startup check passed: Default FirebaseApp and FirebaseAuth initialized.")
            } else {
                Log.e(
                    TAG,
                    "Firebase startup check partial failure: FirebaseApp is ready, but FirebaseAuth failed: ${FirebaseSafeInit.authInitializationError}"
                )
            }
        } else {
            Log.e(
                TAG,
                "Firebase startup check failed in MiraApplication.onCreate: ${FirebaseSafeInit.initializationError}"
            )
        }
    }

    private companion object {
        const val TAG = "MiraApplication"
    }
}
