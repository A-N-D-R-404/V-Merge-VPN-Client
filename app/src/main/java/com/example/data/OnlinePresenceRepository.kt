package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

class OnlinePresenceRepository(
    rawBaseUrl: String = BuildConfig.PRESENCE_API_URL,
    private val sessionId: String = UUID.randomUUID().toString(),
    private val httpClient: OkHttpClient = defaultClient()
) {
    private val baseUrl: String = normalizeBaseUrl(rawBaseUrl)

    val isConfigured: Boolean
        get() = baseUrl.isNotEmpty()

    companion object {
        const val HEARTBEAT_INTERVAL_MS = 45_000L
        const val RETRY_INTERVAL_MS = 5_000L
        const val MAX_CONSECUTIVE_FAILURES = 2

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .writeTimeout(5, TimeUnit.SECONDS)
                .callTimeout(8, TimeUnit.SECONDS)
                .build()

        internal fun normalizeBaseUrl(raw: String?): String {
            val trimmed = raw?.trim()?.trim('"')?.trimEnd('/').orEmpty()
            if (trimmed.isEmpty()) return ""
            val lower = trimmed.lowercase()
            return if (lower.startsWith("https://") || lower.startsWith("http://")) {
                trimmed
            } else {
                ""
            }
        }
    }

    suspend fun sendHeartbeat(): Int? = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext null
        runCatching {
            val payload = JSONObject().put("id", sessionId).toString()
            val request = Request.Builder()
                .url("$baseUrl/heartbeat")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .header("User-Agent", "VMergeVPN-Android/1.0")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                val online = JSONObject(body).optInt("online", -1)
                online.takeIf { it >= 0 }
            }
        }.getOrNull()
    }

    suspend fun sendLeave(): Unit = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext
        runCatching {
            val payload = JSONObject().put("id", sessionId).toString()
            val request = Request.Builder()
                .url("$baseUrl/leave")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .header("User-Agent", "VMergeVPN-Android/1.0")
                .build()
            httpClient.newCall(request).execute().use { }
        }
    }
}
