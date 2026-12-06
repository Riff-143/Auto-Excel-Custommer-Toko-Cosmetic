package com.orderlist.ai.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Request sent to the ORDERLIST AI backend (never to the model provider directly). */
@Serializable
data class AiAnalyzeRequest(
    val text: String,
    val customerName: String = "",
    val knownModels: List<String> = emptyList(),
    val knownColors: List<String> = emptyList(),
    val locale: String = "id",
)

/** What the backend returns. Extra fields are ignored. */
@Serializable
data class AiAnalyzeResponse(
    val customerName: String? = null,
    val models: List<AiModelDto> = emptyList(),
    val pending: List<AiPendingDto> = emptyList(),
    val warnings: List<String> = emptyList(),
    val provider: String? = null,
    val model: String? = null,
)

@Serializable
data class AiModelDto(
    val name: String = "",
    val isNew: Boolean = false,
    val colors: List<AiColorDto> = emptyList(),
    val note: String = "",
)

@Serializable
data class AiColorDto(
    val name: String = "",
    @SerialName("isNew") val isNew: Boolean = false,
    val items: List<AiItemDto> = emptyList(),
)

@Serializable
data class AiItemDto(
    val size: String = "",
    val qty: Int? = null,
    val note: String = "",
    @SerialName("sourceLine") val sourceLine: String = "",
    val lineNumber: Int = 0,
    val confidence: Float = 1f,
)

@Serializable
data class AiPendingDto(
    val originalText: String = "",
    val reason: String = "",
    val lineNumber: Int = 0,
)

/** Health check payload of the backend. */
@Serializable
data class AiHealthResponse(
    val status: String = "",
    val provider: String = "",
    val model: String = "",
    val version: String = "",
)

/** Where the AI call is sent. */
enum class AiMode(val label: String, val description: String) {
    /** Recommended: the provider key stays in the server environment. */
    BACKEND("Backend aman", "API key disimpan di server, bukan di HP"),

    /** Bring-your-own-key: the user pastes a Gemini key that stays on this device only. */
    GEMINI_DIRECT("API key langsung", "Tempel API key Gemini, disimpan di HP ini saja"),
}

/**
 * User editable AI configuration.
 *
 * `geminiKey` is only filled in [AiMode.GEMINI_DIRECT]; it is entered by the user, stored in this
 * device's private storage and never compiled into the APK.
 */
data class AiConfig(
    val backendUrl: String = "",
    val appToken: String = "",
    val useAi: Boolean = true,
    val mode: AiMode = AiMode.BACKEND,
    val geminiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
) {
    val isConfigured: Boolean
        get() = when (mode) {
            AiMode.BACKEND -> backendUrl.isNotBlank()
            AiMode.GEMINI_DIRECT -> geminiKey.isNotBlank()
        }

    /** Short label for UI badges / the analysing screen. */
    val sourceLabel: String
        get() = when (mode) {
            AiMode.BACKEND -> "Backend AI"
            AiMode.GEMINI_DIRECT -> "Gemini · API key langsung"
        }

    /** Safe to show in the UI: never prints the whole key. */
    val maskedKey: String
        get() = when {
            geminiKey.isBlank() -> ""
            geminiKey.length <= 8 -> "•".repeat(geminiKey.length)
            else -> "${geminiKey.take(4)}${"•".repeat(6)}${geminiKey.takeLast(4)}"
        }

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.0-flash"
    }
}
