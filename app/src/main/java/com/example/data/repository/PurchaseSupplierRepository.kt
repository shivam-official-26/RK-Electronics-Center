package com.example.data.repository

import com.example.data.local.SyncMetadata
import com.example.data.local.SyncState
import com.example.data.local.dao.BillAttachmentDao
import com.example.data.local.dao.ProductDao
import com.example.data.local.dao.PurchaseDao
import com.example.data.local.dao.ShopSettingsDao
import com.example.data.local.dao.SupplierDao
import com.example.data.local.dao.SupplierPaymentDao
import com.example.data.local.entity.BillAttachmentEntity
import com.example.data.local.entity.PurchaseEntity
import com.example.data.local.entity.PurchaseItemEntity
import com.example.data.local.entity.PurchasePriceHistoryEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.SupplierEntity
import com.example.data.local.entity.SupplierPaymentEntity
import com.example.data.model.AttachmentFileType
import com.example.data.model.BillAttachment
import com.example.data.model.BillAttachmentDraft
import com.example.data.model.BillStorageProvider
import com.example.data.model.CalculatedPurchaseLine
import com.example.data.model.CalculatedPurchaseTotals
import com.example.data.model.DriveSyncStatus
import com.example.data.model.PaymentMethod
import com.example.data.model.PurchaseDetail
import com.example.data.model.PurchaseDraft
import com.example.data.model.PurchaseField
import com.example.data.model.PurchaseItem
import com.example.data.model.PurchaseItemDraft
import com.example.data.model.PurchaseResult
import com.example.data.model.PurchaseStatus
import com.example.data.model.PurchaseSummary
import com.example.data.model.PurchasesOverviewStats
import com.example.data.model.SharedDocumentCategory
import com.example.data.model.StockTrackingMode
import com.example.data.model.SupplierDetail
import com.example.data.model.SupplierDraft
import com.example.data.model.SupplierPayment
import com.example.data.model.SupplierPaymentDraft
import com.example.data.model.SupplierPaymentType
import com.example.data.model.SupplierSummary
import java.math.BigInteger
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Pure overflow-safe integer-paise calculation for purchases (discounts, GST/tax, extra charges).
 */
object PurchaseCalculator {
  fun calculateTotals(
    items: List<PurchaseItemDraft>,
    overallDiscountPaise: Long = 0L,
    billTaxOverridePaise: Long? = null,
    extraChargesPaise: Long = 0L,
  ): CalculatedPurchaseTotals {
    var subtotal = 0L
    var itemDiscounts = 0L
    var rawTaxSum = 0L

    val calculatedLines =
      items.map { item ->
        val lineSubtotal = item.quantity.coerceAtLeast(0).toLong() * item.unitRatePaise.coerceAtLeast(0L)
        val lineDiscount = item.discountPaise.coerceIn(0L, lineSubtotal)
        val lineTaxable = lineSubtotal - lineDiscount
        val taxPct = item.taxRatePercent.coerceIn(0, 100)
        val lineTax = roundHalfUpPercent(lineTaxable, taxPct)
        val lineTotal = lineTaxable + lineTax

        subtotal += lineSubtotal
        itemDiscounts += lineDiscount
        rawTaxSum += lineTax

        CalculatedPurchaseLine(
          lineSubtotalPaise = lineSubtotal,
          lineDiscountPaise = lineDiscount,
          lineTaxablePaise = lineTaxable,
          lineTaxPaise = lineTax,
          lineTotalPaise = lineTotal,
        )
      }

    val afterItemDiscounts = (subtotal - itemDiscounts).coerceAtLeast(0L)
    val clampedOverallDiscount = overallDiscountPaise.coerceIn(0L, afterItemDiscounts)
    val taxableBase = afterItemDiscounts - clampedOverallDiscount

    val taxAmount =
      when {
        billTaxOverridePaise != null -> billTaxOverridePaise.coerceAtLeast(0L)
        afterItemDiscounts > 0L && clampedOverallDiscount > 0L -> {
          val num =
            BigInteger.valueOf(rawTaxSum)
              .multiply(BigInteger.valueOf(taxableBase))
              .add(BigInteger.valueOf(afterItemDiscounts / 2L))
          num.divide(BigInteger.valueOf(afterItemDiscounts)).toLong()
        }
        else -> rawTaxSum
      }

    val clampedCharges = extraChargesPaise.coerceAtLeast(0L)
    val total = taxableBase + taxAmount + clampedCharges

    return CalculatedPurchaseTotals(
      lines = calculatedLines,
      subtotalPaise = subtotal,
      itemDiscountsPaise = itemDiscounts,
      overallDiscountPaise = clampedOverallDiscount,
      taxableAmountPaise = taxableBase,
      taxAmountPaise = taxAmount,
      extraChargesPaise = clampedCharges,
      totalAmountPaise = total,
    )
  }

  private fun roundHalfUpPercent(amountPaise: Long, percent: Int): Long {
    if (amountPaise <= 0L || percent <= 0) return 0L
    return BigInteger.valueOf(amountPaise)
      .multiply(BigInteger.valueOf(percent.toLong()))
      .add(BigInteger.valueOf(50L))
      .divide(BigInteger.valueOf(100L))
      .toLong()
  }
}

interface PurchaseSupplierRepository {
  val allSuppliers: Flow<List<SupplierSummary>>
  val allPurchases: Flow<List<PurchaseSummary>>
  val allPayments: Flow<List<SupplierPayment>>
  val allBills: Flow<List<BillAttachment>>
  val overviewStats: Flow<PurchasesOverviewStats>

  fun observeSupplierDetail(supplierId: String): Flow<SupplierDetail?>

  fun observePurchaseDetail(purchaseId: String): Flow<PurchaseDetail?>

  suspend fun getSupplierOnce(supplierId: String): SupplierEntity?

  suspend fun getPurchaseOnce(purchaseId: String): PurchaseEntity?

  suspend fun getPurchaseItemsOnce(purchaseId: String): List<PurchaseItemEntity>

  suspend fun saveSupplier(draft: SupplierDraft): PurchaseResult<SupplierEntity>

  suspend fun setSupplierArchived(supplierId: String, archived: Boolean): PurchaseResult<Unit>

  suspend fun savePurchase(draft: PurchaseDraft): PurchaseResult<PurchaseEntity>

  suspend fun confirmPurchase(purchaseId: String): PurchaseResult<PurchaseEntity>

  suspend fun cancelPurchase(purchaseId: String, reason: String): PurchaseResult<PurchaseEntity>

  suspend fun recordSupplierPayment(
    draft: SupplierPaymentDraft
  ): PurchaseResult<SupplierPaymentEntity>

  suspend fun reverseSupplierPayment(
    paymentId: String,
    reason: String,
  ): PurchaseResult<SupplierPaymentEntity>

  /**
   * Saves a standalone or linked bill attachment. NEVER creates a purchase,
   * NEVER adds stock, and NEVER changes supplier balances.
   */
  suspend fun addBillAttachment(
    draft: BillAttachmentDraft,
    supplierId: String? = null,
    purchaseId: String? = null,
  ): PurchaseResult<BillAttachment>

  suspend fun linkBillToPurchase(
    billId: String,
    purchaseId: String?,
    supplierId: String?,
  ): PurchaseResult<Unit>

  suspend fun setBillVerified(
    billId: String,
    verified: Boolean,
    verificationNote: String,
  ): PurchaseResult<Unit>
}

class OfflineFirstPurchaseSupplierRepository(
  private val supplierDao: SupplierDao,
  private val purchaseDao: PurchaseDao,
  private val paymentDao: SupplierPaymentDao,
  private val billDao: BillAttachmentDao,
  private val productDao: ProductDao,
  private val settingsDao: ShopSettingsDao,
  private val onAttachmentQueued: () -> Unit = {},
) : PurchaseSupplierRepository {

  private val baseData =
    combine(
      supplierDao.observeAllSuppliers(),
      purchaseDao.observeAllPurchases(),
      purchaseDao.observeAllPurchaseItems(),
      paymentDao.observeAllPayments(),
      billDao.observeAllBills(),
    ) { suppliers, purchases, items, payments, bills ->
      RawPurchaseBundle(suppliers, purchases, items, payments, bills)
    }

  override val allSuppliers: Flow<List<SupplierSummary>> =
    baseData.combine(settingsDao.observeSettings()) { bundle, _ ->
      buildSupplierSummaries(bundle)
    }

  override val allPurchases: Flow<List<PurchaseSummary>> =
    baseData.combine(settingsDao.observeSettings()) { bundle, _ ->
      buildPurchaseSummaries(bundle)
    }

  override val allPayments: Flow<List<SupplierPayment>> =
    baseData.combine(settingsDao.observeSettings()) { bundle, _ ->
      val supplierNames = bundle.suppliers.associate { it.id to it.name }
      val invoiceRefs = bundle.purchases.associate { it.id to it.invoiceNumber.ifBlank { "Draft Bill" } }
      bundle.payments.map { it.toDomain(supplierNames, invoiceRefs) }
    }

  override val allBills: Flow<List<BillAttachment>> =
    baseData.combine(settingsDao.observeSettings()) { bundle, _ ->
      val supplierNames = bundle.suppliers.associate { it.id to it.name }
      val invoiceRefs = bundle.purchases.associate { it.id to it.invoiceNumber.ifBlank { "Bill" } }
      bundle.bills.map { it.toDomain(supplierNames, invoiceRefs) }
    }

  override val overviewStats: Flow<PurchasesOverviewStats> =
    baseData.combine(settingsDao.observeSettings()) { bundle, _ ->
      val supplierSummaries = buildSupplierSummaries(bundle)
      val activeSuppliers = supplierSummaries.filter { !it.isArchived }
      val confirmed =
        bundle.purchases.filter {
          PurchaseStatus.fromStorageValue(it.status) == PurchaseStatus.CONFIRMED
        }
      val drafts =
        bundle.purchases.filter {
          PurchaseStatus.fromStorageValue(it.status) == PurchaseStatus.DRAFT
        }
      val netPaid =
        bundle.payments.sumOf { p ->
          if (SupplierPaymentType.fromStorageValue(p.entryType) == SupplierPaymentType.PAYMENT)
            p.amountPaise
          else -p.amountPaise
        }
      PurchasesOverviewStats(
        confirmedCount = confirmed.size,
        draftCount = drafts.size,
        totalConfirmedPaise = confirmed.sumOf { it.totalAmountPaise },
        totalPaidNetPaise = netPaid,
        totalPayableDuePaise = supplierSummaries.sumOf { it.outstandingPaise.coerceAtLeast(0L) },
        unlinkedBillCount = bundle.bills.count { it.purchaseId.isNullOrBlank() },
        activeSupplierCount = activeSuppliers.size,
      )
    }

  override fun observeSupplierDetail(supplierId: String): Flow<SupplierDetail?> =
    baseData.combine(settingsDao.observeSettings()) { bundle, _ ->
      val supplier = bundle.suppliers.firstOrNull { it.id == supplierId } ?: return@combine null
      val supplierSummaries = buildSupplierSummaries(bundle)
      val summary = supplierSummaries.first { it.id == supplier.id }
      val purchaseSummaries =
        buildPurchaseSummaries(bundle).filter { it.supplierId == supplierId }
      val supplierNames = bundle.suppliers.associate { it.id to it.name }
      val invoiceRefs = bundle.purchases.associate { it.id to it.invoiceNumber.ifBlank { "Bill" } }
      val payments =
        bundle.payments
          .filter { it.supplierId == supplierId }
          .map { it.toDomain(supplierNames, invoiceRefs) }
      val bills =
        bundle.bills
          .filter { it.supplierId == supplierId }
          .map { it.toDomain(supplierNames, invoiceRefs) }
      SupplierDetail(
        summary = summary,
        purchases = purchaseSummaries,
        payments = payments,
        bills = bills,
      )
    }

  override fun observePurchaseDetail(purchaseId: String): Flow<PurchaseDetail?> =
    baseData.combine(settingsDao.observeSettings()) { bundle, _ ->
      val summary =
        buildPurchaseSummaries(bundle).firstOrNull { it.id == purchaseId } ?: return@combine null
      val supplierNames = bundle.suppliers.associate { it.id to it.name }
      val invoiceRefs = bundle.purchases.associate { it.id to it.invoiceNumber.ifBlank { "Bill" } }
      PurchaseDetail(
        summary = summary,
        items = bundle.items.filter { it.purchaseId == purchaseId }.map { it.toDomain() },
        payments =
          bundle.payments
            .filter { it.purchaseId == purchaseId }
            .map { it.toDomain(supplierNames, invoiceRefs) },
        bills =
          bundle.bills
            .filter { it.purchaseId == purchaseId }
            .map { it.toDomain(supplierNames, invoiceRefs) },
      )
    }

  override suspend fun getSupplierOnce(supplierId: String): SupplierEntity? =
    supplierDao.getSupplierById(supplierId)

  override suspend fun getPurchaseOnce(purchaseId: String): PurchaseEntity? =
    purchaseDao.getPurchaseById(purchaseId)

  override suspend fun getPurchaseItemsOnce(purchaseId: String): List<PurchaseItemEntity> =
    purchaseDao.getItemsForPurchase(purchaseId)

  override suspend fun saveSupplier(draft: SupplierDraft): PurchaseResult<SupplierEntity> {
    val cleanName = draft.name.trim()
    if (cleanName.isEmpty()) {
      return PurchaseResult.ValidationError(
        PurchaseField.SUPPLIER_NAME,
        "Supplier name is required",
      )
    }
    val cleanPhone = draft.phone.trim()
    if (cleanPhone.isNotEmpty()) {
      val digits = cleanPhone.filter { it.isDigit() }
      if (digits.length < 7 || digits.length > 15) {
        return PurchaseResult.ValidationError(
          PurchaseField.SUPPLIER_PHONE,
          "Enter a valid phone number (7–15 digits) or leave blank",
        )
      }
    }
    val existingByName = supplierDao.findActiveByName(cleanName)
    if (existingByName != null && existingByName.id != draft.existingSupplierId) {
      return PurchaseResult.ValidationError(
        PurchaseField.SUPPLIER_NAME,
        "An active supplier with this name already exists",
      )
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()

    val entity =
      if (draft.existingSupplierId != null) {
        val current =
          supplierDao.getSupplierById(draft.existingSupplierId)
            ?: return PurchaseResult.ValidationError(PurchaseField.GENERAL, "Supplier not found")
        // Opening balance locked after creation to protect financial history.
        current.copy(
          name = cleanName,
          contactPerson = draft.contactPerson.trim(),
          phone = cleanPhone,
          email = draft.email.trim(),
          gstin = draft.gstin.trim().uppercase(),
          address = draft.address.trim(),
          cityState = draft.cityState.trim(),
          notes = draft.notes.trim(),
          sync = current.sync.copy(updatedAt = now, syncState = SyncState.PENDING_UPLOAD, lastModifiedDeviceId = deviceId),
        )
      } else {
        SupplierEntity(
          id = UUID.randomUUID().toString(),
          name = cleanName,
          contactPerson = draft.contactPerson.trim(),
          phone = cleanPhone,
          email = draft.email.trim(),
          gstin = draft.gstin.trim().uppercase(),
          address = draft.address.trim(),
          cityState = draft.cityState.trim(),
          notes = draft.notes.trim(),
          openingBalancePaise = draft.openingBalancePaise,
          sync = syncMeta(now, deviceId),
        )
      }

    supplierDao.upsertSupplier(entity)
    return PurchaseResult.Success(entity)
  }

  override suspend fun setSupplierArchived(
    supplierId: String,
    archived: Boolean,
  ): PurchaseResult<Unit> {
    val current =
      supplierDao.getSupplierById(supplierId)
        ?: return PurchaseResult.ValidationError(PurchaseField.GENERAL, "Supplier not found")
    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    supplierDao.updateSupplier(
      current.copy(
        isArchived = archived,
        archivedAt = if (archived) now else null,
        sync = current.sync.copy(updatedAt = now, syncState = SyncState.PENDING_UPLOAD, lastModifiedDeviceId = deviceId),
      )
    )
    return PurchaseResult.Success(Unit)
  }

  override suspend fun savePurchase(draft: PurchaseDraft): PurchaseResult<PurchaseEntity> {
    val supplier =
      supplierDao.getSupplierById(draft.supplierId)
        ?: return PurchaseResult.ValidationError(
          PurchaseField.PURCHASE_SUPPLIER,
          "Select a supplier for this purchase",
        )
    if (draft.items.isEmpty()) {
      return PurchaseResult.ValidationError(
        PurchaseField.ITEMS,
        "Add at least one item to create a purchase",
      )
    }
    for (item in draft.items) {
      if (item.quantity <= 0) {
        return PurchaseResult.ValidationError(
          PurchaseField.ITEMS,
          "Every item quantity must be at least 1",
        )
      }
      if (item.unitRatePaise <= 0L) {
        return PurchaseResult.ValidationError(
          PurchaseField.ITEMS,
          "Every item rate must be greater than ₹0",
        )
      }
      val subtotal = item.quantity.toLong() * item.unitRatePaise
      if (item.discountPaise < 0L || item.discountPaise > subtotal) {
        return PurchaseResult.ValidationError(
          PurchaseField.DISCOUNT,
          "Item discount cannot be negative or exceed the item subtotal",
        )
      }
      if (item.taxRatePercent !in 0..100) {
        return PurchaseResult.ValidationError(
          PurchaseField.TAX,
          "GST/tax rate must be between 0% and 100%",
        )
      }
    }
    if (draft.overallDiscountPaise < 0L) {
      return PurchaseResult.ValidationError(
        PurchaseField.DISCOUNT,
        "Overall discount cannot be negative",
      )
    }
    if (draft.extraChargesPaise < 0L) {
      return PurchaseResult.ValidationError(
        PurchaseField.CHARGES,
        "Extra charges cannot be negative",
      )
    }

    val existing = draft.existingPurchaseId?.let { purchaseDao.getPurchaseById(it) }
    if (existing != null && PurchaseStatus.fromStorageValue(existing.status) != PurchaseStatus.DRAFT) {
      return PurchaseResult.ValidationError(
        PurchaseField.GENERAL,
        "Confirmed or cancelled purchases cannot be overwritten",
      )
    }

    val totals =
      PurchaseCalculator.calculateTotals(
        items = draft.items,
        overallDiscountPaise = draft.overallDiscountPaise,
        billTaxOverridePaise = draft.billTaxOverridePaise,
        extraChargesPaise = draft.extraChargesPaise,
      )

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val purchaseId = existing?.id ?: UUID.randomUUID().toString()

    val itemEntities = mutableListOf<PurchaseItemEntity>()
    for ((index, lineDraft) in draft.items.withIndex()) {
      val product =
        productDao.getProductById(lineDraft.productId)
          ?: return PurchaseResult.ValidationError(PurchaseField.ITEMS, "Selected product not found")
      val calc = totals.lines[index]
      val isTracked =
        StockTrackingMode.fromStorageValue(product.stockTrackingMode) == StockTrackingMode.TRACKED
      itemEntities +=
        PurchaseItemEntity(
          id = UUID.randomUUID().toString(),
          purchaseId = purchaseId,
          productId = product.id,
          productNameSnapshot = product.name,
          productUnitSnapshot = product.unit,
          wasTracked = isTracked,
          quantity = lineDraft.quantity,
          unitRatePaise = lineDraft.unitRatePaise,
          discountPaise = calc.lineDiscountPaise,
          taxRatePercent = lineDraft.taxRatePercent.coerceIn(0, 100),
          taxAmountPaise = calc.lineTaxPaise,
          lineTotalPaise = calc.lineTotalPaise,
          note = lineDraft.note.trim(),
          sync = syncMeta(now, deviceId),
        )
    }

    val purchaseEntity =
      PurchaseEntity(
        id = purchaseId,
        supplierId = supplier.id,
        supplierName = supplier.name,
        invoiceNumber = draft.invoiceNumber.trim(),
        status = PurchaseStatus.DRAFT.storageValue,
        subtotalPaise = totals.subtotalPaise,
        itemDiscountsPaise = totals.itemDiscountsPaise,
        overallDiscountPaise = totals.overallDiscountPaise,
        taxAmountPaise = totals.taxAmountPaise,
        billTaxOverridePaise = draft.billTaxOverridePaise,
        extraChargesPaise = totals.extraChargesPaise,
        extraChargesNote = draft.extraChargesNote.trim(),
        totalAmountPaise = totals.totalAmountPaise,
        notes = draft.notes.trim(),
        purchasedAt = draft.purchasedAt,
        sync = existing?.sync?.copy(updatedAt = now, syncState = SyncState.PENDING_UPLOAD, lastModifiedDeviceId = deviceId)
          ?: syncMeta(now, deviceId),
      )

    purchaseDao.upsertPurchase(purchaseEntity)
    purchaseDao.deleteItemsForPurchase(purchaseId)
    purchaseDao.insertPurchaseItems(itemEntities)

    draft.newBills.forEach { billDraft ->
      billDao.upsertBill(
        BillAttachmentEntity(
          id = UUID.randomUUID().toString(),
          supplierId = supplier.id,
          purchaseId = purchaseId,
          localFilePath = billDraft.localFilePath,
          displayName = billDraft.displayName.ifBlank { "Purchase Bill" },
          mimeType = billDraft.mimeType.ifBlank { "application/octet-stream" },
          fileType = billDraft.fileType.storageValue,
          fileSizeBytes = billDraft.fileSizeBytes,
          sha256Checksum = billDraft.sha256Checksum,
          storageProvider = BillStorageProvider.GOOGLE_DRIVE.storageValue,
          driveSyncStatus = DriveSyncStatus.PENDING_UPLOAD.storageValue,
          documentCategory = billDraft.documentCategory.storageValue,
          recordedAt = now,
          sync = syncMeta(now, deviceId),
        )
      )
    }
    if (draft.newBills.isNotEmpty()) onAttachmentQueued()

    draft.existingBillIdsToLink.forEach { billId ->
      billDao.linkBillToPurchase(
        billId = billId,
        purchaseId = purchaseId,
        supplierId = supplier.id,
        updatedAt = now,
        deviceId = deviceId,
      )
    }

    return if (draft.confirmImmediately) {
      confirmPurchase(purchaseId)
    } else {
      PurchaseResult.Success(purchaseEntity)
    }
  }

  override suspend fun confirmPurchase(purchaseId: String): PurchaseResult<PurchaseEntity> {
    val purchase =
      purchaseDao.getPurchaseById(purchaseId)
        ?: return PurchaseResult.ValidationError(PurchaseField.GENERAL, "Purchase not found")
    val status = PurchaseStatus.fromStorageValue(purchase.status)
    if (status == PurchaseStatus.CONFIRMED) {
      return PurchaseResult.ValidationError(
        PurchaseField.GENERAL,
        "This purchase is already confirmed",
      )
    }
    if (status == PurchaseStatus.CANCELLED) {
      return PurchaseResult.ValidationError(
        PurchaseField.GENERAL,
        "Cancelled purchases cannot be confirmed",
      )
    }

    val items = purchaseDao.getItemsForPurchase(purchaseId)
    if (items.isEmpty()) {
      return PurchaseResult.ValidationError(
        PurchaseField.ITEMS,
        "Cannot confirm a purchase without items",
      )
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()

    for (item in items) {
      val product = productDao.getProductById(item.productId) ?: continue
      val isCurrentlyTracked =
        StockTrackingMode.fromStorageValue(product.stockTrackingMode) == StockTrackingMode.TRACKED

      // CRITICAL: Add stock ONLY for TRACKED products.
      if (isCurrentlyTracked) {
        val currentQty = productDao.getCalculatedStockForProduct(product.id)
        productDao.insertStockMovement(
          StockMovementEntity(
            id = UUID.randomUUID().toString(),
            productId = product.id,
            movementType = "PURCHASE_IN",
            quantityDelta = item.quantity,
            previousQuantity = currentQty,
            referenceId = purchase.id,
            note =
              "Purchase from ${purchase.supplierName}" +
                purchase.invoiceNumber.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty(),
            recordedAt = now,
            sync = syncMeta(now, deviceId),
          )
        )
      }

      // Preserve historical purchase price instead of overwriting history.
      if (item.unitRatePaise > 0L) {
        productDao.insertPriceHistory(
          PurchasePriceHistoryEntity(
            id = UUID.randomUUID().toString(),
            productId = product.id,
            pricePaise = item.unitRatePaise,
            supplierName = purchase.supplierName,
            note =
              "Confirmed purchase" +
                purchase.invoiceNumber.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty(),
            recordedAt = now,
            sync = syncMeta(now, deviceId),
          )
        )
        if (product.purchasePricePaise != item.unitRatePaise) {
          productDao.upsertProduct(
            product.copy(
              purchasePricePaise = item.unitRatePaise,
              supplierName = purchase.supplierName.ifBlank { product.supplierName },
              sync = product.sync.copy(updatedAt = now, syncState = SyncState.PENDING_UPLOAD, lastModifiedDeviceId = deviceId),
            )
          )
        }
      }
    }

    val confirmed =
      purchase.copy(
        status = PurchaseStatus.CONFIRMED.storageValue,
        confirmedAt = now,
        sync = purchase.sync.copy(updatedAt = now, syncState = SyncState.PENDING_UPLOAD, lastModifiedDeviceId = deviceId),
      )
    purchaseDao.updatePurchase(confirmed)
    return PurchaseResult.Success(confirmed)
  }

  override suspend fun cancelPurchase(
    purchaseId: String,
    reason: String,
  ): PurchaseResult<PurchaseEntity> {
    val purchase =
      purchaseDao.getPurchaseById(purchaseId)
        ?: return PurchaseResult.ValidationError(PurchaseField.GENERAL, "Purchase not found")
    val currentStatus = PurchaseStatus.fromStorageValue(purchase.status)
    if (currentStatus == PurchaseStatus.CANCELLED) {
      return PurchaseResult.ValidationError(
        PurchaseField.GENERAL,
        "This purchase is already cancelled",
      )
    }
    val cleanReason = reason.trim()
    if (cleanReason.isEmpty()) {
      return PurchaseResult.ValidationError(
        PurchaseField.REASON,
        "Provide a reason to cancel this purchase",
      )
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()

    // Reverse tracked stock movements ONLY if this purchase was previously confirmed.
    if (currentStatus == PurchaseStatus.CONFIRMED) {
      val items = purchaseDao.getItemsForPurchase(purchaseId)
      for (item in items) {
        val product = productDao.getProductById(item.productId) ?: continue
        val isTracked =
          StockTrackingMode.fromStorageValue(product.stockTrackingMode) == StockTrackingMode.TRACKED
        if (isTracked) {
          val currentQty = productDao.getCalculatedStockForProduct(product.id)
          productDao.insertStockMovement(
            StockMovementEntity(
              id = UUID.randomUUID().toString(),
              productId = product.id,
              movementType = "PURCHASE_CANCEL_REVERSAL",
              quantityDelta = -item.quantity,
              previousQuantity = currentQty,
              referenceId = purchase.id,
              note = "Cancelled purchase (${purchase.supplierName}): $cleanReason",
              recordedAt = now,
              sync = syncMeta(now, deviceId),
            )
          )
        }
      }
    }

    val cancelled =
      purchase.copy(
        status = PurchaseStatus.CANCELLED.storageValue,
        cancelledAt = now,
        cancelReason = cleanReason,
        sync = purchase.sync.copy(updatedAt = now, syncState = SyncState.PENDING_UPLOAD, lastModifiedDeviceId = deviceId),
      )
    purchaseDao.updatePurchase(cancelled)
    return PurchaseResult.Success(cancelled)
  }

  override suspend fun recordSupplierPayment(
    draft: SupplierPaymentDraft
  ): PurchaseResult<SupplierPaymentEntity> {
    val supplier =
      supplierDao.getSupplierById(draft.supplierId)
        ?: return PurchaseResult.ValidationError(PurchaseField.GENERAL, "Supplier not found")
    if (draft.amountPaise <= 0L) {
      return PurchaseResult.ValidationError(
        PurchaseField.PAYMENT_AMOUNT,
        "Payment amount must be greater than ₹0",
      )
    }
    if (draft.purchaseId != null) {
      val purchase =
        purchaseDao.getPurchaseById(draft.purchaseId)
          ?: return PurchaseResult.ValidationError(PurchaseField.GENERAL, "Linked purchase not found")
      if (purchase.supplierId != supplier.id) {
        return PurchaseResult.ValidationError(
          PurchaseField.GENERAL,
          "Purchase does not belong to selected supplier",
        )
      }
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val payment =
      SupplierPaymentEntity(
        id = UUID.randomUUID().toString(),
        supplierId = supplier.id,
        purchaseId = draft.purchaseId,
        entryType = SupplierPaymentType.PAYMENT.storageValue,
        amountPaise = draft.amountPaise,
        paymentMode = draft.paymentMethod.storageValue,
        referenceNumber = draft.referenceNumber.trim(),
        note = draft.note.trim(),
        paidAt = draft.paidAt,
        sync = syncMeta(now, deviceId),
      )
    paymentDao.insertPayment(payment)
    return PurchaseResult.Success(payment)
  }

  override suspend fun reverseSupplierPayment(
    paymentId: String,
    reason: String,
  ): PurchaseResult<SupplierPaymentEntity> {
    val original =
      paymentDao.getPaymentById(paymentId)
        ?: return PurchaseResult.ValidationError(PurchaseField.GENERAL, "Payment not found")
    if (original.isReversed) {
      return PurchaseResult.ValidationError(
        PurchaseField.GENERAL,
        "This payment is already reversed",
      )
    }
    if (SupplierPaymentType.fromStorageValue(original.entryType) == SupplierPaymentType.REVERSAL) {
      return PurchaseResult.ValidationError(
        PurchaseField.GENERAL,
        "A reversal cannot be reversed again",
      )
    }
    val cleanReason = reason.trim()
    if (cleanReason.isEmpty()) {
      return PurchaseResult.ValidationError(
        PurchaseField.REASON,
        "Reason is required to reverse a supplier payment",
      )
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val reversal =
      SupplierPaymentEntity(
        id = UUID.randomUUID().toString(),
        supplierId = original.supplierId,
        purchaseId = original.purchaseId,
        entryType = SupplierPaymentType.REVERSAL.storageValue,
        amountPaise = original.amountPaise,
        paymentMode = original.paymentMode,
        referenceNumber = original.referenceNumber,
        note = "Reversal of payment",
        reason = cleanReason,
        referencePaymentId = original.id,
        paidAt = now,
        sync = syncMeta(now, deviceId),
      )
    paymentDao.insertPayment(reversal)
    paymentDao.markPaymentReversed(original.id, reversal.id, now, deviceId)
    return PurchaseResult.Success(reversal)
  }

  override suspend fun addBillAttachment(
    draft: BillAttachmentDraft,
    supplierId: String?,
    purchaseId: String?,
  ): PurchaseResult<BillAttachment> {
    if (draft.localFilePath.isBlank()) {
      return PurchaseResult.ValidationError(PurchaseField.BILL, "Bill file path is missing")
    }
    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val entity =
      BillAttachmentEntity(
        id = UUID.randomUUID().toString(),
        supplierId = supplierId,
        purchaseId = purchaseId,
        localFilePath = draft.localFilePath,
        displayName = draft.displayName.trim().ifEmpty { "Bill Attachment" },
        mimeType = draft.mimeType.ifBlank { "application/octet-stream" },
        fileType = draft.fileType.storageValue,
        fileSizeBytes = draft.fileSizeBytes,
        sha256Checksum = draft.sha256Checksum,
        storageProvider = BillStorageProvider.GOOGLE_DRIVE.storageValue,
        driveSyncStatus = DriveSyncStatus.PENDING_UPLOAD.storageValue,
        documentCategory = draft.documentCategory.storageValue,
        recordedAt = now,
        sync = syncMeta(now, deviceId),
      )
    billDao.upsertBill(entity)
    onAttachmentQueued()
    return PurchaseResult.Success(entity.toDomain(emptyMap(), emptyMap()))
  }

  override suspend fun linkBillToPurchase(
    billId: String,
    purchaseId: String?,
    supplierId: String?,
  ): PurchaseResult<Unit> {
    billDao.getBillById(billId)
      ?: return PurchaseResult.ValidationError(PurchaseField.BILL, "Bill attachment not found")
    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    billDao.linkBillToPurchase(billId, purchaseId, supplierId, now, deviceId)
    return PurchaseResult.Success(Unit)
  }

  override suspend fun setBillVerified(
    billId: String,
    verified: Boolean,
    verificationNote: String,
  ): PurchaseResult<Unit> {
    billDao.getBillById(billId)
      ?: return PurchaseResult.ValidationError(PurchaseField.BILL, "Bill attachment not found")
    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    billDao.updateVerification(
      billId = billId,
      verified = verified,
      verifiedAt = if (verified) now else null,
      note = verificationNote.trim(),
      updatedAt = now,
      deviceId = deviceId,
    )
    return PurchaseResult.Success(Unit)
  }

  private fun buildSupplierSummaries(bundle: RawPurchaseBundle): List<SupplierSummary> {
    val purchasesBySupplier = bundle.purchases.groupBy { it.supplierId }
    val paymentsBySupplier = bundle.payments.groupBy { it.supplierId }
    val billCountBySupplier = bundle.bills.filter { it.supplierId != null }.groupingBy { it.supplierId!! }.eachCount()

    return bundle.suppliers.map { supplier ->
      val supplierPurchases = purchasesBySupplier[supplier.id].orEmpty()
      val confirmed =
        supplierPurchases.filter {
          PurchaseStatus.fromStorageValue(it.status) == PurchaseStatus.CONFIRMED
        }
      val drafts =
        supplierPurchases.filter {
          PurchaseStatus.fromStorageValue(it.status) == PurchaseStatus.DRAFT
        }
      val confirmedTotal = confirmed.sumOf { it.totalAmountPaise }
      val supplierPayments = paymentsBySupplier[supplier.id].orEmpty()
      val paidNet =
        supplierPayments.sumOf { p ->
          if (SupplierPaymentType.fromStorageValue(p.entryType) == SupplierPaymentType.PAYMENT)
            p.amountPaise
          else -p.amountPaise
        }
      val outstanding = supplier.openingBalancePaise + confirmedTotal - paidNet

      SupplierSummary(
        id = supplier.id,
        name = supplier.name,
        contactPerson = supplier.contactPerson,
        phone = supplier.phone,
        email = supplier.email,
        gstin = supplier.gstin,
        address = supplier.address,
        cityState = supplier.cityState,
        notes = supplier.notes,
        openingBalancePaise = supplier.openingBalancePaise,
        confirmedPurchasesPaise = confirmedTotal,
        totalPaidNetPaise = paidNet,
        outstandingPaise = outstanding,
        confirmedPurchaseCount = confirmed.size,
        draftPurchaseCount = drafts.size,
        paymentCount = supplierPayments.count {
          SupplierPaymentType.fromStorageValue(it.entryType) == SupplierPaymentType.PAYMENT
        },
        billCount = billCountBySupplier[supplier.id] ?: 0,
        isArchived = supplier.isArchived,
        archivedAt = supplier.archivedAt,
      )
    }
  }

  private fun buildPurchaseSummaries(bundle: RawPurchaseBundle): List<PurchaseSummary> {
    val itemCountByPurchase = bundle.items.groupingBy { it.purchaseId }.eachCount()
    val billCountByPurchase =
      bundle.bills.filter { it.purchaseId != null }.groupingBy { it.purchaseId!! }.eachCount()
    val paymentsByPurchase = bundle.payments.filter { it.purchaseId != null }.groupBy { it.purchaseId!! }

    return bundle.purchases.map { purchase ->
      val status = PurchaseStatus.fromStorageValue(purchase.status)
      val linkedPayments = paymentsByPurchase[purchase.id].orEmpty()
      val paidNet =
        linkedPayments.sumOf { p ->
          if (SupplierPaymentType.fromStorageValue(p.entryType) == SupplierPaymentType.PAYMENT)
            p.amountPaise
          else -p.amountPaise
        }
      val due =
        if (status == PurchaseStatus.CONFIRMED) purchase.totalAmountPaise - paidNet
        else 0L

      PurchaseSummary(
        id = purchase.id,
        supplierId = purchase.supplierId,
        supplierName = purchase.supplierName,
        invoiceNumber = purchase.invoiceNumber,
        status = status,
        subtotalPaise = purchase.subtotalPaise,
        itemDiscountsPaise = purchase.itemDiscountsPaise,
        overallDiscountPaise = purchase.overallDiscountPaise,
        taxAmountPaise = purchase.taxAmountPaise,
        billTaxOverridePaise = purchase.billTaxOverridePaise,
        extraChargesPaise = purchase.extraChargesPaise,
        extraChargesNote = purchase.extraChargesNote,
        totalAmountPaise = purchase.totalAmountPaise,
        paidNetPaise = paidNet,
        duePaise = due,
        itemCount = itemCountByPurchase[purchase.id] ?: 0,
        billCount = billCountByPurchase[purchase.id] ?: 0,
        notes = purchase.notes,
        purchasedAt = purchase.purchasedAt,
        confirmedAt = purchase.confirmedAt,
        cancelledAt = purchase.cancelledAt,
        cancelReason = purchase.cancelReason,
      )
    }
  }

  private suspend fun currentDeviceId(): String =
    settingsDao.getSettingsOnce()?.deviceId?.ifBlank { "local-device" } ?: "local-device"

  private fun syncMeta(now: Long, deviceId: String): SyncMetadata =
    SyncMetadata(
      createdAt = now,
      updatedAt = now,
      syncState = SyncState.PENDING_UPLOAD,
      lastModifiedDeviceId = deviceId,
    )

  private fun PurchaseItemEntity.toDomain(): PurchaseItem =
    PurchaseItem(
      id = id,
      purchaseId = purchaseId,
      productId = productId,
      productNameSnapshot = productNameSnapshot,
      productUnitSnapshot = productUnitSnapshot,
      wasTracked = wasTracked,
      quantity = quantity,
      unitRatePaise = unitRatePaise,
      discountPaise = discountPaise,
      taxRatePercent = taxRatePercent,
      taxAmountPaise = taxAmountPaise,
      lineTotalPaise = lineTotalPaise,
      note = note,
    )

  private fun SupplierPaymentEntity.toDomain(
    supplierNames: Map<String, String>,
    invoiceRefs: Map<String, String>,
  ): SupplierPayment =
    SupplierPayment(
      id = id,
      supplierId = supplierId,
      supplierName = supplierNames[supplierId].orEmpty(),
      purchaseId = purchaseId,
      purchaseInvoiceRef = purchaseId?.let { invoiceRefs[it].orEmpty() }.orEmpty(),
      entryType = SupplierPaymentType.fromStorageValue(entryType),
      amountPaise = amountPaise,
      paymentMethod = PaymentMethod.fromStorageValue(paymentMode) ?: PaymentMethod.CASH,
      referenceNumber = referenceNumber,
      note = note,
      reason = reason,
      referencePaymentId = referencePaymentId,
      isReversed = isReversed,
      reversedByPaymentId = reversedByPaymentId,
      reversedAt = reversedAt,
      paidAt = paidAt,
    )

  private fun BillAttachmentEntity.toDomain(
    supplierNames: Map<String, String>,
    invoiceRefs: Map<String, String>,
  ): BillAttachment =
    BillAttachment(
      id = id,
      supplierId = supplierId,
      supplierName = supplierId?.let { supplierNames[it].orEmpty() }.orEmpty(),
      purchaseId = purchaseId,
      purchaseInvoiceRef = purchaseId?.let { invoiceRefs[it].orEmpty() }.orEmpty(),
      localFilePath = localFilePath,
      displayName = displayName,
      mimeType = mimeType,
      fileType = AttachmentFileType.fromStorageValue(fileType),
      fileSizeBytes = fileSizeBytes,
      sha256Checksum = sha256Checksum,
      storageProvider = BillStorageProvider.fromStorageValue(storageProvider),
      driveFileId = driveFileId,
      driveFolderId = driveFolderId,
      driveWebViewLink = driveWebViewLink,
      driveSyncStatus = DriveSyncStatus.fromStorageValue(driveSyncStatus),
      driveUploadedAt = driveUploadedAt,
      driveUploadedByEmail = driveUploadedByEmail,
      driveUploadError = driveUploadError,
      driveUploadAttempts = driveUploadAttempts,
      localCacheCleaned = localCacheCleaned,
      documentCategory = SharedDocumentCategory.fromStorageValue(documentCategory),
      isVerified = isVerified,
      verifiedAt = verifiedAt,
      verificationNote = verificationNote,
      recordedAt = recordedAt,
    )

  private data class RawPurchaseBundle(
    val suppliers: List<SupplierEntity>,
    val purchases: List<PurchaseEntity>,
    val items: List<PurchaseItemEntity>,
    val payments: List<SupplierPaymentEntity>,
    val bills: List<BillAttachmentEntity>,
  )
}
