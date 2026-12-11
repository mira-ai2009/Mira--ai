package com.example.diagnostics

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object CrashDiagnostics {
    private const val TAG = "CrashDiagnostics"
    private const val REPORT_FILE_NAME = "last_crash_report.txt"
    private const val MAX_REPORT_CHARS = 6_000

    @Volatile
    private var installed = false
    private val installLock = Any()

    fun install(context: Context) {
        val appContext = context.applicationContext
        synchronized(installLock) {
            if (installed) return
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    val report = formatCrashReport(
                        threadName = thread.name,
                        throwable = throwable,
                        versionName = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        timestampMs = System.currentTimeMillis()
                    )
                    writeReportFile(appContext, report)
                    Log.e(TAG, "Recorded uncaught startup/runtime exception on thread ${thread.name}", throwable)
                }
                previousHandler?.uncaughtException(thread, throwable)
            }
            installed = true
        }
    }

    internal fun writeReportFile(context: Context, report: String) {
        val dir = context.filesDir ?: return
        if (!dir.exists()) {
            dir.mkdirs()
        }
        File(dir, REPORT_FILE_NAME).writeText(report, Charsets.UTF_8)
    }

    fun readLastCrashReport(context: Context): String? {
        return runCatching {
            val file = File(context.applicationContext.filesDir, REPORT_FILE_NAME)
            if (!file.exists() || !file.isFile) null
            else file.readText(Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun clearLastCrashReport(context: Context) {
        runCatching {
            val file = File(context.applicationContext.filesDir, REPORT_FILE_NAME)
            if (file.exists()) {
                file.delete()
            }
        }
    }

    fun formatCrashReport(
        threadName: String,
        throwable: Throwable,
        versionName: String = "unknown",
        timestampMs: Long = System.currentTimeMillis()
    ): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val stackWriter = StringWriter()
        throwable.printStackTrace(PrintWriter(stackWriter))
        val fullReport = buildString {
            appendLine("MIRA AI Crash Diagnostic")
            appendLine("Time: ${formatter.format(Date(timestampMs))}")
            appendLine("Version: $versionName")
            appendLine("Thread: $threadName")
            appendLine("Exception: ${throwable::class.java.name}: ${throwable.message ?: "(no message)"}")
            appendLine()
            append(stackWriter.toString())
        }
        return if (fullReport.length > MAX_REPORT_CHARS) {
            fullReport.take(MAX_REPORT_CHARS) + "\n... [truncated]"
        } else {
            fullReport
        }
    }
}
