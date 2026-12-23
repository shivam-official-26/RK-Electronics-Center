package com.example.data.model

enum class StockTrackingMode(val storageValue: String, val label: String) {
  TRACKED("TRACKED", "Tracked"),
  NOT_TRACKED("NOT_TRACKED", "Not Tracked");

  companion object {
    fun fromStorageValue(value: String): StockTrackingMode =
      entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) } ?: TRACKED
  }
}

enum class StockAlertStatus(val label: String) {
  NOT_TRACKED("Not Tracked"),
  OUT_OF_STOCK("Out of Stock"),
  LOW_STOCK("Low Stock"),
  IN_STOCK("In Stock"),
}

enum class StockMovementType(val storageValue: String, val label: String) {
  OPENING_STOCK("OPENING_STOCK", "Opening Stock"),
  ADDITION("ADDITION", "Stock Added"),
  DEDUCTION("DEDUCTION", "Stock Deducted"),
  PHYSICAL_COUNT("PHYSICAL_COUNT", "Physical Count"),
  QUICK_SALE_OUT("QUICK_SALE_OUT", "Quick Stock Out"),
  REVERSAL("REVERSAL", "Undo / Reversal");

  companion object {
    fun fromStorageValue(value: String): StockMovementType =
      entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) } ?: ADDITION
  }
}

enum class QuickSaleStatus(val storageValue: String, val label: String) {
  COMPLETED("COMPLETED", "Completed"),
  UNDONE("UNDONE", "Undone"),
  CORRECTED("CORRECTED", "Corrected");

  companion object {
    fun fromStorageValue(value: String): QuickSaleStatus =
      entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) } ?: COMPLETED
  }
}

data class StockMovementRecord(
  val id: String,
  val productId: String,
  val productName: String,
  val productUnit: String,
  val type: StockMovementType,
  val quantityDelta: Int,
  val previousQuantity: Int?,
  val countedQuantity: Int?,
  val referenceId: String?,
  val note: String,
  val recordedAt: Long,
  val syncState: String,
)

data class QuickSaleItemDraft(
  val productId: String,
  val quantity: Int,
  val unitPricePaise: Long? = null,
  val note: String = "",
)

data class QuickSaleDraft(
  val items: List<QuickSaleItemDraft>,
  val notes: String = "",
)

data class QuickSaleItemRecord(
  val id: String,
  val productId: String,
  val productName: String,
  val productUnit: String,
  val wasTracked: Boolean,
  val quantity: Int,
  val unitPricePaise: Long?,
  val lineTotalPaise: Long?,
  val note: String,
)

data class QuickSaleAuditRecord(
  val id: String,
  val quickSaleId: String,
  val action: String,
  val summary: String,
  val reason: String,
  val recordedAt: Long,
)

data class QuickSaleRecord(
  val id: String,
  val transactionCode: String,
  val status: QuickSaleStatus,
  val totalAmountPaise: Long,
  val hasPricedItems: Boolean,
  val itemCount: Int,
  val totalQuantity: Int,
  val notes: String,
  val recordedAt: Long,
  val auditNote: String,
  val replacesTransactionId: String?,
  val replacedByTransactionId: String?,
  val undoneAt: Long?,
  val items: List<QuickSaleItemRecord>,
  val syncState: String,
)
