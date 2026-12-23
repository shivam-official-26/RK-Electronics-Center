package com.example.data.sync

import com.example.data.local.SyncMetadata
import com.example.data.local.SyncState
import com.example.data.local.entity.BillAttachmentEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CustomerAttachmentEntity
import com.example.data.local.entity.CustomerEntity
import com.example.data.local.entity.ProductEntity
import com.example.data.local.entity.PurchaseEntity
import com.example.data.local.entity.PurchaseItemEntity
import com.example.data.local.entity.PurchasePriceHistoryEntity
import com.example.data.local.entity.QuickSaleAuditLogEntity
import com.example.data.local.entity.QuickSaleEntity
import com.example.data.local.entity.QuickSaleItemEntity
import com.example.data.local.entity.SaleEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.SupplierEntity
import com.example.data.local.entity.SupplierPaymentEntity
import com.example.data.local.entity.UdhaarEntryEntity
import com.example.data.local.entity.UdhaarSaleItemEntity
import com.example.ui.util.formatInrFromPaise
import org.json.JSONObject

/**
 * Bidirectional native-map mappers between Room entities and Firestore sync documents.
 * Uses safe Number coercion and strips nulls so payloads match firestore.rules exactly.
 */
object SyncMappers {

  private fun Map<String, Any?>.clean(): Map<String, Any> {
    val result = LinkedHashMap<String, Any>()
    for ((k, v) in this) {
      if (v != null) result[k] = v
    }
    return result
  }

  private fun Map<String, Any?>.str(key: String, default: String = ""): String =
    this[key] as? String ?: default

  private fun Map<String, Any?>.strOrNull(key: String): String? =
    this[key] as? String

  private fun Map<String, Any?>.long(key: String, default: Long = 0L): Long =
    (this[key] as? Number)?.toLong() ?: default

  private fun Map<String, Any?>.longOrNull(key: String): Long? =
    (this[key] as? Number)?.toLong()

  private fun Map<String, Any?>.int(key: String, default: Int = 0): Int =
    (this[key] as? Number)?.toInt() ?: default

  private fun Map<String, Any?>.intOrNull(key: String): Int? =
    (this[key] as? Number)?.toInt()

  private fun Map<String, Any?>.bool(key: String, default: Boolean = false): Boolean =
    this[key] as? Boolean ?: default

  private fun syncFrom(map: Map<String, Any?>, deviceId: String, state: String): SyncMetadata =
    SyncMetadata(
      createdAt = map.long("createdAtMs", System.currentTimeMillis()),
      updatedAt = map.long("updatedAtMs", System.currentTimeMillis()),
      isDeleted = map.bool("isDeleted", false),
      syncState = state,
      lastModifiedDeviceId = deviceId,
    )

  // --- JSON helpers for local Room conflict snapshots only (Firestore always uses native Maps) ---
  fun mapToJson(map: Map<String, Any>): String {
    val obj = JSONObject()
    map.forEach { (k, v) -> obj.put(k, v) }
    return obj.toString()
  }

  fun jsonToMap(json: String): Map<String, Any> {
    if (json.isBlank()) return emptyMap()
    return runCatching {
      val obj = JSONObject(json)
      val map = LinkedHashMap<String, Any>()
      val keys = obj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val v = obj.opt(k)
        if (v != null && v != JSONObject.NULL) {
          map[k] = v
        }
      }
      map
    }.getOrDefault(emptyMap())
  }

  fun summarizePayload(recordType: String, map: Map<String, Any>): String =
    when (recordType) {
      "PRODUCT" ->
        listOfNotNull(
          map.str("name").takeIf { it.isNotBlank() },
          "Sell: ${formatInrFromPaise(map.long("sellingPricePaise"))}",
          "Buy: ${formatInrFromPaise(map.long("purchasePricePaise"))}",
          if (map.bool("isArchived")) "Archived" else "Active",
        ).joinToString(" · ")
      "CATEGORY" ->
        "${map.str("name")} · ${if (map.bool("isArchived")) "Archived" else "Active"}"
      "CUSTOMER" ->
        listOfNotNull(
          map.str("name").takeIf { it.isNotBlank() },
          map.str("phone").takeIf { it.isNotBlank() },
          map.str("customerType").takeIf { it.isNotBlank() },
        ).joinToString(" · ")
      "SUPPLIER" ->
        listOfNotNull(
          map.str("name").takeIf { it.isNotBlank() },
          map.str("phone").takeIf { it.isNotBlank() },
          map.str("gstin").takeIf { it.isNotBlank() },
        ).joinToString(" · ")
      "PURCHASE" ->
        listOfNotNull(
          map.str("supplierName").takeIf { it.isNotBlank() },
          map.str("status").takeIf { it.isNotBlank() },
          formatInrFromPaise(map.long("totalAmountPaise")),
        ).joinToString(" · ")
      else -> map.entries.take(3).joinToString(" · ") { "${it.key}: ${it.value}" }
    }

  // --- Mutable Entities ---
  fun CategoryEntity.toMap(): Map<String, Any> =
    mapOf(
      "name" to name,
      "description" to description,
      "isArchived" to isArchived,
      "archivedAtMs" to archivedAt,
      "createdAtMs" to sync.createdAt,
      "updatedAtMs" to sync.updatedAt,
      "isDeleted" to sync.isDeleted,
    ).clean()

  fun categoryFromMap(id: String, map: Map<String, Any?>, deviceId: String, state: String) =
    CategoryEntity(
      id = id,
      name = map.str("name"),
      description = map.str("description"),
      isArchived = map.bool("isArchived"),
      archivedAt = map.longOrNull("archivedAtMs"),
      sync = syncFrom(map, deviceId, state),
    )

  fun ProductEntity.toMap(): Map<String, Any> =
    mapOf(
      "sku" to sku,
      "barcode" to barcode,
      "manufacturerPartNumber" to manufacturerPartNumber,
      "name" to name,
      "brand" to brand,
      "model" to model,
      "description" to description,
      "categoryId" to categoryId,
      "unit" to unit,
      "purchasePricePaise" to purchasePricePaise,
      "wholesalePricePaise" to wholesalePricePaise,
      "sellingPricePaise" to sellingPricePaise,
      "mrpPaise" to mrpPaise,
      "gstRatePercent" to gstRatePercent,
      "stockTrackingMode" to stockTrackingMode,
      "stockQuantity" to stockQuantity,
      "openingStock" to openingStock,
      "reorderLevel" to reorderLevel,
      "supplierName" to supplierName,
      "aliases" to aliases,
      "notes" to notes,
      "isArchived" to isArchived,
      "archivedAtMs" to archivedAt,
      "createdAtMs" to sync.createdAt,
      "updatedAtMs" to sync.updatedAt,
      "isDeleted" to sync.isDeleted,
    ).clean()

  fun productFromMap(id: String, map: Map<String, Any?>, deviceId: String, state: String, existingImagePath: String?) =
    ProductEntity(
      id = id,
      sku = map.str("sku"),
      barcode = map.str("barcode"),
      manufacturerPartNumber = map.str("manufacturerPartNumber"),
      name = map.str("name"),
      brand = map.str("brand"),
      model = map.str("model"),
      description = map.str("description"),
      categoryId = map.strOrNull("categoryId"),
      unit = map.str("unit", "PCS"),
      purchasePricePaise = map.long("purchasePricePaise"),
      wholesalePricePaise = map.long("wholesalePricePaise"),
      sellingPricePaise = map.long("sellingPricePaise"),
      mrpPaise = map.longOrNull("mrpPaise"),
      gstRatePercent = map.int("gstRatePercent", 18),
      stockTrackingMode = map.str("stockTrackingMode", "TRACKED"),
      stockQuantity = map.int("stockQuantity"),
      openingStock = map.int("openingStock"),
      reorderLevel = map.int("reorderLevel", 5),
      supplierName = map.str("supplierName"),
      aliases = map.str("aliases"),
      notes = map.str("notes"),
      imagePath = existingImagePath, // local file path stays device-local
      isArchived = map.bool("isArchived"),
      archivedAt = map.longOrNull("archivedAtMs"),
      sync = syncFrom(map, deviceId, state),
    )

  fun CustomerEntity.toMap(): Map<String, Any> =
    mapOf(
      "name" to name,
      "phone" to phone,
      "address" to address,
      "gstin" to gstin,
      "customerType" to customerType,
      "notes" to notes,
      "openingBalancePaise" to openingBalancePaise,
      "udhaarBalancePaise" to udhaarBalancePaise,
      "isArchived" to isArchived,
      "archivedAtMs" to archivedAt,
      "createdAtMs" to sync.createdAt,
      "updatedAtMs" to sync.updatedAt,
      "isDeleted" to sync.isDeleted,
    ).clean()

  fun customerFromMap(id: String, map: Map<String, Any?>, deviceId: String, state: String) =
    CustomerEntity(
      id = id,
      name = map.str("name"),
      phone = map.str("phone"),
      address = map.str("address"),
      gstin = map.str("gstin"),
      customerType = map.str("customerType", "RETAIL"),
      notes = map.str("notes"),
      openingBalancePaise = map.long("openingBalancePaise"),
      udhaarBalancePaise = map.long("udhaarBalancePaise"),
      isArchived = map.bool("isArchived"),
      archivedAt = map.longOrNull("archivedAtMs"),
      sync = syncFrom(map, deviceId, state),
    )

  fun SupplierEntity.toMap(): Map<String, Any> =
    mapOf(
      "name" to name,
      "contactPerson" to contactPerson,
      "phone" to phone,
      "email" to email,
      "gstin" to gstin,
      "address" to address,
      "cityState" to cityState,
      "notes" to notes,
      "openingBalancePaise" to openingBalancePaise,
      "isArchived" to isArchived,
      "archivedAtMs" to archivedAt,
      "createdAtMs" to sync.createdAt,
      "updatedAtMs" to sync.updatedAt,
      "isDeleted" to sync.isDeleted,
    ).clean()

  fun supplierFromMap(id: String, map: Map<String, Any?>, deviceId: String, state: String) =
    SupplierEntity(
      id = id,
      name = map.str("name"),
      contactPerson = map.str("contactPerson"),
      phone = map.str("phone"),
      email = map.str("email"),
      gstin = map.str("gstin"),
      address = map.str("address"),
      cityState = map.str("cityState"),
      notes = map.str("notes"),
      openingBalancePaise = map.long("openingBalancePaise"),
      isArchived = map.bool("isArchived"),
      archivedAt = map.longOrNull("archivedAtMs"),
      sync = syncFrom(map, deviceId, state),
    )

  fun PurchaseEntity.toMap(): Map<String, Any> =
    mapOf(
      "supplierId" to supplierId,
      "supplierName" to supplierName,
      "invoiceNumber" to invoiceNumber,
      "status" to status,
      "subtotalPaise" to subtotalPaise,
      "itemDiscountsPaise" to itemDiscountsPaise,
      "overallDiscountPaise" to overallDiscountPaise,
      "taxAmountPaise" to taxAmountPaise,
      "billTaxOverridePaise" to billTaxOverridePaise,
      "extraChargesPaise" to extraChargesPaise,
      "extraChargesNote" to extraChargesNote,
      "totalAmountPaise" to totalAmountPaise,
      "notes" to notes,
      "purchasedAtMs" to purchasedAt,
      "confirmedAtMs" to confirmedAt,
      "cancelledAtMs" to cancelledAt,
      "cancelReason" to cancelReason,
      "createdAtMs" to sync.createdAt,
      "updatedAtMs" to sync.updatedAt,
      "isDeleted" to sync.isDeleted,
    ).clean()

  fun purchaseFromMap(id: String, map: Map<String, Any?>, deviceId: String, state: String) =
    PurchaseEntity(
      id = id,
      supplierId = map.strOrNull("supplierId"),
      supplierName = map.str("supplierName"),
      invoiceNumber = map.str("invoiceNumber"),
      status = map.str("status", "DRAFT"),
      subtotalPaise = map.long("subtotalPaise"),
      itemDiscountsPaise = map.long("itemDiscountsPaise"),
      overallDiscountPaise = map.long("overallDiscountPaise"),
      taxAmountPaise = map.long("taxAmountPaise"),
      billTaxOverridePaise = map.longOrNull("billTaxOverridePaise"),
      extraChargesPaise = map.long("extraChargesPaise"),
      extraChargesNote = map.str("extraChargesNote"),
      totalAmountPaise = map.long("totalAmountPaise"),
      notes = map.str("notes"),
      purchasedAt = map.long("purchasedAtMs", System.currentTimeMillis()),
      confirmedAt = map.longOrNull("confirmedAtMs"),
      cancelledAt = map.longOrNull("cancelledAtMs"),
      cancelReason = map.str("cancelReason"),
      sync = syncFrom(map, deviceId, state),
    )

  fun BillAttachmentEntity.toMap(): Map<String, Any> =
    mapOf(
      "supplierId" to supplierId,
      "purchaseId" to purchaseId,
      "displayName" to displayName,
      "mimeType" to mimeType,
      "fileType" to fileType,
      "fileSizeBytes" to fileSizeBytes,
      "sha256Checksum" to sha256Checksum,
      "storageProvider" to storageProvider,
      "driveFileId" to driveFileId,
      "driveFolderId" to driveFolderId,
      "driveWebViewLink" to driveWebViewLink,
      "driveSyncStatus" to driveSyncStatus,
      "driveUploadedAtMs" to driveUploadedAt,
      "driveUploadedByEmail" to driveUploadedByEmail,
      "driveUploadError" to driveUploadError,
      "driveUploadAttempts" to driveUploadAttempts,
      "documentCategory" to documentCategory,
      "isVerified" to isVerified,
      "verifiedAtMs" to verifiedAt,
      "verificationNote" to verificationNote,
      "recordedAtMs" to recordedAt,
      "createdAtMs" to sync.createdAt,
      "updatedAtMs" to sync.updatedAt,
      "isDeleted" to sync.isDeleted,
    ).clean()

  fun billAttachmentFromMap(
    id: String,
    map: Map<String, Any?>,
    deviceId: String,
    state: String,
    existingLocalPath: String,
  ) =
    BillAttachmentEntity(
      id = id,
      supplierId = map.strOrNull("supplierId"),
      purchaseId = map.strOrNull("purchaseId"),
      localFilePath = existingLocalPath,
      displayName = map.str("displayName"),
      mimeType = map.str("mimeType"),
      fileType = map.str("fileType", "IMAGE"),
      fileSizeBytes = map.long("fileSizeBytes"),
      sha256Checksum = map.str("sha256Checksum"),
      storageProvider = map.str("storageProvider", "GOOGLE_DRIVE"),
      driveFileId = map.strOrNull("driveFileId"),
      driveFolderId = map.strOrNull("driveFolderId"),
      driveWebViewLink = map.strOrNull("driveWebViewLink"),
      driveSyncStatus = map.str("driveSyncStatus", "PENDING_UPLOAD"),
      driveUploadedAt = map.longOrNull("driveUploadedAtMs"),
      driveUploadedByEmail = map.str("driveUploadedByEmail"),
      driveUploadError = map.str("driveUploadError"),
      driveUploadAttempts = map.int("driveUploadAttempts"),
      localCacheCleaned = false,
      documentCategory = map.str("documentCategory", "PURCHASE_BILL"),
      isVerified = map.bool("isVerified"),
      verifiedAt = map.longOrNull("verifiedAtMs"),
      verificationNote = map.str("verificationNote"),
      recordedAt = map.long("recordedAtMs", System.currentTimeMillis()),
      sync = syncFrom(map, deviceId, state),
    )

  fun CustomerAttachmentEntity.toMap(): Map<String, Any> =
    mapOf(
      "customerId" to customerId,
      "udhaarEntryId" to udhaarEntryId,
      "displayName" to displayName,
      "mimeType" to mimeType,
      "fileType" to fileType,
      "fileSizeBytes" to fileSizeBytes,
      "sha256Checksum" to sha256Checksum,
      "storageProvider" to storageProvider,
      "driveFileId" to driveFileId,
      "driveFolderId" to driveFolderId,
      "driveWebViewLink" to driveWebViewLink,
      "driveSyncStatus" to driveSyncStatus,
      "driveUploadedAtMs" to driveUploadedAt,
      "driveUploadedByEmail" to driveUploadedByEmail,
      "driveUploadError" to driveUploadError,
      "driveUploadAttempts" to driveUploadAttempts,
      "caption" to caption,
      "recordedAtMs" to recordedAt,
      "createdAtMs" to sync.createdAt,
      "updatedAtMs" to sync.updatedAt,
      "isDeleted" to sync.isDeleted,
    ).clean()

  fun customerAttachmentFromMap(
    id: String,
    map: Map<String, Any?>,
    deviceId: String,
    state: String,
    existingLocalPath: String,
  ) =
    CustomerAttachmentEntity(
      id = id,
      customerId = map.str("customerId"),
      udhaarEntryId = map.strOrNull("udhaarEntryId"),
      filePath = existingLocalPath,
      displayName = map.str("displayName"),
      mimeType = map.str("mimeType"),
      fileType = map.str("fileType", "IMAGE"),
      fileSizeBytes = map.long("fileSizeBytes"),
      sha256Checksum = map.str("sha256Checksum"),
      storageProvider = map.str("storageProvider", "GOOGLE_DRIVE"),
      driveFileId = map.strOrNull("driveFileId"),
      driveFolderId = map.strOrNull("driveFolderId"),
      driveWebViewLink = map.strOrNull("driveWebViewLink"),
      driveSyncStatus = map.str("driveSyncStatus", "PENDING_UPLOAD"),
      driveUploadedAt = map.longOrNull("driveUploadedAtMs"),
      driveUploadedByEmail = map.str("driveUploadedByEmail"),
      driveUploadError = map.str("driveUploadError"),
      driveUploadAttempts = map.int("driveUploadAttempts"),
      localCacheCleaned = false,
      caption = map.str("caption"),
      recordedAt = map.long("recordedAtMs", System.currentTimeMillis()),
      sync = syncFrom(map, deviceId, state),
    )

  // --- Immutable Financial & Stock Events ---
  fun StockMovementEntity.toMap(): Map<String, Any> =
    mapOf(
      "productId" to productId,
      "movementType" to movementType,
      "quantityDelta" to quantityDelta,
      "previousQuantity" to previousQuantity,
      "countedQuantity" to countedQuantity,
      "referenceId" to referenceId,
      "note" to note,
      "recordedAtMs" to recordedAt,
      "createdAtMs" to sync.createdAt,
    ).clean()

  fun stockMovementFromMap(id: String, map: Map<String, Any?>, deviceId: String) =
    StockMovementEntity(
      id = id,
      productId = map.str("productId"),
      movementType = map.str("movementType"),
      quantityDelta = map.int("quantityDelta"),
      previousQuantity = map.intOrNull("previousQuantity"),
      countedQuantity = map.intOrNull("countedQuantity"),
      referenceId = map.strOrNull("referenceId"),
      note = map.str("note"),
      recordedAt = map.long("recordedAtMs", System.currentTimeMillis()),
      sync = syncFrom(map, deviceId, SyncState.SYNCED),
    )

  fun PurchasePriceHistoryEntity.toMap(): Map<String, Any> =
    mapOf(
      "productId" to productId,
      "pricePaise" to pricePaise,
      "supplierName" to supplierName,
      "note" to note,
      "recordedAtMs" to recordedAt,
      "createdAtMs" to sync.createdAt,
    ).clean()

  fun priceHistoryFromMap(id: String, map: Map<String, Any?>, deviceId: String) =
    PurchasePriceHistoryEntity(
      id = id,
      productId = map.str("productId"),
      pricePaise = map.long("pricePaise"),
      supplierName = map.str("supplierName"),
      note = map.str("note"),
      recordedAt = map.long("recordedAtMs", System.currentTimeMillis()),
      sync = syncFrom(map, deviceId, SyncState.SYNCED),
    )

  fun QuickSaleEntity.toMap(): Map<String, Any> =
    mapOf(
      "transactionCode" to transactionCode,
      "status" to status,
      "totalAmountPaise" to totalAmountPaise,
      "hasPricedItems" to hasPricedItems,
      "itemCount" to itemCount,
      "totalQuantity" to totalQuantity,
      "notes" to notes,
      "recordedAtMs" to recordedAt,
      "auditNote" to auditNote,
      "replacesTransactionId" to replacesTransactionId,
      "replacedByTransactionId" to replacedByTransactionId,
      "undoneAtMs" to undoneAt,
      "createdAtMs" to sync.createdAt,
    ).clean()

  fun quickSaleFromMap(id: String, map: Map<String, Any?>, deviceId: String) =
    QuickSaleEntity(
      id = id,
      transactionCode = map.str("transactionCode"),
      status = map.str("status", "COMPLETED"),
      totalAmountPaise = map.long("totalAmountPaise"),
      hasPricedItems = map.bool("hasPricedItems"),
      itemCount = map.int("itemCount"),
      totalQuantity = map.int("totalQuantity"),
      notes = map.str("notes"),
      recordedAt = map.long("recordedAtMs", System.currentTimeMillis()),
      auditNote = map.str("auditNote"),
      replacesTransactionId = map.strOrNull("replacesTransactionId"),
      replacedByTransactionId = map.strOrNull("replacedByTransactionId"),
      undoneAt = map.longOrNull("undoneAtMs"),
      sync = syncFrom(map, deviceId, SyncState.SYNCED),
    )

  fun QuickSaleItemEntity.toMap(): Map<String, Any> =
    mapOf(
      "quickSaleId" to quickSaleId,
      "productId" to productId,
      "productNameSnapshot" to productNameSnapshot,
      "productUnitSnapshot" to productUnitSnapshot,
      "wasTracked" to wasTracked,
      "quantity" to quantity,
      "unitPricePaise" to unitPricePaise,
      "lineTotalPaise" to lineTotalPaise,
      "note" to note,
      "createdAtMs" to sync.createdAt,
    ).clean()

  fun quickSaleItemFromMap(id: String, map: Map<String, Any?>, deviceId: String) =
    QuickSaleItemEntity(
      id = id,
      quickSaleId = map.str("quickSaleId"),
      productId = map.str("productId"),
      productNameSnapshot = map.str("productNameSnapshot"),
      productUnitSnapshot = map.str("productUnitSnapshot"),
      wasTracked = map.bool("wasTracked"),
      quantity = map.int("quantity"),
      unitPricePaise = map.longOrNull("unitPricePaise"),
      lineTotalPaise = map.longOrNull("lineTotalPaise"),
      note = map.str("note"),
      sync = syncFrom(map, deviceId, SyncState.SYNCED),
    )

  fun QuickSaleAuditLogEntity.toMap(): Map<String, Any> =
    mapOf(
      "quickSaleId" to quickSaleId,
      "action" to action,
      "summary" to summary,
      "reason" to reason,
      "recordedAtMs" to recordedAt,
      "createdAtMs" to sync.createdAt,
    ).clean()

  fun quickSaleAuditLogFromMap(id: String, map: Map<String, Any?>, deviceId: String) =
    QuickSaleAuditLogEntity(
      id = id,
      quickSaleId = map.str("quickSaleId"),
      action = map.str("action"),
      summary = map.str("summary"),
      reason = map.str("reason"),
      recordedAt = map.long("recordedAtMs", System.currentTimeMillis()),
      sync = syncFrom(map, deviceId, SyncState.SYNCED),
    )

  fun PurchaseItemEntity.toMap(): Map<String, Any> =
    mapOf(
      "purchaseId" to purchaseId,
      "productId" to productId,
      "productNameSnapshot" to productNameSnapshot,
      "productUnitSnapshot" to productUnitSnapshot,
      "wasTracked" to wasTracked,
      "quantity" to quantity,
      "unitRatePaise" to unitRatePaise,
      "discountPaise" to discountPaise,
      "taxRatePercent" to taxRatePercent,
      "taxAmountPaise" to taxAmountPaise,
      "lineTotalPaise" to lineTotalPaise,
      "note" to note,
      "createdAtMs" to sync.createdAt,
    ).clean()

  fun purchaseItemFromMap(id: String, map: Map<String, Any?>, deviceId: String) =
    PurchaseItemEntity(
      id = id,
      purchaseId = map.str("purchaseId"),
      productId = map.str("productId"),
      productNameSnapshot = map.str("productNameSnapshot"),
      productUnitSnapshot = map.str("productUnitSnapshot"),
      wasTracked = map.bool("wasTracked"),
      quantity = map.int("quantity"),
      unitRatePaise = map.long("unitRatePaise"),
      discountPaise = map.long("discountPaise"),
      taxRatePercent = map.int("taxRatePercent"),
      taxAmountPaise = map.long("taxAmountPaise"),
      lineTotalPaise = map.long("lineTotalPaise"),
      note = map.str("note"),
      sync = syncFrom(map, deviceId, SyncState.SYNCED),
    )

  fun SupplierPaymentEntity.toMap(): Map<String, Any> =
    mapOf(
      "supplierId" to supplierId,
      "purchaseId" to purchaseId,
      "entryType" to entryType,
      "amountPaise" to amountPaise,
      "paymentMode" to paymentMode,
      "referenceNumber" to referenceNumber,
      "note" to note,
      "reason" to reason,
      "referencePaymentId" to referencePaymentId,
      "isReversed" to isReversed,
      "reversedByPaymentId" to reversedByPaymentId,
      "reversedAtMs" to reversedAt,
      "paidAtMs" to paidAt,
      "createdAtMs" to sync.createdAt,
    ).clean()

  fun supplierPaymentFromMap(id: String, map: Map<String, Any?>, deviceId: String) =
    SupplierPaymentEntity(
      id = id,
      supplierId = map.str("supplierId"),
      purchaseId = map.strOrNull("purchaseId"),
      entryType = map.str("entryType", "PAYMENT"),
      amountPaise = map.long("amountPaise"),
      paymentMode = map.str("paymentMode", "CASH"),
      referenceNumber = map.str("referenceNumber"),
      note = map.str("note"),
      reason = map.str("reason"),
      referencePaymentId = map.strOrNull("referencePaymentId"),
      isReversed = map.bool("isReversed"),
      reversedByPaymentId = map.strOrNull("reversedByPaymentId"),
      reversedAt = map.longOrNull("reversedAtMs"),
      paidAt = map.long("paidAtMs", System.currentTimeMillis()),
      sync = syncFrom(map, deviceId, SyncState.SYNCED),
    )

  fun SaleEntity.toMap(): Map<String, Any> =
    mapOf(
      "customerId" to customerId,
      "invoiceNumber" to invoiceNumber,
      "totalAmountPaise" to totalAmountPaise,
      "paidAmountPaise" to paidAmountPaise,
      "paymentMode" to paymentMode,
      "soldAtMs" to soldAt,
      "createdAtMs" to sync.createdAt,
    ).clean()

  fun saleFromMap(id: String, map: Map<String, Any?>, deviceId: String) =
    SaleEntity(
      id = id,
      customerId = map.strOrNull("customerId"),
      invoiceNumber = map.str("invoiceNumber"),
      totalAmountPaise = map.long("totalAmountPaise"),
      paidAmountPaise = map.long("paidAmountPaise"),
      paymentMode = map.str("paymentMode", "CASH"),
      soldAt = map.long("soldAtMs", System.currentTimeMillis()),
      sync = syncFrom(map, deviceId, SyncState.SYNCED),
    )

  fun UdhaarEntryEntity.toMap(): Map<String, Any> =
    mapOf(
      "customerId" to customerId,
      "entryType" to entryType,
      "entryKind" to entryKind,
      "amountPaise" to amountPaise,
      "paymentMode" to paymentMode,
      "referenceNumber" to referenceNumber,
      "note" to note,
      "reason" to reason,
      "referenceEntryId" to referenceEntryId,
      "isReversed" to isReversed,
      "reversedByEntryId" to reversedByEntryId,
      "reversedAtMs" to reversedAt,
      "recordedAtMs" to recordedAt,
      "createdAtMs" to sync.createdAt,
    ).clean()

  fun udhaarEntryFromMap(id: String, map: Map<String, Any?>, deviceId: String) =
    UdhaarEntryEntity(
      id = id,
      customerId = map.str("customerId"),
      entryType = map.str("entryType"),
      entryKind = map.str("entryKind", "MANUAL_DEBIT"),
      amountPaise = map.long("amountPaise"),
      paymentMode = map.strOrNull("paymentMode"),
      referenceNumber = map.str("referenceNumber"),
      note = map.str("note"),
      reason = map.str("reason"),
      referenceEntryId = map.strOrNull("referenceEntryId"),
      isReversed = map.bool("isReversed"),
      reversedByEntryId = map.strOrNull("reversedByEntryId"),
      reversedAt = map.longOrNull("reversedAtMs"),
      recordedAt = map.long("recordedAtMs", System.currentTimeMillis()),
      sync = syncFrom(map, deviceId, SyncState.SYNCED),
    )

  fun UdhaarSaleItemEntity.toMap(): Map<String, Any> =
    mapOf(
      "udhaarEntryId" to udhaarEntryId,
      "customerId" to customerId,
      "productId" to productId,
      "productNameSnapshot" to productNameSnapshot,
      "productUnitSnapshot" to productUnitSnapshot,
      "wasTracked" to wasTracked,
      "quantity" to quantity,
      "unitPricePaise" to unitPricePaise,
      "lineTotalPaise" to lineTotalPaise,
      "note" to note,
      "createdAtMs" to sync.createdAt,
    ).clean()

  fun udhaarSaleItemFromMap(id: String, map: Map<String, Any?>, deviceId: String) =
    UdhaarSaleItemEntity(
      id = id,
      udhaarEntryId = map.str("udhaarEntryId"),
      customerId = map.str("customerId"),
      productId = map.str("productId"),
      productNameSnapshot = map.str("productNameSnapshot"),
      productUnitSnapshot = map.str("productUnitSnapshot"),
      wasTracked = map.bool("wasTracked"),
      quantity = map.int("quantity"),
      unitPricePaise = map.long("unitPricePaise"),
      lineTotalPaise = map.long("lineTotalPaise"),
      note = map.str("note"),
      sync = syncFrom(map, deviceId, SyncState.SYNCED),
    )
}
