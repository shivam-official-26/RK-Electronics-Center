package com.example.data.repository

import com.example.data.local.SyncMetadata
import com.example.data.local.SyncState
import com.example.data.local.dao.ProductDao
import com.example.data.local.dao.QuickSaleDao
import com.example.data.local.dao.ShopSettingsDao
import com.example.data.local.entity.QuickSaleAuditLogEntity
import com.example.data.local.entity.QuickSaleEntity
import com.example.data.local.entity.QuickSaleItemEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.newRecordId
import com.example.data.model.CatalogField
import com.example.data.model.CatalogResult
import com.example.data.model.QuickSaleAuditRecord
import com.example.data.model.QuickSaleDraft
import com.example.data.model.QuickSaleItemRecord
import com.example.data.model.QuickSaleRecord
import com.example.data.model.QuickSaleStatus
import com.example.data.model.StockMovementRecord
import com.example.data.model.StockMovementType
import com.example.data.model.StockTrackingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

interface InventoryRepository {
  val allMovements: Flow<List<StockMovementRecord>>
  val allQuickSales: Flow<List<QuickSaleRecord>>
  val allAuditLogs: Flow<List<QuickSaleAuditRecord>>

  fun observeMovementsForProduct(productId: String): Flow<List<StockMovementRecord>>

  suspend fun recordStockAddition(
    productId: String,
    quantity: Int,
    note: String = "",
  ): CatalogResult<Int>

  suspend fun recordStockDeduction(
    productId: String,
    quantity: Int,
    note: String = "",
  ): CatalogResult<Int>

  suspend fun recordPhysicalCount(
    productId: String,
    countedQuantity: Int,
    note: String = "",
  ): CatalogResult<Int>

  suspend fun updateReorderLevel(productId: String, reorderLevel: Int): CatalogResult<Unit>

  suspend fun switchToTrackedMode(
    productId: String,
    initialStock: Int,
    reorderLevel: Int,
    note: String = "",
  ): CatalogResult<Int>

  suspend fun recordQuickSale(draft: QuickSaleDraft): CatalogResult<QuickSaleRecord>

  suspend fun undoQuickSale(quickSaleId: String, reason: String = ""): CatalogResult<Unit>

  suspend fun correctQuickSale(
    originalQuickSaleId: String,
    newDraft: QuickSaleDraft,
    reason: String = "",
  ): CatalogResult<QuickSaleRecord>
}

class OfflineFirstInventoryRepository(
  private val productDao: ProductDao,
  private val quickSaleDao: QuickSaleDao,
  private val settingsDao: ShopSettingsDao,
) : InventoryRepository {

  override val allMovements: Flow<List<StockMovementRecord>> =
    combine(
      productDao.observeAllStockMovements(),
      productDao.observeAllProducts(),
    ) { movements, products ->
      val productMap = products.associateBy { it.id }
      movements.map { m ->
        val p = productMap[m.productId]
        StockMovementRecord(
          id = m.id,
          productId = m.productId,
          productName = p?.name ?: "Product",
          productUnit = p?.unit ?: "PCS",
          type = StockMovementType.fromStorageValue(m.movementType),
          quantityDelta = m.quantityDelta,
          previousQuantity = m.previousQuantity,
          countedQuantity = m.countedQuantity,
          referenceId = m.referenceId,
          note = m.note,
          recordedAt = m.recordedAt,
          syncState = m.sync.syncState,
        )
      }
    }

  override fun observeMovementsForProduct(productId: String): Flow<List<StockMovementRecord>> =
    combine(
      productDao.observeStockMovementsForProduct(productId),
      productDao.observeProductById(productId),
    ) { movements, product ->
      val name = product?.name ?: "Product"
      val unit = product?.unit ?: "PCS"
      movements.map { m ->
        StockMovementRecord(
          id = m.id,
          productId = m.productId,
          productName = name,
          productUnit = unit,
          type = StockMovementType.fromStorageValue(m.movementType),
          quantityDelta = m.quantityDelta,
          previousQuantity = m.previousQuantity,
          countedQuantity = m.countedQuantity,
          referenceId = m.referenceId,
          note = m.note,
          recordedAt = m.recordedAt,
          syncState = m.sync.syncState,
        )
      }
    }

  override val allQuickSales: Flow<List<QuickSaleRecord>> =
    combine(
      quickSaleDao.observeAllQuickSales(),
      quickSaleDao.observeAllQuickSaleItems(),
    ) { sales, allItems ->
      val itemsBySale = allItems.groupBy { it.quickSaleId }
      sales.map { s ->
        val lineItems =
          itemsBySale[s.id].orEmpty().map { item ->
            QuickSaleItemRecord(
              id = item.id,
              productId = item.productId,
              productName = item.productNameSnapshot,
              productUnit = item.productUnitSnapshot,
              wasTracked = item.wasTracked,
              quantity = item.quantity,
              unitPricePaise = item.unitPricePaise,
              lineTotalPaise = item.lineTotalPaise,
              note = item.note,
            )
          }
        s.toDomain(lineItems)
      }
    }

  override val allAuditLogs: Flow<List<QuickSaleAuditRecord>> =
    quickSaleDao.observeAllAuditLogs().map { logs ->
      logs.map {
        QuickSaleAuditRecord(
          id = it.id,
          quickSaleId = it.quickSaleId,
          action = it.action,
          summary = it.summary,
          reason = it.reason,
          recordedAt = it.recordedAt,
        )
      }
    }

  override suspend fun recordStockAddition(
    productId: String,
    quantity: Int,
    note: String,
  ): CatalogResult<Int> {
    if (quantity <= 0) {
      return CatalogResult.ValidationError(
        CatalogField.STOCK_QUANTITY,
        "Quantity to add must be greater than 0.",
      )
    }
    val product =
      productDao.getProductById(productId)
        ?: return CatalogResult.ValidationError(CatalogField.GENERAL, "Product not found.")
    if (StockTrackingMode.fromStorageValue(product.stockTrackingMode) != StockTrackingMode.TRACKED) {
      return CatalogResult.ValidationError(
        CatalogField.GENERAL,
        "Cannot record stock movements for a NOT TRACKED product.",
      )
    }

    val now = System.currentTimeMillis()
    val previousQty = productDao.getCalculatedStockForProduct(productId)
    val deviceId = currentDeviceId()

    productDao.insertStockMovement(
      StockMovementEntity(
        id = newRecordId(),
        productId = productId,
        movementType = StockMovementType.ADDITION.storageValue,
        quantityDelta = quantity,
        previousQuantity = previousQty,
        countedQuantity = previousQty + quantity,
        note = note.trim().ifEmpty { "Manual stock addition" },
        recordedAt = now,
        sync = syncPending(now, deviceId),
      )
    )
    return CatalogResult.Success(previousQty + quantity)
  }

  override suspend fun recordStockDeduction(
    productId: String,
    quantity: Int,
    note: String,
  ): CatalogResult<Int> {
    if (quantity <= 0) {
      return CatalogResult.ValidationError(
        CatalogField.STOCK_QUANTITY,
        "Quantity to deduct must be greater than 0.",
      )
    }
    val product =
      productDao.getProductById(productId)
        ?: return CatalogResult.ValidationError(CatalogField.GENERAL, "Product not found.")
    if (StockTrackingMode.fromStorageValue(product.stockTrackingMode) != StockTrackingMode.TRACKED) {
      return CatalogResult.ValidationError(
        CatalogField.GENERAL,
        "Cannot deduct stock for a NOT TRACKED product.",
      )
    }

    val now = System.currentTimeMillis()
    val previousQty = productDao.getCalculatedStockForProduct(productId)
    val deviceId = currentDeviceId()

    productDao.insertStockMovement(
      StockMovementEntity(
        id = newRecordId(),
        productId = productId,
        movementType = StockMovementType.DEDUCTION.storageValue,
        quantityDelta = -quantity,
        previousQuantity = previousQty,
        countedQuantity = previousQty - quantity,
        note = note.trim().ifEmpty { "Manual stock deduction" },
        recordedAt = now,
        sync = syncPending(now, deviceId),
      )
    )
    return CatalogResult.Success(previousQty - quantity)
  }

  override suspend fun recordPhysicalCount(
    productId: String,
    countedQuantity: Int,
    note: String,
  ): CatalogResult<Int> {
    if (countedQuantity < 0) {
      return CatalogResult.ValidationError(
        CatalogField.STOCK_QUANTITY,
        "Physical count cannot be negative.",
      )
    }
    val product =
      productDao.getProductById(productId)
        ?: return CatalogResult.ValidationError(CatalogField.GENERAL, "Product not found.")
    if (StockTrackingMode.fromStorageValue(product.stockTrackingMode) != StockTrackingMode.TRACKED) {
      return CatalogResult.ValidationError(
        CatalogField.GENERAL,
        "Cannot record physical counts for a NOT TRACKED product.",
      )
    }

    val now = System.currentTimeMillis()
    val previousQty = productDao.getCalculatedStockForProduct(productId)
    val delta = countedQuantity - previousQty
    val deviceId = currentDeviceId()

    productDao.insertStockMovement(
      StockMovementEntity(
        id = newRecordId(),
        productId = productId,
        movementType = StockMovementType.PHYSICAL_COUNT.storageValue,
        quantityDelta = delta,
        previousQuantity = previousQty,
        countedQuantity = countedQuantity,
        note =
          note.trim().ifEmpty {
            "Physical count: $previousQty -> $countedQuantity"
          },
        recordedAt = now,
        sync = syncPending(now, deviceId),
      )
    )
    return CatalogResult.Success(countedQuantity)
  }

  override suspend fun updateReorderLevel(
    productId: String,
    reorderLevel: Int,
  ): CatalogResult<Unit> {
    if (reorderLevel < 0) {
      return CatalogResult.ValidationError(
        CatalogField.REORDER_LEVEL,
        "Reorder level cannot be negative.",
      )
    }
    val product =
      productDao.getProductById(productId)
        ?: return CatalogResult.ValidationError(CatalogField.GENERAL, "Product not found.")
    val now = System.currentTimeMillis()
    productDao.upsertProduct(
      product.copy(
        reorderLevel = reorderLevel,
        sync =
          product.sync.copy(
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD,
            lastModifiedDeviceId = currentDeviceId(),
          ),
      )
    )
    return CatalogResult.Success(Unit)
  }

  override suspend fun switchToTrackedMode(
    productId: String,
    initialStock: Int,
    reorderLevel: Int,
    note: String,
  ): CatalogResult<Int> {
    if (initialStock < 0) {
      return CatalogResult.ValidationError(
        CatalogField.STOCK_QUANTITY,
        "Starting stock cannot be negative.",
      )
    }
    if (reorderLevel < 0) {
      return CatalogResult.ValidationError(
        CatalogField.REORDER_LEVEL,
        "Reorder level cannot be negative.",
      )
    }
    val product =
      productDao.getProductById(productId)
        ?: return CatalogResult.ValidationError(CatalogField.GENERAL, "Product not found.")

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()

    productDao.upsertProduct(
      product.copy(
        stockTrackingMode = StockTrackingMode.TRACKED.storageValue,
        openingStock = initialStock,
        reorderLevel = reorderLevel,
        sync =
          product.sync.copy(
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD,
            lastModifiedDeviceId = deviceId,
          ),
      )
    )

    val existingSum = productDao.getCalculatedStockForProduct(productId)
    val delta = initialStock - existingSum
    if (delta != 0 || productDao.getStockMovementsForProduct(productId).isEmpty()) {
      productDao.insertStockMovement(
        StockMovementEntity(
          id = newRecordId(),
          productId = productId,
          movementType = StockMovementType.OPENING_STOCK.storageValue,
          quantityDelta = delta,
          previousQuantity = existingSum,
          countedQuantity = initialStock,
          note = note.trim().ifEmpty { "Started tracking stock" },
          recordedAt = now,
          sync = syncPending(now, deviceId),
        )
      )
    }

    return CatalogResult.Success(productDao.getCalculatedStockForProduct(productId))
  }

  override suspend fun recordQuickSale(draft: QuickSaleDraft): CatalogResult<QuickSaleRecord> {
    return createQuickSaleInternal(draft = draft, replacesTransactionId = null, reason = "")
  }

  override suspend fun undoQuickSale(quickSaleId: String, reason: String): CatalogResult<Unit> {
    val sale =
      quickSaleDao.getQuickSaleById(quickSaleId)
        ?: return CatalogResult.ValidationError(CatalogField.GENERAL, "Transaction not found.")
    if (sale.status != QuickSaleStatus.COMPLETED.storageValue) {
      return CatalogResult.ValidationError(
        CatalogField.GENERAL,
        "Only completed transactions can be undone.",
      )
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val trimmedReason = reason.trim().ifEmpty { "Undone by administrator" }

    reverseTrackedItems(sale = sale, now = now, deviceId = deviceId, reason = trimmedReason)

    quickSaleDao.updateQuickSale(
      sale.copy(
        status = QuickSaleStatus.UNDONE.storageValue,
        auditNote = trimmedReason,
        undoneAt = now,
        sync =
          sale.sync.copy(
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD,
            lastModifiedDeviceId = deviceId,
          ),
      )
    )

    quickSaleDao.insertAuditLog(
      QuickSaleAuditLogEntity(
        id = newRecordId(),
        quickSaleId = sale.id,
        action = "UNDONE",
        summary = "Undid ${sale.transactionCode} (${sale.itemCount} item(s), qty ${sale.totalQuantity})",
        reason = trimmedReason,
        recordedAt = now,
        sync = syncPending(now, deviceId),
      )
    )

    return CatalogResult.Success(Unit)
  }

  override suspend fun correctQuickSale(
    originalQuickSaleId: String,
    newDraft: QuickSaleDraft,
    reason: String,
  ): CatalogResult<QuickSaleRecord> {
    val original =
      quickSaleDao.getQuickSaleById(originalQuickSaleId)
        ?: return CatalogResult.ValidationError(
          CatalogField.GENERAL,
          "Original transaction not found.",
        )
    if (original.status != QuickSaleStatus.COMPLETED.storageValue) {
      return CatalogResult.ValidationError(
        CatalogField.GENERAL,
        "Only completed transactions can be corrected.",
      )
    }
    if (newDraft.items.isEmpty()) {
      return CatalogResult.ValidationError(
        CatalogField.QUICK_SALE,
        "Add at least one product to save the correction.",
      )
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val trimmedReason = reason.trim().ifEmpty { "Corrected by administrator" }

    // Create new corrected transaction first (validating items before reversing original)
    val createResult =
      createQuickSaleInternal(
        draft = newDraft,
        replacesTransactionId = original.id,
        reason = trimmedReason,
      )
    if (createResult is CatalogResult.ValidationError) return createResult

    val newSale = (createResult as CatalogResult.Success).data

    reverseTrackedItems(
      sale = original,
      now = now,
      deviceId = deviceId,
      reason = "Correction -> ${newSale.transactionCode}: $trimmedReason",
    )

    quickSaleDao.updateQuickSale(
      original.copy(
        status = QuickSaleStatus.CORRECTED.storageValue,
        auditNote = trimmedReason,
        replacedByTransactionId = newSale.id,
        undoneAt = now,
        sync =
          original.sync.copy(
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD,
            lastModifiedDeviceId = deviceId,
          ),
      )
    )

    quickSaleDao.insertAuditLog(
      QuickSaleAuditLogEntity(
        id = newRecordId(),
        quickSaleId = original.id,
        action = "CORRECTED",
        summary = "Superseded ${original.transactionCode} with ${newSale.transactionCode}",
        reason = trimmedReason,
        recordedAt = now,
        sync = syncPending(now, deviceId),
      )
    )

    return CatalogResult.Success(newSale)
  }

  private suspend fun createQuickSaleInternal(
    draft: QuickSaleDraft,
    replacesTransactionId: String?,
    reason: String,
  ): CatalogResult<QuickSaleRecord> {
    if (draft.items.isEmpty()) {
      return CatalogResult.ValidationError(
        CatalogField.QUICK_SALE,
        "Select at least one product before recording Quick Stock Out.",
      )
    }

    val resolvedPairs = mutableListOf<Pair<com.example.data.local.entity.ProductEntity, com.example.data.model.QuickSaleItemDraft>>()
    for (line in draft.items) {
      if (line.quantity <= 0) {
        return CatalogResult.ValidationError(
          CatalogField.STOCK_QUANTITY,
          "Quantity must be at least 1 for every selected product.",
        )
      }
      if (line.unitPricePaise != null && line.unitPricePaise < 0L) {
        return CatalogResult.ValidationError(
          CatalogField.RETAIL_PRICE,
          "Selling price cannot be negative.",
        )
      }
      val product =
        productDao.getProductById(line.productId)
          ?: return CatalogResult.ValidationError(
            CatalogField.GENERAL,
            "One of the selected products could not be found.",
          )
      resolvedPairs.add(product to line)
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val saleId = newRecordId()
    val code = generateTransactionCode(saleId, now)

    var totalPaise = 0L
    var hasAnyPrice = false
    var totalQty = 0
    val itemEntities = mutableListOf<QuickSaleItemEntity>()
    val itemRecords = mutableListOf<QuickSaleItemRecord>()

    for ((product, line) in resolvedPairs) {
      val wasTracked =
        StockTrackingMode.fromStorageValue(product.stockTrackingMode) == StockTrackingMode.TRACKED
      val lineTotal = line.unitPricePaise?.let { it * line.quantity }
      if (lineTotal != null) {
        hasAnyPrice = true
        totalPaise += lineTotal
      }
      totalQty += line.quantity

      val itemId = newRecordId()
      itemEntities.add(
        QuickSaleItemEntity(
          id = itemId,
          quickSaleId = saleId,
          productId = product.id,
          productNameSnapshot = product.name,
          productUnitSnapshot = product.unit,
          wasTracked = wasTracked,
          quantity = line.quantity,
          unitPricePaise = line.unitPricePaise,
          lineTotalPaise = lineTotal,
          note = line.note.trim(),
          sync = syncPending(now, deviceId),
        )
      )
      itemRecords.add(
        QuickSaleItemRecord(
          id = itemId,
          productId = product.id,
          productName = product.name,
          productUnit = product.unit,
          wasTracked = wasTracked,
          quantity = line.quantity,
          unitPricePaise = line.unitPricePaise,
          lineTotalPaise = lineTotal,
          note = line.note.trim(),
        )
      )
    }

    val saleEntity =
      QuickSaleEntity(
        id = saleId,
        transactionCode = code,
        status = QuickSaleStatus.COMPLETED.storageValue,
        totalAmountPaise = totalPaise,
        hasPricedItems = hasAnyPrice,
        itemCount = itemEntities.size,
        totalQuantity = totalQty,
        notes = draft.notes.trim(),
        recordedAt = now,
        auditNote = reason,
        replacesTransactionId = replacesTransactionId,
        sync = syncPending(now, deviceId),
      )

    quickSaleDao.insertQuickSale(saleEntity)
    quickSaleDao.insertQuickSaleItems(itemEntities)

    // CRITICAL INVARIANT: Deduct stock movements ONLY for TRACKED products.
    for ((product, line) in resolvedPairs) {
      val isTracked =
        StockTrackingMode.fromStorageValue(product.stockTrackingMode) == StockTrackingMode.TRACKED
      if (isTracked) {
        val previousQty = productDao.getCalculatedStockForProduct(product.id)
        productDao.insertStockMovement(
          StockMovementEntity(
            id = newRecordId(),
            productId = product.id,
            movementType = StockMovementType.QUICK_SALE_OUT.storageValue,
            quantityDelta = -line.quantity,
            previousQuantity = previousQty,
            countedQuantity = previousQty - line.quantity,
            referenceId = code,
            note =
              line.note.trim().ifEmpty {
                draft.notes.trim().ifEmpty { "Quick Stock Out ($code)" }
              },
            recordedAt = now,
            sync = syncPending(now, deviceId),
          )
        )
      }
    }

    quickSaleDao.insertAuditLog(
      QuickSaleAuditLogEntity(
        id = newRecordId(),
        quickSaleId = saleId,
        action = if (replacesTransactionId == null) "CREATED" else "CORRECTION_CREATED",
        summary = "Recorded $code (${itemEntities.size} item(s), qty $totalQty)",
        reason = reason,
        recordedAt = now,
        sync = syncPending(now, deviceId),
      )
    )

    return CatalogResult.Success(saleEntity.toDomain(itemRecords))
  }

  private suspend fun reverseTrackedItems(
    sale: QuickSaleEntity,
    now: Long,
    deviceId: String,
    reason: String,
  ) {
    val items = quickSaleDao.getItemsForQuickSale(sale.id)
    for (item in items) {
      if (item.wasTracked) {
        val previousQty = productDao.getCalculatedStockForProduct(item.productId)
        productDao.insertStockMovement(
          StockMovementEntity(
            id = newRecordId(),
            productId = item.productId,
            movementType = StockMovementType.REVERSAL.storageValue,
            quantityDelta = item.quantity,
            previousQuantity = previousQty,
            countedQuantity = previousQty + item.quantity,
            referenceId = sale.transactionCode,
            note = "Reversed ${sale.transactionCode}: $reason",
            recordedAt = now,
            sync = syncPending(now, deviceId),
          )
        )
      }
    }
  }

  private fun generateTransactionCode(uuid: String, epochMs: Long): String {
    val dayPart = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(epochMs))
    val suffix = uuid.replace("-", "").take(4).uppercase(Locale.US)
    return "QSO-$dayPart-$suffix"
  }

  private fun syncPending(now: Long, deviceId: String): SyncMetadata =
    SyncMetadata(
      createdAt = now,
      updatedAt = now,
      isDeleted = false,
      syncState = SyncState.PENDING_UPLOAD,
      lastModifiedDeviceId = deviceId,
    )

  private suspend fun currentDeviceId(): String =
    settingsDao.getSettingsOnce()?.deviceId?.ifBlank { "rk-local" } ?: "rk-local"

  private fun QuickSaleEntity.toDomain(items: List<QuickSaleItemRecord>): QuickSaleRecord =
    QuickSaleRecord(
      id = id,
      transactionCode = transactionCode,
      status = QuickSaleStatus.fromStorageValue(status),
      totalAmountPaise = totalAmountPaise,
      hasPricedItems = hasPricedItems,
      itemCount = itemCount,
      totalQuantity = totalQuantity,
      notes = notes,
      recordedAt = recordedAt,
      auditNote = auditNote,
      replacesTransactionId = replacesTransactionId,
      replacedByTransactionId = replacedByTransactionId,
      undoneAt = undoneAt,
      items = items,
      syncState = sync.syncState,
    )
}
