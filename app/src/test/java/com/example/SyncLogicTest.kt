package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.SyncMetadata
import com.example.data.local.SyncState
import com.example.data.local.entity.ProductEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.SupplierPaymentEntity
import com.example.data.local.entity.SyncConflictEntity
import com.example.data.local.entity.UdhaarEntryEntity
import com.example.data.sync.AdminRole
import com.example.data.sync.PRIMARY_OWNER_EMAIL
import com.example.data.sync.SyncConflictDetector
import com.example.data.sync.SyncMappers
import com.example.data.sync.resolveAdminRole
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncLogicTest {

  private lateinit var db: AppDatabase

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun `resolveAdminRole allows only verified owner and configured father`() {
    assertEquals(AdminRole.OWNER, resolveAdminRole(PRIMARY_OWNER_EMAIL, ""))
    assertEquals(AdminRole.OWNER, resolveAdminRole("  RKELECTRONICSCENTER.WORK@GMAIL.COM ", ""))
    assertEquals(
      AdminRole.CO_ADMIN,
      resolveAdminRole("Father@gmail.com", "father@gmail.com"),
    )
    // Fails closed when second admin email has not been configured yet
    assertEquals(AdminRole.UNAUTHORIZED, resolveAdminRole("other@gmail.com", ""))
    assertEquals(AdminRole.UNAUTHORIZED, resolveAdminRole("other@gmail.com", "father@gmail.com"))
    assertEquals(AdminRole.UNAUTHORIZED, resolveAdminRole("", "father@gmail.com"))
    assertEquals(AdminRole.UNAUTHORIZED, resolveAdminRole(null, "father@gmail.com"))
  }

  @Test
  fun `SyncConflictDetector flags concurrent offline edits from other admin phone`() {
    val local = mapOf("name" to "Soldering Iron 25W", "sellingPricePaise" to 25000L, "updatedAtMs" to 100L)
    val remote = mapOf("name" to "Soldering Iron 25W", "sellingPricePaise" to 27500L, "updatedAtMs" to 200L)

    // Diverged edits from different phones -> MUST flag conflict
    assertTrue(
      SyncConflictDetector.isConflict(
        localSyncState = SyncState.PENDING_UPLOAD,
        localKnownVersion = 1L,
        localPayload = local,
        remoteVersion = 2L,
        remoteDeviceId = "phone_father",
        localDeviceId = "phone_owner",
        remotePayload = remote,
      )
    )

    // Same phone -> not a conflict
    assertFalse(
      SyncConflictDetector.isConflict(
        localSyncState = SyncState.PENDING_UPLOAD,
        localKnownVersion = 1L,
        localPayload = local,
        remoteVersion = 2L,
        remoteDeviceId = "phone_owner",
        localDeviceId = "phone_owner",
        remotePayload = remote,
      )
    )

    // Already synced locally -> accept remote update without conflict
    assertFalse(
      SyncConflictDetector.isConflict(
        localSyncState = SyncState.SYNCED,
        localKnownVersion = 1L,
        localPayload = local,
        remoteVersion = 2L,
        remoteDeviceId = "phone_father",
        localDeviceId = "phone_owner",
        remotePayload = remote,
      )
    )

    // Remote has not advanced -> no conflict
    assertFalse(
      SyncConflictDetector.isConflict(
        localSyncState = SyncState.PENDING_UPLOAD,
        localKnownVersion = 2L,
        localPayload = local,
        remoteVersion = 2L,
        remoteDeviceId = "phone_father",
        localDeviceId = "phone_owner",
        remotePayload = remote,
      )
    )

    // Identical business fields (only timestamp changed) -> no conflict
    val remoteSameData =
      mapOf("name" to "Soldering Iron 25W", "sellingPricePaise" to 25000L, "updatedAtMs" to 999L)
    assertFalse(
      SyncConflictDetector.isConflict(
        localSyncState = SyncState.PENDING_UPLOAD,
        localKnownVersion = 1L,
        localPayload = local,
        remoteVersion = 2L,
        remoteDeviceId = "phone_father",
        localDeviceId = "phone_owner",
        remotePayload = remoteSameData,
      )
    )
  }

  @Test
  fun `SyncMappers round-trip strips nulls and preserves numeric fields`() {
    with(SyncMappers) {
      val product =
        ProductEntity(
          id = "prod_1",
          name = "Multimeter DT830D",
          sku = "MM-830",
          purchasePricePaise = 18000L,
          sellingPricePaise = 29000L,
          mrpPaise = null,
          stockTrackingMode = "TRACKED",
          reorderLevel = 3,
          sync = SyncMetadata(createdAt = 1000L, updatedAt = 2000L, syncState = SyncState.PENDING_UPLOAD),
        )
      val productMap = product.toMap()
      assertFalse("Null fields must be stripped for Firestore rules", productMap.containsKey("mrpPaise"))
      val restoredProduct = productFromMap("prod_1", productMap, "phone_1", SyncState.SYNCED, null)
      assertEquals(product.name, restoredProduct.name)
      assertEquals(product.sellingPricePaise, restoredProduct.sellingPricePaise)
      assertNull(restoredProduct.mrpPaise)

      val movement =
        StockMovementEntity(
          id = "mov_1",
          productId = "prod_1",
          movementType = "ADD",
          quantityDelta = 12,
          previousQuantity = 5,
          note = "Restock",
          recordedAt = 5000L,
        )
      val restoredMovement = stockMovementFromMap("mov_1", movement.toMap(), "phone_2")
      assertEquals(12, restoredMovement.quantityDelta)
      assertEquals(5, restoredMovement.previousQuantity)
      assertEquals(SyncState.SYNCED, restoredMovement.sync.syncState)

      val udhaar =
        UdhaarEntryEntity(
          id = "udh_1",
          customerId = "cust_1",
          entryType = "CREDIT",
          entryKind = "PAYMENT",
          amountPaise = 50000L,
          paymentMode = "UPI",
          recordedAt = 9000L,
        )
      val restoredUdhaar = udhaarEntryFromMap("udh_1", udhaar.toMap(), "phone_1")
      assertEquals("CREDIT", restoredUdhaar.entryType)
      assertEquals(50000L, restoredUdhaar.amountPaise)
      assertEquals("UPI", restoredUdhaar.paymentMode)

      val payment =
        SupplierPaymentEntity(
          id = "pay_1",
          supplierId = "sup_1",
          entryType = "PAYMENT",
          amountPaise = 120000L,
          paymentMode = "BANK",
          paidAt = 7000L,
        )
      val restoredPay = supplierPaymentFromMap("pay_1", payment.toMap(), "phone_2")
      assertEquals(120000L, restoredPay.amountPaise)
      assertEquals("BANK", restoredPay.paymentMode)
    }
  }

  @Test
  fun `SyncOutboxDao counts pending records and enforces immutable event idempotency`() = runBlocking {
    val outbox = db.syncOutboxDao()
    assertEquals(0, outbox.observePendingCount().first())

    val movOriginal =
      StockMovementEntity(
        id = "evt_mov_100",
        productId = "prod_1",
        movementType = "QUICK_SALE_OUT",
        quantityDelta = -2,
        note = "Counter sale",
        recordedAt = 1000L,
        sync = SyncMetadata(syncState = SyncState.LOCAL_ONLY),
      )
    outbox.insertStockMovementIgnore(movOriginal)
    assertEquals(1, outbox.observePendingCount().first())

    // Duplicate delivery with same UUID but altered payload MUST be ignored
    val movDuplicate = movOriginal.copy(quantityDelta = -99, note = "tampered")
    outbox.insertStockMovementIgnore(movDuplicate)
    val storedMov = outbox.getPendingStockMovements()
    assertEquals(1, storedMov.size)
    assertEquals(-2, storedMov.first().quantityDelta)
    assertEquals("Counter sale", storedMov.first().note)

    // Same idempotency guarantee for Udhaar financial events
    val udhOriginal =
      UdhaarEntryEntity(
        id = "evt_udh_200",
        customerId = "cust_1",
        entryType = "DEBIT",
        entryKind = "MANUAL_DEBIT",
        amountPaise = 45000L,
        note = "Original bill",
        recordedAt = 2000L,
        sync = SyncMetadata(syncState = SyncState.PENDING_UPLOAD),
      )
    outbox.insertUdhaarEntryIgnore(udhOriginal)
    outbox.insertUdhaarEntryIgnore(udhOriginal.copy(amountPaise = 1L, note = "duplicate"))

    val storedUdh = outbox.getPendingUdhaarEntries()
    assertEquals(1, storedUdh.size)
    assertEquals(45000L, storedUdh.first().amountPaise)
    assertEquals(2, outbox.observePendingCount().first())

    // Marking synced decrements pending count cleanly
    outbox.setStockMovementSyncState("evt_mov_100", SyncState.SYNCED)
    outbox.setUdhaarEntrySyncState("evt_udh_200", SyncState.SYNCED)
    assertEquals(0, outbox.observePendingCount().first())
  }

  @Test
  fun `SyncDao stores conflict snapshots cleanly for manual review`() = runBlocking {
    val syncDao = db.syncDao()
    val conflict =
      SyncConflictEntity(
        id = "conf_abc",
        recordType = "PRODUCT",
        recordId = "prod_42",
        recordLabel = "LED Strip 5M",
        status = "OPEN",
        localDeviceId = "phone_owner",
        remoteDeviceId = "phone_father",
        localUpdatedAt = 100L,
        remoteUpdatedAt = 200L,
        localSummary = "Sell: ₹350.00",
        remoteSummary = "Sell: ₹380.00",
        localPayloadJson = """{"name":"LED Strip 5M","sellingPricePaise":35000}""",
        remotePayloadJson = """{"name":"LED Strip 5M","sellingPricePaise":38000}""",
        remoteVersion = 2L,
      )
    syncDao.upsertConflict(conflict)
    val found = syncDao.findOpenConflict("PRODUCT", "prod_42")
    assertNotNull(found)
    assertEquals("OPEN", found?.status)
    assertEquals("Sell: ₹350.00", found?.localSummary)
    assertEquals("Sell: ₹380.00", found?.remoteSummary)
  }
}
