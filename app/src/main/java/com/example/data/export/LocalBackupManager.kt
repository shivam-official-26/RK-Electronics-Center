package com.example.data.export

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.SyncState
import com.example.data.local.entity.ShopSettingsEntity
import com.example.data.model.BackupActionResult
import com.example.data.model.BackupPreview
import com.example.data.sync.SyncMappers
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Zero-cost local JSON backup & atomic restore for RK Electronics Center.
 * Users can save backups directly to phone storage or their own Google Drive
 * through Android's built-in Storage Access Framework (no paid services or storage permissions).
 *
 * Restoring uses REPLACE for mutable master tables and IGNORE for immutable
 * financial/stock event tables so historical entries are never duplicated or overwritten.
 */
class LocalBackupManager(private val database: AppDatabase) {

  suspend fun createBackupJson(): String =
    withContext(Dispatchers.IO) {
      val reportsDao = database.reportsDao()
      val settings = database.shopSettingsDao().getSettingsOnce()

      val tablesObj = JSONObject()
      with(SyncMappers) {
        tablesObj.put("categories", JSONArray().apply {
          reportsDao.dumpCategories().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("products", JSONArray().apply {
          reportsDao.dumpProducts().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("purchase_price_history", JSONArray().apply {
          reportsDao.dumpPriceHistory().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("customers", JSONArray().apply {
          reportsDao.dumpCustomers().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("stock_movements", JSONArray().apply {
          reportsDao.dumpStockMovements().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("quick_sales", JSONArray().apply {
          reportsDao.dumpQuickSales().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("quick_sale_items", JSONArray().apply {
          reportsDao.dumpQuickSaleItems().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("quick_sale_audit_logs", JSONArray().apply {
          reportsDao.dumpQuickSaleAuditLogs().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("suppliers", JSONArray().apply {
          reportsDao.dumpSuppliers().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("purchases", JSONArray().apply {
          reportsDao.dumpPurchases().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("purchase_items", JSONArray().apply {
          reportsDao.dumpPurchaseItems().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("supplier_payments", JSONArray().apply {
          reportsDao.dumpSupplierPayments().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("bill_attachments", JSONArray().apply {
          reportsDao.dumpBillAttachments().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("sales", JSONArray().apply {
          reportsDao.dumpSales().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("udhaar_entries", JSONArray().apply {
          reportsDao.dumpUdhaarEntries().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("udhaar_sale_items", JSONArray().apply {
          reportsDao.dumpUdhaarSaleItems().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
        tablesObj.put("customer_attachments", JSONArray().apply {
          reportsDao.dumpCustomerAttachments().forEach { e ->
            put(entityWrap(e.id, e.sync.lastModifiedDeviceId, e.sync.syncState, e.toMap()))
          }
        })
      }

      val tablesJson = tablesObj.toString()
      val root =
        JSONObject().apply {
          put("format", BACKUP_FORMAT)
          put("schemaVersion", SCHEMA_VERSION)
          put("createdAtMs", System.currentTimeMillis())
          put("shopName", settings?.shopName ?: "RK Electronics Center")
          put("sha256", sha256Hex(tablesJson))
          if (settings != null) {
            put(
              "settings",
              JSONObject().apply {
                put("shopName", settings.shopName)
                put("ownerName", settings.ownerName)
                put("phoneNumber", settings.phoneNumber)
                put("gstin", settings.gstin)
                put("streetAddress", settings.streetAddress)
                put("cityState", settings.cityState)
                put("lowStockThreshold", settings.lowStockThreshold)
                put("deviceLabel", settings.deviceLabel)
                put("deviceId", settings.deviceId)
                put("themeMode", settings.themeMode)
              },
            )
          }
          put("tables", tablesObj)
        }
      root.toString(2)
    }

  fun inspectBackupJson(rawJson: String): Result<BackupPreview> =
    runCatching {
      val root = JSONObject(rawJson)
      val format = root.optString("format")
      require(format == BACKUP_FORMAT) { "Not a valid RK Electronics Center backup file." }
      val schemaVersion = root.optInt("schemaVersion", 0)
      require(schemaVersion in 1..SCHEMA_VERSION) { "Unsupported backup version: $schemaVersion" }
      val tables = root.optJSONObject("tables") ?: error("Backup file is missing table data.")

      val expectedChecksum = root.optString("sha256", "")
      val hasChecksum = expectedChecksum.isNotBlank()
      val checksumValid =
        if (hasChecksum) sha256Hex(tables.toString()) == expectedChecksum else true

      val countNames =
        listOf(
          "categories",
          "products",
          "purchase_price_history",
          "customers",
          "stock_movements",
          "quick_sales",
          "quick_sale_items",
          "quick_sale_audit_logs",
          "suppliers",
          "purchases",
          "purchase_items",
          "supplier_payments",
          "bill_attachments",
          "sales",
          "udhaar_entries",
          "udhaar_sale_items",
          "customer_attachments",
        )
      val total = countNames.sumOf { name -> tables.optJSONArray(name)?.length() ?: 0 }

      BackupPreview(
        schemaVersion = schemaVersion,
        createdAtMs = root.optLong("createdAtMs", 0L),
        shopName = root.optString("shopName", "RK Electronics Center"),
        checksumValid = checksumValid,
        hasChecksum = hasChecksum,
        totalRecords = total,
        productsCount = tables.optJSONArray("products")?.length() ?: 0,
        categoriesCount = tables.optJSONArray("categories")?.length() ?: 0,
        customersCount = tables.optJSONArray("customers")?.length() ?: 0,
        suppliersCount = tables.optJSONArray("suppliers")?.length() ?: 0,
        purchasesCount = tables.optJSONArray("purchases")?.length() ?: 0,
        quickSalesCount = tables.optJSONArray("quick_sales")?.length() ?: 0,
        udhaarEntriesCount = tables.optJSONArray("udhaar_entries")?.length() ?: 0,
        stockMovementsCount = tables.optJSONArray("stock_movements")?.length() ?: 0,
        supplierPaymentsCount = tables.optJSONArray("supplier_payments")?.length() ?: 0,
        rawJson = rawJson,
      )
    }

  suspend fun restoreBackup(preview: BackupPreview): BackupActionResult =
    withContext(Dispatchers.IO) {
      if (preview.hasChecksum && !preview.checksumValid) {
        return@withContext BackupActionResult.Error(
          "Backup integrity check failed. File may have been edited or corrupted."
        )
      }
      runCatching {
        val root = JSONObject(preview.rawJson)
        val tables = root.getJSONObject("tables")
        val outbox = database.syncOutboxDao()
        var restoredCount = 0

        database.withTransaction {
          root.optJSONObject("settings")?.let { s ->
            val current = database.shopSettingsDao().getSettingsOnce()
            database.shopSettingsDao().upsertSettings(
              ShopSettingsEntity(
                id = ShopSettingsEntity.SINGLETON_ID,
                shopName = s.optString("shopName", current?.shopName ?: "RK Electronics Center"),
                ownerName = s.optString("ownerName", current?.ownerName.orEmpty()),
                phoneNumber = s.optString("phoneNumber", current?.phoneNumber.orEmpty()),
                gstin = s.optString("gstin", current?.gstin.orEmpty()),
                streetAddress = s.optString("streetAddress", current?.streetAddress.orEmpty()),
                cityState = s.optString("cityState", current?.cityState.orEmpty()),
                lowStockThreshold = s.optInt("lowStockThreshold", current?.lowStockThreshold ?: 5),
                deviceLabel = current?.deviceLabel ?: s.optString("deviceLabel", "Admin Phone 1"),
                deviceId = current?.deviceId ?: s.optString("deviceId", "restored"),
                themeMode = s.optString("themeMode", current?.themeMode ?: "SYSTEM"),
                updatedAt = System.currentTimeMillis(),
              )
            )
          }

          with(SyncMappers) {
            forEachWrapped(tables, "categories") { id, dev, map ->
              outbox.upsertCategory(categoryFromMap(id, map, dev, SyncState.LOCAL_ONLY))
              restoredCount++
            }
            forEachWrapped(tables, "products") { id, dev, map ->
              val existingImg = outbox.getProductById(id)?.imagePath
              outbox.upsertProduct(productFromMap(id, map, dev, SyncState.LOCAL_ONLY, existingImg))
              restoredCount++
            }
            forEachWrapped(tables, "customers") { id, dev, map ->
              outbox.upsertCustomer(customerFromMap(id, map, dev, SyncState.LOCAL_ONLY))
              restoredCount++
            }
            forEachWrapped(tables, "suppliers") { id, dev, map ->
              outbox.upsertSupplier(supplierFromMap(id, map, dev, SyncState.LOCAL_ONLY))
              restoredCount++
            }
            forEachWrapped(tables, "purchases") { id, dev, map ->
              outbox.upsertPurchase(purchaseFromMap(id, map, dev, SyncState.LOCAL_ONLY))
              restoredCount++
            }
            forEachWrapped(tables, "bill_attachments") { id, dev, map ->
              val existingPath = outbox.getBillAttachmentById(id)?.localFilePath.orEmpty()
              outbox.upsertBillAttachment(billAttachmentFromMap(id, map, dev, SyncState.LOCAL_ONLY, existingPath))
              restoredCount++
            }
            forEachWrapped(tables, "customer_attachments") { id, dev, map ->
              val existingPath = outbox.getCustomerAttachmentById(id)?.filePath.orEmpty()
              outbox.upsertCustomerAttachment(customerAttachmentFromMap(id, map, dev, SyncState.LOCAL_ONLY, existingPath))
              restoredCount++
            }

            // Immutable events strictly use IGNORE so existing ledger/stock records never duplicate
            forEachWrapped(tables, "stock_movements") { id, dev, map ->
              outbox.insertStockMovementIgnore(stockMovementFromMap(id, map, dev))
              restoredCount++
            }
            forEachWrapped(tables, "purchase_price_history") { id, dev, map ->
              outbox.insertPriceHistoryIgnore(priceHistoryFromMap(id, map, dev))
              restoredCount++
            }
            forEachWrapped(tables, "quick_sales") { id, dev, map ->
              outbox.insertQuickSaleIgnore(quickSaleFromMap(id, map, dev))
              restoredCount++
            }
            forEachWrapped(tables, "quick_sale_items") { id, dev, map ->
              outbox.insertQuickSaleItemIgnore(quickSaleItemFromMap(id, map, dev))
              restoredCount++
            }
            forEachWrapped(tables, "quick_sale_audit_logs") { id, dev, map ->
              outbox.insertQuickSaleAuditLogIgnore(quickSaleAuditLogFromMap(id, map, dev))
              restoredCount++
            }
            forEachWrapped(tables, "purchase_items") { id, dev, map ->
              outbox.insertPurchaseItemIgnore(purchaseItemFromMap(id, map, dev))
              restoredCount++
            }
            forEachWrapped(tables, "supplier_payments") { id, dev, map ->
              outbox.insertSupplierPaymentIgnore(supplierPaymentFromMap(id, map, dev))
              restoredCount++
            }
            forEachWrapped(tables, "sales") { id, dev, map ->
              outbox.insertSaleIgnore(saleFromMap(id, map, dev))
              restoredCount++
            }
            forEachWrapped(tables, "udhaar_entries") { id, dev, map ->
              outbox.insertUdhaarEntryIgnore(udhaarEntryFromMap(id, map, dev))
              restoredCount++
            }
            forEachWrapped(tables, "udhaar_sale_items") { id, dev, map ->
              outbox.insertUdhaarSaleItemIgnore(udhaarSaleItemFromMap(id, map, dev))
              restoredCount++
            }
          }
        }

        BackupActionResult.Success(
          message = "Restored $restoredCount records safely (duplicates skipped)",
          recordCount = restoredCount,
        )
      }.getOrElse { e ->
        BackupActionResult.Error(e.localizedMessage ?: "Failed to restore backup file")
      }
    }

  private fun entityWrap(
    id: String,
    deviceId: String,
    syncState: String,
    payload: Map<String, Any>,
  ): JSONObject =
    JSONObject().apply {
      put("id", id)
      put("deviceId", deviceId)
      put("syncState", syncState)
      put("payload", JSONObject(payload))
    }

  private suspend fun forEachWrapped(
    tables: JSONObject,
    name: String,
    block: suspend (id: String, deviceId: String, payload: Map<String, Any>) -> Unit,
  ) {
    val arr = tables.optJSONArray(name) ?: return
    for (i in 0 until arr.length()) {
      val item = arr.optJSONObject(i) ?: continue
      val id = item.optString("id")
      if (id.isBlank()) continue
      val deviceId = item.optString("deviceId")
      val payloadObj = item.optJSONObject("payload") ?: continue
      val map = LinkedHashMap<String, Any>()
      val keys = payloadObj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val v = payloadObj.opt(k)
        if (v != null && v != JSONObject.NULL) {
          map[k] = v
        }
      }
      block(id, deviceId, map)
    }
  }

  private fun sha256Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
  }

  companion object {
    const val BACKUP_FORMAT = "rk_electronics_backup"
    const val SCHEMA_VERSION = 1
  }
}
