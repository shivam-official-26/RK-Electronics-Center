package com.example.data.repository

import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CustomerEntity
import com.example.data.local.entity.ProductEntity
import com.example.data.local.entity.PurchaseEntity
import com.example.data.local.entity.PurchaseItemEntity
import com.example.data.local.entity.PurchasePriceHistoryEntity
import com.example.data.local.entity.QuickSaleEntity
import com.example.data.local.entity.QuickSaleItemEntity
import com.example.data.local.entity.SaleEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.SupplierEntity
import com.example.data.local.entity.SupplierPaymentEntity
import com.example.data.local.entity.UdhaarEntryEntity
import com.example.data.local.entity.UdhaarSaleItemEntity
import com.example.data.model.CustomerOutstandingRow
import com.example.data.model.EnhancedDashboardData
import com.example.data.model.FullReportSnapshot
import com.example.data.model.GrossProfitSummary
import com.example.data.model.LedgerEntryKind
import com.example.data.model.LedgerEntryType
import com.example.data.model.LowStockPreviewItem
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentModeBreakdown
import com.example.data.model.PeriodChartPoint
import com.example.data.model.ProductMovementRow
import com.example.data.model.PurchaseStatus
import com.example.data.model.QuickSaleStatus
import com.example.data.model.RecentTransactionItem
import com.example.data.model.RecentTransactionType
import com.example.data.model.RecordedSalesBreakdown
import com.example.data.model.ReportPeriod
import com.example.data.model.StockTrackingMode
import com.example.data.model.StockValuationItem
import com.example.data.model.StockValuationSummary
import com.example.data.model.SupplierOutstandingRow
import com.example.data.model.SupplierPaymentType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class RawAnalyticsDataset(
  val categories: List<CategoryEntity> = emptyList(),
  val products: List<ProductEntity> = emptyList(),
  val stockMovements: List<StockMovementEntity> = emptyList(),
  val priceHistory: List<PurchasePriceHistoryEntity> = emptyList(),
  val quickSales: List<QuickSaleEntity> = emptyList(),
  val quickSaleItems: List<QuickSaleItemEntity> = emptyList(),
  val sales: List<SaleEntity> = emptyList(),
  val customers: List<CustomerEntity> = emptyList(),
  val udhaarEntries: List<UdhaarEntryEntity> = emptyList(),
  val udhaarSaleItems: List<UdhaarSaleItemEntity> = emptyList(),
  val suppliers: List<SupplierEntity> = emptyList(),
  val purchases: List<PurchaseEntity> = emptyList(),
  val purchaseItems: List<PurchaseItemEntity> = emptyList(),
  val supplierPayments: List<SupplierPaymentEntity> = emptyList(),
)

/**
 * Pure deterministic analytics & report calculator backed strictly by Room records.
 * Every monetary calculation uses exact integer paise.
 */
object AnalyticsCalculator {

  private val indianLocale = Locale.Builder().setLanguage("en").setRegion("IN").build()

  fun computeDashboard(
    data: RawAnalyticsDataset,
    nowMs: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
  ): EnhancedDashboardData {
    val activeCategories = data.categories.filter { !it.isArchived && !it.sync.isDeleted }
    val activeProducts = data.products.filter { !it.isArchived && !it.sync.isDeleted }
    val trackedProducts =
      activeProducts.filter { StockTrackingMode.fromStorageValue(it.stockTrackingMode) == StockTrackingMode.TRACKED }
    val untrackedProducts =
      activeProducts.filter { StockTrackingMode.fromStorageValue(it.stockTrackingMode) == StockTrackingMode.NOT_TRACKED }

    val stockByProduct = computeStockByProduct(data.stockMovements)
    val lowOrOut =
      trackedProducts.mapNotNull { product ->
        val qty = stockByProduct[product.id] ?: 0
        when {
          qty <= 0 ->
            LowStockPreviewItem(
              productId = product.id,
              name = product.name,
              unit = product.unit,
              currentQty = qty,
              reorderLevel = product.reorderLevel,
              isOutOfStock = true,
            )
          qty <= product.reorderLevel ->
            LowStockPreviewItem(
              productId = product.id,
              name = product.name,
              unit = product.unit,
              currentQty = qty,
              reorderLevel = product.reorderLevel,
              isOutOfStock = false,
            )
          else -> null
        }
      }.sortedWith(compareByDescending<LowStockPreviewItem> { it.isOutOfStock }.thenBy { it.currentQty })

    val (todayStart, todayEnd) = periodBounds(ReportPeriod.DAILY, nowMs, timeZone)
    val (monthStart, monthEnd) = periodBounds(ReportPeriod.MONTHLY, nowMs, timeZone)

    val todaySales = computeRecordedSalesBreakdown(data, todayStart, todayEnd)
    val monthSales = computeRecordedSalesBreakdown(data, monthStart, monthEnd)

    val customerRows = computeCustomerOutstandingRows(data)
    val supplierRows = computeSupplierOutstandingRows(data)

    val recentTx = buildRecentTransactions(data, limit = 8)

    return EnhancedDashboardData(
      totalProducts = activeProducts.size,
      totalCategories = activeCategories.size,
      trackedProducts = trackedProducts.size,
      untrackedProducts = untrackedProducts.size,
      lowStockCount = lowOrOut.count { !it.isOutOfStock },
      outOfStockCount = lowOrOut.count { it.isOutOfStock },
      todayRecordedSalesPaise = todaySales.totalRecordedSalesPaise,
      todaySalesCount = todaySales.totalSalesCount,
      monthRecordedSalesPaise = monthSales.totalRecordedSalesPaise,
      monthSalesCount = monthSales.totalSalesCount,
      customerUdhaarDuePaise = customerRows.sumOf { it.outstandingPaise.coerceAtLeast(0L) },
      supplierOutstandingPaise = supplierRows.sumOf { it.outstandingPaise.coerceAtLeast(0L) },
      lowStockPreview = lowOrOut.take(5),
      recentTransactions = recentTx,
    )
  }

  fun computeReport(
    data: RawAnalyticsDataset,
    period: ReportPeriod,
    nowMs: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
  ): FullReportSnapshot {
    val (startMs, endMs) = periodBounds(period, nowMs, timeZone)
    val periodTitle = formatPeriodTitle(period, startMs, timeZone)

    val recordedSales = computeRecordedSalesBreakdown(data, startMs, endMs)
    val confirmedPurchasesInPeriod =
      data.purchases.filter {
        !it.sync.isDeleted &&
          PurchaseStatus.fromStorageValue(it.status) == PurchaseStatus.CONFIRMED &&
          it.purchasedAt in startMs..endMs
      }

    // Active (non-reversed) customer payments collected in period
    val paymentsInPeriod =
      data.udhaarEntries.filter {
        !it.sync.isDeleted &&
          !it.isReversed &&
          LedgerEntryType.fromStorageValue(it.entryType) == LedgerEntryType.CREDIT &&
          LedgerEntryKind.fromStorageValue(it.entryKind) == LedgerEntryKind.PAYMENT &&
          it.recordedAt in startMs..endMs
      }
    val collectionsByMode =
      paymentsInPeriod
        .groupBy { PaymentMethod.fromStorageValue(it.paymentMode)?.label ?: "Other" }
        .map { (mode, entries) ->
          PaymentModeBreakdown(
            modeLabel = mode,
            amountPaise = entries.sumOf { it.amountPaise },
            count = entries.size,
          )
        }
        .sortedByDescending { it.amountPaise }

    // Active (non-reversed) supplier payments paid in period
    val supplierPaymentsInPeriod =
      data.supplierPayments.filter {
        !it.sync.isDeleted &&
          !it.isReversed &&
          SupplierPaymentType.fromStorageValue(it.entryType) == SupplierPaymentType.PAYMENT &&
          it.paidAt in startMs..endMs
      }

    val grossProfit = computeGrossProfit(data, startMs, endMs)
    val chartSeries = buildChartSeries(data, period, nowMs, timeZone)
    val (topSelling, slowMoving) = computeProductMovement(data, startMs, endMs, nowMs)
    val stockValuation = computeStockValuation(data)
    val customerRows = computeCustomerOutstandingRows(data)
    val supplierRows = computeSupplierOutstandingRows(data)

    return FullReportSnapshot(
      period = period,
      periodTitle = periodTitle,
      generatedAtMs = nowMs,
      periodStartMs = startMs,
      periodEndMs = endMs,
      recordedSales = recordedSales,
      confirmedPurchasesPaise = confirmedPurchasesInPeriod.sumOf { it.totalAmountPaise },
      confirmedPurchasesCount = confirmedPurchasesInPeriod.size,
      customerPaymentsCollectedPaise = paymentsInPeriod.sumOf { it.amountPaise },
      customerPaymentsCount = paymentsInPeriod.size,
      customerCollectionsByMode = collectionsByMode,
      supplierPaymentsPaidPaise = supplierPaymentsInPeriod.sumOf { it.amountPaise },
      supplierPaymentsCount = supplierPaymentsInPeriod.size,
      grossProfit = grossProfit,
      chartSeries = chartSeries,
      topSellingProducts = topSelling,
      slowMovingProducts = slowMoving,
      stockValuation = stockValuation,
      totalCustomerReceivablePaise = customerRows.sumOf { it.outstandingPaise.coerceAtLeast(0L) },
      customerOutstandingList = customerRows.filter { it.outstandingPaise != 0L },
      totalSupplierPayablePaise = supplierRows.sumOf { it.outstandingPaise.coerceAtLeast(0L) },
      supplierOutstandingList = supplierRows.filter { it.outstandingPaise != 0L },
    )
  }

  fun computeStockByProduct(movements: List<StockMovementEntity>): Map<String, Int> {
    val map = HashMap<String, Int>()
    movements.forEach { m ->
      if (!m.sync.isDeleted) {
        map[m.productId] = (map[m.productId] ?: 0) + m.quantityDelta
      }
    }
    return map
  }

  fun computeRecordedSalesBreakdown(
    data: RawAnalyticsDataset,
    startMs: Long,
    endMs: Long,
  ): RecordedSalesBreakdown {
    val completedQuickSales =
      data.quickSales.filter {
        !it.sync.isDeleted &&
          QuickSaleStatus.fromStorageValue(it.status) == QuickSaleStatus.COMPLETED &&
          it.recordedAt in startMs..endMs
      }
    val quickPaise = completedQuickSales.sumOf { it.totalAmountPaise }

    val creditSales =
      data.udhaarEntries.filter {
        !it.sync.isDeleted &&
          !it.isReversed &&
          LedgerEntryType.fromStorageValue(it.entryType) == LedgerEntryType.DEBIT &&
          LedgerEntryKind.fromStorageValue(it.entryKind) == LedgerEntryKind.PRODUCT_CREDIT_SALE &&
          it.recordedAt in startMs..endMs
      }
    val creditPaise = creditSales.sumOf { it.amountPaise }

    val billedSales =
      data.sales.filter { !it.sync.isDeleted && it.soldAt in startMs..endMs }
    val billedPaise = billedSales.sumOf { it.totalAmountPaise }

    return RecordedSalesBreakdown(
      totalRecordedSalesPaise = quickPaise + creditPaise + billedPaise,
      quickSalesPaise = quickPaise,
      creditSalesPaise = creditPaise,
      billedSalesPaise = billedPaise,
      totalSalesCount = completedQuickSales.size + creditSales.size + billedSales.size,
      quickSalesCount = completedQuickSales.size,
      creditSalesCount = creditSales.size,
      billedSalesCount = billedSales.size,
    )
  }

  fun computeGrossProfit(
    data: RawAnalyticsDataset,
    startMs: Long,
    endMs: Long,
  ): GrossProfitSummary {
    val productMap = data.products.filter { !it.sync.isDeleted }.associateBy { it.id }
    val confirmedPurchases =
      data.purchases
        .filter { !it.sync.isDeleted && PurchaseStatus.fromStorageValue(it.status) == PurchaseStatus.CONFIRMED }
        .associateBy { it.id }

    // Historical unit costs sorted chronologically per product from confirmed purchases & price history
    val costEventsByProduct = HashMap<String, MutableList<Pair<Long, Long>>>()
    data.purchaseItems.forEach { item ->
      if (item.sync.isDeleted || item.quantity <= 0) return@forEach
      val purchase = confirmedPurchases[item.purchaseId] ?: return@forEach
      val unitCost = item.unitRatePaise.takeIf { it > 0L } ?: return@forEach
      costEventsByProduct.getOrPut(item.productId) { mutableListOf() }.add(purchase.purchasedAt to unitCost)
    }
    data.priceHistory.forEach { ph ->
      if (!ph.sync.isDeleted && ph.pricePaise > 0L) {
        costEventsByProduct.getOrPut(ph.productId) { mutableListOf() }.add(ph.recordedAt to ph.pricePaise)
      }
    }
    costEventsByProduct.values.forEach { list -> list.sortBy { it.first } }

    fun resolveReliableCostPaise(productId: String, saleTimeMs: Long): Long? {
      val hist = costEventsByProduct[productId]
      val fromHistory = hist?.lastOrNull { it.first <= saleTimeMs }?.second
      if (fromHistory != null && fromHistory > 0L) return fromHistory
      val currentCost = productMap[productId]?.purchasePricePaise ?: 0L
      return currentCost.takeIf { it > 0L }
    }

    var revenueWithCost = 0L
    var costOfSold = 0L
    var included = 0
    var excluded = 0

    val completedQuickMap =
      data.quickSales
        .filter {
          !it.sync.isDeleted &&
            QuickSaleStatus.fromStorageValue(it.status) == QuickSaleStatus.COMPLETED &&
            it.recordedAt in startMs..endMs
        }
        .associateBy { it.id }

    data.quickSaleItems.forEach { item ->
      if (item.sync.isDeleted || item.quantity <= 0) return@forEach
      val sale = completedQuickMap[item.quickSaleId] ?: return@forEach
      val sellUnit = item.unitPricePaise?.takeIf { it > 0L }
      val costUnit = resolveReliableCostPaise(item.productId, sale.recordedAt)
      if (sellUnit != null && costUnit != null) {
        revenueWithCost += sellUnit * item.quantity.toLong()
        costOfSold += costUnit * item.quantity.toLong()
        included++
      } else {
        excluded++
      }
    }

    val activeCreditSalesMap =
      data.udhaarEntries
        .filter {
          !it.sync.isDeleted &&
            !it.isReversed &&
            LedgerEntryType.fromStorageValue(it.entryType) == LedgerEntryType.DEBIT &&
            LedgerEntryKind.fromStorageValue(it.entryKind) == LedgerEntryKind.PRODUCT_CREDIT_SALE &&
            it.recordedAt in startMs..endMs
        }
        .associateBy { it.id }

    data.udhaarSaleItems.forEach { item ->
      if (item.sync.isDeleted || item.quantity <= 0) return@forEach
      val entry = activeCreditSalesMap[item.udhaarEntryId] ?: return@forEach
      val sellUnit = item.unitPricePaise.takeIf { it > 0L }
      val costUnit = resolveReliableCostPaise(item.productId, entry.recordedAt)
      if (sellUnit != null && costUnit != null) {
        revenueWithCost += sellUnit * item.quantity.toLong()
        costOfSold += costUnit * item.quantity.toLong()
        included++
      } else {
        excluded++
      }
    }

    return GrossProfitSummary(
      revenueWithKnownCostPaise = revenueWithCost,
      costOfGoodsSoldPaise = costOfSold,
      estimatedGrossProfitPaise = revenueWithCost - costOfSold,
      includedItemCount = included,
      excludedItemCount = excluded,
    )
  }

  fun computeStockValuation(data: RawAnalyticsDataset): StockValuationSummary {
    val activeProducts = data.products.filter { !it.isArchived && !it.sync.isDeleted }
    val stockByProduct = computeStockByProduct(data.stockMovements)
    val confirmedPurchases =
      data.purchases
        .filter { !it.sync.isDeleted && PurchaseStatus.fromStorageValue(it.status) == PurchaseStatus.CONFIRMED }
        .associateBy { it.id }

    val latestPurchaseCost = HashMap<String, Pair<Long, Long>>()
    data.purchaseItems.forEach { item ->
      if (item.sync.isDeleted || item.unitRatePaise <= 0L) return@forEach
      val p = confirmedPurchases[item.purchaseId] ?: return@forEach
      val prev = latestPurchaseCost[item.productId]
      if (prev == null || p.purchasedAt >= prev.first) {
        latestPurchaseCost[item.productId] = p.purchasedAt to item.unitRatePaise
      }
    }

    var trackedCount = 0
    var untrackedCount = 0
    var totalUnits = 0
    var totalCost = 0L
    var totalRetail = 0L
    var missingCost = 0
    val items = mutableListOf<StockValuationItem>()

    activeProducts.forEach { product ->
      val isTracked =
        StockTrackingMode.fromStorageValue(product.stockTrackingMode) == StockTrackingMode.TRACKED
      if (!isTracked) {
        untrackedCount++
        return@forEach
      }
      trackedCount++
      val qty = stockByProduct[product.id] ?: 0
      val positiveQty = qty.coerceAtLeast(0)
      totalUnits += positiveQty
      val unitCost =
        product.purchasePricePaise.takeIf { it > 0L }
          ?: latestPurchaseCost[product.id]?.second?.takeIf { it > 0L }
      val costVal = unitCost?.let { it * positiveQty.toLong() }
      val retailVal = product.sellingPricePaise.coerceAtLeast(0L) * positiveQty.toLong()

      if (positiveQty > 0) {
        if (costVal != null) totalCost += costVal else missingCost++
        totalRetail += retailVal
      }

      items.add(
        StockValuationItem(
          productId = product.id,
          name = product.name,
          unit = product.unit,
          quantity = qty,
          unitCostPaise = unitCost,
          unitRetailPaise = product.sellingPricePaise,
          costValuePaise = costVal,
          retailValuePaise = retailVal,
        )
      )
    }

    return StockValuationSummary(
      trackedProductCount = trackedCount,
      untrackedProductCount = untrackedCount,
      totalTrackedUnitsOnHand = totalUnits,
      totalCostValuationPaise = totalCost,
      totalRetailValuationPaise = totalRetail,
      trackedMissingCostCount = missingCost,
      items = items.sortedByDescending { it.costValuePaise ?: it.retailValuePaise },
    )
  }

  fun computeProductMovement(
    data: RawAnalyticsDataset,
    startMs: Long,
    endMs: Long,
    nowMs: Long,
  ): Pair<List<ProductMovementRow>, List<ProductMovementRow>> {
    val activeProducts = data.products.filter { !it.isArchived && !it.sync.isDeleted }
    val productMap = data.products.associateBy { it.id }
    val stockByProduct = computeStockByProduct(data.stockMovements)

    // Accumulators for selected period (top-selling) and last 30 days (slow-moving)
    val thirtyDaysAgo = nowMs - 30L * 24L * 60L * 60L * 1000L

    data class Accum(
      var qty: Int = 0,
      var rev: Long = 0L,
      var lastSold: Long? = null,
      var name: String = "",
      var unit: String = "PCS",
    )

    val periodAcc = HashMap<String, Accum>()
    val slowAcc = HashMap<String, Accum>()

    val completedQuickAll =
      data.quickSales
        .filter { !it.sync.isDeleted && QuickSaleStatus.fromStorageValue(it.status) == QuickSaleStatus.COMPLETED }
        .associateBy { it.id }

    data.quickSaleItems.forEach { item ->
      if (item.sync.isDeleted || item.quantity <= 0) return@forEach
      val sale = completedQuickAll[item.quickSaleId] ?: return@forEach
      val lineRev = item.lineTotalPaise ?: (item.unitPricePaise?.times(item.quantity.toLong()) ?: 0L)

      if (sale.recordedAt in startMs..endMs) {
        val acc = periodAcc.getOrPut(item.productId) { Accum(name = item.productNameSnapshot, unit = item.productUnitSnapshot) }
        acc.qty += item.quantity
        acc.rev += lineRev
        if (acc.lastSold == null || sale.recordedAt > acc.lastSold!!) acc.lastSold = sale.recordedAt
      }
      if (sale.recordedAt >= thirtyDaysAgo) {
        val acc = slowAcc.getOrPut(item.productId) { Accum(name = item.productNameSnapshot, unit = item.productUnitSnapshot) }
        acc.qty += item.quantity
        acc.rev += lineRev
        if (acc.lastSold == null || sale.recordedAt > acc.lastSold!!) acc.lastSold = sale.recordedAt
      } else {
        val acc = slowAcc.getOrPut(item.productId) { Accum(name = item.productNameSnapshot, unit = item.productUnitSnapshot) }
        if (acc.lastSold == null || sale.recordedAt > acc.lastSold!!) acc.lastSold = sale.recordedAt
      }
    }

    val activeCreditAll =
      data.udhaarEntries
        .filter {
          !it.sync.isDeleted &&
            !it.isReversed &&
            LedgerEntryType.fromStorageValue(it.entryType) == LedgerEntryType.DEBIT &&
            LedgerEntryKind.fromStorageValue(it.entryKind) == LedgerEntryKind.PRODUCT_CREDIT_SALE
        }
        .associateBy { it.id }

    data.udhaarSaleItems.forEach { item ->
      if (item.sync.isDeleted || item.quantity <= 0) return@forEach
      val entry = activeCreditAll[item.udhaarEntryId] ?: return@forEach
      if (entry.recordedAt in startMs..endMs) {
        val acc = periodAcc.getOrPut(item.productId) { Accum(name = item.productNameSnapshot, unit = item.productUnitSnapshot) }
        acc.qty += item.quantity
        acc.rev += item.lineTotalPaise
        if (acc.lastSold == null || entry.recordedAt > acc.lastSold!!) acc.lastSold = entry.recordedAt
      }
      if (entry.recordedAt >= thirtyDaysAgo) {
        val acc = slowAcc.getOrPut(item.productId) { Accum(name = item.productNameSnapshot, unit = item.productUnitSnapshot) }
        acc.qty += item.quantity
        acc.rev += item.lineTotalPaise
        if (acc.lastSold == null || entry.recordedAt > acc.lastSold!!) acc.lastSold = entry.recordedAt
      } else {
        val acc = slowAcc.getOrPut(item.productId) { Accum(name = item.productNameSnapshot, unit = item.productUnitSnapshot) }
        if (acc.lastSold == null || entry.recordedAt > acc.lastSold!!) acc.lastSold = entry.recordedAt
      }
    }

    val topSelling =
      periodAcc.entries
        .map { (productId, acc) ->
          val prod = productMap[productId]
          val isTracked =
            prod?.let { StockTrackingMode.fromStorageValue(it.stockTrackingMode) == StockTrackingMode.TRACKED }
              ?: false
          ProductMovementRow(
            productId = productId,
            name = prod?.name ?: acc.name,
            unit = prod?.unit ?: acc.unit,
            isTracked = isTracked,
            currentStock = if (isTracked) stockByProduct[productId] ?: 0 else null,
            quantitySold = acc.qty,
            recordedRevenuePaise = acc.rev,
            lastSoldAtMs = acc.lastSold,
          )
        }
        .sortedWith(compareByDescending<ProductMovementRow> { it.quantitySold }.thenByDescending { it.recordedRevenuePaise })
        .take(10)

    val slowMoving =
      activeProducts
        .map { prod ->
          val acc = slowAcc[prod.id]
          val isTracked =
            StockTrackingMode.fromStorageValue(prod.stockTrackingMode) == StockTrackingMode.TRACKED
          ProductMovementRow(
            productId = prod.id,
            name = prod.name,
            unit = prod.unit,
            isTracked = isTracked,
            currentStock = if (isTracked) stockByProduct[prod.id] ?: 0 else null,
            quantitySold = acc?.qty ?: 0,
            recordedRevenuePaise = acc?.rev ?: 0L,
            lastSoldAtMs = acc?.lastSold,
          )
        }
        .filter { it.quantitySold <= 2 }
        .sortedWith(
          compareBy<ProductMovementRow> { it.quantitySold }
            .thenBy { it.lastSoldAtMs ?: Long.MIN_VALUE }
            .thenBy { it.name.lowercase(indianLocale) }
        )
        .take(10)

    return topSelling to slowMoving
  }

  fun computeCustomerOutstandingRows(data: RawAnalyticsDataset): List<CustomerOutstandingRow> {
    val entriesByCustomer = data.udhaarEntries.filter { !it.sync.isDeleted }.groupBy { it.customerId }
    return data.customers
      .filter { !it.sync.isDeleted }
      .map { customer ->
        val entries = entriesByCustomer[customer.id].orEmpty()
        var debits = 0L
        var credits = 0L
        entries.forEach { e ->
          if (LedgerEntryType.fromStorageValue(e.entryType) == LedgerEntryType.DEBIT) {
            debits += e.amountPaise
          } else {
            credits += e.amountPaise
          }
        }
        val outstanding = customer.openingBalancePaise + debits - credits
        CustomerOutstandingRow(
          customerId = customer.id,
          name = customer.name,
          phone = customer.phone,
          outstandingPaise = outstanding,
          totalDebitsPaise = debits,
          totalCreditsPaise = credits,
        )
      }
      .sortedByDescending { it.outstandingPaise }
  }

  fun computeSupplierOutstandingRows(data: RawAnalyticsDataset): List<SupplierOutstandingRow> {
    val purchasesBySupplier = data.purchases.filter { !it.sync.isDeleted }.groupBy { it.supplierId }
    val paymentsBySupplier = data.supplierPayments.filter { !it.sync.isDeleted }.groupBy { it.supplierId }
    return data.suppliers
      .filter { !it.sync.isDeleted }
      .map { supplier ->
        val confirmedTotal =
          purchasesBySupplier[supplier.id]
            .orEmpty()
            .filter { PurchaseStatus.fromStorageValue(it.status) == PurchaseStatus.CONFIRMED }
            .sumOf { it.totalAmountPaise }
        val paidNet =
          paymentsBySupplier[supplier.id].orEmpty().sumOf { p ->
            if (SupplierPaymentType.fromStorageValue(p.entryType) == SupplierPaymentType.PAYMENT)
              p.amountPaise
            else -p.amountPaise
          }
        val outstanding = supplier.openingBalancePaise + confirmedTotal - paidNet
        SupplierOutstandingRow(
          supplierId = supplier.id,
          name = supplier.name,
          phone = supplier.phone,
          outstandingPaise = outstanding,
          confirmedPurchasesPaise = confirmedTotal,
          totalPaidNetPaise = paidNet,
        )
      }
      .sortedByDescending { it.outstandingPaise }
  }

  fun buildRecentTransactions(
    data: RawAnalyticsDataset,
    limit: Int = 8,
  ): List<RecentTransactionItem> {
    val customerNames = data.customers.associate { it.id to it.name }
    val supplierNames = data.suppliers.associate { it.id to it.name }
    val items = mutableListOf<RecentTransactionItem>()

    data.quickSales
      .filter { !it.sync.isDeleted && QuickSaleStatus.fromStorageValue(it.status) == QuickSaleStatus.COMPLETED }
      .forEach { qs ->
        items.add(
          RecentTransactionItem(
            id = "qs_${qs.id}",
            type = RecentTransactionType.QUICK_SALE,
            title = "Quick Sale ${qs.transactionCode}",
            subtitle = "${qs.itemCount} item(s) · Qty ${qs.totalQuantity}",
            amountPaise = qs.totalAmountPaise,
            timestampMs = qs.recordedAt,
            isIncomingMoney = true,
          )
        )
      }

    data.udhaarEntries
      .filter { !it.sync.isDeleted && !it.isReversed }
      .forEach { u ->
        val isCredit = LedgerEntryType.fromStorageValue(u.entryType) == LedgerEntryType.CREDIT
        val cName = customerNames[u.customerId] ?: "Customer"
        items.add(
          RecentTransactionItem(
            id = "ud_${u.id}",
            type = if (isCredit) RecentTransactionType.UDHAAR_PAYMENT else RecentTransactionType.UDHAAR_DEBIT,
            title = if (isCredit) "Payment · $cName" else "Udhaar · $cName",
            subtitle =
              buildString {
                append(LedgerEntryKind.fromStorageValue(u.entryKind).label)
                PaymentMethod.fromStorageValue(u.paymentMode)?.let { append(" · ${it.label}") }
              },
            amountPaise = u.amountPaise,
            timestampMs = u.recordedAt,
            isIncomingMoney = isCredit,
            targetCustomerId = u.customerId,
          )
        )
      }

    data.purchases
      .filter { !it.sync.isDeleted && PurchaseStatus.fromStorageValue(it.status) == PurchaseStatus.CONFIRMED }
      .forEach { p ->
        items.add(
          RecentTransactionItem(
            id = "pur_${p.id}",
            type = RecentTransactionType.PURCHASE,
            title = "Purchase · ${p.supplierName}",
            subtitle = p.invoiceNumber.ifBlank { "Confirmed Bill" },
            amountPaise = p.totalAmountPaise,
            timestampMs = p.purchasedAt,
            isIncomingMoney = false,
            targetPurchaseId = p.id,
            targetSupplierId = p.supplierId,
          )
        )
      }

    data.supplierPayments
      .filter {
        !it.sync.isDeleted &&
          !it.isReversed &&
          SupplierPaymentType.fromStorageValue(it.entryType) == SupplierPaymentType.PAYMENT
      }
      .forEach { sp ->
        val sName = supplierNames[sp.supplierId] ?: "Supplier"
        items.add(
          RecentTransactionItem(
            id = "sp_${sp.id}",
            type = RecentTransactionType.SUPPLIER_PAYMENT,
            title = "Paid · $sName",
            subtitle = PaymentMethod.fromStorageValue(sp.paymentMode)?.label ?: sp.paymentMode,
            amountPaise = sp.amountPaise,
            timestampMs = sp.paidAt,
            isIncomingMoney = false,
            targetSupplierId = sp.supplierId,
          )
        )
      }

    return items.sortedByDescending { it.timestampMs }.take(limit)
  }

  private fun buildChartSeries(
    data: RawAnalyticsDataset,
    period: ReportPeriod,
    nowMs: Long,
    timeZone: TimeZone,
  ): List<PeriodChartPoint> {
    val buckets = mutableListOf<Triple<String, Long, Long>>()
    when (period) {
      ReportPeriod.DAILY -> {
        val fmt = SimpleDateFormat("EEE", indianLocale).apply { this.timeZone = timeZone }
        for (i in 6 downTo 0) {
          val cal = calendarAt(nowMs, timeZone).apply { add(Calendar.DAY_OF_YEAR, -i) }
          val (s, e) = dayBounds(cal)
          buckets.add(Triple(fmt.format(Date(s)), s, e))
        }
      }
      ReportPeriod.WEEKLY -> {
        val fmt = SimpleDateFormat("dd MMM", indianLocale).apply { this.timeZone = timeZone }
        for (i in 5 downTo 0) {
          val cal = calendarAt(nowMs, timeZone).apply { add(Calendar.WEEK_OF_YEAR, -i) }
          val (s, e) = weekBounds(cal)
          buckets.add(Triple(fmt.format(Date(s)), s, e))
        }
      }
      ReportPeriod.MONTHLY -> {
        val fmt = SimpleDateFormat("MMM", indianLocale).apply { this.timeZone = timeZone }
        for (i in 5 downTo 0) {
          val cal = calendarAt(nowMs, timeZone).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, -i)
          }
          val (s, e) = monthBounds(cal)
          buckets.add(Triple(fmt.format(Date(s)), s, e))
        }
      }
      ReportPeriod.YEARLY -> {
        val fmt = SimpleDateFormat("yyyy", indianLocale).apply { this.timeZone = timeZone }
        for (i in 3 downTo 0) {
          val cal = calendarAt(nowMs, timeZone).apply {
            set(Calendar.DAY_OF_YEAR, 1)
            add(Calendar.YEAR, -i)
          }
          val (s, e) = yearBounds(cal)
          buckets.add(Triple(fmt.format(Date(s)), s, e))
        }
      }
    }

    return buckets.map { (label, s, e) ->
      val salesTotal = computeRecordedSalesBreakdown(data, s, e).totalRecordedSalesPaise
      val purchaseTotal =
        data.purchases
          .filter {
            !it.sync.isDeleted &&
              PurchaseStatus.fromStorageValue(it.status) == PurchaseStatus.CONFIRMED &&
              it.purchasedAt in s..e
          }
          .sumOf { it.totalAmountPaise }
      PeriodChartPoint(label = label, recordedSalesPaise = salesTotal, purchasesPaise = purchaseTotal)
    }
  }

  fun periodBounds(
    period: ReportPeriod,
    nowMs: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): Pair<Long, Long> {
    val cal = calendarAt(nowMs, timeZone)
    return when (period) {
      ReportPeriod.DAILY -> dayBounds(cal)
      ReportPeriod.WEEKLY -> weekBounds(cal)
      ReportPeriod.MONTHLY -> monthBounds(cal)
      ReportPeriod.YEARLY -> yearBounds(cal)
    }
  }

  private fun formatPeriodTitle(
    period: ReportPeriod,
    startMs: Long,
    timeZone: TimeZone,
  ): String {
    val pattern =
      when (period) {
        ReportPeriod.DAILY -> "dd MMM yyyy"
        ReportPeriod.WEEKLY -> "'Week of' dd MMM yyyy"
        ReportPeriod.MONTHLY -> "MMMM yyyy"
        ReportPeriod.YEARLY -> "yyyy"
      }
    return SimpleDateFormat(pattern, indianLocale).apply { this.timeZone = timeZone }.format(Date(startMs))
  }

  private fun calendarAt(ms: Long, timeZone: TimeZone): Calendar =
    Calendar.getInstance(timeZone, indianLocale).apply {
      firstDayOfWeek = Calendar.MONDAY
      timeInMillis = ms
    }

  private fun startOfDay(cal: Calendar) {
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
  }

  private fun endOfDay(cal: Calendar) {
    cal.set(Calendar.HOUR_OF_DAY, 23)
    cal.set(Calendar.MINUTE, 59)
    cal.set(Calendar.SECOND, 59)
    cal.set(Calendar.MILLISECOND, 999)
  }

  private fun dayBounds(cal: Calendar): Pair<Long, Long> {
    val s = (cal.clone() as Calendar).apply { startOfDay(this) }.timeInMillis
    val e = (cal.clone() as Calendar).apply { endOfDay(this) }.timeInMillis
    return s to e
  }

  private fun weekBounds(cal: Calendar): Pair<Long, Long> {
    val sCal = (cal.clone() as Calendar).apply {
      firstDayOfWeek = Calendar.MONDAY
      set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
      startOfDay(this)
    }
    val eCal = (sCal.clone() as Calendar).apply {
      add(Calendar.DAY_OF_YEAR, 6)
      endOfDay(this)
    }
    return sCal.timeInMillis to eCal.timeInMillis
  }

  private fun monthBounds(cal: Calendar): Pair<Long, Long> {
    val sCal = (cal.clone() as Calendar).apply {
      set(Calendar.DAY_OF_MONTH, 1)
      startOfDay(this)
    }
    val eCal = (sCal.clone() as Calendar).apply {
      set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
      endOfDay(this)
    }
    return sCal.timeInMillis to eCal.timeInMillis
  }

  private fun yearBounds(cal: Calendar): Pair<Long, Long> {
    val sCal = (cal.clone() as Calendar).apply {
      set(Calendar.MONTH, Calendar.JANUARY)
      set(Calendar.DAY_OF_MONTH, 1)
      startOfDay(this)
    }
    val eCal = (sCal.clone() as Calendar).apply {
      set(Calendar.MONTH, Calendar.DECEMBER)
      set(Calendar.DAY_OF_MONTH, 31)
      endOfDay(this)
    }
    return sCal.timeInMillis to eCal.timeInMillis
  }
}
