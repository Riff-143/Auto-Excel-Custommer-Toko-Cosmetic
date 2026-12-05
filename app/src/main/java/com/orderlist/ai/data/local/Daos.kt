package com.orderlist.ai.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface OrderDao {

    @Insert
    suspend fun insert(order: OrderEntity): Long

    @Update
    suspend fun update(order: OrderEntity)

    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun findById(id: Long): OrderEntity?

    @Query("SELECT * FROM orders WHERE id = :id")
    fun observeById(id: Long): Flow<OrderEntity?>

    @Query("SELECT * FROM orders ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders WHERE customerName LIKE '%' || :query || '%' ORDER BY createdAt DESC")
    fun search(query: String): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<OrderEntity>>

    @Query("UPDATE orders SET analysisJson = :json, customerName = :customerName, totalQty = :totalQty, totalModels = :totalModels, totalColors = :totalColors, totalSizes = :totalSizes, needsReview = :needsReview, engine = :engine, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateAnalysis(
        id: Long,
        json: String,
        customerName: String,
        totalQty: Int,
        totalModels: Int,
        totalColors: Int,
        totalSizes: Int,
        needsReview: Int,
        engine: String,
        updatedAt: Long,
    )

    @Query("DELETE FROM orders WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM orders")
    fun observeCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(totalQty), 0) FROM orders")
    fun observeTotalQty(): Flow<Int>

    @Query("SELECT COALESCE(SUM(totalModels), 0) FROM orders")
    fun observeTotalModels(): Flow<Int>

    @Query("SELECT * FROM orders ORDER BY createdAt DESC LIMIT 1")
    fun observeLast(): Flow<OrderEntity?>

    @Transaction
    @Query("DELETE FROM orders")
    suspend fun clearAll()

    @Upsert
    suspend fun upsert(order: OrderEntity): Long
}

@Dao
interface ExportDao {

    @Insert
    suspend fun insert(export: ExportEntity): Long

    @Query("SELECT * FROM exports ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ExportEntity>>

    @Query("SELECT * FROM exports WHERE orderId = :orderId ORDER BY createdAt DESC")
    fun observeForOrder(orderId: Long): Flow<List<ExportEntity>>

    @Query("SELECT * FROM exports WHERE orderId = :orderId ORDER BY createdAt DESC LIMIT 1")
    suspend fun latestForOrder(orderId: Long): ExportEntity?

    @Query("DELETE FROM exports WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM exports WHERE orderId = :orderId")
    suspend fun deleteForOrder(orderId: Long)
}

@Dao
interface CatalogDao {

    @Query("SELECT * FROM catalog_models ORDER BY usageCount DESC, name ASC")
    fun observeModels(): Flow<List<CatalogModelEntity>>

    @Query("SELECT * FROM catalog_colors ORDER BY usageCount DESC, name ASC")
    fun observeColors(): Flow<List<CatalogColorEntity>>

    @Query("SELECT * FROM catalog_models")
    suspend fun modelsOnce(): List<CatalogModelEntity>

    @Query("SELECT * FROM catalog_colors")
    suspend fun colorsOnce(): List<CatalogColorEntity>

    @Query("SELECT name FROM catalog_models")
    suspend fun modelNames(): List<String>

    @Query("SELECT name FROM catalog_colors")
    suspend fun colorNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertModel(model: CatalogModelEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertColor(color: CatalogColorEntity): Long

    @Query("UPDATE catalog_models SET usageCount = usageCount + 1, lastUsedAt = :at, name = :name WHERE nameKey = :key")
    suspend fun touchModel(key: String, name: String, at: Long)

    @Query("UPDATE catalog_colors SET usageCount = usageCount + 1, lastUsedAt = :at, name = :name WHERE nameKey = :key")
    suspend fun touchColor(key: String, name: String, at: Long)

    @Query("DELETE FROM catalog_models WHERE id = :id")
    suspend fun deleteModel(id: Long)

    @Query("DELETE FROM catalog_colors WHERE id = :id")
    suspend fun deleteColor(id: Long)

    @Query("DELETE FROM catalog_models")
    suspend fun clearModels()

    @Query("DELETE FROM catalog_colors")
    suspend fun clearColors()
}
