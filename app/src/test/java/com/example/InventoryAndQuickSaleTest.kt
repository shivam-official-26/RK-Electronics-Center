package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.ShopSettingsEntity
import com.example.data.model.CatalogResult
import com.example.data.model.ProductDraft
import com.example.data.model.QuickSaleDraft
import com.example.data.model.QuickSaleItemDraft
import com.example.data.model.QuickSaleStatus
import com.example.data.model.StockAlertStatus
import com.example.data.model.StockMovementType
import com.example.data.model.StockTrackingMode
import com.example.data.repository.OfflineFirstCatalogRepository
import com.example.data.repository.OfflineFirstInventoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InventoryAndQuickSaleTest {
  private val testDispatcher = StandardTestDispatcher()
  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var catalogRepo: OfflineFirstCatalogRepository
  private lateinit var inventoryRepo: OfflineFirstInventoryRepository

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    context = ApplicationProvider.getApplicationContext()
    db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()
    catalogRepo =
      OfflineFirstCatalogRepository(
        categoryDao = db.categoryDao(),
        productDao = db.productDao(),
        settingsDao = db.shopSettingsDao(),
      )
    inventoryRepo =
      OfflineFirstInventoryRepository(
        productDao = db.productDao(),
        quickSaleDao = db.quickSaleDao(),
        settingsDao = db.shopSettingsDao(),
      )
  }

  @After
  fun tearDown() {
    db.close()
    Dispatchers.resetMain()
  }

  private suspend fun setupCategory(): String {
    db.shopSettingsDao().upsertSettings(ShopSettingsEntity(deviceId = "rk-stock-test"))
    return (catalogRepo.createCategory("Components") as CatalogResult.Success).data.id
  }

  @Test
  fun not_tracked_products_are_never_zero_or_out_of_stock_or_alerted() = runTest {
    val catId = setupCategory()
    val untracked =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "Assorted Resistors Pack",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.NOT_TRACKED,
            openingStock = 99, // ignored because NOT_TRACKED
          )
        )
          as CatalogResult.Success)
        .data

    assertFalse(untracked.isTracked)
    assertNull(untracked.calculatedStock)
    assertEquals(StockAlertStatus.NOT_TRACKED, untracked.stockAlertStatus)
    assertEquals(0, db.dashboardCountsDao().observeOutOfStockCount().first())
    assertEquals(0, db.dashboardCountsDao().observeLowStockCount().first())
    assertEquals(0, db.productDao().getStockMovementsForProduct(untracked.id).size)

    // Manual movements must be rejected on NOT_TRACKED products
    assertTrue(inventoryRepo.recordStockAddition(untracked.id, 5) is CatalogResult.ValidationError)
    assertTrue(inventoryRepo.recordStockDeduction(untracked.id, 2) is CatalogResult.ValidationError)
    assertTrue(inventoryRepo.recordPhysicalCount(untracked.id, 10) is CatalogResult.ValidationError)
  }

  @Test
  fun tracked_stock_calculates_accurately_from_all_movement_types() = runTest {
    val catId = setupCategory()
    val product =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "12V 7A Relay",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.TRACKED,
            openingStock = 10,
            reorderLevel = 5,
          )
        )
          as CatalogResult.Success)
        .data
    assertEquals(10, product.calculatedStock)
    assertEquals(StockAlertStatus.IN_STOCK, product.stockAlertStatus)

    // +15 -> 25
    val afterAdd = (inventoryRepo.recordStockAddition(product.id, 15, "Restock") as CatalogResult.Success).data
    assertEquals(25, afterAdd)

    // -4 -> 21
    val afterDeduct = (inventoryRepo.recordStockDeduction(product.id, 4, "Damaged") as CatalogResult.Success).data
    assertEquals(21, afterDeduct)

    // Physical count = 18 -> records delta -3
    val afterCount = (inventoryRepo.recordPhysicalCount(product.id, 18, "Audit") as CatalogResult.Success).data
    assertEquals(18, afterCount)
    assertEquals(18, catalogRepo.getProductOnce(product.id)!!.calculatedStock)

    val countMovement =
      db.productDao().getStockMovementsForProduct(product.id)
        .first { it.movementType == StockMovementType.PHYSICAL_COUNT.storageValue }
    assertEquals(21, countMovement.previousQuantity)
    assertEquals(18, countMovement.countedQuantity)
    assertEquals(-3, countMovement.quantityDelta)

    // Check low stock alert boundary: deduct 13 -> 5 (== reorderLevel -> LOW_STOCK)
    inventoryRepo.recordStockDeduction(product.id, 13, "Counter")
    val lowProduct = catalogRepo.getProductOnce(product.id)!!
    assertEquals(5, lowProduct.calculatedStock)
    assertEquals(StockAlertStatus.LOW_STOCK, lowProduct.stockAlertStatus)
    assertEquals(1, db.dashboardCountsDao().observeLowStockCount().first())
    assertEquals(0, db.dashboardCountsDao().observeOutOfStockCount().first())

    // Deduct 5 -> 0 (OUT_OF_STOCK)
    inventoryRepo.recordStockDeduction(product.id, 5, "Sold out")
    val outProduct = catalogRepo.getProductOnce(product.id)!!
    assertEquals(0, outProduct.calculatedStock)
    assertEquals(StockAlertStatus.OUT_OF_STOCK, outProduct.stockAlertStatus)
    assertEquals(0, db.dashboardCountsDao().observeLowStockCount().first())
    assertEquals(1, db.dashboardCountsDao().observeOutOfStockCount().first())
  }

  @Test
  fun quick_stock_out_deducts_only_tracked_and_records_history_for_both() = runTest {
    val catId = setupCategory()
    val tracked =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "Bridge Rectifier DB107",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.TRACKED,
            openingStock = 20,
            reorderLevel = 4,
          )
        )
          as CatalogResult.Success)
        .data
    val untracked =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "Loose Heat Shrink Tubing",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.NOT_TRACKED,
          )
        )
          as CatalogResult.Success)
        .data

    // No customer, no GST, no invoice, optional price omitted on untracked item
    val sale =
      (inventoryRepo.recordQuickSale(
          QuickSaleDraft(
            items =
              listOf(
                QuickSaleItemDraft(productId = tracked.id, quantity = 6, unitPricePaise = 2500L),
                QuickSaleItemDraft(productId = untracked.id, quantity = 10, unitPricePaise = null),
              ),
            notes = "Walk-in repair technician",
          )
        )
          as CatalogResult.Success)
        .data

    assertTrue(sale.transactionCode.startsWith("QSO-"))
    assertEquals(QuickSaleStatus.COMPLETED, sale.status)
    assertEquals(2, sale.itemCount)
    assertEquals(16, sale.totalQuantity)
    assertTrue(sale.hasPricedItems)
    assertEquals(15000L, sale.totalAmountPaise)

    // Tracked deducted: 20 - 6 = 14
    assertEquals(14, catalogRepo.getProductOnce(tracked.id)!!.calculatedStock)

    // Untracked STILL null & zero stock movements
    assertNull(catalogRepo.getProductOnce(untracked.id)!!.calculatedStock)
    assertEquals(0, db.productDao().getStockMovementsForProduct(untracked.id).size)

    // Does NOT create any GST/invoice row in sales table
    assertEquals(0, db.dashboardCountsDao().observeSaleCount().first())
    assertEquals(1, db.dashboardCountsDao().observeCompletedQuickSaleCount().first())
    assertEquals(15000L, db.dashboardCountsDao().observeCompletedQuickSalesPaise().first())

    // Audit log created
    assertEquals(1, inventoryRepo.allAuditLogs.first().size)
    assertEquals("CREATED", inventoryRepo.allAuditLogs.first().single().action)
  }

  @Test
  fun quick_stock_out_undo_and_correction_preserve_exact_stock_and_audit_trail() = runTest {
    val catId = setupCategory()
    val tracked =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "16A Contactor",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.TRACKED,
            openingStock = 30,
          )
        )
          as CatalogResult.Success)
        .data
    val untracked =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "Cable Tie Bag",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.NOT_TRACKED,
          )
        )
          as CatalogResult.Success)
        .data

    // Sale 1: -5 tracked (30 -> 25), 2 untracked
    val sale1 =
      (inventoryRepo.recordQuickSale(
          QuickSaleDraft(
            items =
              listOf(
                QuickSaleItemDraft(productId = tracked.id, quantity = 5, unitPricePaise = 40000L),
                QuickSaleItemDraft(productId = untracked.id, quantity = 2),
              )
          )
        )
          as CatalogResult.Success)
        .data
    assertEquals(25, catalogRepo.getProductOnce(tracked.id)!!.calculatedStock)

    // Undo Sale 1 -> tracked restored to 30 via REVERSAL movement; untracked still 0 movements
    assertTrue(inventoryRepo.undoQuickSale(sale1.id, "Customer returned") is CatalogResult.Success)
    assertEquals(30, catalogRepo.getProductOnce(tracked.id)!!.calculatedStock)
    assertEquals(0, db.productDao().getStockMovementsForProduct(untracked.id).size)
    assertEquals(QuickSaleStatus.UNDONE, inventoryRepo.allQuickSales.first().single().status)
    assertEquals(0, db.dashboardCountsDao().observeCompletedQuickSaleCount().first())

    // Sale 2: -8 tracked (30 -> 22)
    val sale2 =
      (inventoryRepo.recordQuickSale(
          QuickSaleDraft(
            items = listOf(QuickSaleItemDraft(productId = tracked.id, quantity = 8))
          )
        )
          as CatalogResult.Success)
        .data
    assertEquals(22, catalogRepo.getProductOnce(tracked.id)!!.calculatedStock)

    // Correct Sale 2 from qty 8 -> qty 3:
    // Reverses +8 (22 -> 30) and applies -3 (30 -> 27)!
    val sale2Corrected =
      (inventoryRepo.correctQuickSale(
          originalQuickSaleId = sale2.id,
          newDraft =
            QuickSaleDraft(
              items = listOf(QuickSaleItemDraft(productId = tracked.id, quantity = 3))
            ),
          reason = "Entered 8 instead of 3",
        )
          as CatalogResult.Success)
        .data

    assertEquals(27, catalogRepo.getProductOnce(tracked.id)!!.calculatedStock)
    assertNotNull(sale2Corrected.replacesTransactionId)
    assertEquals(sale2.id, sale2Corrected.replacesTransactionId)

    val allHistory = inventoryRepo.allQuickSales.first()
    val originalUpdated = allHistory.first { it.id == sale2.id }
    assertEquals(QuickSaleStatus.CORRECTED, originalUpdated.status)
    assertEquals(sale2Corrected.id, originalUpdated.replacedByTransactionId)

    // Verify untracked item still has ZERO stock movements
    assertEquals(0, db.productDao().getStockMovementsForProduct(untracked.id).size)

    // Verify full audit trail (CREATED x2, UNDONE, CORRECTION_CREATED, CORRECTED = 5 logs)
    assertEquals(5, inventoryRepo.allAuditLogs.first().size)
  }

  @Test
  fun switch_not_tracked_to_tracked_records_explicit_counted_stock() = runTest {
    val catId = setupCategory()
    val item =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "Toggle Switch DPDT",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.NOT_TRACKED,
          )
        )
          as CatalogResult.Success)
        .data
    assertNull(item.calculatedStock)

    val newStock =
      (inventoryRepo.switchToTrackedMode(
          productId = item.id,
          initialStock = 14,
          reorderLevel = 3,
          note = "Initial shelf count",
        )
          as CatalogResult.Success)
        .data
    assertEquals(14, newStock)

    val reloaded = catalogRepo.getProductOnce(item.id)!!
    assertTrue(reloaded.isTracked)
    assertEquals(14, reloaded.calculatedStock)
    assertEquals(3, reloaded.reorderLevel)
    assertEquals(StockAlertStatus.IN_STOCK, reloaded.stockAlertStatus)
  }
}
