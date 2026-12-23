package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.export.LocalBackupManager
import com.example.data.export.ReportExporter
import com.example.data.local.AppDatabase
import com.example.data.local.SyncMetadata
import com.example.data.local.SyncState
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
import com.example.data.model.BackupActionResult
import com.example.data.model.CsvExportSection
import com.example.data.model.ReportPeriod
import com.example.data.repository.AnalyticsCalculator
import com.example.data.repository.RawAnalyticsDataset
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReportsAndBackupTest {

  private val utc = TimeZone.getTimeZone("UTC")

  private fun epoch(year: Int, month1Based: Int, day: Int, hour: Int = 12): Long =
    Calendar.getInstance(utc).apply {
      set(Calendar.YEAR, year)
      set(Calendar.MONTH, month1Based - 1)
      set(Calendar.DAY_OF_MONTH, day)
      set(Calendar.HOUR_OF_DAY, hour)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }.timeInMillis

  private fun sampleDataset(): Pair<RawAnalyticsDataset, Long> {
    // Reference "now": 15 Dec 2026 12:00 UTC
    val now = epoch(2026, 12, 15, 12)
    val todayMorning = epoch(2026, 12, 15, 9)
    val yesterday = epoch(2026, 12, 14, 11)
    val lastMonth = epoch(2026, 11, 20, 10)
    val lastYear = epoch(2025, 6, 10, 10)

    val categories =
      listOf(
        CategoryEntity(id = "cat_1", name = "Soldering"),
        CategoryEntity(id = "cat_2", name = "Wires"),
        CategoryEntity(id = "cat_arch", name = "Old", isArchived = true),
      )

    val products =
      listOf(
        ProductEntity(
          id = "p_tracked_low",
          name = "Soldering Iron 25W",
          categoryId = "cat_1",
          unit = "PCS",
          purchasePricePaise = 15000L, // ₹150
          sellingPricePaise = 25000L, // ₹250
          stockTrackingMode = "TRACKED",
          reorderLevel = 5,
        ),
        ProductEntity(
          id = "p_tracked_ok",
          name = "Multimeter DT830D",
          categoryId = "cat_1",
          unit = "PCS",
          purchasePricePaise = 20000L, // ₹200
          sellingPricePaise = 35000L, // ₹350
          stockTrackingMode = "TRACKED",
          reorderLevel = 2,
        ),
        ProductEntity(
          id = "p_untracked",
          name = "Heat Shrink Tube",
          categoryId = "cat_2",
          unit = "MTR",
          purchasePricePaise = 0L, // no cost set
          sellingPricePaise = 2000L,
          stockTrackingMode = "NOT_TRACKED",
          reorderLevel = 10,
        ),
        ProductEntity(
          id = "p_nocost",
          name = "Loose Screw Pack",
          categoryId = "cat_2",
          unit = "PKT",
          purchasePricePaise = 0L,
          sellingPricePaise = 5000L,
          stockTrackingMode = "TRACKED",
          reorderLevel = 2,
        ),
      )

    val stockMovements =
      listOf(
        // p_tracked_low: +10 - 6 = 4 (<= reorder 5 -> LOW STOCK)
        StockMovementEntity(id = "sm1", productId = "p_tracked_low", movementType = "OPENING", quantityDelta = 10, recordedAt = lastMonth),
        StockMovementEntity(id = "sm2", productId = "p_tracked_low", movementType = "OUT", quantityDelta = -6, recordedAt = todayMorning),
        // p_tracked_ok: +12 - 2 = 10 (healthy)
        StockMovementEntity(id = "sm3", productId = "p_tracked_ok", movementType = "OPENING", quantityDelta = 12, recordedAt = lastMonth),
        StockMovementEntity(id = "sm4", productId = "p_tracked_ok", movementType = "OUT", quantityDelta = -2, recordedAt = yesterday),
        // p_nocost: +5 (tracked, missing cost)
        StockMovementEntity(id = "sm5", productId = "p_nocost", movementType = "OPENING", quantityDelta = 5, recordedAt = lastMonth),
      )

    val priceHistory =
      listOf(
        // Historical cost of p_tracked_low before today's sale was ₹140 (overrides product current ₹150)
        PurchasePriceHistoryEntity(id = "ph1", productId = "p_tracked_low", pricePaise = 14000L, recordedAt = lastMonth),
      )

    val quickSales =
      listOf(
        // Today completed: ₹1000
        QuickSaleEntity(
          id = "qs_today",
          transactionCode = "QS-001",
          status = "COMPLETED",
          totalAmountPaise = 100000L,
          hasPricedItems = true,
          itemCount = 2,
          totalQuantity = 5,
          recordedAt = todayMorning,
        ),
        // Today undone -> MUST be excluded from recorded sales & profit
        QuickSaleEntity(
          id = "qs_undone",
          transactionCode = "QS-002",
          status = "UNDONE",
          totalAmountPaise = 99999L,
          hasPricedItems = true,
          itemCount = 1,
          totalQuantity = 1,
          recordedAt = todayMorning,
        ),
        // Last month completed: ₹700
        QuickSaleEntity(
          id = "qs_last_month",
          transactionCode = "QS-003",
          status = "COMPLETED",
          totalAmountPaise = 70000L,
          hasPricedItems = true,
          itemCount = 1,
          totalQuantity = 2,
          recordedAt = lastMonth,
        ),
      )

    val quickSaleItems =
      listOf(
        // 4 * ₹250 = ₹1000 (cost ₹140 * 4 = ₹560 -> profit ₹440)
        QuickSaleItemEntity(
          id = "qsi1",
          quickSaleId = "qs_today",
          productId = "p_tracked_low",
          productNameSnapshot = "Soldering Iron 25W",
          productUnitSnapshot = "PCS",
          wasTracked = true,
          quantity = 4,
          unitPricePaise = 25000L,
          lineTotalPaise = 100000L,
        ),
        // 1 unpriced untracked item -> MUST be skipped from gross profit
        QuickSaleItemEntity(
          id = "qsi2",
          quickSaleId = "qs_today",
          productId = "p_untracked",
          productNameSnapshot = "Heat Shrink Tube",
          productUnitSnapshot = "MTR",
          wasTracked = false,
          quantity = 1,
          unitPricePaise = null,
          lineTotalPaise = null,
        ),
        // Item on undone sale -> MUST be ignored
        QuickSaleItemEntity(
          id = "qsi3",
          quickSaleId = "qs_undone",
          productId = "p_tracked_ok",
          productNameSnapshot = "Multimeter DT830D",
          productUnitSnapshot = "PCS",
          wasTracked = true,
          quantity = 5,
          unitPricePaise = 35000L,
          lineTotalPaise = 175000L,
        ),
        // Last month: 2 * ₹350 = ₹700 (cost ₹200 * 2 = ₹400 -> profit ₹300)
        QuickSaleItemEntity(
          id = "qsi4",
          quickSaleId = "qs_last_month",
          productId = "p_tracked_ok",
          productNameSnapshot = "Multimeter DT830D",
          productUnitSnapshot = "PCS",
          wasTracked = true,
          quantity = 2,
          unitPricePaise = 35000L,
          lineTotalPaise = 70000L,
        ),
      )

    val customers =
      listOf(
        CustomerEntity(id = "c1", name = "Sharma Repairs", phone = "9876543210", openingBalancePaise = 10000L),
        CustomerEntity(id = "c2", name = "Verma Electricals", phone = "9123456789", openingBalancePaise = 0L),
      )

    val udhaarEntries =
      listOf(
        // Yesterday credit sale to c1: 2 * ₹350 = ₹700
        UdhaarEntryEntity(
          id = "u1",
          customerId = "c1",
          entryType = "DEBIT",
          entryKind = "PRODUCT_CREDIT_SALE",
          amountPaise = 70000L,
          recordedAt = yesterday,
        ),
        // Today UPI payment from c1: ₹300 -> c1 outstanding = 100 + 700 - 300 = ₹500
        UdhaarEntryEntity(
          id = "u2",
          customerId = "c1",
          entryType = "CREDIT",
          entryKind = "PAYMENT",
          amountPaise = 30000L,
          paymentMode = "UPI",
          recordedAt = todayMorning,
        ),
        // Reversed payment -> excluded from active collections
        UdhaarEntryEntity(
          id = "u3",
          customerId = "c1",
          entryType = "CREDIT",
          entryKind = "PAYMENT",
          amountPaise = 5000L,
          paymentMode = "CASH",
          isReversed = true,
          recordedAt = todayMorning,
        ),
        // Reversal debit offsetting u3 so net balance remains ₹500
        UdhaarEntryEntity(
          id = "u4",
          customerId = "c1",
          entryType = "DEBIT",
          entryKind = "REVERSAL",
          amountPaise = 5000L,
          referenceEntryId = "u3",
          recordedAt = todayMorning,
        ),
        // Last year billed sale for yearly check
        UdhaarEntryEntity(
          id = "u5",
          customerId = "c2",
          entryType = "DEBIT",
          entryKind = "MANUAL_DEBIT",
          amountPaise = 20000L,
          recordedAt = lastYear,
        ),
      )

    val udhaarSaleItems =
      listOf(
        UdhaarSaleItemEntity(
          id = "ui1",
          udhaarEntryId = "u1",
          customerId = "c1",
          productId = "p_tracked_ok",
          productNameSnapshot = "Multimeter DT830D",
          productUnitSnapshot = "PCS",
          wasTracked = true,
          quantity = 2,
          unitPricePaise = 35000L,
          lineTotalPaise = 70000L,
        )
      )

    val suppliers =
      listOf(
        SupplierEntity(id = "s1", name = "Bharat Parts Co", phone = "9988776655", openingBalancePaise = 50000L),
      )

    val purchases =
      listOf(
        // Confirmed purchase this month: ₹1500
        PurchaseEntity(
          id = "pur1",
          supplierId = "s1",
          supplierName = "Bharat Parts Co",
          invoiceNumber = "INV-101",
          status = "CONFIRMED",
          totalAmountPaise = 150000L,
          purchasedAt = yesterday,
        ),
        // Draft purchase -> MUST be ignored in totals & supplier balance
        PurchaseEntity(
          id = "pur_draft",
          supplierId = "s1",
          supplierName = "Bharat Parts Co",
          invoiceNumber = "DRAFT-1",
          status = "DRAFT",
          totalAmountPaise = 88888L,
          purchasedAt = todayMorning,
        ),
      )

    val purchaseItems =
      listOf(
        PurchaseItemEntity(
          id = "pi1",
          purchaseId = "pur1",
          productId = "p_tracked_ok",
          productNameSnapshot = "Multimeter DT830D",
          productUnitSnapshot = "PCS",
          wasTracked = true,
          quantity = 5,
          unitRatePaise = 20000L,
          lineTotalPaise = 100000L,
        )
      )

    // Supplier payment ₹800 -> outstanding = 500 + 1500 - 800 = ₹1200
    val supplierPayments =
      listOf(
        SupplierPaymentEntity(
          id = "sp1",
          supplierId = "s1",
          purchaseId = "pur1",
          entryType = "PAYMENT",
          amountPaise = 80000L,
          paymentMode = "BANK",
          paidAt = todayMorning,
        )
      )

    val billedSales =
      listOf(
        SaleEntity(
          id = "sale_1",
          invoiceNumber = "BILL-1",
          totalAmountPaise = 50000L,
          paidAmountPaise = 50000L,
          soldAt = todayMorning,
        )
      )

    val dataset =
      RawAnalyticsDataset(
        categories = categories,
        products = products,
        stockMovements = stockMovements,
        priceHistory = priceHistory,
        quickSales = quickSales,
        quickSaleItems = quickSaleItems,
        sales = billedSales,
        customers = customers,
        udhaarEntries = udhaarEntries,
        udhaarSaleItems = udhaarSaleItems,
        suppliers = suppliers,
        purchases = purchases,
        purchaseItems = purchaseItems,
        supplierPayments = supplierPayments,
      )
    return dataset to now
  }

  @Test
  fun `dashboard metrics match underlying transaction records exactly`() {
    val (data, now) = sampleDataset()
    val dash = AnalyticsCalculator.computeDashboard(data, now, utc)

    assertEquals(4, dash.totalProducts)
    assertEquals(2, dash.totalCategories) // archived excluded
    assertEquals(3, dash.trackedProducts)
    assertEquals(1, dash.untrackedProducts)
    assertEquals(1, dash.lowStockCount) // only p_tracked_low (4 <= 5)
    assertEquals(0, dash.outOfStockCount) // NOT_TRACKED never counted as out of stock

    // Today recorded sales = QS-001 (₹1000) + BILL-1 (₹500); QS-002 UNDONE excluded
    assertEquals(150000L, dash.todayRecordedSalesPaise)
    assertEquals(2, dash.todaySalesCount)

    // Month recorded sales = Today (₹1500) + Yesterday credit sale (₹700)
    assertEquals(220000L, dash.monthRecordedSalesPaise)
    assertEquals(3, dash.monthSalesCount)

    // Customer outstanding = c1 (₹500) + c2 (₹200) = ₹700
    assertEquals(70000L, dash.customerUdhaarDuePaise)
    // Supplier outstanding = s1 (500 + 1500 - 800 = ₹1200; draft excluded)
    assertEquals(120000L, dash.supplierOutstandingPaise)

    assertEquals(1, dash.lowStockPreview.size)
    assertEquals("Soldering Iron 25W", dash.lowStockPreview.first().name)
    assertTrue(dash.recentTransactions.isNotEmpty())
    assertTrue(dash.recentTransactions.first().timestampMs >= dash.recentTransactions.last().timestampMs)
  }

  @Test
  fun `monthly and yearly reports calculate gross profit, stock valuation, movement, and collections accurately`() {
    val (data, now) = sampleDataset()
    val monthly = AnalyticsCalculator.computeReport(data, ReportPeriod.MONTHLY, now, utc)

    assertEquals(220000L, monthly.recordedSales.totalRecordedSalesPaise)
    assertEquals(100000L, monthly.recordedSales.quickSalesPaise)
    assertEquals(70000L, monthly.recordedSales.creditSalesPaise)
    assertEquals(50000L, monthly.recordedSales.billedSalesPaise)
    assertEquals(150000L, monthly.confirmedPurchasesPaise)
    assertEquals(1, monthly.confirmedPurchasesCount) // DRAFT excluded

    // Customer active payment collection in Dec: only UPI ₹300 (reversed ₹50 excluded)
    assertEquals(30000L, monthly.customerPaymentsCollectedPaise)
    assertEquals(1, monthly.customerPaymentsCount)
    assertEquals("UPI", monthly.customerCollectionsByMode.single().modeLabel)

    // Gross profit in Dec:
    //  p_tracked_low: 4 * (250 - 140 historical cost) = ₹440
    //  p_tracked_ok:  2 * (350 - 200 purchase cost)   = ₹300
    //  Total = ₹740 profit on ₹1700 revenue (₹1000 + ₹700); 1 unpriced untracked skipped!
    assertTrue(monthly.grossProfit.hasReliableData)
    assertEquals(170000L, monthly.grossProfit.revenueWithKnownCostPaise)
    assertEquals(96000L, monthly.grossProfit.costOfGoodsSoldPaise)
    assertEquals(74000L, monthly.grossProfit.estimatedGrossProfitPaise)
    assertEquals(2, monthly.grossProfit.includedItemCount)
    assertEquals(1, monthly.grossProfit.excludedItemCount)

    // Stock valuation (TRACKED only):
    //  p_tracked_low: 4 * ₹150 = ₹600 cost, 4 * ₹250 = ₹1000 retail
    //  p_tracked_ok: 10 * ₹200 = ₹2000 cost, 10 * ₹350 = ₹3500 retail
    //  p_nocost: 5 units, no cost set -> missingCostCount = 1, retail = 5 * ₹50 = ₹250
    val sv = monthly.stockValuation
    assertEquals(3, sv.trackedProductCount)
    assertEquals(1, sv.untrackedProductCount)
    assertEquals(19, sv.totalTrackedUnitsOnHand)
    assertEquals(260000L, sv.totalCostValuationPaise)
    assertEquals(475000L, sv.totalRetailValuationPaise)
    assertEquals(1, sv.trackedMissingCostCount)

    // Top-selling in Dec: Soldering Iron 25W (4 pcs) ahead of Multimeter (2 pcs)
    assertEquals("Soldering Iron 25W", monthly.topSellingProducts.first().name)
    assertEquals(4, monthly.topSellingProducts.first().quantitySold)
    assertEquals("Multimeter DT830D", monthly.topSellingProducts[1].name)
    assertEquals(2, monthly.topSellingProducts[1].quantitySold)

    // Untracked product in slow-moving MUST show null stock (never 0)
    val untrackedSlow = monthly.slowMovingProducts.firstOrNull { it.productId == "p_untracked" }
    assertNull(untrackedSlow?.currentStock)

    // Yearly report includes last month's ₹700 quick sale too -> ₹2900 total
    val yearly = AnalyticsCalculator.computeReport(data, ReportPeriod.YEARLY, now, utc)
    assertEquals(290000L, yearly.recordedSales.totalRecordedSalesPaise)
  }

  @Test
  fun `CSV export includes disclaimer and accurate values`() {
    val (data, now) = sampleDataset()
    val monthly = AnalyticsCalculator.computeReport(data, ReportPeriod.MONTHLY, now, utc)
    val csv = ReportExporter.generateCsv(monthly, CsvExportSection.FULL_SUMMARY, "RK Electronics Center")

    assertTrue(csv.contains("not necessarily total shop turnover"))
    assertTrue(csv.contains("2200.00"))
    assertTrue(csv.contains("1500.00"))
    assertTrue(csv.contains("740.00"))
  }

  @Test
  fun `local JSON backup verifies checksum, detects tampering, and restores idempotently`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val sourceDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val targetDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    try {
      sourceDb.categoryDao().upsertCategory(CategoryEntity(id = "cat_b", name = "Cables"))
      sourceDb.productDao().upsertProduct(
        ProductEntity(
          id = "prod_b",
          name = "Copper Wire 1mm",
          categoryId = "cat_b",
          purchasePricePaise = 5000L,
          sellingPricePaise = 8000L,
          stockTrackingMode = "TRACKED",
          sync = SyncMetadata(syncState = SyncState.LOCAL_ONLY),
        )
      )
      sourceDb.productDao().insertStockMovement(
        StockMovementEntity(
          id = "mov_b",
          productId = "prod_b",
          movementType = "OPENING",
          quantityDelta = 25,
          recordedAt = 1000L,
        )
      )
      sourceDb.customerDao().upsertCustomer(
        CustomerEntity(id = "cust_b", name = "Raju Tech", openingBalancePaise = 10000L)
      )
      sourceDb.udhaarDao().insertEntry(
        UdhaarEntryEntity(
          id = "udh_b",
          customerId = "cust_b",
          entryType = "DEBIT",
          entryKind = "MANUAL_DEBIT",
          amountPaise = 20000L,
          recordedAt = 2000L,
        )
      )

      val backupJson = LocalBackupManager(sourceDb).createBackupJson()
      val targetManager = LocalBackupManager(targetDb)

      val preview = targetManager.inspectBackupJson(backupJson).getOrThrow()
      assertTrue(preview.checksumValid)
      assertEquals(1, preview.productsCount)
      assertEquals(1, preview.udhaarEntriesCount)

      // Tampering MUST fail checksum validation
      val tampered = backupJson.replace("Copper Wire 1mm", "Altered Item")
      val tamperedPreview = targetManager.inspectBackupJson(tampered).getOrThrow()
      assertFalse(tamperedPreview.checksumValid)
      val rejected = targetManager.restoreBackup(tamperedPreview)
      assertTrue(rejected is BackupActionResult.Error)

      // Valid restore succeeds & re-restore is idempotent (no duplicate stock or udhaar entries!)
      val firstRestore = targetManager.restoreBackup(preview)
      assertTrue(firstRestore is BackupActionResult.Success)
      assertEquals(25, targetDb.productDao().getCalculatedStockForProduct("prod_b"))
      assertEquals(1, targetDb.udhaarDao().getEntriesForCustomerChronological("cust_b").size)

      val secondRestore = targetManager.restoreBackup(preview)
      assertTrue(secondRestore is BackupActionResult.Success)
      assertEquals(25, targetDb.productDao().getCalculatedStockForProduct("prod_b"))
      assertEquals(1, targetDb.udhaarDao().getEntriesForCustomerChronological("cust_b").size)
    } finally {
      sourceDb.close()
      targetDb.close()
    }
  }
}
