package com.orderlist.ai

import android.content.Context
import com.orderlist.ai.data.local.OrderListDatabase
import com.orderlist.ai.data.remote.AiApiClient
import com.orderlist.ai.data.repo.CatalogRepository
import com.orderlist.ai.data.repo.ExcelFileStore
import com.orderlist.ai.data.repo.OrderRepository
import com.orderlist.ai.data.repo.SettingsRepository
import com.orderlist.ai.domain.analysis.OrderAnalysisPipeline
import com.orderlist.ai.excel.ExcelExporter
import com.orderlist.ai.ui.viewmodel.AnalysisDraftStore
import kotlinx.serialization.json.Json

/** Hand rolled dependency container - small app, no DI framework needed. */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        explicitNulls = false
        prettyPrint = false
    }

    private val database: OrderListDatabase by lazy { OrderListDatabase.create(appContext) }

    val settings: SettingsRepository by lazy { SettingsRepository(appContext) }
    val catalog: CatalogRepository by lazy { CatalogRepository(database.catalogDao()) }
    val orders: OrderRepository by lazy {
        OrderRepository(database.orderDao(), database.exportDao(), json)
    }
    val files: ExcelFileStore by lazy { ExcelFileStore(appContext) }
    val exporter: ExcelExporter by lazy { ExcelExporter() }
    val aiClient: AiApiClient by lazy { AiApiClient() }
    val pipeline: OrderAnalysisPipeline by lazy { OrderAnalysisPipeline(aiClient) }

    /** Keeps the pasted text while the user moves to the analysing screen. */
    val draftStore: AnalysisDraftStore = AnalysisDraftStore()
}
