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

/** User editable AI configuration, stored locally (never a provider API key). */
data class AiConfig(
    val backendUrl: String = "",
    val appToken: String = "",
    val useAi: Boolean = true,
) {
    val isConfigured: Boolean get() = backendUrl.isNotBlank()
}
