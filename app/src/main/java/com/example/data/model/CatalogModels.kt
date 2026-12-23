package com.example.data.model

/**
 * Standard units supported for an electronics parts & equipment shop,
 * plus custom unit fallback stored directly as free text in Room.
 */
enum class ProductUnit(val code: String, val label: String) {
  PIECES("PCS", "Pieces"),
  BOXES("BOX", "Boxes"),
  PACKETS("PKT", "Packets"),
  METRES("MTR", "Metres"),
  SETS("SET", "Sets"),
  CUSTOM("CUSTOM", "Custom");

  companion object {
    val presets: List<ProductUnit> = listOf(PIECES, BOXES, PACKETS, METRES, SETS)

    fun fromStoredUnit(unit: String): ProductUnit {
      val trimmed = unit.trim()
      return presets.firstOrNull {
        it.code.equals(trimmed, ignoreCase = true) || it.label.equals(trimmed, ignoreCase = true)
      } ?: CUSTOM
    }

    fun displayLabel(unit: String): String {
      val preset = fromStoredUnit(unit)
      return if (preset == CUSTOM) unit.trim().ifEmpty { "Custom" } else preset.label
    }
  }
}

data class Category(
  val id: String,
  val name: String,
  val description: String = "",
  val productCount: Int = 0,
  val isArchived: Boolean = false,
  val archivedAt: Long? = null,
  val updatedAt: Long = 0L,
  val syncState: String = "",
)

data class Product(
  val id: String,
  val name: String,
  val categoryId: String?,
  val categoryName: String = "",
  val sku: String = "",
  val barcode: String = "",
  val manufacturerPartNumber: String = "",
  val brand: String = "",
  val model: String = "",
  val description: String = "",
  val unit: String = ProductUnit.PIECES.code,
  val purchasePricePaise: Long = 0L,
  val wholesalePricePaise: Long = 0L,
  val sellingPricePaise: Long = 0L,
  val mrpPaise: Long? = null,
  val stockTrackingMode: StockTrackingMode = StockTrackingMode.TRACKED,
  /**
   * Movement-calculated quantity for TRACKED products.
   * Always null for NOT_TRACKED products so unknown stock is NEVER treated as zero.
   */
  val calculatedStock: Int? = 0,
  val openingStock: Int = 0,
  val reorderLevel: Int = 5,
  val supplierName: String = "",
  val aliases: String = "",
  val notes: String = "",
  val imagePath: String? = null,
  val isArchived: Boolean = false,
  val archivedAt: Long? = null,
  val createdAt: Long = 0L,
  val updatedAt: Long = 0L,
  val syncState: String = "",
) {
  val isTracked: Boolean
    get() = stockTrackingMode == StockTrackingMode.TRACKED

  val stockAlertStatus: StockAlertStatus
    get() =
      when {
        !isTracked -> StockAlertStatus.NOT_TRACKED
        (calculatedStock ?: 0) <= 0 -> StockAlertStatus.OUT_OF_STOCK
        (calculatedStock ?: 0) <= reorderLevel -> StockAlertStatus.LOW_STOCK
        else -> StockAlertStatus.IN_STOCK
      }

  /**
   * Matches query across product name, SKU, barcode, brand, model, and aliases
   * (case-insensitive, trimmed).
   */
  fun matchesSearchQuery(rawQuery: String): Boolean {
    val query = rawQuery.trim().lowercase()
    if (query.isEmpty()) return true
    return name.lowercase().contains(query) ||
      sku.lowercase().contains(query) ||
      barcode.lowercase().contains(query) ||
      brand.lowercase().contains(query) ||
      model.lowercase().contains(query) ||
      aliases.lowercase().contains(query)
  }
}

data class PurchasePriceRecord(
  val id: String,
  val productId: String,
  val pricePaise: Long,
  val supplierName: String = "",
  val note: String = "",
  val recordedAt: Long,
  val syncState: String = "",
)

data class ProductDraft(
  val existingProductId: String? = null,
  val name: String,
  val categoryId: String,
  val stockTrackingMode: StockTrackingMode = StockTrackingMode.TRACKED,
  val openingStock: Int? = null,
  val reorderLevel: Int? = null,
  val imagePath: String? = null,
  val brand: String = "",
  val model: String = "",
  val sku: String = "",
  val barcode: String = "",
  val manufacturerPartNumber: String = "",
  val description: String = "",
  val unit: String = ProductUnit.PIECES.code,
  val purchasePricePaise: Long = 0L,
  val wholesalePricePaise: Long = 0L,
  val retailPricePaise: Long = 0L,
  val mrpPaise: Long? = null,
  val supplierName: String = "",
  val aliases: String = "",
  val notes: String = "",
  val priceChangeNote: String = "",
)

sealed interface CatalogResult<out T> {
  data class Success<out T>(val data: T) : CatalogResult<T>

  data class ValidationError(val field: CatalogField, val message: String) : CatalogResult<Nothing>
}

enum class CatalogField {
  CATEGORY_NAME,
  PRODUCT_NAME,
  PRODUCT_CATEGORY,
  UNIT,
  SKU,
  BARCODE,
  PURCHASE_PRICE,
  WHOLESALE_PRICE,
  RETAIL_PRICE,
  MRP,
  OPENING_STOCK,
  REORDER_LEVEL,
  STOCK_QUANTITY,
  QUICK_SALE,
  GENERAL,
}
