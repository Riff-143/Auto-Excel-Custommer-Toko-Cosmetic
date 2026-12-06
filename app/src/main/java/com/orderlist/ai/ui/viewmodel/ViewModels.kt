package com.orderlist.ai.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.orderlist.ai.data.local.ExportEntity
import com.orderlist.ai.data.local.OrderEntity
import com.orderlist.ai.data.local.OrderStats
import com.orderlist.ai.data.remote.AiApiClient
import com.orderlist.ai.data.remote.AiHealthResult
import com.orderlist.ai.data.remote.AiMode
import com.orderlist.ai.data.repo.AppSettings
import com.orderlist.ai.data.repo.CatalogRepository
import com.orderlist.ai.data.repo.ExcelFileStore
import com.orderlist.ai.data.repo.OrderRepository
import com.orderlist.ai.data.repo.SettingsRepository
import com.orderlist.ai.data.repo.ThemeMode
import com.orderlist.ai.domain.analysis.AnalysisInput
import com.orderlist.ai.domain.analysis.AnalysisProgress
import com.orderlist.ai.domain.analysis.AnalysisStage
import com.orderlist.ai.domain.analysis.OrderAnalysisPipeline
import com.orderlist.ai.domain.model.ColorGroup
import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.ModelGroup
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.OrderItem
import com.orderlist.ai.domain.model.PendingLine
import com.orderlist.ai.domain.model.addItem
import com.orderlist.ai.domain.model.dismissPending
import com.orderlist.ai.domain.model.moveItem
import com.orderlist.ai.domain.model.removeItem
import com.orderlist.ai.domain.model.renameColor
import com.orderlist.ai.domain.model.renameModel
import com.orderlist.ai.domain.model.updateItem
import com.orderlist.ai.excel.ExcelExporter
import com.orderlist.ai.excel.ExcelMeta
import com.orderlist.ai.ui.screens.SampleOrders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ---------------------------------------------------------------------------- draft holder

/** Holds the pasted text between the input screen and the analysing screen. */
class AnalysisDraftStore {
    @Volatile
    var draft: AnalysisDraft? = null
}

data class AnalysisDraft(
    val rawText: String,
    val customerName: String,
)

// ---------------------------------------------------------------------------- dashboard

data class DashboardUiState(
    val stats: OrderStats = OrderStats(),
    val recent: List<OrderEntity> = emptyList(),
    val exportCount: Int = 0,
    val aiConfigured: Boolean = false,
    val catalogModels: Int = 0,
    val catalogColors: Int = 0,
)

class DashboardViewModel(
    orders: OrderRepository,
    settings: SettingsRepository,
    catalog: CatalogRepository,
) : ViewModel() {

    val state: StateFlow<DashboardUiState> = combine(
        orders.stats,
        orders.recent,
        orders.exports,
        settings.settings,
        catalog.models,
    ) { stats, recent, exports, config, models ->
        PartialDashboard(stats, recent, exports.size, config.useAi && config.aiConfig.isConfigured, models.size)
    }.combine(catalog.colors) { partial, colors ->
        DashboardUiState(
            stats = partial.stats,
            recent = partial.recent,
            exportCount = partial.exportCount,
            aiConfigured = partial.aiConfigured,
            catalogModels = partial.catalogModels,
            catalogColors = colors.size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    private data class PartialDashboard(
        val stats: OrderStats,
        val recent: List<OrderEntity>,
        val exportCount: Int,
        val aiConfigured: Boolean,
        val catalogModels: Int,
    )
}

// ---------------------------------------------------------------------------- input

data class InputUiState(
    val text: String = "",
    val customer: String = "",
    val aiEnabled: Boolean = true,
    val backendConfigured: Boolean = false,
) {
    val lineCount: Int get() = if (text.isBlank()) 0 else text.lines().count { it.isNotBlank() }
    val charCount: Int get() = text.length
    val canAnalyze: Boolean get() = text.isNotBlank()
}

class InputViewModel(
    private val catalog: CatalogRepository,
    private val settings: SettingsRepository,
    private val draftStore: AnalysisDraftStore,
) : ViewModel() {

    private val _state = MutableStateFlow(InputUiState())
    val state: StateFlow<InputUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.settings.collect { config ->
                _state.value = _state.value.copy(
                    aiEnabled = config.useAi,
                    backendConfigured = config.useAi && config.aiConfig.isConfigured,
                )
            }
        }
    }

    fun setText(text: String) {
        _state.value = _state.value.copy(text = text)
    }

    fun setCustomer(name: String) {
        _state.value = _state.value.copy(customer = name)
    }

    fun appendText(text: String) {
        val current = _state.value.text
        val separator = if (current.isBlank() || current.endsWith("\n")) "" else "\n"
        _state.value = _state.value.copy(text = current + separator + text)
    }

    fun clear() {
        _state.value = _state.value.copy(text = "")
    }

    fun loadSample() {
        _state.value = _state.value.copy(
            text = SampleOrders.whatsAppSample,
            customer = _state.value.customer.ifBlank { "Helni Majalengka" },
        )
    }

    /** Free-form note: model titles written by the shop, without emoji. */
    fun loadFreeFormSample() {
        _state.value = _state.value.copy(
            text = SampleOrders.freeFormSample,
            customer = _state.value.customer.ifBlank { "Bu Iin" },
        )
    }

    /** Stores the draft and returns true when it is ready to be analysed. */
    fun submit(): Boolean {
        val current = _state.value
        if (current.text.isBlank()) return false
        draftStore.draft = AnalysisDraft(current.text, current.customer.trim())
        return true
    }

    suspend fun knownModels(): Set<String> = catalog.knownModelNames()
}

// ---------------------------------------------------------------------------- analysing

enum class StageStatus { PENDING, ACTIVE, DONE, SKIPPED }

data class StageUi(
    val stage: AnalysisStage,
    val detail: String = "",
    val status: StageStatus = StageStatus.PENDING,
)

data class AnalyzingUiState(
    val stages: List<StageUi> = AnalysisStage.entries.map { StageUi(it) },
    val running: Boolean = true,
    val orderId: Long? = null,
    val error: String? = null,
    val customer: String = "",
    val aiUsed: Boolean = false,
    val summary: String = "",
)

class AnalyzingViewModel(
    private val pipeline: OrderAnalysisPipeline,
    private val catalog: CatalogRepository,
    private val settings: SettingsRepository,
    private val orders: OrderRepository,
    draftStore: AnalysisDraftStore,
) : ViewModel() {

    private val draft: AnalysisDraft? = draftStore.draft
    private val _state = MutableStateFlow(AnalyzingUiState(customer = draft?.customerName.orEmpty()))
    val state: StateFlow<AnalyzingUiState> = _state.asStateFlow()

    init {
        start()
    }

    fun start() {
        val currentDraft = draft
        if (currentDraft == null) {
            _state.value = _state.value.copy(running = false, error = "Tidak ada teks pesanan. Silakan tempel teks terlebih dahulu.")
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val config = settings.settings.first()
                val knownModels = catalog.knownModelNames()
                val knownColors = catalog.knownColorNames()
                val result = pipeline.analyze(
                    AnalysisInput(
                        rawText = currentDraft.rawText,
                        customerName = currentDraft.customerName,
                        knownModels = knownModels,
                        knownColors = knownColors,
                        aiConfig = config.aiConfig,
                    ),
                ) { progress -> applyProgress(progress) }

                val analysis = result.analysis.copy(
                    customerName = currentDraft.customerName.ifBlank { result.analysis.customerName },
                )
                val orderId = orders.saveNew(analysis)
                if (config.autoSaveCatalog && (analysis.newModelCount > 0 || analysis.newColorCount > 0)) {
                    catalog.rememberAnalysis(analysis)
                }
                _state.value = _state.value.copy(
                    running = false,
                    orderId = orderId,
                    aiUsed = result.aiUsed,
                    error = result.aiError,
                    summary = "${analysis.models.size} model · ${analysis.totalSizes} baris · ${analysis.totalQty} pasang",
                    stages = _state.value.stages.map {
                        if (it.status == StageStatus.ACTIVE) it.copy(status = StageStatus.DONE) else it
                    },
                )
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    running = false,
                    error = error.message ?: "Analisis gagal",
                )
            }
        }
    }

    private fun applyProgress(progress: AnalysisProgress) {
        _state.value = _state.value.copy(
            stages = _state.value.stages.map { stageUi ->
                when {
                    stageUi.stage == progress.stage -> stageUi.copy(detail = progress.detail, status = StageStatus.DONE)
                    stageUi.stage.ordinal < progress.stage.ordinal && stageUi.status != StageStatus.DONE ->
                        stageUi.copy(status = StageStatus.DONE)
                    else -> stageUi
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------- result / editor

data class ExportedFile(val file: File, val uri: Uri, val fileName: String)

data class ItemDraft(
    val modelIndex: Int,
    val colorIndex: Int,
    val itemIndex: Int? = null,
    val size: String = "",
    val qty: String = "",
    val note: String = "",
)

data class ResultUiState(
    val orderId: Long = 0,
    val analysis: OrderAnalysis? = null,
    val loading: Boolean = true,
    val saving: Boolean = false,
    val exporting: Boolean = false,
    val exports: List<ExportEntity> = emptyList(),
    val message: String? = null,
    val exportedFile: ExportedFile? = null,
    val itemDraft: ItemDraft? = null,
    val pendingEditor: PendingLine? = null,
    val notFound: Boolean = false,
)

class ResultViewModel(
    private val orderId: Long,
    private val orders: OrderRepository,
    private val catalog: CatalogRepository,
    private val exporter: ExcelExporter,
    private val files: ExcelFileStore,
) : ViewModel() {

    private val _state = MutableStateFlow(ResultUiState(orderId = orderId))
    val state: StateFlow<ResultUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val analysis = orders.loadAnalysis(orderId)
            _state.value = _state.value.copy(
                analysis = analysis,
                loading = false,
                notFound = analysis == null,
            )
        }
        viewModelScope.launch {
            orders.exportsFor(orderId).collect { exports ->
                _state.value = _state.value.copy(exports = exports)
            }
        }
    }

    private fun mutate(block: (OrderAnalysis) -> OrderAnalysis) {
        val current = _state.value.analysis ?: return
        val updated = block(current).reindexIds()
        _state.value = _state.value.copy(analysis = updated, saving = true)
        viewModelScope.launch {
            orders.updateAnalysis(orderId, updated)
            _state.value = _state.value.copy(saving = false)
        }
    }

    fun setCustomerName(name: String) = mutate { it.copy(customerName = name.trim()) }

    fun renameModel(index: Int, name: String) {
        if (name.isBlank()) return
        mutate { it.renameModel(index, name) }
    }

    fun renameColor(modelIndex: Int, colorIndex: Int, name: String) {
        if (name.isBlank()) return
        mutate { it.renameColor(modelIndex, colorIndex, name) }
    }

    fun addModel(name: String) {
        if (name.isBlank()) return
        mutate { analysis ->
            analysis.copy(
                models = analysis.models + ModelGroup(
                    id = "m-${analysis.models.size}",
                    name = name.trim().uppercase(),
                    colors = listOf(ColorGroup(id = "c-new", name = "TANPA WARNA", items = emptyList())),
                ),
            )
        }
    }

    fun deleteModel(index: Int) = mutate { analysis ->
        analysis.copy(models = analysis.models.filterIndexed { i, _ -> i != index })
    }

    fun addColor(modelIndex: Int, name: String) {
        if (name.isBlank()) return
        mutate { analysis ->
            analysis.copy(
                models = analysis.models.mapIndexed { mi, model ->
                    if (mi != modelIndex) model else model.copy(
                        colors = model.colors + ColorGroup(
                            id = "c-${model.colors.size}",
                            name = name.trim().uppercase(),
                            items = emptyList(),
                        ),
                    )
                },
            )
        }
    }

    fun deleteColor(modelIndex: Int, colorIndex: Int) = mutate { analysis ->
        analysis.copy(
            models = analysis.models.mapIndexed { mi, model ->
                if (mi != modelIndex) model else model.copy(
                    colors = model.colors.filterIndexed { ci, _ -> ci != colorIndex },
                )
            },
        )
    }

    fun openItemEditor(draft: ItemDraft) {
        _state.value = _state.value.copy(itemDraft = draft)
    }

    fun closeItemEditor() {
        _state.value = _state.value.copy(itemDraft = null)
    }

    fun submitItem(draft: ItemDraft) {
        val qty = draft.qty.trim().toIntOrNull()
        val size = draft.size.trim().uppercase()
        val flags = buildSet {
            if (size.isBlank()) add(ItemFlag.SIZE_UNKNOWN)
            if (qty == null || qty <= 0) add(ItemFlag.QTY_UNKNOWN)
            if (size.isBlank() || qty == null || qty <= 0) add(ItemFlag.NEEDS_REVIEW)
        }
        val item = OrderItem(
            id = "manual",
            size = size,
            qty = qty?.takeIf { it > 0 },
            note = draft.note.trim(),
            flags = flags,
            sourceLine = "input manual",
            confidence = 1f,
        )
        mutate { analysis ->
            val base = if (draft.itemIndex != null) {
                analysis.updateItem(draft.modelIndex, draft.colorIndex, draft.itemIndex) { item }
            } else {
                analysis
            }
            val targetModel = base.models.getOrNull(draft.modelIndex) ?: return@mutate base
            val targetColor = targetModel.colors.getOrNull(draft.colorIndex)
            if (targetColor == null) {
                // colour was deleted while editing: append it back
                base.copy(
                    models = base.models.mapIndexed { mi, model ->
                        if (mi != draft.modelIndex) model else model.copy(
                            colors = model.colors + ColorGroup(id = "c-restored", name = "TANPA WARNA", items = listOf(item)),
                        )
                    },
                )
            } else if (draft.itemIndex != null) {
                base
            } else {
                base.addItem(draft.modelIndex, draft.colorIndex, item)
            }
        }
        _state.value = _state.value.copy(itemDraft = null)
    }

    fun deleteItem(modelIndex: Int, colorIndex: Int, itemIndex: Int) =
        mutate { it.removeItem(modelIndex, colorIndex, itemIndex) }

    fun moveItem(modelIndex: Int, colorIndex: Int, itemIndex: Int, targetModel: Int, targetColor: Int) =
        mutate { it.moveItem(modelIndex, colorIndex, itemIndex, targetModel, targetColor) }

    fun dismissPending(id: String) = mutate { it.dismissPending(id) }

    fun openPendingEditor(pending: PendingLine) {
        _state.value = _state.value.copy(pendingEditor = pending)
    }

    fun closePendingEditor() {
        _state.value = _state.value.copy(pendingEditor = null)
    }

    /** Turns a raw unresolved line into a real order item. */
    fun resolvePending(pending: PendingLine, modelIndex: Int, colorIndex: Int, size: String, qty: Int?, note: String) {
        val flags = buildSet {
            if (size.isBlank()) add(ItemFlag.SIZE_UNKNOWN)
            if (qty == null || qty <= 0) add(ItemFlag.QTY_UNKNOWN)
            if (size.isBlank() || qty == null || qty <= 0) add(ItemFlag.NEEDS_REVIEW)
        }
        val item = OrderItem(
            id = "pending",
            size = size.trim().uppercase(),
            qty = qty?.takeIf { it > 0 },
            note = note.ifBlank { "Diperbaiki manual" },
            flags = flags,
            sourceLine = pending.originalText,
            lineNumber = pending.lineNumber,
        )
        mutate { analysis ->
            val withItem = if (analysis.models.isEmpty()) {
                analysis.copy(
                    models = listOf(
                        ModelGroup(
                            id = "m0",
                            name = "TANPA MODEL",
                            colors = listOf(ColorGroup(id = "c0", name = "TANPA WARNA", items = emptyList())),
                        ),
                    ),
                )
            } else {
                analysis
            }
            withItem.addItem(modelIndex, colorIndex, item).dismissPending(pending.id)
        }
        _state.value = _state.value.copy(pendingEditor = null)
    }

    fun saveCatalog() {
        val analysis = _state.value.analysis ?: return
        viewModelScope.launch {
            catalog.rememberAnalysis(analysis)
            _state.value = _state.value.copy(message = "Model & warna disimpan ke katalog.")
        }
    }

    fun generateExcel() {
        val analysis = _state.value.analysis ?: return
        if (_state.value.exporting) return
        _state.value = _state.value.copy(exporting = true)
        viewModelScope.launch {
            try {
                val meta = ExcelMeta()
                val bytes = withContext(Dispatchers.IO) { exporter.exportToBytes(analysis, meta) }
                val fileName = ExcelExporter.fileName(analysis, meta)
                val file = withContext(Dispatchers.IO) { files.write(fileName, bytes) }
                val uri = files.shareUri(file)
                orders.recordExport(orderId, file, analysis.totalQty)
                _state.value = _state.value.copy(
                    exporting = false,
                    exportedFile = ExportedFile(file, uri, fileName),
                    message = "Excel berhasil dibuat (${bytes.size / 1024} KB).",
                )
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    exporting = false,
                    message = "Gagal membuat Excel: ${error.message}",
                )
            }
        }
    }

    fun saveLastExportToDownloads() {
        val file = _state.value.exportedFile ?: return
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { file.file.readBytes() }
            val uri = withContext(Dispatchers.IO) { files.saveToDownloads(file.fileName, bytes) }
            _state.value = _state.value.copy(
                message = if (uri != null) {
                    "File disimpan di folder Unduhan/ORDERLIST AI."
                } else {
                    "Gunakan tombol Bagikan untuk menyimpan file di HP ini."
                },
            )
        }
    }

    fun consumeExportedFile() {
        _state.value = _state.value.copy(exportedFile = null)
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    fun deleteOrder(onDeleted: () -> Unit) {
        viewModelScope.launch {
            orders.delete(orderId)
            onDeleted()
        }
    }
}

// ---------------------------------------------------------------------------- history

data class HistoryUiState(
    val query: String = "",
    val orders: List<OrderEntity> = emptyList(),
    val exports: List<ExportEntity> = emptyList(),
    val loading: Boolean = true,
)

class HistoryViewModel(
    private val orders: OrderRepository,
    private val catalog: CatalogRepository,
    private val exporter: ExcelExporter,
    private val files: ExcelFileStore,
    private val settings: SettingsRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val message = MutableStateFlow<String?>(null)

    val transientMessage: StateFlow<String?> = message.asStateFlow()

    val state: StateFlow<HistoryUiState> = combine(
        query,
        query.flatMapLatestSafe { orders.search(it) },
        orders.exports,
    ) { q, list, exports ->
        HistoryUiState(query = q, orders = list, exports = exports, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun delete(orderId: Long) {
        viewModelScope.launch { orders.delete(orderId) }
    }

    fun regenerate(order: OrderEntity) {
        viewModelScope.launch {
            try {
                val analysis = orders.decode(order.analysisJson)
                if (analysis == null) {
                    message.value = "Data pesanan tidak dapat dibaca."
                    return@launch
                }
                val restored = analysis.copy(customerName = order.customerName, sourceText = order.rawText)
                val meta = ExcelMeta()
                val bytes = withContext(Dispatchers.IO) { exporter.exportToBytes(restored, meta) }
                val fileName = ExcelExporter.fileName(restored, meta)
                val file = withContext(Dispatchers.IO) { files.write(fileName, bytes) }
                orders.recordExport(order.id, file, restored.totalQty)
                message.value = "Excel dibuat ulang: $fileName"
            } catch (error: Exception) {
                message.value = "Gagal membuat Excel: ${error.message}"
            }
        }
    }

    fun consumeMessage() {
        message.value = null
    }
}

/** Keeps the search field responsive while a new query flows through Room. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private fun <T> Flow<String>.flatMapLatestSafe(transform: (String) -> Flow<T>): Flow<T> =
    flatMapLatest(transform)

// ---------------------------------------------------------------------------- settings

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val testing: Boolean = false,
    val testResult: String? = null,
    val saved: Boolean = false,
    val catalogModels: Int = 0,
    val catalogColors: Int = 0,
)

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val aiClient: AiApiClient,
    catalog: CatalogRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.settings.collect { value ->
                _state.value = _state.value.copy(settings = value)
            }
        }
        viewModelScope.launch {
            catalog.models.collect { models ->
                _state.value = _state.value.copy(catalogModels = models.size)
            }
        }
        viewModelScope.launch {
            catalog.colors.collect { colors ->
                _state.value = _state.value.copy(catalogColors = colors.size)
            }
        }
    }

    fun updateBackendUrl(url: String) {
        viewModelScope.launch { settings.setBackendUrl(url) }
    }

    fun updateToken(token: String) {
        viewModelScope.launch { settings.setAppToken(token) }
    }

    fun updateUseAi(enabled: Boolean) {
        viewModelScope.launch { settings.setUseAi(enabled) }
    }

    fun updateTheme(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    fun updateAutoCatalog(enabled: Boolean) {
        viewModelScope.launch { settings.setAutoSaveCatalog(enabled) }
    }

    fun updateMode(mode: AiMode) {
        viewModelScope.launch { settings.setAiMode(mode) }
    }

    /** Saves every AI connection field for the chosen mode; optionally runs a live check. */
    fun saveConnection(
        mode: AiMode,
        backendUrl: String,
        appToken: String,
        geminiKey: String,
        geminiModel: String,
        thenTest: Boolean = false,
    ) {
        viewModelScope.launch {
            settings.setAiMode(mode)
            settings.setBackendUrl(backendUrl)
            settings.setAppToken(appToken)
            settings.setGeminiKey(geminiKey)
            settings.setGeminiModel(geminiModel)
            if (thenTest) testConnection()
        }
    }

    fun testConnection() {
        if (_state.value.testing) return
        _state.value = _state.value.copy(testing = true, testResult = null)
        viewModelScope.launch {
            val config = settings.settings.first().aiConfig
            val result = aiClient.health(config)
            _state.value = _state.value.copy(
                testing = false,
                testResult = when (result) {
                    is AiHealthResult.Success ->
                        "Terhubung. Provider: ${result.response.provider.ifBlank { "?" }} · Model: ${result.response.model.ifBlank { "?" }}"
                    is AiHealthResult.Failure -> "Gagal: ${result.message}"
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------- catalog

data class CatalogUiState(
    val models: List<com.orderlist.ai.data.local.CatalogModelEntity> = emptyList(),
    val colors: List<com.orderlist.ai.data.local.CatalogColorEntity> = emptyList(),
    val query: String = "",
) {
    val filteredModels: List<com.orderlist.ai.data.local.CatalogModelEntity>
        get() = if (query.isBlank()) models else models.filter { it.name.contains(query, ignoreCase = true) }

    val filteredColors: List<com.orderlist.ai.data.local.CatalogColorEntity>
        get() = if (query.isBlank()) colors else colors.filter { it.name.contains(query, ignoreCase = true) }
}

class CatalogViewModel(private val catalog: CatalogRepository) : ViewModel() {

    private val query = MutableStateFlow("")

    val state: StateFlow<CatalogUiState> = combine(catalog.models, catalog.colors, query) { models, colors, q ->
        CatalogUiState(models = models, colors = colors, query = q)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CatalogUiState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun addModel(name: String) {
        viewModelScope.launch { catalog.addModel(name) }
    }

    fun addColor(name: String) {
        viewModelScope.launch { catalog.addColor(name) }
    }

    fun deleteModel(id: Long) {
        viewModelScope.launch { catalog.deleteModel(id) }
    }

    fun deleteColor(id: Long) {
        viewModelScope.launch { catalog.deleteColor(id) }
    }

    fun clearAll() {
        viewModelScope.launch { catalog.clearAll() }
    }
}

/** Re-indexes ids after manual edits so lists keep stable, unique keys. */
fun OrderAnalysis.reindexIds(): OrderAnalysis = copy(
    models = models.mapIndexed { mi, model ->
        model.copy(
            id = "m$mi",
            colors = model.colors.mapIndexed { ci, color ->
                color.copy(
                    id = "m${mi}c$ci",
                    items = color.items.mapIndexed { ii, item -> item.copy(id = "m${mi}c${ci}i$ii") },
                )
            },
        )
    },
)
