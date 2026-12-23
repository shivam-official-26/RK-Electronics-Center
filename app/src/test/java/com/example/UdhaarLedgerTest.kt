package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.ShopSettingsEntity
import com.example.data.model.AttachmentFileType
import com.example.data.model.CatalogResult
import com.example.data.model.CustomerAttachmentDraft
import com.example.data.model.CustomerDraft
import com.example.data.model.CustomerType
import com.example.data.model.LedgerAdjustmentDraft
import com.example.data.model.LedgerEntryKind
import com.example.data.model.LedgerEntryType
import com.example.data.model.LedgerField
import com.example.data.model.LedgerResult
import com.example.data.model.ManualDebitDraft
import com.example.data.model.PaymentDraft
import com.example.data.model.PaymentMethod
import com.example.data.model.ProductCreditSaleDraft
import com.example.data.model.ProductDraft
import com.example.data.model.StockTrackingMode
import com.example.data.model.UdhaarSaleItemDraft
import com.example.data.repository.OfflineFirstCatalogRepository
import com.example.data.repository.OfflineFirstCustomerUdhaarRepository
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UdhaarLedgerTest {
  private val testDispatcher = StandardTestDispatcher()
  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var catalogRepo: OfflineFirstCatalogRepository
  private lateinit var udhaarRepo: OfflineFirstCustomerUdhaarRepository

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
    udhaarRepo =
      OfflineFirstCustomerUdhaarRepository(
        customerDao = db.customerDao(),
        udhaarDao = db.udhaarDao(),
        attachmentDao = db.customerAttachmentDao(),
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
    db.shopSettingsDao().upsertSettings(ShopSettingsEntity(deviceId = "rk-udhaar-test"))
    return (catalogRepo.createCategory("Electrical") as CatalogResult.Success).data.id
  }

  @Test
  fun opening_balance_plus_debits_minus_credits_and_running_balance() = runTest {
    val catId = seedSettingsAndCategory()
    val mcb =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "16A MCB",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.TRACKED,
            openingStock = 25,
            retailPricePaise = 45_000L,
          )
        )
          as CatalogResult.Success)
        .data
    val wire =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "Copper Wire 1.5sqmm",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.NOT_TRACKED,
            retailPricePaise = 3_000L,
          )
        )
          as CatalogResult.Success)
        .data

    // Opening balance ₹500.00 (50,000 paise) owed by customer
    val customer =
      (udhaarRepo.saveCustomer(
          CustomerDraft(
            name = "Suresh Electrician",
            phone = "9876543210",
            address = "Main Market",
            customerType = CustomerType.TECHNICIAN,
            notes = "Monthly settlement",
            openingBalancePaise = 50_000L,
          )
        )
          as LedgerResult.Success)
        .data

    val t1 = 1_700_000_001_000L
    val t2 = 1_700_000_002_000L
    val t3 = 1_700_000_003_000L
    val t4 = 1_700_000_004_000L

    // 1. Manual debit ₹1,200.50 -> running ₹1,700.50
    assertTrue(
      udhaarRepo.recordManualDebit(
        ManualDebitDraft(
          customerId = customer.id,
          amountPaise = 120_050L,
          note = "Old slip #12",
          recordedAt = t1,
        )
      )
        is LedgerResult.Success
    )

    // 2. Product credit sale: (2 * ₹450) + (5 * ₹30) = ₹1,050.00 -> running ₹2,750.50
    assertTrue(
      udhaarRepo.recordProductCreditSale(
        ProductCreditSaleDraft(
          customerId = customer.id,
          items =
            listOf(
              UdhaarSaleItemDraft(productId = mcb.id, quantity = 2, unitPricePaise = 45_000L),
              UdhaarSaleItemDraft(productId = wire.id, quantity = 5, unitPricePaise = 3_000L),
            ),
          recordedAt = t2,
        )
      )
        is LedgerResult.Success
    )

    // 3. Partial payment ₹750.00 via UPI -> running ₹2,000.50
    assertTrue(
      udhaarRepo.recordPayment(
        PaymentDraft(
          customerId = customer.id,
          amountPaise = 75_000L,
          paymentMethod = PaymentMethod.UPI,
          referenceNumber = "UTR123456",
          recordedAt = t3,
        )
      )
        is LedgerResult.Success
    )

    val midDetail = udhaarRepo.observeCustomerLedger(customer.id).first()!!
    assertEquals(50_000L, midDetail.customer.openingBalancePaise)
    assertEquals(225_050L, midDetail.customer.totalDebitsPaise)
    assertEquals(75_000L, midDetail.customer.totalCreditsPaise)
    assertEquals(200_050L, midDetail.customer.outstandingPaise)
    assertEquals(2, midDetail.purchaseEntries.size)
    assertEquals(1, midDetail.paymentEntries.size)
    assertEquals(200_050L, db.dashboardCountsDao().observeTotalUdhaarDuePaise().first())

    val chrono = midDetail.entriesChronological
    assertEquals(170_050L, chrono[0].runningBalanceAfterPaise)
    assertEquals(275_050L, chrono[1].runningBalanceAfterPaise)
    assertEquals(200_050L, chrono[2].runningBalanceAfterPaise)
    assertEquals(PaymentMethod.UPI, chrono[2].paymentMethod)
    assertEquals(2, chrono[1].items.size)

    // 4. Overpayment ₹2,200.50 via Cash -> running -₹200.00 (advance credit)
    assertTrue(
      udhaarRepo.recordPayment(
        PaymentDraft(
          customerId = customer.id,
          amountPaise = 220_050L,
          paymentMethod = PaymentMethod.CASH,
          recordedAt = t4,
        )
      )
        is LedgerResult.Success
    )

    val finalDetail = udhaarRepo.observeCustomerLedger(customer.id).first()!!
    assertEquals(-20_000L, finalDetail.customer.outstandingPaise)
    assertTrue(finalDetail.customer.hasAdvance)
    assertEquals(-20_000L, finalDetail.entriesChronological.last().runningBalanceAfterPaise)
    // Positive receivable due is ₹0 when customer has an advance
    assertEquals(0L, db.dashboardCountsDao().observeTotalUdhaarDuePaise().first())
  }

  @Test
  fun reversal_and_adjustment_preserve_original_and_lock_opening_balance() = runTest {
    seedSettingsAndCategory()
    val customer =
      (udhaarRepo.saveCustomer(
          CustomerDraft(
            name = "Apex Contractors",
            phone = "9988776655",
            customerType = CustomerType.CONTRACTOR,
            openingBalancePaise = 10_000L,
          )
        )
          as LedgerResult.Success)
        .data

    // Editing customer must NEVER overwrite openingBalancePaise
    udhaarRepo.saveCustomer(
      CustomerDraft(
        existingCustomerId = customer.id,
        name = "Apex Electrical Contractors",
        phone = "9988776655",
        customerType = CustomerType.CONTRACTOR,
        openingBalancePaise = 999_999L, // must be ignored on edit!
      )
    )
    assertEquals(10_000L, udhaarRepo.getCustomerOnce(customer.id)!!.openingBalancePaise)

    val debit =
      (udhaarRepo.recordManualDebit(
          ManualDebitDraft(
            customerId = customer.id,
            amountPaise = 100_000L,
            note = "Wrong customer entry",
          )
        )
          as LedgerResult.Success)
        .data
    assertEquals(110_000L, udhaarRepo.observeCustomerLedger(customer.id).first()!!.customer.outstandingPaise)

    // Blank reason rejected
    assertTrue(udhaarRepo.reverseEntry(debit.id, "   ") is LedgerResult.ValidationError)

    // Reverse debit -> appends GREEN CREDIT of ₹1,000, original remains intact with isReversed = true
    val reversal =
      (udhaarRepo.reverseEntry(debit.id, "Billed to wrong account") as LedgerResult.Success).data
    assertEquals(LedgerEntryType.CREDIT.storageValue, reversal.entryType)
    assertEquals(LedgerEntryKind.REVERSAL.storageValue, reversal.entryKind)
    assertEquals(debit.id, reversal.referenceEntryId)

    // Cannot reverse twice or reverse a reversal
    assertTrue(udhaarRepo.reverseEntry(debit.id, "Again") is LedgerResult.ValidationError)
    assertTrue(udhaarRepo.reverseEntry(reversal.id, "Undo reversal") is LedgerResult.ValidationError)

    // Blank adjustment reason rejected
    assertTrue(
      udhaarRepo.recordAdjustment(
        LedgerAdjustmentDraft(
          customerId = customer.id,
          entryType = LedgerEntryType.DEBIT,
          amountPaise = 35_000L,
          reason = "",
        )
      )
        is LedgerResult.ValidationError
    )

    // Debit adjustment +₹350, Credit adjustment -₹100 -> 10,000 + 35,000 - 10,000 = 35,000 paise
    udhaarRepo.recordAdjustment(
      LedgerAdjustmentDraft(
        customerId = customer.id,
        entryType = LedgerEntryType.DEBIT,
        amountPaise = 35_000L,
        reason = "Freight charge correction",
      )
    )
    udhaarRepo.recordAdjustment(
      LedgerAdjustmentDraft(
        customerId = customer.id,
        entryType = LedgerEntryType.CREDIT,
        amountPaise = 10_000L,
        reason = "Agreed discount",
      )
    )

    val detail = udhaarRepo.observeCustomerLedger(customer.id).first()!!
    assertEquals(4, detail.entriesChronological.size) // original + reversal + 2 adjustments
    val preservedOriginal = detail.entriesChronological.first { it.id == debit.id }
    assertTrue(preservedOriginal.isReversed)
    assertEquals(100_000L, preservedOriginal.amountPaise)
    assertEquals(35_000L, detail.customer.outstandingPaise)
  }

  @Test
  fun credit_sale_keeps_stock_separate_by_default_and_reversal_never_touches_stock() = runTest {
    val catId = seedSettingsAndCategory()
    val tracked =
      (catalogRepo.saveProduct(
          ProductDraft(
            name = "LED Driver 50W",
            categoryId = catId,
            stockTrackingMode = StockTrackingMode.TRACKED,
            openingStock = 20,
            retailPricePaise = 30_000L,
          )
        )
          as CatalogResult.Success)
        .data
    val customer =
      (udhaarRepo.saveCustomer(
          CustomerDraft(name = "Ramesh Lights", phone = "9123456780")
        )
          as LedgerResult.Success)
        .data

    // Default credit sale: stock MUST remain 20 (separate from financial movement)
    assertTrue(
      udhaarRepo.recordProductCreditSale(
        ProductCreditSaleDraft(
          customerId = customer.id,
          items = listOf(UdhaarSaleItemDraft(tracked.id, quantity = 5, unitPricePaise = 30_000L)),
        )
      )
        is LedgerResult.Success
    )
    assertEquals(20, catalogRepo.getProductOnce(tracked.id)!!.calculatedStock)
    assertEquals(1, db.productDao().getStockMovementsForProduct(tracked.id).size) // only OPENING_STOCK

    // Opt-in explicit stock deduction: stock becomes 16 via separate CREDIT_SALE movement
    val saleWithStock =
      (udhaarRepo.recordProductCreditSale(
          ProductCreditSaleDraft(
            customerId = customer.id,
            items = listOf(UdhaarSaleItemDraft(tracked.id, quantity = 4, unitPricePaise = 30_000L)),
            alsoDeductTrackedStock = true,
          )
        )
          as LedgerResult.Success)
        .data
    assertEquals(16, catalogRepo.getProductOnce(tracked.id)!!.calculatedStock)
    assertEquals(2, db.productDao().getStockMovementsForProduct(tracked.id).size)

    // Financial reversal must NOT silently modify stock movements
    assertTrue(udhaarRepo.reverseEntry(saleWithStock.id, "Returned billing") is LedgerResult.Success)
    assertEquals(16, catalogRepo.getProductOnce(tracked.id)!!.calculatedStock)
    assertEquals(2, db.productDao().getStockMovementsForProduct(tracked.id).size)
  }

  @Test
  fun attachments_associate_with_both_customer_and_specific_ledger_entry() = runTest {
    seedSettingsAndCategory()
    val customer =
      (udhaarRepo.saveCustomer(
          CustomerDraft(name = "Verma Electronics", phone = "9001122334")
        )
          as LedgerResult.Success)
        .data

    val debit =
      (udhaarRepo.recordManualDebit(
          ManualDebitDraft(
            customerId = customer.id,
            amountPaise = 45_000L,
            attachments =
              listOf(
                CustomerAttachmentDraft(
                  filePath = "/data/user/0/com.example/files/customer_attachments/slip1.jpg",
                  displayName = "handwritten_slip.jpg",
                  mimeType = "image/jpeg",
                  fileType = AttachmentFileType.IMAGE,
                  fileSizeBytes = 128_000L,
                )
              ),
          )
        )
          as LedgerResult.Success)
        .data

    udhaarRepo.addAttachment(
      customerId = customer.id,
      udhaarEntryId = null,
      draft =
        CustomerAttachmentDraft(
          filePath = "/data/user/0/com.example/files/customer_attachments/agreement.pdf",
          displayName = "credit_agreement.pdf",
          mimeType = "application/pdf",
          fileType = AttachmentFileType.PDF,
          fileSizeBytes = 256_000L,
        ),
    )

    val detail = udhaarRepo.observeCustomerLedger(customer.id).first()!!
    assertEquals(2, detail.attachments.size)
    assertEquals(2, detail.customer.attachmentCount)
    val entry = detail.entriesChronological.first { it.id == debit.id }
    assertEquals(1, entry.attachments.size)
    assertEquals(AttachmentFileType.IMAGE, entry.attachments.single().fileType)
  }

  @Test
  fun dashboard_receivable_sums_positive_dues_only_across_customers() = runTest {
    seedSettingsAndCategory()
    val c1 =
      (udhaarRepo.saveCustomer(
          CustomerDraft(name = "Customer A", phone = "9111111111", openingBalancePaise = 150_000L)
        )
          as LedgerResult.Success)
        .data
    val c2 =
      (udhaarRepo.saveCustomer(
          CustomerDraft(name = "Customer B", phone = "9222222222", openingBalancePaise = -40_000L)
        )
          as LedgerResult.Success)
        .data
    val c3 =
      (udhaarRepo.saveCustomer(
          CustomerDraft(name = "Customer C", phone = "9333333333", openingBalancePaise = 0L)
        )
          as LedgerResult.Success)
        .data

    assertNotNull(c1.id)
    assertNotNull(c2.id)
    assertNotNull(c3.id)

    assertEquals(150_000L, db.dashboardCountsDao().observeTotalUdhaarDuePaise().first())
    val stats = udhaarRepo.overviewStats.first()
    assertEquals(150_000L, stats.totalReceivableDuePaise)
    assertEquals(1, stats.customersWithDueCount)
    assertEquals(3, stats.activeCustomerCount)
  }

  @Test
  fun validation_enforces_required_fields_and_unique_active_phone() = runTest {
    seedSettingsAndCategory()
    val nameErr = udhaarRepo.saveCustomer(CustomerDraft(name = "  ", phone = "9876543210"))
    assertTrue(nameErr is LedgerResult.ValidationError && nameErr.field == LedgerField.CUSTOMER_NAME)

    val shortPhoneErr = udhaarRepo.saveCustomer(CustomerDraft(name = "Test", phone = "123"))
    assertTrue(
      shortPhoneErr is LedgerResult.ValidationError && shortPhoneErr.field == LedgerField.CUSTOMER_PHONE
    )

    val first =
      (udhaarRepo.saveCustomer(CustomerDraft(name = "First", phone = "9876500001"))
          as LedgerResult.Success)
        .data
    val dup = udhaarRepo.saveCustomer(CustomerDraft(name = "Second", phone = "9876500001"))
    assertTrue(dup is LedgerResult.ValidationError && dup.field == LedgerField.CUSTOMER_PHONE)

    // Archiving preserves record and frees active phone uniqueness
    assertTrue(udhaarRepo.setCustomerArchived(first.id, true) is LedgerResult.Success)
    assertTrue(udhaarRepo.getCustomerOnce(first.id)!!.isArchived)
    assertFalse(
      udhaarRepo.allCustomers.first().first { it.id == first.id }.let { !it.isArchived }
    )
    assertTrue(
      udhaarRepo.saveCustomer(CustomerDraft(name = "New Active", phone = "9876500001"))
        is LedgerResult.Success
    )
  }
}
