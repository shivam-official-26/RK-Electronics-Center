package com.example.data.model

enum class ReportPeriod(val label: String, val shortLabel: String) {
  DAILY("Daily", "Today"),
  WEEKLY("Weekly", "7D / Week"),
  MONTHLY("Monthly", "Month"),
  YEARLY("Yearly", "Year"),
}

enum class CsvExportSection(val label: String, val fileSuffix: String) {
  FULL_SUMMARY("Sales & Purchases Trend", "sales_purchases"),
  STOCK_VALUATION("Stock Valuation (Tracked)", "stock_valuation"),
  CUSTOMER_OUTSTANDING("Customer Outstanding", "customer_outstanding"),
  SUPPLIER_OUTSTANDING("Supplier Outstanding", "supplier_outstanding"),
  PRODUCT_MOVEMENT("Top & Slow Products", "product_movement"),
}

enum class RecentTransactionType(val label: String) {
  QUICK_SALE("Quick Sale"),
  UDHAAR_DEBIT("Credit / Debit"),
  UDHAAR_PAYMENT("Customer Payment"),
  PURCHASE("Confirmed Purchase"),
  SUPPLIER_PAYMENT("Supplier Payment"),
}

data class LowStockPreviewItem(
  val productId: String,
  val name: String,
  val unit: String,
  val currentQty: Int,
  val reorderLevel: Int,
  val isOutOfStock: Boolean,
)

data class RecentTransactionItem(
  val id: String,
  val type: RecentTransactionType,
  val title: String,
  val subtitle: String,
  val amountPaise: Long,
  val timestampMs: Long,
  val isIncomingMoney: Boolean,
  val targetCustomerId: String? = null,
  val targetSupplierId: String? = null,
  val targetPurchaseId: String? = null,
)

data class EnhancedDashboardData(
  val totalProducts: Int = 0,
  val totalCategories: Int = 0,
  val trackedProducts: Int = 0,
  val untrackedProducts: Int = 0,
  val lowStockCount: Int = 0,
  val outOfStockCount: Int = 0,
  val todayRecordedSalesPaise: Long = 0L,
  val todaySalesCount: Int = 0,
  val monthRecordedSalesPaise: Long = 0L,
  val monthSalesCount: Int = 0,
  val customerUdhaarDuePaise: Long = 0L,
  val supplierOutstandingPaise: Long = 0L,
  val lowStockPreview: List<LowStockPreviewItem> = emptyList(),
  val recentTransactions: List<RecentTransactionItem> = emptyList(),
)

data class PeriodChartPoint(
  val label: String,
  val recordedSalesPaise: Long,
  val purchasesPaise: Long,
)

data class RecordedSalesBreakdown(
  val totalRecordedSalesPaise: Long = 0L,
  val quickSalesPaise: Long = 0L,
  val creditSalesPaise: Long = 0L,
  val billedSalesPaise: Long = 0L,
  val totalSalesCount: Int = 0,
  val quickSalesCount: Int = 0,
  val creditSalesCount: Int = 0,
  val billedSalesCount: Int = 0,
)

data class GrossProfitSummary(
  val revenueWithKnownCostPaise: Long = 0L,
  val costOfGoodsSoldPaise: Long = 0L,
  val estimatedGrossProfitPaise: Long = 0L,
  val includedItemCount: Int = 0,
  val excludedItemCount: Int = 0,
) {
  val hasReliableData: Boolean
    get() = includedItemCount > 0

  val marginPercent: Double
    get() =
      if (revenueWithKnownCostPaise > 0L) {
        (estimatedGrossProfitPaise.toDouble() / revenueWithKnownCostPaise.toDouble()) * 100.0
      } else 0.0
}

data class ProductMovementRow(
  val productId: String,
  val name: String,
  val unit: String,
  val isTracked: Boolean,
  val currentStock: Int?,
  val quantitySold: Int,
  val recordedRevenuePaise: Long,
  val lastSoldAtMs: Long?,
)

data class StockValuationItem(
  val productId: String,
  val name: String,
  val unit: String,
  val quantity: Int,
  val unitCostPaise: Long?,
  val unitRetailPaise: Long,
  val costValuePaise: Long?,
  val retailValuePaise: Long,
)

data class StockValuationSummary(
  val trackedProductCount: Int = 0,
  val untrackedProductCount: Int = 0,
  val totalTrackedUnitsOnHand: Int = 0,
  val totalCostValuationPaise: Long = 0L,
  val totalRetailValuationPaise: Long = 0L,
  val trackedMissingCostCount: Int = 0,
  val items: List<StockValuationItem> = emptyList(),
)

data class CustomerOutstandingRow(
  val customerId: String,
  val name: String,
  val phone: String,
  val outstandingPaise: Long,
  val totalDebitsPaise: Long,
  val totalCreditsPaise: Long,
)

data class SupplierOutstandingRow(
  val supplierId: String,
  val name: String,
  val phone: String,
  val outstandingPaise: Long,
  val confirmedPurchasesPaise: Long,
  val totalPaidNetPaise: Long,
)

data class PaymentModeBreakdown(
  val modeLabel: String,
  val amountPaise: Long,
  val count: Int,
)

data class FullReportSnapshot(
  val period: ReportPeriod = ReportPeriod.MONTHLY,
  val periodTitle: String = "",
  val generatedAtMs: Long = 0L,
  val periodStartMs: Long = 0L,
  val periodEndMs: Long = 0L,
  val recordedSales: RecordedSalesBreakdown = RecordedSalesBreakdown(),
  val confirmedPurchasesPaise: Long = 0L,
  val confirmedPurchasesCount: Int = 0,
  val customerPaymentsCollectedPaise: Long = 0L,
  val customerPaymentsCount: Int = 0,
  val customerCollectionsByMode: List<PaymentModeBreakdown> = emptyList(),
  val supplierPaymentsPaidPaise: Long = 0L,
  val supplierPaymentsCount: Int = 0,
  val grossProfit: GrossProfitSummary = GrossProfitSummary(),
  val chartSeries: List<PeriodChartPoint> = emptyList(),
  val topSellingProducts: List<ProductMovementRow> = emptyList(),
  val slowMovingProducts: List<ProductMovementRow> = emptyList(),
  val stockValuation: StockValuationSummary = StockValuationSummary(),
  val totalCustomerReceivablePaise: Long = 0L,
  val customerOutstandingList: List<CustomerOutstandingRow> = emptyList(),
  val totalSupplierPayablePaise: Long = 0L,
  val supplierOutstandingList: List<SupplierOutstandingRow> = emptyList(),
)

data class BackupPreview(
  val schemaVersion: Int,
  val createdAtMs: Long,
  val shopName: String,
  val checksumValid: Boolean,
  val hasChecksum: Boolean,
  val totalRecords: Int,
  val productsCount: Int,
  val categoriesCount: Int,
  val customersCount: Int,
  val suppliersCount: Int,
  val purchasesCount: Int,
  val quickSalesCount: Int,
  val udhaarEntriesCount: Int,
  val stockMovementsCount: Int,
  val supplierPaymentsCount: Int,
  val rawJson: String,
)

sealed interface BackupActionResult {
  data class Success(val message: String, val recordCount: Int = 0) : BackupActionResult

  data class Error(val message: String) : BackupActionResult
}
