package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.quotaDataStore: DataStore<Preferences> by preferencesDataStore(name = "mira_spark_quota")

data class SparkQuotaState(
    val dateKey: String = todayKey(),
    val requestsToday: Int = 0,
    val dailyLimit: Int = DEFAULT_DAILY_AI_LIMIT,
    val storageBytesToday: Long = 0L,
    val storageDailyLimitBytes: Long = SPARK_DAILY_UPLOAD_LIMIT_BYTES,
    val cloudQuotaExceededNote: String? = null
) {
    val remainingRequests: Int get() = (dailyLimit - requestsToday).coerceAtLeast(0)
    val usageFraction: Float get() = if (dailyLimit <= 0) 1f else (requestsToday.toFloat() / dailyLimit.toFloat()).coerceIn(0f, 1f)
    val isNearLimit: Boolean get() = usageFraction >= 0.8f && requestsToday < dailyLimit
    val isAtLimit: Boolean get() = requestsToday >= dailyLimit || cloudQuotaExceededNote != null

    companion object {
        const val DEFAULT_DAILY_AI_LIMIT = 40
        const val MIN_DAILY_AI_LIMIT = 10
        const val MAX_DAILY_AI_LIMIT = 100
        const val MIN_COOLDOWN_MS = 1_500L
        const val MAX_STORAGE_FILE_BYTES = 5L * 1024L * 1024L
        const val SPARK_DAILY_UPLOAD_LIMIT_BYTES = 20L * 1024L * 1024L

        fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }
}

sealed interface QuotaCheckResult {
    data object Allowed : QuotaCheckResult
    data class CooldownActive(val waitSeconds: Int) : QuotaCheckResult
    data class DailyLimitReached(val limit: Int, val reason: String) : QuotaCheckResult
}

class SparkQuotaTracker(private val context: Context) {
    private val dateKeyPref = stringPreferencesKey("quota_date_key")
    private val requestsTodayPref = intPreferencesKey("quota_requests_today")
    private val dailyLimitPref = intPreferencesKey("quota_daily_limit")
    private val storageBytesTodayPref = longPreferencesKey("quota_storage_bytes_today")
    private val lastRequestMsPref = longPreferencesKey("quota_last_request_ms")
    private val cloudExceededNotePref = stringPreferencesKey("quota_cloud_exceeded_note")

    val quotaState: Flow<SparkQuotaState> = context.quotaDataStore.data.map { prefs ->
        val today = SparkQuotaState.todayKey()
        val storedDate = prefs[dateKeyPref] ?: today
        val isSameDay = storedDate == today
        SparkQuotaState(
            dateKey = today,
            requestsToday = if (isSameDay) prefs[requestsTodayPref] ?: 0 else 0,
            dailyLimit = (prefs[dailyLimitPref] ?: SparkQuotaState.DEFAULT_DAILY_AI_LIMIT)
                .coerceIn(SparkQuotaState.MIN_DAILY_AI_LIMIT, SparkQuotaState.MAX_DAILY_AI_LIMIT),
            storageBytesToday = if (isSameDay) prefs[storageBytesTodayPref] ?: 0L else 0L,
            cloudQuotaExceededNote = if (isSameDay) prefs[cloudExceededNotePref] else null
        )
    }

    suspend fun checkCanMakeAiRequest(): QuotaCheckResult {
        val today = SparkQuotaState.todayKey()
        val nowMs = System.currentTimeMillis()
        val prefs = context.quotaDataStore.data.first()
        val storedDate = prefs[dateKeyPref] ?: today
        val isSameDay = storedDate == today
        val count = if (isSameDay) prefs[requestsTodayPref] ?: 0 else 0
        val limit = (prefs[dailyLimitPref] ?: SparkQuotaState.DEFAULT_DAILY_AI_LIMIT)
            .coerceIn(SparkQuotaState.MIN_DAILY_AI_LIMIT, SparkQuotaState.MAX_DAILY_AI_LIMIT)
        val cloudNote = if (isSameDay) prefs[cloudExceededNotePref] else null

        if (!cloudNote.isNullOrBlank()) {
            return QuotaCheckResult.DailyLimitReached(limit, cloudNote)
        }
        if (count >= limit) {
            return QuotaCheckResult.DailyLimitReached(
                limit,
                "Daily Spark free-plan cap ($limit/$limit requests) reached. Resets tomorrow."
            )
        }

        val lastMs = prefs[lastRequestMsPref] ?: 0L
        val elapsed = nowMs - lastMs
        if (elapsed in 0 until SparkQuotaState.MIN_COOLDOWN_MS) {
            val waitSec = ((SparkQuotaState.MIN_COOLDOWN_MS - elapsed + 999L) / 1000L).toInt().coerceAtLeast(1)
            return QuotaCheckResult.CooldownActive(waitSec)
        }
        return QuotaCheckResult.Allowed
    }

    suspend fun recordAiRequest() {
        val today = SparkQuotaState.todayKey()
        val nowMs = System.currentTimeMillis()
        context.quotaDataStore.edit { prefs ->
            val storedDate = prefs[dateKeyPref] ?: today
            val current = if (storedDate == today) (prefs[requestsTodayPref] ?: 0) else 0
            val storageBytes = if (storedDate == today) (prefs[storageBytesTodayPref] ?: 0L) else 0L
            prefs[dateKeyPref] = today
            prefs[requestsTodayPref] = current + 1
            prefs[storageBytesTodayPref] = storageBytes
            prefs[lastRequestMsPref] = nowMs
        }
    }

    suspend fun recordCloudQuotaExceeded(message: String) {
        val today = SparkQuotaState.todayKey()
        context.quotaDataStore.edit { prefs ->
            prefs[dateKeyPref] = today
            prefs[cloudExceededNotePref] = message.take(200)
        }
    }

    suspend fun clearCloudQuotaNote() {
        context.quotaDataStore.edit { prefs ->
            prefs.remove(cloudExceededNotePref)
        }
    }

    suspend fun setDailyLimit(limit: Int) {
        val bounded = limit.coerceIn(SparkQuotaState.MIN_DAILY_AI_LIMIT, SparkQuotaState.MAX_DAILY_AI_LIMIT)
        context.quotaDataStore.edit { prefs ->
            prefs[dailyLimitPref] = bounded
        }
    }

    suspend fun canUploadStorageBytes(bytes: Long): Boolean {
        if (bytes <= 0L || bytes > SparkQuotaState.MAX_STORAGE_FILE_BYTES) return false
        val state = quotaState.first()
        return (state.storageBytesToday + bytes) <= state.storageDailyLimitBytes
    }

    suspend fun recordStorageUpload(bytes: Long) {
        val today = SparkQuotaState.todayKey()
        context.quotaDataStore.edit { prefs ->
            val storedDate = prefs[dateKeyPref] ?: today
            val existingBytes = if (storedDate == today) (prefs[storageBytesTodayPref] ?: 0L) else 0L
            val existingReqs = if (storedDate == today) (prefs[requestsTodayPref] ?: 0) else 0
            prefs[dateKeyPref] = today
            prefs[requestsTodayPref] = existingReqs
            prefs[storageBytesTodayPref] = existingBytes + bytes
        }
    }
}
