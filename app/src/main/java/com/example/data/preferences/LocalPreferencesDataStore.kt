package com.example.data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.AiFailoverSettings
import com.example.ai.VoiceSettingsPrefs
import com.example.data.model.ThemeMode
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private const val TAG = "LocalPrefsDataStore"

private val Context.miraPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mira_local_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

class LocalPreferencesDataStore(context: Context) {
    private val appContext = context.applicationContext ?: context
    private val themeKey = stringPreferencesKey("theme_mode")

    // AI Failover configuration preferences (zero secrets stored here)
    private val primaryProviderKey = stringPreferencesKey("ai_primary_provider")
    private val autoFailoverKey = booleanPreferencesKey("ai_auto_failover_enabled")
    private val maxRetriesKey = intPreferencesKey("ai_max_retries")
    private val timeoutMsKey = intPreferencesKey("ai_timeout_ms")
    private val cloudBackendFailoverKey = booleanPreferencesKey("ai_cloud_backend_failover")

    // Voice UI preferences
    private val voiceAssistantEnabledKey = booleanPreferencesKey("voice_assistant_enabled")
    private val wakeWordKey = stringPreferencesKey("voice_wake_word")
    private val listeningOrbStyleKey = intPreferencesKey("voice_orb_style")

    private val safeDataFlow: Flow<Preferences> = appContext.miraPrefsDataStore.data
        .catch { err ->
            if (err is IOException || err is CorruptionException) {
                Log.w(TAG, "Recovered from DataStore read error: ${err.message}")
                emit(emptyPreferences())
            } else {
                throw err
            }
        }

    val themeModeFlow: Flow<ThemeMode> = safeDataFlow.map { prefs ->
        val raw = prefs[themeKey] ?: ThemeMode.DARK.name
        ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.DARK
    }

    val aiFailoverSettingsFlow: Flow<AiFailoverSettings> = safeDataFlow.map { prefs ->
        AiFailoverSettings(
            preferredPrimaryProvider = prefs[primaryProviderKey] ?: "gemini_ai_logic",
            autoFailoverEnabled = prefs[autoFailoverKey] ?: true,
            maxRetriesPerProvider = (prefs[maxRetriesKey] ?: 1).coerceIn(0, 2),
            requestTimeoutMs = (prefs[timeoutMsKey] ?: 25_000).coerceIn(10_000, 45_000),
            useCloudBackendFailover = prefs[cloudBackendFailoverKey] ?: true
        )
    }

    val voiceSettingsFlow: Flow<VoiceSettingsPrefs> = safeDataFlow.map { prefs ->
        VoiceSettingsPrefs(
            voiceAssistantEnabled = prefs[voiceAssistantEnabledKey] ?: true,
            wakeWord = prefs[wakeWordKey] ?: "MIRA",
            listeningOrbStyle = (prefs[listeningOrbStyleKey] ?: 0).coerceIn(0, 3)
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        runCatching {
            appContext.miraPrefsDataStore.edit { prefs ->
                prefs[themeKey] = mode.name
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to save theme mode: ${err.message}")
        }
    }

    suspend fun saveAiFailoverSettings(settings: AiFailoverSettings) {
        runCatching {
            appContext.miraPrefsDataStore.edit { prefs ->
                prefs[primaryProviderKey] = settings.preferredPrimaryProvider
                prefs[autoFailoverKey] = settings.autoFailoverEnabled
                prefs[maxRetriesKey] = settings.maxRetriesPerProvider.coerceIn(0, 2)
                prefs[timeoutMsKey] = settings.requestTimeoutMs.coerceIn(10_000, 45_000)
                prefs[cloudBackendFailoverKey] = settings.useCloudBackendFailover
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to save AI failover settings: ${err.message}")
        }
    }

    suspend fun saveVoiceSettings(settings: VoiceSettingsPrefs) {
        runCatching {
            appContext.miraPrefsDataStore.edit { prefs ->
                prefs[voiceAssistantEnabledKey] = settings.voiceAssistantEnabled
                prefs[wakeWordKey] = settings.wakeWord
                prefs[listeningOrbStyleKey] = settings.listeningOrbStyle.coerceIn(0, 3)
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to save voice settings: ${err.message}")
        }
    }
}
