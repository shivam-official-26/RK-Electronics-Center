package com.example.data.model

enum class ThemeMode(val storageValue: String) {
  SYSTEM("SYSTEM"),
  LIGHT("LIGHT"),
  DARK("DARK");

  companion object {
    fun fromStorageValue(value: String): ThemeMode {
      return entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
  }
}

data class ShopSettings(
  val shopName: String = "RK Electronics Center",
  val ownerName: String = "",
  val phoneNumber: String = "",
  val gstin: String = "",
  val streetAddress: String = "",
  val cityState: String = "",
  val lowStockThreshold: Int = 5,
  val currencyCode: String = "INR",
  val currencySymbol: String = "₹",
  val deviceLabel: String = "Admin Phone 1",
  val deviceId: String = "",
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val updatedAt: Long = 0L,
)

data class DashboardSummary(
  val productCount: Int = 0,
  val categoryCount: Int = 0,
  val customerCount: Int = 0,
  val stockMovementCount: Int = 0,
  val purchaseCount: Int = 0,
  val saleCount: Int = 0,
  val completedQuickSaleCount: Int = 0,
  val udhaarEntryCount: Int = 0,
  val lowStockCount: Int = 0,
  val outOfStockCount: Int = 0,
  val totalSalesPaise: Long = 0L,
  val completedQuickSalesPaise: Long = 0L,
  val totalUdhaarDuePaise: Long = 0L,
) {
  val totalBusinessRecords: Int
    get() =
      productCount +
        categoryCount +
        customerCount +
        stockMovementCount +
        purchaseCount +
        saleCount +
        completedQuickSaleCount +
        udhaarEntryCount

  val combinedSalesPaise: Long
    get() = totalSalesPaise + completedQuickSalesPaise

  val reportSnapshotsCount: Int
    get() = if (totalBusinessRecords == 0) 0 else 1

  fun recordCountFor(module: ModuleType): Int =
    when (module) {
      ModuleType.PRODUCTS -> productCount
      ModuleType.CATEGORIES -> categoryCount
      ModuleType.CUSTOMERS -> customerCount
      ModuleType.STOCK -> stockMovementCount
      ModuleType.PURCHASES -> purchaseCount
      ModuleType.SALES -> saleCount + completedQuickSaleCount
      ModuleType.UDHAAR -> udhaarEntryCount
      ModuleType.REPORTS -> reportSnapshotsCount
    }
}
