package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.ShopSettingsEntity
import com.example.data.model.AttachmentFileType
import com.example.data.model.BillAttachmentDraft
import com.example.data.model.BillStorageProvider
import com.example.data.model.CatalogResult
import com.example.data.model.DriveSyncStatus
import com.example.data.model.PaymentMethod
import com.example.data.model.ProductDraft
import com.example.data.model.PurchaseDraft
import com.example.data.model.PurchaseItemDraft
import com.example.data.model.PurchaseResult
import com.example.data.model.PurchaseStatus
import com.example.data.model.StockTrackingMode
import com.example.data.model.SupplierDraft
import com.example.data.model.SupplierPaymentDraft
import com.example.data.model.SupplierPaymentType
import com.example.data.repository.OfflineFirstCatalogRepository
import com.example.data.repository.OfflineFirstPurchaseSupplierRepository
import com.example.data.repository.PurchaseCalculator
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
class PurchaseAndSupplierTest {
  private val testDispatcher = StandardTestDispatcher()
  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var catalogRepo: OfflineFirstCatalogRepository
  private lateinit var purchaseRepo: OfflineFirstPurchaseSupplierRepository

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
    purchaseRepo =
      OfflineFirstPurchaseSupplierRepository(
        supplierDao = db.supplierDao(),
        purchaseDao = db.purchaseDao(),
        paymentDao = db.supplierPaymentDao(),
        billDao = db.billAttachmentDao(),
        productDao = db.productDao(),
        settingsDao = db.shopSettingsDao(),
      )
  }

  @After
  fun tearDown() {
    db.close()
    Dispatchers.resetMain()
  }

  private suspend fun seedSettingsAndCategory(): String {
    db.shopSettingsDao().upsertSettings(ShopSettingsEntity(deviceId = "rk-purchase-test"))
    return (catalogRepo.createCategory("Switchgear") as CatalogResult.Success).data.id
  }

  @Test
  fun calculator_handles_item_discounts_proportional_gst_override_and_extra_charges() {
    // Line 1: 10 x ₹100.00 = ₹1,000.00, disc ₹100.00 -> taxable ₹900.00, GST 18% = ₹162.00
    // Line 2: 5 x ₹200.00 = ₹1,000.00, disc ₹0.00 -> taxable ₹1,000.00, GST 12% = ₹120.00
    // After item discounts = ₹1,900.00, raw tax sum = ₹282.00
    val items =
      listOf(
        PurchaseItemDraft(
          productId = "p1",
          quantity = 10,
          unitRatePaise = 10_000L,
          discountPaise = 10_000L,
          taxRatePercent = 18,
        ),
        PurchaseItemDraft(
          productId = "p2",
          quantity = 5,
          unitRatePaise = 20_000L,
          discountPaise = 0L,
          taxRatePercent = 12,
        ),
      )

    val noBillDisc =
      PurchaseCalculator.calculateTotals(
        items = items,
        overallDiscountPaise = 0L,
        billTaxOverridePaise = null,
        extraChargesPaise = 5_000L, // ₹50 freight
      )
    assertEquals(200_000L, noBillDisc.subtotalPaise)
    assertEquals(10_000L, noBillDisc.itemDiscountsPaise)
    assertEquals(190_000L, noBillDisc.taxableAmountPaise)
    assertEquals(28_200L, noBillDisc.taxAmountPaise)
    assertEquals(5_000L, noBillDisc.extraChargesPaise)
    assertEquals(223_200L, noBillDisc.totalAmountPaise)

    // Overall bill discount of ₹190.00 (10%) scales raw tax proportionally: ₹282.00 * 90% = ₹253.80
    val withOverallDisc =
      PurchaseCalculator.calculateTotals(
        items = items,
        overallDiscountPaise = 19_000L,
        billTaxOverridePaise = null,
        extraChargesPaise = 2_500L,
      )
    assertEquals(171_000L, withOverallDisc.taxableAmountPaise)
    assertEquals(25_380L, withOverallDisc.taxAmountPaise)
    assertEquals(198_880L, withOverallDisc.totalAmountPaise)

    // Explicit supplier bill tax override ignores proportional tax calculation
    val withTaxOverride =
      PurchaseCalculator.calculateTotals(
        items = items,
        overallDiscountPaise = 19_000L,
        billTaxOverridePaise = 25_400L,
        extraChargesPaise = 2_500L,
      )
    assertEquals(25_400L, withTaxOverride.taxAmountPaise)
    assertEquals(198_900L, withTaxOverride.totalAmountPaise)

    // Clamping: excessive item discount cannot make line taxable negative
    val clamped =
      PurchaseCalculator.calculateTotals(
        items =
          listOf(
            PurchaseItemDraft(
              productId = "p3",
              quantity = 2,
              unitRatePaise = 5_000L,
              discountPaise = 50_000L,
              taxRatePercent = 18,
            )
          ),
        overallDiscountPaise = 10_000L,
        extraChargesPaise = -500L,
      )
    assertEquals(10_000L, clamped.subtotalPaise)
    assertEquals(10_000L, clamped.itemDiscountsPaise)
    assertEquals(0L, clamped.taxableAmountPaise)
    assertEquals(0L, clamped.taxAmountPaise)
    assertEquals(0L, clamped.extraChargesPaise)
    assertEquals(0L, clamped.totalAmountPaise)
  }

  @Test
  fun draft_does_not_affect_stock_or_balance_and_confirm_adds_only_tracked_stock() = runTest {
    val catId = seedSettingsAndCategory()
    val tracked =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "32A MCB",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.TRACKED,
            openingStock = 4,
            purchasePricePaise = 12_000L,
          )
        ) as CatalogResult.Success)
        .data
    val untracked =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "Loose Screws Assorted",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.NOT_TRACKED,
            purchasePricePaise = 500L,
          )
        ) as CatalogResult.Success)
        .data
    val supplier =
      (purchaseRepo.saveSupplier(
          SupplierDraft(name = "Shree Electrical Distributors", openingBalancePaise = 10_000L)
        ) as PurchaseResult.Success)
        .data

    // Save as DRAFT
    val draftRes =
      purchaseRepo.savePurchase(
        PurchaseDraft(
          supplierId = supplier.id,
          invoiceNumber = "INV-101",
          items =
            listOf(
              PurchaseItemDraft(tracked.id, quantity = 6, unitRatePaise = 13_000L, taxRatePercent = 18),
              PurchaseItemDraft(untracked.id, quantity = 20, unitRatePaise = 500L, taxRatePercent = 0),
            ),
          confirmImmediately = false,
        )
      ) as PurchaseResult.Success

    assertEquals(PurchaseStatus.DRAFT.storageValue, draftRes.data.status)

    // Verify Draft changed neither stock nor supplier payable balance
    val stockAfterDraft = catalogRepo.allProducts.first().associateBy { it.id }
    assertEquals(4, stockAfterDraft[tracked.id]?.calculatedStock)
    assertNull(stockAfterDraft[untracked.id]?.calculatedStock)
    val supplierAfterDraft = purchaseRepo.allSuppliers.first().first { it.id == supplier.id }
    assertEquals(10_000L, supplierAfterDraft.outstandingPaise)
    assertEquals(0L, supplierAfterDraft.confirmedPurchasesPaise)
    assertEquals(1, supplierAfterDraft.draftPurchaseCount)

    // Confirm the purchase
    val confirmedRes = purchaseRepo.confirmPurchase(draftRes.data.id) as PurchaseResult.Success
    assertEquals(PurchaseStatus.CONFIRMED.storageValue, confirmedRes.data.status)

    // Tracked product stock increases from 4 -> 10; NOT_TRACKED remains null with 0 movements
    val stockAfterConfirm = catalogRepo.allProducts.first().associateBy { it.id }
    assertEquals(10, stockAfterConfirm[tracked.id]?.calculatedStock)
    assertNull(stockAfterConfirm[untracked.id]?.calculatedStock)
    val untrackedMovements = db.productDao().getStockMovementsForProduct(untracked.id)
    assertTrue(untrackedMovements.isEmpty())

    // Purchase price history appended for tracked item (₹130.00)
    val priceHistory = db.productDao().getPriceHistoryOnce(tracked.id)
    assertTrue(priceHistory.any { it.pricePaise == 13_000L })

    // Expected total: (6 * 13000) * 1.18 + (20 * 500) = 78000 + 14040 + 10000 = 102040 paise
    val supplierAfterConfirm = purchaseRepo.allSuppliers.first().first { it.id == supplier.id }
    assertEquals(102_040L, supplierAfterConfirm.confirmedPurchasesPaise)
    assertEquals(112_040L, supplierAfterConfirm.outstandingPaise)

    // Cancelling without reason fails
    val failCancel = purchaseRepo.cancelPurchase(draftRes.data.id, "   ")
    assertTrue(failCancel is PurchaseResult.ValidationError)

    // Cancelling with reason reverses ONLY tracked stock (10 -> 4) and clears payable
    val cancelRes = purchaseRepo.cancelPurchase(draftRes.data.id, "Duplicate bill entry")
    assertTrue(cancelRes is PurchaseResult.Success)
    val stockAfterCancel = catalogRepo.allProducts.first().associateBy { it.id }
    assertEquals(4, stockAfterCancel[tracked.id]?.calculatedStock)
    assertNull(stockAfterCancel[untracked.id]?.calculatedStock)
    val supplierAfterCancel = purchaseRepo.allSuppliers.first().first { it.id == supplier.id }
    assertEquals(0L, supplierAfterCancel.confirmedPurchasesPaise)
    assertEquals(10_000L, supplierAfterCancel.outstandingPaise)
  }

  @Test
  fun standalone_bill_upload_never_creates_purchase_or_changes_stock_or_balances() = runTest {
    val catId = seedSettingsAndCategory()
    val product =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "LED Driver 24W",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.TRACKED,
            openingStock = 5,
            purchasePricePaise = 20_000L,
          )
        ) as CatalogResult.Success)
        .data
    val supplier =
      (purchaseRepo.saveSupplier(
          SupplierDraft(name = "Apex Lighting Co", openingBalancePaise = 5_000L)
        ) as PurchaseResult.Success)
        .data

    val billRes =
      purchaseRepo.addBillAttachment(
        draft =
          BillAttachmentDraft(
            localFilePath = "/tmp/fake_bill_photo.jpg",
            displayName = "bill_apex_001.jpg",
            mimeType = "image/jpeg",
            fileType = AttachmentFileType.IMAGE,
            fileSizeBytes = 123_456L,
            sha256Checksum = "abcdef1234567890",
          ),
        supplierId = supplier.id,
        purchaseId = null,
      ) as PurchaseResult.Success

    assertEquals(BillStorageProvider.GOOGLE_DRIVE, billRes.data.storageProvider)
    assertEquals(DriveSyncStatus.PENDING_UPLOAD, billRes.data.driveSyncStatus)
    assertFalse(billRes.data.isVerified)
    assertFalse(billRes.data.isLinkedToPurchase)

    // No purchase created, stock unchanged, supplier balance unchanged
    assertTrue(purchaseRepo.allPurchases.first().isEmpty())
    val stock = catalogRepo.allProducts.first().first { it.id == product.id }
    assertEquals(5, stock.calculatedStock)
    val supplierSummary = purchaseRepo.allSuppliers.first().first { it.id == supplier.id }
    assertEquals(5_000L, supplierSummary.outstandingPaise)
    assertEquals(1, purchaseRepo.overviewStats.first().unlinkedBillCount)

    // Manual verification persists
    val verifyRes = purchaseRepo.setBillVerified(billRes.data.id, true, "Checked GST & total")
    assertTrue(verifyRes is PurchaseResult.Success)
    val updatedBill = purchaseRepo.allBills.first().first { it.id == billRes.data.id }
    assertTrue(updatedBill.isVerified)
    assertNotNull(updatedBill.verifiedAt)
    assertEquals("Checked GST & total", updatedBill.verificationNote)

    // Create purchase linking this existing bill
    val purchase =
      (purchaseRepo.savePurchase(
          PurchaseDraft(
            supplierId = supplier.id,
            invoiceNumber = "APEX-55",
            items = listOf(PurchaseItemDraft(product.id, 3, 20_000L, taxRatePercent = 18)),
            confirmImmediately = true,
            existingBillIdsToLink = listOf(billRes.data.id),
          )
        ) as PurchaseResult.Success)
        .data

    val linkedBill = purchaseRepo.allBills.first().first { it.id == billRes.data.id }
    assertTrue(linkedBill.isLinkedToPurchase)
    assertEquals(purchase.id, linkedBill.purchaseId)
    assertEquals(0, purchaseRepo.overviewStats.first().unlinkedBillCount)
  }

  @Test
  fun supplier_opening_balance_locked_on_edit_and_partial_payments_plus_reversal() = runTest {
    val catId = seedSettingsAndCategory()
    val product =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "Copper Wire Coil",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.TRACKED,
            openingStock = 0,
            purchasePricePaise = 100_000L,
          )
        ) as CatalogResult.Success)
        .data

    val created =
      (purchaseRepo.saveSupplier(
          SupplierDraft(
            name = "Bharat Cables",
            phone = "9876543210",
            openingBalancePaise = 20_000L,
          )
        ) as PurchaseResult.Success)
        .data

    // Attempt to overwrite opening balance during edit -> must stay 20_000L
    purchaseRepo.saveSupplier(
      SupplierDraft(
        existingSupplierId = created.id,
        name = "Bharat Cables Pvt Ltd",
        phone = "9876543210",
        openingBalancePaise = 999_999L,
      )
    )
    val afterEdit = purchaseRepo.getSupplierOnce(created.id)
    assertEquals("Bharat Cables Pvt Ltd", afterEdit?.name)
    assertEquals(20_000L, afterEdit?.openingBalancePaise)

    // Confirmed purchase = ₹1,000.00 (no tax) = 100_000L
    val purchase =
      (purchaseRepo.savePurchase(
          PurchaseDraft(
            supplierId = created.id,
            invoiceNumber = "BC-77",
            items = listOf(PurchaseItemDraft(product.id, 1, 100_000L, taxRatePercent = 0)),
            confirmImmediately = true,
          )
        ) as PurchaseResult.Success)
        .data

    // Partial payment 1: ₹400.00 via UPI
    val pay1 =
      (purchaseRepo.recordSupplierPayment(
          SupplierPaymentDraft(
            supplierId = created.id,
            purchaseId = purchase.id,
            amountPaise = 40_000L,
            paymentMethod = PaymentMethod.UPI,
            referenceNumber = "UTR12345",
          )
        ) as PurchaseResult.Success)
        .data

    // Partial payment 2: ₹300.00 via Bank
    val pay2 =
      (purchaseRepo.recordSupplierPayment(
          SupplierPaymentDraft(
            supplierId = created.id,
            purchaseId = purchase.id,
            amountPaise = 30_000L,
            paymentMethod = PaymentMethod.BANK,
            referenceNumber = "NEFT9988",
          )
        ) as PurchaseResult.Success)
        .data

    val midDetail = purchaseRepo.observePurchaseDetail(purchase.id).first()!!
    assertEquals(70_000L, midDetail.summary.paidNetPaise)
    assertEquals(30_000L, midDetail.summary.duePaise)
    assertTrue(midDetail.summary.isPartiallyPaid)

    val midSupplier = purchaseRepo.allSuppliers.first().first { it.id == created.id }
    // opening 20,000 + confirmed 100,000 - paid 70,000 = 50,000
    assertEquals(50_000L, midSupplier.outstandingPaise)

    // Reverse pay1 (₹400.00) -> original preserved, reversal row appended
    val revRes = purchaseRepo.reverseSupplierPayment(pay1.id, "UPI transfer bounced")
    assertTrue(revRes is PurchaseResult.Success)

    val finalDetail = purchaseRepo.observePurchaseDetail(purchase.id).first()!!
    assertEquals(3, finalDetail.payments.size)
    assertTrue(finalDetail.payments.any { it.id == pay1.id && it.isReversed })
    assertTrue(finalDetail.payments.any { it.id == pay2.id && !it.isReversed })
    assertTrue(finalDetail.payments.any { it.entryType == SupplierPaymentType.REVERSAL })
    assertEquals(30_000L, finalDetail.summary.paidNetPaise)
    assertEquals(70_000L, finalDetail.summary.duePaise)

    val finalSupplier = purchaseRepo.allSuppliers.first().first { it.id == created.id }
    assertEquals(90_000L, finalSupplier.outstandingPaise)
  }
}
