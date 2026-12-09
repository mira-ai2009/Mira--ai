package com.example.ai

enum class AiProviderHealthState(val label: String) {
    HEALTHY("Healthy"),
    RATE_LIMITED("Rate Limited"),
    QUOTA_EXHAUSTED("Quota Exhausted"),
    DEGRADED("Degraded"),
    UNCONFIGURED("Not Configured"),
    STANDBY("Standby")
}

data class AiProviderStatus(
    val id: String,
    val displayName: String,
    val modelName: String,
    val state: AiProviderHealthState,
    val isBackendManaged: Boolean = false,
    val requestsCount: Int = 0,
    val successCount: Int = 0,
    val failoverCount: Int = 0,
    val lastLatencyMs: Long? = null,
    val lastError: String? = null,
    val lastUpdatedMs: Long = 0L
)

data class AiErrorLogEntry(
    val timestampMs: Long,
    val providerId: String,
    val errorCode: String,
    val message: String,
    val recoveredByProviderId: String? = null
)

data class AiFailoverSettings(
    val preferredPrimaryProvider: String = "gemini_ai_logic",
    val autoFailoverEnabled: Boolean = true,
    val maxRetriesPerProvider: Int = 1,
    val requestTimeoutMs: Int = 25_000,
    val useCloudBackendFailover: Boolean = true
)

data class VoiceSettingsPrefs(
    val voiceAssistantEnabled: Boolean = true,
    val wakeWord: String = "MIRA",
    val listeningOrbStyle: Int = 0
)
