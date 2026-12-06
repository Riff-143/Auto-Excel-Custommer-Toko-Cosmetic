package com.orderlist.ai.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Talks to Google Gemini **directly**, using an API key the user pastes in Pengaturan (BYOK).
 *
 * Security notes:
 *  - the key is never compiled into the APK and never written into the Excel file or logs;
 *  - it is sent as the `x-goog-api-key` header (not in the URL, so it cannot leak into a proxy log);
 *  - the key lives only in this device's private storage and is excluded from Android backup.
 *
 * The request/response contract is kept identical to the backend (`server/src/index.js`) so the
 * merging + validation pipeline behaves the same in both modes.
 */
class GeminiDirectClient(
    private val http: OkHttpClient = AiApiClient.defaultHttpClient(),
    private val json: Json = AiApiClient.defaultJson,
    private val baseUrl: String = DEFAULT_BASE_URL,
) {

    suspend fun analyze(config: AiConfig, request: AiAnalyzeRequest): AiCallResult =
        withContext(Dispatchers.IO) {
            val key = config.geminiKey.trim()
            if (key.isBlank()) {
                return@withContext AiCallResult.Failure(
                    message = "API key Gemini belum diisi. Buka Pengaturan → tempel API key dari Google AI Studio.",
                    retryable = false,
                )
            }
            val model = normalizeModel(config.geminiModel)
            val httpRequest = Request.Builder()
                .url("$baseUrl/v1beta/models/$model:generateContent")
                .post(buildRequestBody(request).toRequestBody(JSON_MEDIA))
                .header("x-goog-api-key", key)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .build()

            try {
                http.newCall(httpRequest).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@withContext AiCallResult.Failure(
                            message = friendlyError(response.code, body, model),
                            technical = "HTTP ${response.code}: ${body.take(300)}",
                            retryable = response.code >= 500 || response.code == 429,
                        )
                    }
                    val answer = extractText(body)
                    if (answer.isBlank()) {
                        val blocked = blockReason(body)
                        return@withContext AiCallResult.Failure(
                            message = if (blocked != null) {
                                "Gemini menolak membaca teks ini ($blocked). Gunakan parser lokal."
                            } else {
                                "Gemini mengembalikan balasan kosong. Coba lagi atau gunakan parser lokal."
                            },
                            technical = body.take(300),
                            retryable = false,
                        )
                    }
                    val cleaned = AiApiClient.extractJsonObject(answer)
                    try {
                        val dto = json.decodeFromString(AiAnalyzeResponse.serializer(), cleaned)
                        AiCallResult.Success(dto.copy(provider = "gemini", model = model))
                    } catch (error: Exception) {
                        AiCallResult.Failure(
                            message = "Format balasan Gemini tidak dikenali. Parser lokal dipakai.",
                            technical = error.message ?: answer.take(300),
                        )
                    }
                }
            } catch (io: IOException) {
                AiCallResult.Failure(
                    message = "Tidak dapat menghubungi Gemini. Periksa koneksi internet atau pakai parser lokal.",
                    technical = io.message,
                )
            } catch (error: Exception) {
                AiCallResult.Failure(
                    message = "Terjadi kesalahan saat menghubungi Gemini.",
                    technical = error.message,
                )
            }
        }

    /** Cheap real check: asks Gemini for the model metadata instead of generating tokens. */
    suspend fun check(config: AiConfig): AiHealthResult = withContext(Dispatchers.IO) {
        val key = config.geminiKey.trim()
        if (key.isBlank()) {
            return@withContext AiHealthResult.Failure("API key Gemini masih kosong")
        }
        val model = normalizeModel(config.geminiModel)
        val request = Request.Builder()
            .url("$baseUrl/v1beta/models/$model")
            .header("x-goog-api-key", key)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        try {
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext AiHealthResult.Failure(friendlyError(response.code, body, model))
                }
                AiHealthResult.Success(
                    AiHealthResponse(
                        status = "ok",
                        provider = "gemini",
                        model = model,
                        version = "direct",
                    ),
                )
            }
        } catch (io: IOException) {
            AiHealthResult.Failure("Tidak tersambung ke Gemini: ${io.message}")
        }
    }

    // ------------------------------------------------------------------ request

    private fun buildRequestBody(request: AiAnalyzeRequest): String {
        val payload = buildJsonObject {
            put(
                "systemInstruction",
                buildJsonObject {
                    put(
                        "parts",
                        buildJsonArray {
                            add(buildJsonObject { put("text", GeminiPrompt.SYSTEM_PROMPT) })
                        },
                    )
                },
            )
            put(
                "contents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "parts",
                                buildJsonArray {
                                    add(buildJsonObject { put("text", GeminiPrompt.buildUserPrompt(request)) })
                                },
                            )
                        },
                    )
                },
            )
            put(
                "generationConfig",
                buildJsonObject {
                    put("temperature", 0.1)
                    put("topP", 0.95)
                    put("maxOutputTokens", 8192)
                    put("responseMimeType", "application/json")
                    put("responseSchema", RESPONSE_SCHEMA)
                },
            )
            put(
                "safetySettings",
                buildJsonArray {
                    // Order text is plain business data; only block genuinely harmful content.
                    listOf(
                        "HARM_CATEGORY_HARASSMENT",
                        "HARM_CATEGORY_HATE_SPEECH",
                        "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                        "HARM_CATEGORY_DANGEROUS_CONTENT",
                    ).forEach { category ->
                        add(
                            buildJsonObject {
                                put("category", category)
                                put("threshold", "BLOCK_ONLY_HIGH")
                            },
                        )
                    }
                },
            )
        }
        return json.encodeToString(JsonObject.serializer(), payload)
    }

    // ------------------------------------------------------------------ response

    private fun extractText(body: String): String = runCatching {
        json.parseToJsonElement(body).jsonObject["candidates"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("content")
            ?.jsonObject
            ?.get("parts")
            ?.jsonArray
            ?.mapNotNull { part ->
                val obj = part.jsonObject
                if (obj["thought"]?.jsonPrimitive?.booleanOrNull == true) {
                    null
                } else {
                    obj["text"]?.jsonPrimitive?.contentOrNull
                }
            }
            ?.joinToString("")
            .orEmpty()
    }.getOrDefault("")

    private fun blockReason(body: String): String? = runCatching {
        json.parseToJsonElement(body).jsonObject["promptFeedback"]
            ?.jsonObject
            ?.get("blockReason")
            ?.jsonPrimitive
            ?.contentOrNull
    }.getOrNull()

    private fun friendlyError(code: Int, body: String, model: String): String {
        val apiMessage = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]
                ?.jsonObject
                ?.get("message")
                ?.jsonPrimitive
                ?.contentOrNull
        }.getOrNull().orEmpty()
        return when {
            code == 400 && apiMessage.contains("API key", ignoreCase = true) ->
                "API key Gemini tidak valid. Salin ulang kunci dari Google AI Studio."
            code == 400 ->
                "Gemini menolak permintaan (400). ${apiMessage.take(140)}".trim()
            code == 401 || code == 403 ->
                "Kunci ditolak Google ($code). Pastikan Generative Language API aktif dan kunci tidak dibatasi."
            code == 404 ->
                "Model \"$model\" tidak tersedia untuk kunci ini. Coba gemini-2.0-flash."
            code == 429 ->
                "Kuota Gemini habis atau terlalu banyak permintaan. Coba lagi nanti, parser lokal tetap bisa dipakai."
            code in 500..599 ->
                "Server Gemini sedang bermasalah ($code). Parser lokal dipakai sebagai cadangan."
            else ->
                "Permintaan ke Gemini gagal ($code). ${apiMessage.take(140)}".trim()
        }
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private const val USER_AGENT = "ORDERLIST-AI-Android/1.0"
        const val DEFAULT_BASE_URL: String = "https://generativelanguage.googleapis.com"

        /**
         * Keeps a model id usable in a URL: only `[A-Za-z0-9._-]`, starting with a letter.
         * Anything that looks like a path (`/`, `..`, `:`) falls back to the default model,
         * so the setting can never redirect the request to another host or endpoint.
         */
        fun normalizeModel(raw: String): String {
            var candidate = raw.trim()
            if (candidate.startsWith("models/")) candidate = candidate.removePrefix("models/")
            if (candidate.contains('/') || candidate.contains("..") || candidate.contains(':')) {
                return AiConfig.DEFAULT_GEMINI_MODEL
            }
            val sanitized = candidate
                .filter { it.isLetterOrDigit() || it == '-' || it == '.' || it == '_' }
                .trim('.', '-', '_')
            return if (sanitized.isNotEmpty() && sanitized.first().isLetter()) {
                sanitized
            } else {
                AiConfig.DEFAULT_GEMINI_MODEL
            }
        }

        /** Structured output schema: forces the model to answer with the shape the app expects. */
        private val RESPONSE_SCHEMA: JsonElement = Json.parseToJsonElement(
            """
            {
              "type": "OBJECT",
              "properties": {
                "customerName": { "type": "STRING" },
                "models": {
                  "type": "ARRAY",
                  "items": {
                    "type": "OBJECT",
                    "properties": {
                      "name": { "type": "STRING" },
                      "isNew": { "type": "BOOLEAN" },
                      "note": { "type": "STRING" },
                      "colors": {
                        "type": "ARRAY",
                        "items": {
                          "type": "OBJECT",
                          "properties": {
                            "name": { "type": "STRING" },
                            "isNew": { "type": "BOOLEAN" },
                            "items": {
                              "type": "ARRAY",
                              "items": {
                                "type": "OBJECT",
                                "properties": {
                                  "size": { "type": "STRING" },
                                  "qty": { "type": "INTEGER", "nullable": true },
                                  "note": { "type": "STRING" },
                                  "sourceLine": { "type": "STRING" },
                                  "lineNumber": { "type": "INTEGER" },
                                  "confidence": { "type": "NUMBER" }
                                },
                                "required": ["size", "sourceLine"]
                              }
                            }
                          },
                          "required": ["name", "items"]
                        }
                      }
                    },
                    "required": ["name", "colors"]
                  }
                },
                "pending": {
                  "type": "ARRAY",
                  "items": {
                    "type": "OBJECT",
                    "properties": {
                      "originalText": { "type": "STRING" },
                      "reason": { "type": "STRING" },
                      "lineNumber": { "type": "INTEGER" }
                    },
                    "required": ["originalText"]
                  }
                },
                "warnings": { "type": "ARRAY", "items": { "type": "STRING" } }
              },
              "required": ["models", "pending"]
            }
            """.trimIndent(),
        )
    }
}
