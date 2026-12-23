package com.example.data.repository

import com.example.data.local.SyncMetadata
import com.example.data.local.SyncState
import com.example.data.local.dao.CategoryDao
import com.example.data.local.dao.ProductDao
import com.example.data.local.dao.ShopSettingsDao
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ProductEntity
import com.example.data.local.entity.PurchasePriceHistoryEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.newRecordId
import com.example.data.model.CatalogField
import com.example.data.model.CatalogResult
import com.example.data.model.Category
import com.example.data.model.Product
import com.example.data.model.ProductDraft
import com.example.data.model.PurchasePriceRecord
import com.example.data.model.StockMovementType
import com.example.data.model.StockTrackingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

interface CatalogRepository {
  val allCategories: Flow<List<Category>>
  val activeCategories: Flow<List<Category>>
  val allProducts: Flow<List<Product>>

  fun observeProductById(productId: String): Flow<Product?>

  fun observePriceHistory(productId: String): Flow<List<PurchasePriceRecord>>

  suspend fun getProductOnce(productId: String): Product?

  suspend fun createCategory(name: String, description: String = ""): CatalogResult<Category>

  suspend fun updateCategory(
    id: String,
    name: String,
    description: String = "",
  ): CatalogResult<Category>

  suspend fun setCategoryArchived(id: String, archived: Boolean): CatalogResult<Unit>

  suspend fun saveProduct(draft: ProductDraft): CatalogResult<Product>

  suspend fun setProductArchived(id: String, archived: Boolean): CatalogResult<Unit>
}

class OfflineFirstCatalogRepository(
  private val categoryDao: CategoryDao,
  private val productDao: ProductDao,
  private val settingsDao: ShopSettingsDao,
) : CatalogRepository {

  override val allCategories: Flow<List<Category>> =
    combine(
      categoryDao.observeAllCategories(),
      productDao.observeActiveCountsByCategory(),
    ) { entities, countRows ->
      val countsByCategory = countRows.associate { it.categoryId to it.productCount }
      entities.map { entity -> entity.toDomain(countsByCategory[entity.id] ?: 0) }
    }

  override val activeCategories: Flow<List<Category>> =
    allCategories.map { categories -> categories.filterNot { it.isArchived } }

  override val allProducts: Flow<List<Product>> =
    combine(
      productDao.observeAllProducts(),
      categoryDao.observeAllCategories(),
      productDao.observeCalculatedStockByProduct(),
    ) { products, categories, stockRows ->
      val categoryNames = categories.associate { it.id to it.name }
      val stockByProduct = stockRows.associate { it.productId to it.stockTotal }
      products.map { entity ->
        val mode = StockTrackingMode.fromStorageValue(entity.stockTrackingMode)
        entity.toDomain(
          categoryName = entity.categoryId?.let { categoryNames[it] }.orEmpty(),
          calculatedStock =
            if (mode == StockTrackingMode.TRACKED) stockByProduct[entity.id] ?: 0 else null,
        )
      }
    }

  override fun observeProductById(productId: String): Flow<Product?> =
    combine(
      productDao.observeProductById(productId),
      categoryDao.observeAllCategories(),
      productDao.observeCalculatedStockByProduct(),
    ) { entity, categories, stockRows ->
      entity?.let {
        val catName = it.categoryId?.let { cid -> categories.firstOrNull { c -> c.id == cid }?.name }
        val mode = StockTrackingMode.fromStorageValue(it.stockTrackingMode)
        val stock =
          if (mode == StockTrackingMode.TRACKED) {
            stockRows.firstOrNull { row -> row.productId == it.id }?.stockTotal ?: 0
          } else {
            null
          }
        it.toDomain(categoryName = catName.orEmpty(), calculatedStock = stock)
      }
    }

  override fun observePriceHistory(productId: String): Flow<List<PurchasePriceRecord>> =
    productDao.observePriceHistory(productId).map { list ->
      list.map {
        PurchasePriceRecord(
          id = it.id,
          productId = it.productId,
          pricePaise = it.pricePaise,
          supplierName = it.supplierName,
          note = it.note,
          recordedAt = it.recordedAt,
          syncState = it.sync.syncState,
        )
      }
    }

  override suspend fun getProductOnce(productId: String): Product? {
    val entity = productDao.getProductById(productId) ?: return null
    val catName = entity.categoryId?.let { categoryDao.getCategoryById(it)?.name }.orEmpty()
    val mode = StockTrackingMode.fromStorageValue(entity.stockTrackingMode)
    val stock =
      if (mode == StockTrackingMode.TRACKED) {
        productDao.getCalculatedStockForProduct(entity.id)
      } else {
        null
      }
    return entity.toDomain(categoryName = catName, calculatedStock = stock)
  }

  override suspend fun createCategory(
    name: String,
    description: String,
  ): CatalogResult<Category> {
    val trimmedName = name.trim()
    if (trimmedName.isEmpty()) {
      return CatalogResult.ValidationError(
        field = CatalogField.CATEGORY_NAME,
        message = "Category name is required.",
      )
    }

    val existing = categoryDao.findByName(trimmedName)
    if (existing != null) {
      val msg =
        if (existing.isArchived) {
          "An archived category named \"${existing.name}\" already exists. Restore it instead."
        } else {
          "A category named \"${existing.name}\" already exists."
        }
      return CatalogResult.ValidationError(field = CatalogField.CATEGORY_NAME, message = msg)
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val entity =
      CategoryEntity(
        id = newRecordId(),
        name = trimmedName,
        description = description.trim(),
        isArchived = false,
        archivedAt = null,
        sync =
          SyncMetadata(
            createdAt = now,
            updatedAt = now,
            isDeleted = false,
            syncState = SyncState.PENDING_UPLOAD,
            lastModifiedDeviceId = deviceId,
          ),
      )
    categoryDao.upsertCategory(entity)
    return CatalogResult.Success(entity.toDomain(productCount = 0))
  }

  override suspend fun updateCategory(
    id: String,
    name: String,
    description: String,
  ): CatalogResult<Category> {
    val current =
      categoryDao.getCategoryById(id)
        ?: return CatalogResult.ValidationError(
          field = CatalogField.GENERAL,
          message = "Category not found.",
        )

    val trimmedName = name.trim()
    if (trimmedName.isEmpty()) {
      return CatalogResult.ValidationError(
        field = CatalogField.CATEGORY_NAME,
        message = "Category name is required.",
      )
    }

    val existingWithName = categoryDao.findByName(trimmedName)
    if (existingWithName != null && existingWithName.id != id) {
      return CatalogResult.ValidationError(
        field = CatalogField.CATEGORY_NAME,
        message = "Another category named \"${existingWithName.name}\" already exists.",
      )
    }

    val now = System.currentTimeMillis()
    val updated =
      current.copy(
        name = trimmedName,
        description = description.trim(),
        sync =
          current.sync.copy(
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD,
            lastModifiedDeviceId = currentDeviceId(),
          ),
      )
    categoryDao.updateCategory(updated)
    return CatalogResult.Success(updated.toDomain(productCount = 0))
  }

  override suspend fun setCategoryArchived(id: String, archived: Boolean): CatalogResult<Unit> {
    val current =
      categoryDao.getCategoryById(id)
        ?: return CatalogResult.ValidationError(
          field = CatalogField.GENERAL,
          message = "Category not found.",
        )
    val now = System.currentTimeMillis()
    val updated =
      current.copy(
        isArchived = archived,
        archivedAt = if (archived) now else null,
        sync =
          current.sync.copy(
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD,
            lastModifiedDeviceId = currentDeviceId(),
          ),
      )
    categoryDao.updateCategory(updated)
    return CatalogResult.Success(Unit)
  }

  override suspend fun saveProduct(draft: ProductDraft): CatalogResult<Product> {
    val trimmedName = draft.name.trim()
    if (trimmedName.isEmpty()) {
      return CatalogResult.ValidationError(
        field = CatalogField.PRODUCT_NAME,
        message = "Product name is required.",
      )
    }

    val category = categoryDao.getCategoryById(draft.categoryId)
    if (draft.categoryId.isBlank() || category == null) {
      return CatalogResult.ValidationError(
        field = CatalogField.PRODUCT_CATEGORY,
        message = "Please select a category or create a new one.",
      )
    }

    val trimmedUnit = draft.unit.trim()
    if (trimmedUnit.isEmpty()) {
      return CatalogResult.ValidationError(
        field = CatalogField.UNIT,
        message = "Please choose a unit or enter a custom unit.",
      )
    }

    if (draft.purchasePricePaise < 0L) {
      return CatalogResult.ValidationError(
        field = CatalogField.PURCHASE_PRICE,
        message = "Purchase price cannot be negative.",
      )
    }

    if (draft.wholesalePricePaise < 0L) {
      return CatalogResult.ValidationError(
        field = CatalogField.WHOLESALE_PRICE,
        message = "Wholesale price cannot be negative.",
      )
    }

    if (draft.retailPricePaise < 0L) {
      return CatalogResult.ValidationError(
        field = CatalogField.RETAIL_PRICE,
        message = "Retail price cannot be negative.",
      )
    }

    if (draft.mrpPaise != null) {
      if (draft.mrpPaise < 0L) {
        return CatalogResult.ValidationError(
          field = CatalogField.MRP,
          message = "MRP cannot be negative.",
        )
      }
      if (draft.retailPricePaise > draft.mrpPaise && draft.mrpPaise > 0L) {
        return CatalogResult.ValidationError(
          field = CatalogField.RETAIL_PRICE,
          message = "Retail price cannot exceed MRP.",
        )
      }
      if (draft.wholesalePricePaise > draft.mrpPaise && draft.mrpPaise > 0L) {
        return CatalogResult.ValidationError(
          field = CatalogField.WHOLESALE_PRICE,
          message = "Wholesale price cannot exceed MRP.",
        )
      }
    }

    if (draft.stockTrackingMode == StockTrackingMode.TRACKED) {
      val openingCheck = draft.openingStock ?: 0
      if (openingCheck < 0) {
        return CatalogResult.ValidationError(
          field = CatalogField.OPENING_STOCK,
          message = "Opening stock cannot be negative.",
        )
      }
      val reorderCheck = draft.reorderLevel
      if (reorderCheck != null && reorderCheck < 0) {
        return CatalogResult.ValidationError(
          field = CatalogField.REORDER_LEVEL,
          message = "Reorder level cannot be negative.",
        )
      }
    }

    val trimmedSku = draft.sku.trim()
    if (trimmedSku.isNotEmpty()) {
      val existingSku = productDao.findActiveBySku(trimmedSku)
      if (existingSku != null && existingSku.id != draft.existingProductId) {
        return CatalogResult.ValidationError(
          field = CatalogField.SKU,
          message = "SKU \"$trimmedSku\" is already used by ${existingSku.name}.",
        )
      }
    }

    val trimmedBarcode = draft.barcode.trim()
    if (trimmedBarcode.isNotEmpty()) {
      val existingBarcode = productDao.findActiveByBarcode(trimmedBarcode)
      if (existingBarcode != null && existingBarcode.id != draft.existingProductId) {
        return CatalogResult.ValidationError(
          field = CatalogField.BARCODE,
          message = "Barcode \"$trimmedBarcode\" is already used by ${existingBarcode.name}.",
        )
      }
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val settings = settingsDao.getSettingsOnce()
    val defaultReorder = settings?.lowStockThreshold ?: 5

    val existing = draft.existingProductId?.let { productDao.getProductById(it) }
    val isCreate = existing == null
    val productId = existing?.id ?: newRecordId()
    val previousMode =
      existing?.let { StockTrackingMode.fromStorageValue(it.stockTrackingMode) }
    val switchedToTracked =
      previousMode == StockTrackingMode.NOT_TRACKED &&
        draft.stockTrackingMode == StockTrackingMode.TRACKED

    val openingStockValue =
      if (draft.stockTrackingMode == StockTrackingMode.TRACKED) draft.openingStock ?: 0 else 0
    val resolvedReorderLevel =
      draft.reorderLevel ?: existing?.reorderLevel ?: defaultReorder

    val syncMeta =
      if (existing == null) {
        SyncMetadata(
          createdAt = now,
          updatedAt = now,
          isDeleted = false,
          syncState = SyncState.PENDING_UPLOAD,
          lastModifiedDeviceId = deviceId,
        )
      } else {
        existing.sync.copy(
          updatedAt = now,
          syncState = SyncState.PENDING_UPLOAD,
          lastModifiedDeviceId = deviceId,
        )
      }

    val entity =
      ProductEntity(
        id = productId,
        sku = trimmedSku,
        barcode = trimmedBarcode,
        manufacturerPartNumber = draft.manufacturerPartNumber.trim(),
        name = trimmedName,
        brand = draft.brand.trim(),
        model = draft.model.trim(),
        description = draft.description.trim(),
        categoryId = category.id,
        unit = trimmedUnit,
        purchasePricePaise = draft.purchasePricePaise,
        wholesalePricePaise = draft.wholesalePricePaise,
        sellingPricePaise = draft.retailPricePaise,
        mrpPaise = draft.mrpPaise?.takeIf { it > 0L },
        gstRatePercent = existing?.gstRatePercent ?: 18,
        stockTrackingMode = draft.stockTrackingMode.storageValue,
        stockQuantity = 0, // Derived strictly from stock_movements for TRACKED products
        openingStock =
          if (isCreate || switchedToTracked) openingStockValue else existing.openingStock,
        reorderLevel = resolvedReorderLevel,
        supplierName = draft.supplierName.trim(),
        aliases = draft.aliases.trim(),
        notes = draft.notes.trim(),
        imagePath = draft.imagePath?.takeIf { it.isNotBlank() },
        isArchived = existing?.isArchived ?: false,
        archivedAt = existing?.archivedAt,
        sync = syncMeta,
      )

    productDao.upsertProduct(entity)

    // Preserve purchase price history instead of overwriting previous prices.
    if (isCreate && entity.purchasePricePaise > 0L) {
      productDao.insertPriceHistory(
        PurchasePriceHistoryEntity(
          id = newRecordId(),
          productId = entity.id,
          pricePaise = entity.purchasePricePaise,
          supplierName = entity.supplierName,
          note = draft.priceChangeNote.trim().ifEmpty { "Initial purchase price" },
          recordedAt = now,
          sync =
            SyncMetadata(
              createdAt = now,
              updatedAt = now,
              isDeleted = false,
              syncState = SyncState.PENDING_UPLOAD,
              lastModifiedDeviceId = deviceId,
            ),
        )
      )
    } else if (existing != null && existing.purchasePricePaise != entity.purchasePricePaise) {
      if (entity.purchasePricePaise > 0L) {
        productDao.insertPriceHistory(
          PurchasePriceHistoryEntity(
            id = newRecordId(),
            productId = entity.id,
            pricePaise = entity.purchasePricePaise,
            supplierName = entity.supplierName,
            note = draft.priceChangeNote.trim().ifEmpty { "Updated purchase price" },
            recordedAt = now,
            sync =
              SyncMetadata(
                createdAt = now,
                updatedAt = now,
                isDeleted = false,
                syncState = SyncState.PENDING_UPLOAD,
                lastModifiedDeviceId = deviceId,
              ),
          )
        )
      }
    }

    // Record OPENING_STOCK movement ONLY for TRACKED products with positive opening stock.
    if (isCreate && draft.stockTrackingMode == StockTrackingMode.TRACKED && openingStockValue > 0) {
      productDao.insertStockMovement(
        StockMovementEntity(
          id = newRecordId(),
          productId = entity.id,
          movementType = StockMovementType.OPENING_STOCK.storageValue,
          quantityDelta = openingStockValue,
          previousQuantity = 0,
          countedQuantity = openingStockValue,
          note = "Opening stock recorded on product creation",
          recordedAt = now,
          sync =
            SyncMetadata(
              createdAt = now,
              updatedAt = now,
              isDeleted = false,
              syncState = SyncState.PENDING_UPLOAD,
              lastModifiedDeviceId = deviceId,
            ),
        )
      )
    } else if (switchedToTracked && draft.openingStock != null) {
      val currentSum = productDao.getCalculatedStockForProduct(entity.id)
      val delta = draft.openingStock - currentSum
      if (delta != 0) {
        productDao.insertStockMovement(
          StockMovementEntity(
            id = newRecordId(),
            productId = entity.id,
            movementType = StockMovementType.OPENING_STOCK.storageValue,
            quantityDelta = delta,
            previousQuantity = currentSum,
            countedQuantity = draft.openingStock,
            note = "Initial count when switching to Tracked mode",
            recordedAt = now,
            sync =
              SyncMetadata(
                createdAt = now,
                updatedAt = now,
                isDeleted = false,
                syncState = SyncState.PENDING_UPLOAD,
                lastModifiedDeviceId = deviceId,
              ),
          )
        )
      }
    }

    val calculatedStock =
      if (draft.stockTrackingMode == StockTrackingMode.TRACKED) {
        productDao.getCalculatedStockForProduct(entity.id)
      } else {
        null
      }

    return CatalogResult.Success(
      entity.toDomain(categoryName = category.name, calculatedStock = calculatedStock)
    )
  }

  override suspend fun setProductArchived(id: String, archived: Boolean): CatalogResult<Unit> {
    val current =
      productDao.getProductById(id)
        ?: return CatalogResult.ValidationError(
          field = CatalogField.GENERAL,
          message = "Product not found.",
        )
    val now = System.currentTimeMillis()
    val updated =
      current.copy(
        isArchived = archived,
        archivedAt = if (archived) now else null,
        sync =
          current.sync.copy(
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD,
            lastModifiedDeviceId = currentDeviceId(),
          ),
      )
    productDao.upsertProduct(updated)
    return CatalogResult.Success(Unit)
  }

  private suspend fun currentDeviceId(): String =
    settingsDao.getSettingsOnce()?.deviceId?.ifBlank { "rk-local" } ?: "rk-local"

  private fun CategoryEntity.toDomain(productCount: Int): Category =
    Category(
      id = id,
      name = name,
      description = description,
      productCount = productCount,
      isArchived = isArchived,
      archivedAt = archivedAt,
      updatedAt = sync.updatedAt,
      syncState = sync.syncState,
    )

  private fun ProductEntity.toDomain(
    categoryName: String,
    calculatedStock: Int?,
  ): Product =
    Product(
      id = id,
      name = name,
      categoryId = categoryId,
      categoryName = categoryName,
      sku = sku,
      barcode = barcode,
      manufacturerPartNumber = manufacturerPartNumber,
      brand = brand,
      model = model,
      description = description,
      unit = unit,
      purchasePricePaise = purchasePricePaise,
      wholesalePricePaise = wholesalePricePaise,
      sellingPricePaise = sellingPricePaise,
      mrpPaise = mrpPaise,
      stockTrackingMode = StockTrackingMode.fromStorageValue(stockTrackingMode),
      calculatedStock = calculatedStock,
      openingStock = openingStock,
      reorderLevel = reorderLevel,
      supplierName = supplierName,
      aliases = aliases,
      notes = notes,
      imagePath = imagePath,
      isArchived = isArchived,
      archivedAt = archivedAt,
      createdAt = sync.createdAt,
      updatedAt = sync.updatedAt,
      syncState = sync.syncState,
    )
}
