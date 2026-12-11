package com.example

import com.example.diagnostics.CrashDiagnostics
import com.example.firebase.FirebaseSafeInit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupDiagnosticsTest {

    @Test
    fun `formatCrashReport includes thread, exception class, message and stacktrace`() {
        val cause = IllegalStateException("Default FirebaseApp is not initialized in this process")
        val report = CrashDiagnostics.formatCrashReport(
            threadName = "main",
            throwable = cause,
            versionName = "1.0 (1)",
            timestampMs = 1_700_000_000_000L
        )

        assertTrue(report.contains("MIRA AI Crash Diagnostic"))
        assertTrue(report.contains("Thread: main"))
        assertTrue(report.contains("Version: 1.0 (1)"))
        assertTrue(report.contains("IllegalStateException"))
        assertTrue(report.contains("Default FirebaseApp is not initialized"))
        assertTrue(report.contains("StartupDiagnosticsTest"))
    }

    @Test
    fun `formatCrashReport truncates oversized traces safely`() {
        val longMessage = "X".repeat(8_000)
        val report = CrashDiagnostics.formatCrashReport(
            threadName = "worker-1",
            throwable = RuntimeException(longMessage),
            versionName = "1.0 (1)",
            timestampMs = 1_700_000_000_000L
        )

        assertTrue(report.contains("... [truncated]"))
        assertTrue(report.length <= 6_100)
    }

    @Test
    fun `FirebaseSafeInit returns null instead of throwing when FirebaseApp is not initialized on JVM`() {
        assertFalse(FirebaseSafeInit.isDefaultAppInitialized())
        assertNull(FirebaseSafeInit.safeAuth())
        assertNull(FirebaseSafeInit.safeAppCheck())
    }
}
