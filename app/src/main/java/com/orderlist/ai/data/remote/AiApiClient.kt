package com.orderlist.ai.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class AiCallResult {
    data class Success(val response: AiAnalyzeResponse) : AiCallResult()
    data class Failure(
        val message: String,
        val technical: String? = null,
        val retryable: Boolean = true,
    ) : AiCallResult()
}

sealed class AiHealthResult {
    data class Success(val response: AiHealthResponse) : AiHealthResult()
    data class Failure(val message: String) : AiHealthResult()
}

/**
 * Entry point for every AI call.
 *
 * Two modes:
 *  - [AiMode.BACKEND] (recommended): only the backend URL + optional app token are known to the
 *    APK; the provider API key lives in the server environment.
 *  - [AiMode.GEMINI_DIRECT]: the user pastes their own Gemini key in Pengaturan (BYOK). It is
 *    stored on this device only and never compiled into the APK.
 */
class AiApiClient(
    private val http: OkHttpClient = defaultHttpClient(),
    private val json: Json = defaultJson,
    private val direct: GeminiDirectClient = GeminiDirectClient(http, json),
) {

    suspend fun analyze(config: AiConfig, request: AiAnalyzeRequest): AiCallResult {
        if (config.mode == AiMode.GEMINI_DIRECT) return direct.analyze(config, request)
        return analyzeViaBackend(config, request)
    }

    private suspend fun analyzeViaBackend(config: AiConfig, request: AiAnalyzeRequest): AiCallResult =
        withContext(Dispatchers.IO) {
            if (config.backendUrl.isBlank()) {
                return@withContext AiCallResult.Failure(
                    message = "Backend AI belum diatur. Buka Pengaturan untuk mengisi URL backend " +
                        "atau memakai mode API key langsung.",
                    retryable = false,
                )
            }
            val url = endpoint(config.backendUrl, "/api/analyze")
            val payload = json.encodeToString(AiAnalyzeRequest.serializer(), request)
            val httpRequest = Request.Builder()
                .url(url)
                .post(payload.toRequestBody(JSON_MEDIA))
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .apply { if (config.appToken.isNotBlank()) header("X-App-Token", config.appToken.trim()) }
                .build()

            try {
                http.newCall(httpRequest).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@withContext AiCallResult.Failure(
                            message = friendlyHttpError(response.code, body),
                            technical = "HTTP ${response.code}: ${body.take(300)}",
                            retryable = response.code >= 500 || response.code == 429,
                        )
                    }
                    val cleaned = extractJsonObject(body)
                    if (cleaned.isBlank()) {
                        return@withContext AiCallResult.Failure(
                            message = "Server AI mengembalikan balasan kosong.",
                            technical = "empty body",
                        )
                    }
                    try {
                        AiCallResult.Success(json.decodeFromString(AiAnalyzeResponse.serializer(), cleaned))
                    } catch (error: Exception) {
                        AiCallResult.Failure(
                            message = "Format balasan AI tidak dikenali.",
                            technical = error.message ?: body.take(300),
                        )
                    }
                }
            } catch (io: IOException) {
                AiCallResult.Failure(
                    message = "Tidak dapat menghubungi server AI. Periksa koneksi internet atau gunakan parser lokal.",
                    technical = io.message,
                )
            } catch (error: Exception) {
                AiCallResult.Failure(
                    message = "Terjadi kesalahan saat menghubungi AI.",
                    technical = error.message,
                )
            }
        }

    suspend fun health(config: AiConfig): AiHealthResult {
        if (config.mode == AiMode.GEMINI_DIRECT) return direct.check(config)
        return backendHealth(config)
    }

    private suspend fun backendHealth(config: AiConfig): AiHealthResult = withContext(Dispatchers.IO) {
        if (config.backendUrl.isBlank()) {
            return@withContext AiHealthResult.Failure("URL backend masih kosong")
        }
        val url = endpoint(config.backendUrl, "/health")
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .apply { if (config.appToken.isNotBlank()) header("X-App-Token", config.appToken.trim()) }
            .get()
            .build()
        try {
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext AiHealthResult.Failure(friendlyHttpError(response.code, body))
                }
                try {
                    AiHealthResult.Success(json.decodeFromString(AiHealthResponse.serializer(), body))
                } catch (error: Exception) {
                    AiHealthResult.Failure("Balasan server tidak dikenali: ${error.message}")
                }
            }
        } catch (io: IOException) {
            AiHealthResult.Failure("Tidak tersambung: ${io.message}")
        }
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private const val USER_AGENT = "ORDERLIST-AI-Android/1.0"

        val defaultJson: Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
            coerceInputValues = true
        }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        fun endpoint(baseUrl: String, path: String): String {
            var url = baseUrl.trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
            url = url.trimEnd('/')
            return if (url.endsWith(path)) url else url + path
        }

        /** The model sometimes wraps JSON in markdown fences or prose; keep only the object. */
        fun extractJsonObject(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) return trimmed
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
        }

        fun friendlyHttpError(code: Int, body: String): String = when (code) {
            400 -> "Permintaan ditolak server AI (400). Teks mungkin terlalu panjang."
            401, 403 -> "Server menolak akses. Periksa token aplikasi di Pengaturan."
            404 -> "Endpoint tidak ditemukan (404). Periksa URL backend."
            413 -> "Teks pesanan terlalu panjang untuk server AI."
            429 -> "Batas pemakaian AI tercapai. Coba lagi beberapa saat atau gunakan parser lokal."
            in 500..599 -> "Server AI sedang bermasalah (${code}). Parser lokal dipakai sebagai cadangan."
            else -> "Permintaan gagal (${code}). ${body.take(120)}"
        }
    }
}
