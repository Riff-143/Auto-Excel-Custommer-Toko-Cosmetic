package com.orderlist.ai.data.repo

import com.orderlist.ai.data.local.ExportDao
import com.orderlist.ai.data.local.ExportEntity
import com.orderlist.ai.data.local.OrderDao
import com.orderlist.ai.data.local.OrderEntity
import com.orderlist.ai.data.local.OrderStats
import com.orderlist.ai.domain.model.OrderAnalysis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.json.Json
import java.io.File

/** Everything that touches saved orders, their JSON analysis and generated Excel files. */
class OrderRepository(
    private val orderDao: OrderDao,
    private val exportDao: ExportDao,
    private val json: Json,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    val orders: Flow<List<OrderEntity>> = orderDao.observeAll()
    val exports: Flow<List<ExportEntity>> = exportDao.observeAll()
    val recent: Flow<List<OrderEntity>> = orderDao.observeRecent(4)

    val stats: Flow<OrderStats> = combine(
        orderDao.observeCount(),
        orderDao.observeTotalQty(),
        orderDao.observeTotalModels(),
        orderDao.observeLast(),
    ) { count, qty, models, last ->
        OrderStats(
            totalOrders = count,
            totalQty = qty,
            totalModels = models,
            lastOrderAt = last?.createdAt,
            lastCustomer = last?.customerName.orEmpty(),
            lastOrderQty = last?.totalQty ?: 0,
        )
    }

    fun search(query: String): Flow<List<OrderEntity>> =
        if (query.isBlank()) orders else orderDao.search(query.trim())

    fun observeOrder(id: Long): Flow<OrderEntity?> = orderDao.observeById(id)

    fun exportsFor(orderId: Long): Flow<List<ExportEntity>> = exportDao.observeForOrder(orderId)

    suspend fun saveNew(analysis: OrderAnalysis): Long {
        val now = clock()
        val entity = OrderEntity(
            customerName = analysis.customerName,
            rawText = analysis.sourceText,
            analysisJson = encode(analysis),
            totalQty = analysis.totalQty,
            totalModels = analysis.models.size,
            totalColors = analysis.totalColors,
            totalSizes = analysis.totalSizes,
            needsReview = analysis.needsReviewCount,
            engine = analysis.engineName,
            createdAt = now,
            updatedAt = now,
        )
        return orderDao.insert(entity)
    }

    suspend fun updateAnalysis(id: Long, analysis: OrderAnalysis) {
        orderDao.updateAnalysis(
            id = id,
            json = encode(analysis),
            customerName = analysis.customerName,
            totalQty = analysis.totalQty,
            totalModels = analysis.models.size,
            totalColors = analysis.totalColors,
            totalSizes = analysis.totalSizes,
            needsReview = analysis.needsReviewCount,
            engine = analysis.engineName,
            updatedAt = clock(),
        )
    }

    suspend fun loadAnalysis(id: Long): OrderAnalysis? {
        val entity = orderDao.findById(id) ?: return null
        return decode(entity.analysisJson)?.copy(
            customerName = entity.customerName,
            sourceText = entity.rawText,
        )
    }

    suspend fun loadEntity(id: Long): OrderEntity? = orderDao.findById(id)

    suspend fun delete(id: Long) {
        orderDao.delete(id)
    }

    suspend fun recordExport(orderId: Long, file: File, totalQty: Int): ExportEntity {
        val entity = ExportEntity(
            orderId = orderId,
            fileName = file.name,
            filePath = file.absolutePath,
            sizeBytes = file.length(),
            totalQty = totalQty,
            createdAt = clock(),
        )
        val id = exportDao.insert(entity)
        return entity.copy(id = id)
    }

    suspend fun deleteExport(id: Long) = exportDao.delete(id)

    fun encode(analysis: OrderAnalysis): String = json.encodeToString(OrderAnalysis.serializer(), analysis)

    fun decode(raw: String): OrderAnalysis? = try {
        json.decodeFromString(OrderAnalysis.serializer(), raw)
    } catch (error: Exception) {
        null
    }
}
