package com.example.studio

import android.content.Context
import com.example.R
import com.example.firebase.FirebaseSafeInit
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface BackendHealthResult {
    data class Online(val endpointUrl: String, val projectId: String) : BackendHealthResult
    data class NotDeployed(val endpointUrl: String, val projectId: String, val message: String) : BackendHealthResult
    data class Error(val endpointUrl: String, val message: String) : BackendHealthResult
}

/**
 * Automatically resolves the project's Firebase Cloud Functions v2 URL from google-services.json
 * (R.string.project_id) and attaches Firebase App Check + Auth ID tokens for server-side verification.
 */
class BackendMediaConfig(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    val projectId: String by lazy {
        runCatching { context.getString(R.string.project_id).trim() }.getOrDefault("")
    }

    val baseUrl: String by lazy {
        buildFunctionsBaseUrl(projectId)
    }

    fun isConfigured(): Boolean = projectId.isNotEmpty() && projectId != "remixed-project-id"

    suspend fun fetchAuthHeaders(): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        runCatching {
            val appCheckToken = FirebaseSafeInit.safeAppCheck(context)
                ?.getAppCheckToken(false)
                ?.await()
                ?.token
            if (!appCheckToken.isNullOrBlank()) {
                headers["X-Firebase-AppCheck"] = appCheckToken
            }
        }
        runCatching {
            val idToken = FirebaseSafeInit.safeAuth(context)
                ?.currentUser
                ?.getIdToken(false)
                ?.await()
                ?.token
            if (!idToken.isNullOrBlank()) {
                headers["Authorization"] = "Bearer $idToken"
            }
        }
        return headers
    }

    suspend fun checkHealth(): BackendHealthResult = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext BackendHealthResult.Error(
                endpointUrl = baseUrl,
                message = "Firebase project_id is missing or placeholder in google-services.json."
            )
        }
        try {
            val req = Request.Builder().url("$baseUrl/health").get().build()
            client.newCall(req).execute().use { resp ->
                when {
                    resp.isSuccessful -> BackendHealthResult.Online(baseUrl, projectId)
                    resp.code == 404 -> BackendHealthResult.NotDeployed(
                        endpointUrl = baseUrl,
                        projectId = projectId,
                        message = "Backend function miraMediaApi is not deployed yet on project $projectId (HTTP 404). Run 'firebase deploy --only functions' to activate it."
                    )
                    else -> BackendHealthResult.Error(
                        endpointUrl = baseUrl,
                        message = "Backend health check returned HTTP ${resp.code}."
                    )
                }
            }
        } catch (e: Exception) {
            BackendHealthResult.Error(
                endpointUrl = baseUrl,
                message = e.localizedMessage ?: "Unable to reach $baseUrl."
            )
        }
    }

    companion object {
        fun buildFunctionsBaseUrl(
            projectId: String,
            region: String = "us-central1",
            functionName: String = "miraMediaApi"
        ): String {
            val cleanProject = projectId.trim()
            return if (cleanProject.isEmpty()) "" else "https://$region-$cleanProject.cloudfunctions.net/$functionName"
        }
    }
}
