package com.example.data.repository

import com.example.data.local.SyncMetadata
import com.example.data.local.SyncState
import com.example.data.local.dao.CustomerAttachmentDao
import com.example.data.local.dao.CustomerDao
import com.example.data.local.dao.ProductDao
import com.example.data.local.dao.ShopSettingsDao
import com.example.data.local.dao.UdhaarDao
import com.example.data.local.entity.CustomerAttachmentEntity
import com.example.data.local.entity.CustomerEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.UdhaarEntryEntity
import com.example.data.local.entity.UdhaarSaleItemEntity
import com.example.data.model.AttachmentFileType
import com.example.data.model.BillStorageProvider
import com.example.data.model.CustomerAttachment
import com.example.data.model.CustomerAttachmentDraft
import com.example.data.model.CustomerDraft
import com.example.data.model.CustomerLedgerDetail
import com.example.data.model.CustomerSummary
import com.example.data.model.CustomerType
import com.example.data.model.DriveSyncStatus
import com.example.data.model.LedgerAdjustmentDraft
import com.example.data.model.LedgerEntry
import com.example.data.model.LedgerEntryKind
import com.example.data.model.LedgerEntryType
import com.example.data.model.LedgerField
import com.example.data.model.LedgerResult
import com.example.data.model.ManualDebitDraft
import com.example.data.model.PaymentDraft
import com.example.data.model.PaymentMethod
import com.example.data.model.ProductCreditSaleDraft
import com.example.data.model.StockTrackingMode
import com.example.data.model.UdhaarOverviewStats
import com.example.data.model.UdhaarSaleItem
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

interface CustomerUdhaarRepository {
  val allCustomers: Flow<List<CustomerSummary>>
  val recentLedgerEntries: Flow<List<LedgerEntry>>
  val overviewStats: Flow<UdhaarOverviewStats>

  fun observeCustomerLedger(customerId: String): Flow<CustomerLedgerDetail?>

  suspend fun getCustomerOnce(customerId: String): CustomerEntity?

  suspend fun saveCustomer(draft: CustomerDraft): LedgerResult<CustomerEntity>

  suspend fun setCustomerArchived(customerId: String, archived: Boolean): LedgerResult<Unit>

  suspend fun recordManualDebit(draft: ManualDebitDraft): LedgerResult<UdhaarEntryEntity>

  suspend fun recordProductCreditSale(draft: ProductCreditSaleDraft): LedgerResult<UdhaarEntryEntity>

  suspend fun recordPayment(draft: PaymentDraft): LedgerResult<UdhaarEntryEntity>

  suspend fun recordAdjustment(draft: LedgerAdjustmentDraft): LedgerResult<UdhaarEntryEntity>

  suspend fun reverseEntry(
    entryId: String,
    reason: String,
  ): LedgerResult<UdhaarEntryEntity>

  suspend fun addAttachment(
    customerId: String,
    udhaarEntryId: String?,
    draft: CustomerAttachmentDraft,
  ): LedgerResult<CustomerAttachment>
}

/**
 * Pure single-source-of-truth ledger calculation:
 * Outstanding = openingBalancePaise + totalDebitsPaise - totalCreditsPaise.
 * Computes running balance after every transaction in chronological order.
 */
object UdhaarLedgerCalculator {
  fun computeRunningEntries(
    openingBalancePaise: Long,
    chronologicalEntities: List<UdhaarEntryEntity>,
    itemsByEntry: Map<String, List<UdhaarSaleItem>> = emptyMap(),
    attachmentsByEntry: Map<String, List<CustomerAttachment>> = emptyMap(),
    customerNameLookup: (String) -> String = { "" },
  ): List<LedgerEntry> {
    var runningBalance = openingBalancePaise
    return chronologicalEntities.map { entity ->
      val type = LedgerEntryType.fromStorageValue(entity.entryType)
      val kind = LedgerEntryKind.fromStorageValue(entity.entryKind)
      runningBalance =
        if (type == LedgerEntryType.DEBIT) runningBalance + entity.amountPaise
        else runningBalance - entity.amountPaise

      LedgerEntry(
        id = entity.id,
        customerId = entity.customerId,
        customerName = customerNameLookup(entity.customerId),
        entryType = type,
        entryKind = kind,
        amountPaise = entity.amountPaise,
        runningBalanceAfterPaise = runningBalance,
        paymentMethod = PaymentMethod.fromStorageValue(entity.paymentMode),
        referenceNumber = entity.referenceNumber,
        note = entity.note,
        reason = entity.reason,
        referenceEntryId = entity.referenceEntryId,
        isReversed = entity.isReversed,
        reversedByEntryId = entity.reversedByEntryId,
        reversedAt = entity.reversedAt,
        recordedAt = entity.recordedAt,
        items = itemsByEntry[entity.id].orEmpty(),
        attachments = attachmentsByEntry[entity.id].orEmpty(),
        syncState = entity.sync.syncState,
      )
    }
  }

  fun computeSummary(
    customer: CustomerEntity,
    customerEntries: List<UdhaarEntryEntity>,
    attachmentCount: Int,
  ): CustomerSummary {
    var totalDebits = 0L
    var totalCredits = 0L
    var purchaseCount = 0
    var paymentCount = 0
    var lastTxAt: Long? = null

    customerEntries.forEach { entry ->
      val type = LedgerEntryType.fromStorageValue(entry.entryType)
      val kind = LedgerEntryKind.fromStorageValue(entry.entryKind)
      if (type == LedgerEntryType.DEBIT) totalDebits += entry.amountPaise
      else totalCredits += entry.amountPaise

      if (kind == LedgerEntryKind.PRODUCT_CREDIT_SALE || kind == LedgerEntryKind.MANUAL_DEBIT) {
        purchaseCount += 1
      }
      if (kind == LedgerEntryKind.PAYMENT) {
        paymentCount += 1
      }
      if (lastTxAt == null || entry.recordedAt > lastTxAt) {
        lastTxAt = entry.recordedAt
      }
    }

    val outstanding = customer.openingBalancePaise + totalDebits - totalCredits

    return CustomerSummary(
      id = customer.id,
      name = customer.name,
      phone = customer.phone,
      address = customer.address,
      customerType = CustomerType.fromStorageValue(customer.customerType),
      notes = customer.notes,
      openingBalancePaise = customer.openingBalancePaise,
      totalDebitsPaise = totalDebits,
      totalCreditsPaise = totalCredits,
      outstandingPaise = outstanding,
      entryCount = customerEntries.size,
      purchaseCount = purchaseCount,
      paymentCount = paymentCount,
      attachmentCount = attachmentCount,
      lastTransactionAt = lastTxAt,
      isArchived = customer.isArchived,
      archivedAt = customer.archivedAt,
      createdAt = customer.sync.createdAt,
      updatedAt = customer.sync.updatedAt,
      syncState = customer.sync.syncState,
    )
  }
}

class OfflineFirstCustomerUdhaarRepository(
  private val customerDao: CustomerDao,
  private val udhaarDao: UdhaarDao,
  private val attachmentDao: CustomerAttachmentDao,
  private val productDao: ProductDao,
  private val settingsDao: ShopSettingsDao,
  private val onAttachmentQueued: () -> Unit = {},
) : CustomerUdhaarRepository {

  override val allCustomers: Flow<List<CustomerSummary>> =
    combine(
      customerDao.observeAllCustomers(),
      udhaarDao.observeAllEntriesChronological(),
      attachmentDao.observeAllAttachments(),
    ) { customers, entries, attachments ->
      val entriesByCustomer = entries.groupBy { it.customerId }
      val attachmentCountByCustomer = attachments.groupingBy { it.customerId }.eachCount()
      customers.map { customer ->
        UdhaarLedgerCalculator.computeSummary(
          customer = customer,
          customerEntries = entriesByCustomer[customer.id].orEmpty(),
          attachmentCount = attachmentCountByCustomer[customer.id] ?: 0,
        )
      }
    }

  override val recentLedgerEntries: Flow<List<LedgerEntry>> =
    combine(
      customerDao.observeAllCustomers(),
      udhaarDao.observeAllEntriesChronological(),
      udhaarDao.observeAllSaleItems(),
      attachmentDao.observeAllAttachments(),
    ) { customers, entries, saleItems, attachments ->
      val customerMap = customers.associateBy { it.id }
      val entriesByCustomer = entries.groupBy { it.customerId }
      val itemsByEntry = saleItems.map { it.toDomain() }.groupBy { it.udhaarEntryId }
      val attachmentsByEntry =
        attachments
          .filter { it.udhaarEntryId != null }
          .map { it.toDomain() }
          .groupBy { it.udhaarEntryId!! }

      entriesByCustomer
        .flatMap { (customerId, customerEntries) ->
          val customer = customerMap[customerId] ?: return@flatMap emptyList()
          UdhaarLedgerCalculator.computeRunningEntries(
            openingBalancePaise = customer.openingBalancePaise,
            chronologicalEntities = customerEntries,
            itemsByEntry = itemsByEntry,
            attachmentsByEntry = attachmentsByEntry,
            customerNameLookup = { customer.name },
          )
        }
        .sortedWith(compareByDescending<LedgerEntry> { it.recordedAt }.thenByDescending { it.id })
    }

  override val overviewStats: Flow<UdhaarOverviewStats> =
    allCustomers.combine(udhaarDao.observeAllEntriesChronological()) { customers, entries ->
      val active = customers.filter { !it.isArchived }
      UdhaarOverviewStats(
        totalReceivableDuePaise = customers.sumOf { it.outstandingPaise.coerceAtLeast(0L) },
        totalDebitsPaise = customers.sumOf { it.totalDebitsPaise },
        totalCreditsPaise = customers.sumOf { it.totalCreditsPaise },
        customersWithDueCount = active.count { it.outstandingPaise > 0L },
        activeCustomerCount = active.size,
        totalEntriesCount = entries.size,
      )
    }

  override fun observeCustomerLedger(customerId: String): Flow<CustomerLedgerDetail?> =
    combine(
      customerDao.observeCustomerById(customerId),
      udhaarDao.observeEntriesForCustomerChronological(customerId),
      udhaarDao.observeSaleItemsForCustomer(customerId),
      attachmentDao.observeAttachmentsForCustomer(customerId),
    ) { customer, entries, saleItems, attachments ->
      if (customer == null) return@combine null
      val domainAttachments = attachments.map { it.toDomain() }
      val itemsByEntry = saleItems.map { it.toDomain() }.groupBy { it.udhaarEntryId }
      val attachmentsByEntry =
        domainAttachments
          .filter { it.udhaarEntryId != null }
          .groupBy { it.udhaarEntryId!! }
      val computedEntries =
        UdhaarLedgerCalculator.computeRunningEntries(
          openingBalancePaise = customer.openingBalancePaise,
          chronologicalEntities = entries,
          itemsByEntry = itemsByEntry,
          attachmentsByEntry = attachmentsByEntry,
          customerNameLookup = { customer.name },
        )
      val summary =
        UdhaarLedgerCalculator.computeSummary(
          customer = customer,
          customerEntries = entries,
          attachmentCount = domainAttachments.size,
        )
      CustomerLedgerDetail(
        customer = summary,
        entriesChronological = computedEntries,
        attachments = domainAttachments,
      )
    }

  override suspend fun getCustomerOnce(customerId: String): CustomerEntity? =
    customerDao.getCustomerById(customerId)

  override suspend fun saveCustomer(draft: CustomerDraft): LedgerResult<CustomerEntity> {
    val cleanName = draft.name.trim()
    val cleanPhone = draft.phone.trim()
    if (cleanName.isEmpty()) {
      return LedgerResult.ValidationError(LedgerField.CUSTOMER_NAME, "Customer name is required")
    }
    if (cleanPhone.isEmpty()) {
      return LedgerResult.ValidationError(LedgerField.CUSTOMER_PHONE, "Phone number is required")
    }
    val digitsOnly = cleanPhone.filter { it.isDigit() }
    if (digitsOnly.length < 7 || digitsOnly.length > 15) {
      return LedgerResult.ValidationError(
        LedgerField.CUSTOMER_PHONE,
        "Enter a valid phone number (7–15 digits)",
      )
    }

    val existingWithPhone = customerDao.findActiveByPhone(cleanPhone)
    if (existingWithPhone != null && existingWithPhone.id != draft.existingCustomerId) {
      return LedgerResult.ValidationError(
        LedgerField.CUSTOMER_PHONE,
        "Another active customer already uses this phone number",
      )
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()

    val entity =
      if (draft.existingCustomerId != null) {
        val current =
          customerDao.getCustomerById(draft.existingCustomerId)
            ?: return LedgerResult.ValidationError(
              LedgerField.GENERAL,
              "Customer record not found",
            )
        // Preserve opening balance permanently; corrections must use ledger adjustment entries.
        current.copy(
          name = cleanName,
          phone = cleanPhone,
          address = draft.address.trim(),
          customerType = draft.customerType.storageValue,
          notes = draft.notes.trim(),
          sync =
            current.sync.copy(
              updatedAt = now,
              syncState = SyncState.PENDING_UPLOAD,
              lastModifiedDeviceId = deviceId,
            ),
        )
      } else {
        CustomerEntity(
          id = UUID.randomUUID().toString(),
          name = cleanName,
          phone = cleanPhone,
          address = draft.address.trim(),
          customerType = draft.customerType.storageValue,
          notes = draft.notes.trim(),
          openingBalancePaise = draft.openingBalancePaise,
          udhaarBalancePaise = draft.openingBalancePaise,
          sync =
            SyncMetadata(
              createdAt = now,
              updatedAt = now,
              syncState = SyncState.PENDING_UPLOAD,
              lastModifiedDeviceId = deviceId,
            ),
        )
      }

    customerDao.upsertCustomer(entity)
    return LedgerResult.Success(entity)
  }

  override suspend fun setCustomerArchived(
    customerId: String,
    archived: Boolean,
  ): LedgerResult<Unit> {
    val current =
      customerDao.getCustomerById(customerId)
        ?: return LedgerResult.ValidationError(LedgerField.GENERAL, "Customer record not found")
    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    customerDao.updateCustomer(
      current.copy(
        isArchived = archived,
        archivedAt = if (archived) now else null,
        sync =
          current.sync.copy(
            updatedAt = now,
            syncState = SyncState.PENDING_UPLOAD,
            lastModifiedDeviceId = deviceId,
          ),
      )
    )
    return LedgerResult.Success(Unit)
  }

  override suspend fun recordManualDebit(draft: ManualDebitDraft): LedgerResult<UdhaarEntryEntity> {
    val customer =
      customerDao.getCustomerById(draft.customerId)
        ?: return LedgerResult.ValidationError(LedgerField.GENERAL, "Customer not found")
    if (draft.amountPaise <= 0L) {
      return LedgerResult.ValidationError(LedgerField.AMOUNT, "Amount must be greater than ₹0")
    }
    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val entry =
      UdhaarEntryEntity(
        id = UUID.randomUUID().toString(),
        customerId = customer.id,
        entryType = LedgerEntryType.DEBIT.storageValue,
        entryKind = LedgerEntryKind.MANUAL_DEBIT.storageValue,
        amountPaise = draft.amountPaise,
        referenceNumber = draft.referenceNumber.trim(),
        note = draft.note.trim(),
        recordedAt = draft.recordedAt,
        sync = syncMeta(now, deviceId),
      )
    udhaarDao.insertEntry(entry)
    persistAttachments(customer.id, entry.id, draft.attachments, now, deviceId)
    return LedgerResult.Success(entry)
  }

  override suspend fun recordProductCreditSale(
    draft: ProductCreditSaleDraft
  ): LedgerResult<UdhaarEntryEntity> {
    val customer =
      customerDao.getCustomerById(draft.customerId)
        ?: return LedgerResult.ValidationError(LedgerField.GENERAL, "Customer not found")
    if (draft.items.isEmpty()) {
      return LedgerResult.ValidationError(
        LedgerField.ITEMS,
        "Add at least one product for a credit sale",
      )
    }

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val entryId = UUID.randomUUID().toString()
    val itemEntities = mutableListOf<UdhaarSaleItemEntity>()
    val optionalStockMovements = mutableListOf<StockMovementEntity>()
    var totalPaise = 0L

    for (line in draft.items) {
      if (line.quantity <= 0) {
        return LedgerResult.ValidationError(LedgerField.ITEMS, "Quantity must be at least 1")
      }
      if (line.unitPricePaise <= 0L) {
        return LedgerResult.ValidationError(
          LedgerField.ITEMS,
          "Enter a valid unit price greater than ₹0 for every item",
        )
      }
      val product =
        productDao.getProductById(line.productId)
          ?: return LedgerResult.ValidationError(LedgerField.ITEMS, "Selected product not found")
      val lineTotal = line.quantity.toLong() * line.unitPricePaise
      totalPaise += lineTotal
      val isTracked =
        StockTrackingMode.fromStorageValue(product.stockTrackingMode) == StockTrackingMode.TRACKED

      itemEntities +=
        UdhaarSaleItemEntity(
          id = UUID.randomUUID().toString(),
          udhaarEntryId = entryId,
          customerId = customer.id,
          productId = product.id,
          productNameSnapshot = product.name,
          productUnitSnapshot = product.unit,
          wasTracked = isTracked,
          quantity = line.quantity,
          unitPricePaise = line.unitPricePaise,
          lineTotalPaise = lineTotal,
          note = line.note.trim(),
          sync = syncMeta(now, deviceId),
        )

      // Stock movements are strictly separate from financial ledger movements.
      // Only appended when the admin explicitly checks the separate stock deduction option.
      if (draft.alsoDeductTrackedStock && isTracked) {
        val currentQty = productDao.getCalculatedStockForProduct(product.id)
        optionalStockMovements +=
          StockMovementEntity(
            id = UUID.randomUUID().toString(),
            productId = product.id,
            movementType = "CREDIT_SALE",
            quantityDelta = -line.quantity,
            previousQuantity = currentQty,
            referenceId = entryId,
            note = "Credit sale to ${customer.name}" +
              draft.referenceNumber.trim().takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty(),
            recordedAt = draft.recordedAt,
            sync = syncMeta(now, deviceId),
          )
      }
    }

    val entry =
      UdhaarEntryEntity(
        id = entryId,
        customerId = customer.id,
        entryType = LedgerEntryType.DEBIT.storageValue,
        entryKind = LedgerEntryKind.PRODUCT_CREDIT_SALE.storageValue,
        amountPaise = totalPaise,
        referenceNumber = draft.referenceNumber.trim(),
        note = draft.note.trim(),
        recordedAt = draft.recordedAt,
        sync = syncMeta(now, deviceId),
      )

    udhaarDao.insertEntry(entry)
    udhaarDao.insertSaleItems(itemEntities)
    persistAttachments(customer.id, entry.id, draft.attachments, now, deviceId)
    optionalStockMovements.forEach { productDao.insertStockMovement(it) }

    return LedgerResult.Success(entry)
  }

  override suspend fun recordPayment(draft: PaymentDraft): LedgerResult<UdhaarEntryEntity> {
    val customer =
      customerDao.getCustomerById(draft.customerId)
        ?: return LedgerResult.ValidationError(LedgerField.GENERAL, "Customer not found")
    if (draft.amountPaise <= 0L) {
      return LedgerResult.ValidationError(
        LedgerField.AMOUNT,
        "Payment amount must be greater than ₹0",
      )
    }
    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val entry =
      UdhaarEntryEntity(
        id = UUID.randomUUID().toString(),
        customerId = customer.id,
        entryType = LedgerEntryType.CREDIT.storageValue,
        entryKind = LedgerEntryKind.PAYMENT.storageValue,
        amountPaise = draft.amountPaise,
        paymentMode = draft.paymentMethod.storageValue,
        referenceNumber = draft.referenceNumber.trim(),
        note = draft.note.trim(),
        recordedAt = draft.recordedAt,
        sync = syncMeta(now, deviceId),
      )
    udhaarDao.insertEntry(entry)
    persistAttachments(customer.id, entry.id, draft.attachments, now, deviceId)
    return LedgerResult.Success(entry)
  }

  override suspend fun recordAdjustment(
    draft: LedgerAdjustmentDraft
  ): LedgerResult<UdhaarEntryEntity> {
    val customer =
      customerDao.getCustomerById(draft.customerId)
        ?: return LedgerResult.ValidationError(LedgerField.GENERAL, "Customer not found")
    if (draft.amountPaise <= 0L) {
      return LedgerResult.ValidationError(
        LedgerField.AMOUNT,
        "Adjustment amount must be greater than ₹0",
      )
    }
    val cleanReason = draft.reason.trim()
    if (cleanReason.isEmpty()) {
      return LedgerResult.ValidationError(
        LedgerField.REASON,
        "A reason is required for ledger adjustments",
      )
    }
    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val entry =
      UdhaarEntryEntity(
        id = UUID.randomUUID().toString(),
        customerId = customer.id,
        entryType = draft.entryType.storageValue,
        entryKind = LedgerEntryKind.ADJUSTMENT.storageValue,
        amountPaise = draft.amountPaise,
        note = draft.note.trim(),
        reason = cleanReason,
        referenceEntryId = draft.referenceEntryId,
        recordedAt = draft.recordedAt,
        sync = syncMeta(now, deviceId),
      )
    udhaarDao.insertEntry(entry)
    persistAttachments(customer.id, entry.id, draft.attachments, now, deviceId)
    return LedgerResult.Success(entry)
  }

  override suspend fun reverseEntry(
    entryId: String,
    reason: String,
  ): LedgerResult<UdhaarEntryEntity> {
    val original =
      udhaarDao.getEntryById(entryId)
        ?: return LedgerResult.ValidationError(LedgerField.GENERAL, "Transaction not found")
    if (original.isReversed) {
      return LedgerResult.ValidationError(
        LedgerField.GENERAL,
        "This transaction has already been reversed",
      )
    }
    if (LedgerEntryKind.fromStorageValue(original.entryKind) == LedgerEntryKind.REVERSAL) {
      return LedgerResult.ValidationError(
        LedgerField.GENERAL,
        "Reversal entries cannot be reversed again; record an adjustment instead",
      )
    }
    val cleanReason = reason.trim()
    if (cleanReason.isEmpty()) {
      return LedgerResult.ValidationError(
        LedgerField.REASON,
        "A reason is required to reverse a financial transaction",
      )
    }

    val originalType = LedgerEntryType.fromStorageValue(original.entryType)
    val reversalType =
      if (originalType == LedgerEntryType.DEBIT) LedgerEntryType.CREDIT
      else LedgerEntryType.DEBIT

    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val reversal =
      UdhaarEntryEntity(
        id = UUID.randomUUID().toString(),
        customerId = original.customerId,
        entryType = reversalType.storageValue,
        entryKind = LedgerEntryKind.REVERSAL.storageValue,
        amountPaise = original.amountPaise,
        paymentMode = original.paymentMode,
        referenceNumber = original.referenceNumber,
        note =
          "Reversal of ${LedgerEntryKind.fromStorageValue(original.entryKind).label}" +
            original.note.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
        reason = cleanReason,
        referenceEntryId = original.id,
        recordedAt = now,
        sync = syncMeta(now, deviceId),
      )

    // Append-only: never delete or overwrite original amount/type/timestamp.
    // Financial reversal never alters stock_movements.
    udhaarDao.insertEntry(reversal)
    udhaarDao.markEntryReversed(
      entryId = original.id,
      reversalEntryId = reversal.id,
      reversedAt = now,
      deviceId = deviceId,
    )
    return LedgerResult.Success(reversal)
  }

  override suspend fun addAttachment(
    customerId: String,
    udhaarEntryId: String?,
    draft: CustomerAttachmentDraft,
  ): LedgerResult<CustomerAttachment> {
    customerDao.getCustomerById(customerId)
      ?: return LedgerResult.ValidationError(LedgerField.GENERAL, "Customer not found")
    if (draft.filePath.isBlank()) {
      return LedgerResult.ValidationError(LedgerField.ATTACHMENT, "Attachment file path is missing")
    }
    val now = System.currentTimeMillis()
    val deviceId = currentDeviceId()
    val entity =
      CustomerAttachmentEntity(
        id = UUID.randomUUID().toString(),
        customerId = customerId,
        udhaarEntryId = udhaarEntryId,
        filePath = draft.filePath,
        displayName = draft.displayName.trim().ifEmpty { "Attachment" },
        mimeType = draft.mimeType.ifBlank { "application/octet-stream" },
        fileType = draft.fileType.storageValue,
        fileSizeBytes = draft.fileSizeBytes,
        sha256Checksum = draft.sha256Checksum,
        storageProvider = BillStorageProvider.GOOGLE_DRIVE.storageValue,
        driveSyncStatus = DriveSyncStatus.PENDING_UPLOAD.storageValue,
        caption = draft.caption.trim(),
        recordedAt = now,
        sync = syncMeta(now, deviceId),
      )
    attachmentDao.insertAttachment(entity)
    onAttachmentQueued()
    return LedgerResult.Success(entity.toDomain())
  }

  private suspend fun persistAttachments(
    customerId: String,
    entryId: String,
    drafts: List<CustomerAttachmentDraft>,
    now: Long,
    deviceId: String,
  ) {
    var added = false
    drafts.forEach { draft ->
      if (draft.filePath.isNotBlank()) {
        attachmentDao.insertAttachment(
          CustomerAttachmentEntity(
            id = UUID.randomUUID().toString(),
            customerId = customerId,
            udhaarEntryId = entryId,
            filePath = draft.filePath,
            displayName = draft.displayName.trim().ifEmpty { "Bill Attachment" },
            mimeType = draft.mimeType.ifBlank { "application/octet-stream" },
            fileType = draft.fileType.storageValue,
            fileSizeBytes = draft.fileSizeBytes,
            sha256Checksum = draft.sha256Checksum,
            storageProvider = BillStorageProvider.GOOGLE_DRIVE.storageValue,
            driveSyncStatus = DriveSyncStatus.PENDING_UPLOAD.storageValue,
            caption = draft.caption.trim(),
            recordedAt = now,
            sync = syncMeta(now, deviceId),
          )
        )
        added = true
      }
    }
    if (added) onAttachmentQueued()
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

  private fun UdhaarSaleItemEntity.toDomain(): UdhaarSaleItem =
    UdhaarSaleItem(
      id = id,
      udhaarEntryId = udhaarEntryId,
      customerId = customerId,
      productId = productId,
      productNameSnapshot = productNameSnapshot,
      productUnitSnapshot = productUnitSnapshot,
      wasTracked = wasTracked,
      quantity = quantity,
      unitPricePaise = unitPricePaise,
      lineTotalPaise = lineTotalPaise,
      note = note,
    )

  private fun CustomerAttachmentEntity.toDomain(): CustomerAttachment =
    CustomerAttachment(
      id = id,
      customerId = customerId,
      udhaarEntryId = udhaarEntryId,
      filePath = filePath,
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
      caption = caption,
      recordedAt = recordedAt,
      syncState = sync.syncState,
    )
}
