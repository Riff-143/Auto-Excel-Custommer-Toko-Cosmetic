package com.orderlist.ai.domain.analysis

import com.orderlist.ai.data.remote.AiAnalyzeRequest
import com.orderlist.ai.data.remote.AiApiClient
import com.orderlist.ai.data.remote.AiAnalysisMapper
import com.orderlist.ai.data.remote.AiCallResult
import com.orderlist.ai.data.remote.AiConfig
import com.orderlist.ai.domain.model.AnalysisSource
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.parser.OrderTextParser
import com.orderlist.ai.domain.text.LineSplitter
import kotlinx.coroutines.CancellationException

/** Real, observable steps of the analysis. The UI only ever shows steps that actually ran. */
enum class AnalysisStage(val title: String) {
    READING("Membaca teks"),
    PARSING("Mengenali model & warna"),
    AI("AI membaca pesanan"),
    GROUPING("Mengelompokkan ukuran & qty"),
    VALIDATING("Memeriksa data"),
    DONE("Selesai"),
}

data class AnalysisProgress(
    val stage: AnalysisStage,
    val detail: String,
)

data class AnalysisInput(
    val rawText: String,
    val customerName: String = "",
    val knownModels: Set<String> = emptySet(),
    val knownColors: Set<String> = emptySet(),
    val aiConfig: AiConfig = AiConfig(),
)

data class AnalysisResult(
    val analysis: OrderAnalysis,
    val aiUsed: Boolean = false,
    val aiError: String? = null,
)

/**
 * Runs the whole reading pipeline: local parse -> (optional) AI -> merge -> validate.
 *
 * The local parser always runs, so the app keeps working offline and the AI output can be
 * verified line by line.
 */
class OrderAnalysisPipeline(
    private val aiClient: AiApiClient,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    suspend fun analyze(
        input: AnalysisInput,
        onProgress: (AnalysisProgress) -> Unit = {},
    ): AnalysisResult {
        val text = input.rawText.trim()
        onProgress(AnalysisProgress(AnalysisStage.READING, "Membaca ${LineSplitter.split(text).size} baris teks"))
        if (text.isBlank()) {
            return AnalysisResult(
                analysis = OrderAnalysis(
                    customerName = input.customerName,
                    sourceText = text,
                    warnings = listOf("Teks pesanan masih kosong."),
                    createdAt = clock(),
                ),
            )
        }

        onProgress(AnalysisProgress(AnalysisStage.PARSING, "Mengenali nama model, warna, ukuran dan qty"))
        val local = OrderTextParser(
            knownModels = input.knownModels,
            knownColors = input.knownColors,
            clock = clock,
        ).parse(text, input.customerName)

        onProgress(
            AnalysisProgress(
                AnalysisStage.PARSING,
                "Terbaca ${local.models.size} model, ${local.totalColors} warna, ${local.totalSizes} baris ukuran",
            ),
        )

        var aiUsed = false
        var aiError: String? = null
        var merged: OrderAnalysis = local

        val config = input.aiConfig
        if (config.useAi && config.isConfigured) {
            onProgress(AnalysisProgress(AnalysisStage.AI, "Menghubungi server AI…"))
            try {
                when (
                    val response = aiClient.analyze(
                        config,
                        AiAnalyzeRequest(
                            text = text,
                            customerName = input.customerName,
                            knownModels = input.knownModels.take(80).toList(),
                            knownColors = input.knownColors.take(80).toList(),
                        ),
                    )
                ) {
                    is AiCallResult.Success -> {
                        val aiAnalysis = AiAnalysisMapper.toAnalysis(
                            dto = response.response,
                            rawText = text,
                            customerName = input.customerName,
                            clock = clock,
                        )
                        aiUsed = true
                        onProgress(
                            AnalysisProgress(
                                AnalysisStage.AI,
                                "AI selesai (${response.response.provider ?: "AI"} ${response.response.model ?: ""})".trim(),
                            ),
                        )
                        merged = AnalysisMerger.merge(local, aiAnalysis)
                    }
                    is AiCallResult.Failure -> {
                        aiError = response.message
                        onProgress(AnalysisProgress(AnalysisStage.AI, "AI tidak tersedia, memakai parser lokal"))
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                aiError = error.message ?: "AI gagal dihubungi"
                onProgress(AnalysisProgress(AnalysisStage.AI, "AI gagal, memakai parser lokal"))
            }
        } else {
            onProgress(AnalysisProgress(AnalysisStage.AI, "Mode parser lokal (AI belum diatur)"))
        }

        onProgress(AnalysisProgress(AnalysisStage.GROUPING, "Menyusun ${merged.models.size} model dan ${merged.totalColors} warna"))
        merged = AnalysisValidator.validate(
            merged,
            knownModels = input.knownModels,
            knownColors = input.knownColors,
        )

        onProgress(AnalysisProgress(AnalysisStage.VALIDATING, "Memeriksa ukuran, qty dan data yang belum jelas"))
        if (aiError != null) {
            merged = merged.copy(
                warnings = (merged.warnings + "AI tidak dapat digunakan: $aiError Hasil di bawah dibuat oleh parser lokal.")
                    .distinct(),
            )
        }
        merged = merged.copy(
            customerName = input.customerName.trim().ifBlank { merged.customerName },
            source = if (aiUsed) merged.source else AnalysisSource.LOCAL,
            engineName = if (aiUsed) merged.engineName else "Parser lokal",
        )

        onProgress(
            AnalysisProgress(
                AnalysisStage.DONE,
                "${merged.models.size} model · ${merged.totalSizes} baris · ${merged.totalQty} pasang" +
                    if (merged.needsReviewCount > 0) " · ${merged.needsReviewCount} perlu diperiksa" else "",
            ),
        )

        return AnalysisResult(analysis = merged, aiUsed = aiUsed, aiError = aiError)
    }
}
