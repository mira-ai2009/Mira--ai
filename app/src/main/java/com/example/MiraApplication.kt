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

        // Capture any uncaught startup/runtime exception details for in-app diagnostics before delegating
        CrashDiagnostics.install(this)

        // Guard Android P+ WebView multi-process data directory conflicts if any secondary process runs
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

        // Safely initialize FirebaseApp and default App Check provider once at Application startup
        val firebaseReady = FirebaseSafeInit.ensureInitialized(this)
        if (firebaseReady) {
            configureAppCheck(this, null)
        } else {
            Log.e(TAG, "Firebase initialization did not complete at Application startup: ${FirebaseSafeInit.initializationError}")
        }
    }

    private companion object {
        const val TAG = "MiraApplication"
    }
}
