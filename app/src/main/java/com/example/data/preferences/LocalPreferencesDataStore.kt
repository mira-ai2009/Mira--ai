package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ai.AiFailoverSettings
import com.example.ai.VoiceSettingsPrefs
import com.example.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.miraPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "mira_local_prefs")

class LocalPreferencesDataStore(private val context: Context) {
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

    val themeModeFlow: Flow<ThemeMode> = context.miraPrefsDataStore.data.map { prefs ->
        val raw = prefs[themeKey] ?: ThemeMode.DARK.name
        ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.DARK
    }

    val aiFailoverSettingsFlow: Flow<AiFailoverSettings> = context.miraPrefsDataStore.data.map { prefs ->
        AiFailoverSettings(
            preferredPrimaryProvider = prefs[primaryProviderKey] ?: "gemini_ai_logic",
            autoFailoverEnabled = prefs[autoFailoverKey] ?: true,
            maxRetriesPerProvider = (prefs[maxRetriesKey] ?: 1).coerceIn(0, 2),
            requestTimeoutMs = (prefs[timeoutMsKey] ?: 25_000).coerceIn(10_000, 45_000),
            useCloudBackendFailover = prefs[cloudBackendFailoverKey] ?: true
        )
    }

    val voiceSettingsFlow: Flow<VoiceSettingsPrefs> = context.miraPrefsDataStore.data.map { prefs ->
        VoiceSettingsPrefs(
            voiceAssistantEnabled = prefs[voiceAssistantEnabledKey] ?: true,
            wakeWord = prefs[wakeWordKey] ?: "MIRA",
            listeningOrbStyle = (prefs[listeningOrbStyleKey] ?: 0).coerceIn(0, 3)
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.miraPrefsDataStore.edit { prefs ->
            prefs[themeKey] = mode.name
        }
    }

    suspend fun saveAiFailoverSettings(settings: AiFailoverSettings) {
        context.miraPrefsDataStore.edit { prefs ->
            prefs[primaryProviderKey] = settings.preferredPrimaryProvider
            prefs[autoFailoverKey] = settings.autoFailoverEnabled
            prefs[maxRetriesKey] = settings.maxRetriesPerProvider.coerceIn(0, 2)
            prefs[timeoutMsKey] = settings.requestTimeoutMs.coerceIn(10_000, 45_000)
            prefs[cloudBackendFailoverKey] = settings.useCloudBackendFailover
        }
    }

    suspend fun saveVoiceSettings(settings: VoiceSettingsPrefs) {
        context.miraPrefsDataStore.edit { prefs ->
            prefs[voiceAssistantEnabledKey] = settings.voiceAssistantEnabled
            prefs[wakeWordKey] = settings.wakeWord
            prefs[listeningOrbStyleKey] = settings.listeningOrbStyle.coerceIn(0, 3)
        }
    }
}
