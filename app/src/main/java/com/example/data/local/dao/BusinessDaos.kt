package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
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
import com.example.data.local.entity.ShopSettingsEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.SupplierEntity
import com.example.data.local.entity.SupplierPaymentEntity
import com.example.data.local.entity.UdhaarEntryEntity
import com.example.data.local.entity.UdhaarSaleItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ShopSettingsDao {
  @Query("SELECT * FROM shop_settings WHERE id = :id LIMIT 1")
  fun observeSettings(id: Int = ShopSettingsEntity.SINGLETON_ID): Flow<ShopSettingsEntity?>

  @Query("SELECT * FROM shop_settings WHERE id = :id LIMIT 1")
  suspend fun getSettingsOnce(id: Int = ShopSettingsEntity.SINGLETON_ID): ShopSettingsEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSettings(settings: ShopSettingsEntity)
}

@Dao
interface CategoryDao {
  @Query("SELECT * FROM categories WHERE is_deleted = 0 ORDER BY LOWER(name) ASC")
  fun observeAllCategories(): Flow<List<CategoryEntity>>

  @Query("SELECT * FROM categories WHERE is_deleted = 0 AND is_archived = 0 ORDER BY LOWER(name) ASC")
  fun observeActiveCategories(): Flow<List<CategoryEntity>>

  @Query("SELECT * FROM categories WHERE id = :id AND is_deleted = 0 LIMIT 1")
  suspend fun getCategoryById(id: String): CategoryEntity?

  @Query("SELECT * FROM categories WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) AND is_deleted = 0 LIMIT 1")
  suspend fun findByName(name: String): CategoryEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCategory(category: CategoryEntity)

  @Update
  suspend fun updateCategory(category: CategoryEntity)
}

data class CategoryProductCountRow(
  val categoryId: String,
  val productCount: Int,
)

data class ProductStockSumRow(
  val productId: String,
  val stockTotal: Int,
)

@Dao
interface ProductDao {
  @Query("SELECT * FROM products WHERE is_deleted = 0 ORDER BY LOWER(name) ASC")
  fun observeAllProducts(): Flow<List<ProductEntity>>

  @Query("SELECT * FROM products WHERE id = :id AND is_deleted = 0 LIMIT 1")
  fun observeProductById(id: String): Flow<ProductEntity?>

  @Query("SELECT * FROM products WHERE id = :id AND is_deleted = 0 LIMIT 1")
  suspend fun getProductById(id: String): ProductEntity?

  @Query(
    "SELECT * FROM products WHERE is_deleted = 0 AND is_archived = 0 AND LOWER(TRIM(sku)) = LOWER(TRIM(:sku)) LIMIT 1"
  )
  suspend fun findActiveBySku(sku: String): ProductEntity?

  @Query(
    "SELECT * FROM products WHERE is_deleted = 0 AND is_archived = 0 AND LOWER(TRIM(barcode)) = LOWER(TRIM(:barcode)) LIMIT 1"
  )
  suspend fun findActiveByBarcode(barcode: String): ProductEntity?

  @Query(
    "SELECT category_id AS categoryId, COUNT(*) AS productCount FROM products WHERE is_deleted = 0 AND is_archived = 0 AND category_id IS NOT NULL GROUP BY category_id"
  )
  fun observeActiveCountsByCategory(): Flow<List<CategoryProductCountRow>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertProduct(product: ProductEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPriceHistory(entry: PurchasePriceHistoryEntity)

  @Query(
    "SELECT * FROM purchase_price_history WHERE product_id = :productId AND is_deleted = 0 ORDER BY recorded_at DESC, created_at DESC"
  )
  fun observePriceHistory(productId: String): Flow<List<PurchasePriceHistoryEntity>>

  @Query(
    "SELECT * FROM purchase_price_history WHERE product_id = :productId AND is_deleted = 0 ORDER BY recorded_at DESC, created_at DESC"
  )
  suspend fun getPriceHistoryOnce(productId: String): List<PurchasePriceHistoryEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertStockMovement(movement: StockMovementEntity)

  @Query(
    "SELECT * FROM stock_movements WHERE product_id = :productId AND is_deleted = 0 ORDER BY recorded_at DESC, created_at DESC"
  )
  suspend fun getStockMovementsForProduct(productId: String): List<StockMovementEntity>

  @Query(
    "SELECT * FROM stock_movements WHERE product_id = :productId AND is_deleted = 0 ORDER BY recorded_at DESC, created_at DESC"
  )
  fun observeStockMovementsForProduct(productId: String): Flow<List<StockMovementEntity>>

  @Query(
    "SELECT * FROM stock_movements WHERE is_deleted = 0 ORDER BY recorded_at DESC, created_at DESC"
  )
  fun observeAllStockMovements(): Flow<List<StockMovementEntity>>

  /**
   * Single source of truth for calculated stock quantity: sum of all non-deleted movements.
   */
  @Query(
    "SELECT product_id AS productId, COALESCE(SUM(quantity_delta), 0) AS stockTotal FROM stock_movements WHERE is_deleted = 0 GROUP BY product_id"
  )
  fun observeCalculatedStockByProduct(): Flow<List<ProductStockSumRow>>

  @Query(
    "SELECT COALESCE(SUM(quantity_delta), 0) FROM stock_movements WHERE product_id = :productId AND is_deleted = 0"
  )
  suspend fun getCalculatedStockForProduct(productId: String): Int
}

@Dao
interface QuickSaleDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertQuickSale(sale: QuickSaleEntity)

  @Update
  suspend fun updateQuickSale(sale: QuickSaleEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertQuickSaleItems(items: List<QuickSaleItemEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAuditLog(log: QuickSaleAuditLogEntity)

  @Query("SELECT * FROM quick_sales WHERE is_deleted = 0 ORDER BY recorded_at DESC, created_at DESC")
  fun observeAllQuickSales(): Flow<List<QuickSaleEntity>>

  @Query("SELECT * FROM quick_sales WHERE id = :id AND is_deleted = 0 LIMIT 1")
  suspend fun getQuickSaleById(id: String): QuickSaleEntity?

  @Query("SELECT * FROM quick_sale_items WHERE is_deleted = 0 ORDER BY created_at ASC")
  fun observeAllQuickSaleItems(): Flow<List<QuickSaleItemEntity>>

  @Query("SELECT * FROM quick_sale_items WHERE quick_sale_id = :quickSaleId AND is_deleted = 0")
  suspend fun getItemsForQuickSale(quickSaleId: String): List<QuickSaleItemEntity>

  @Query(
    "SELECT * FROM quick_sale_audit_logs WHERE is_deleted = 0 ORDER BY recorded_at DESC, created_at DESC"
  )
  fun observeAllAuditLogs(): Flow<List<QuickSaleAuditLogEntity>>
}

@Dao
interface CustomerDao {
  @Query("SELECT * FROM customers WHERE is_deleted = 0 ORDER BY LOWER(name) ASC")
  fun observeAllCustomers(): Flow<List<CustomerEntity>>

  @Query("SELECT * FROM customers WHERE id = :id AND is_deleted = 0 LIMIT 1")
  fun observeCustomerById(id: String): Flow<CustomerEntity?>

  @Query("SELECT * FROM customers WHERE id = :id AND is_deleted = 0 LIMIT 1")
  suspend fun getCustomerById(id: String): CustomerEntity?

  @Query(
    "SELECT * FROM customers WHERE is_deleted = 0 AND is_archived = 0 AND TRIM(phone) = TRIM(:phone) AND TRIM(:phone) != '' LIMIT 1"
  )
  suspend fun findActiveByPhone(phone: String): CustomerEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCustomer(customer: CustomerEntity)

  @Update
  suspend fun updateCustomer(customer: CustomerEntity)
}

@Dao
interface UdhaarDao {
  @Query("SELECT * FROM udhaar_entries WHERE is_deleted = 0 ORDER BY recorded_at ASC, created_at ASC, id ASC")
  fun observeAllEntriesChronological(): Flow<List<UdhaarEntryEntity>>

  @Query(
    "SELECT * FROM udhaar_entries WHERE customer_id = :customerId AND is_deleted = 0 ORDER BY recorded_at ASC, created_at ASC, id ASC"
  )
  fun observeEntriesForCustomerChronological(customerId: String): Flow<List<UdhaarEntryEntity>>

  @Query(
    "SELECT * FROM udhaar_entries WHERE customer_id = :customerId AND is_deleted = 0 ORDER BY recorded_at ASC, created_at ASC, id ASC"
  )
  suspend fun getEntriesForCustomerChronological(customerId: String): List<UdhaarEntryEntity>

  @Query("SELECT * FROM udhaar_entries WHERE id = :id AND is_deleted = 0 LIMIT 1")
  suspend fun getEntryById(id: String): UdhaarEntryEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertEntry(entry: UdhaarEntryEntity)

  /**
   * Used ONLY to mark reversal linkage flags (is_reversed, reversed_by_entry_id, reversed_at)
   * on an existing entry without modifying its financial amount, direction, or timestamp.
   */
  @Query(
    "UPDATE udhaar_entries SET is_reversed = 1, reversed_by_entry_id = :reversalEntryId, reversed_at = :reversedAt, updated_at = :reversedAt, sync_state = 'PENDING_UPLOAD', last_modified_device_id = :deviceId WHERE id = :entryId"
  )
  suspend fun markEntryReversed(
    entryId: String,
    reversalEntryId: String,
    reversedAt: Long,
    deviceId: String,
  )

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertSaleItems(items: List<UdhaarSaleItemEntity>)

  @Query("SELECT * FROM udhaar_sale_items WHERE customer_id = :customerId AND is_deleted = 0 ORDER BY created_at ASC")
  fun observeSaleItemsForCustomer(customerId: String): Flow<List<UdhaarSaleItemEntity>>

  @Query("SELECT * FROM udhaar_sale_items WHERE is_deleted = 0 ORDER BY created_at ASC")
  fun observeAllSaleItems(): Flow<List<UdhaarSaleItemEntity>>
}

@Dao
interface CustomerAttachmentDao {
  @Query(
    "SELECT * FROM customer_attachments WHERE customer_id = :customerId AND is_deleted = 0 ORDER BY recorded_at DESC, created_at DESC"
  )
  fun observeAttachmentsForCustomer(customerId: String): Flow<List<CustomerAttachmentEntity>>

  @Query(
    "SELECT * FROM customer_attachments WHERE is_deleted = 0 ORDER BY recorded_at DESC, created_at DESC"
  )
  fun observeAllAttachments(): Flow<List<CustomerAttachmentEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAttachment(attachment: CustomerAttachmentEntity)

  @Query("SELECT * FROM customer_attachments WHERE id = :id AND is_deleted = 0 LIMIT 1")
  suspend fun getAttachmentById(id: String): CustomerAttachmentEntity?

  @Query(
    "SELECT * FROM customer_attachments WHERE is_deleted = 0 AND (drive_sync_status IN ('PENDING_UPLOAD','FAILED','UPLOADING') OR drive_file_id IS NULL OR drive_file_id = '') ORDER BY recorded_at ASC"
  )
  suspend fun getPendingDriveUploads(): List<CustomerAttachmentEntity>

  @Query(
    "UPDATE customer_attachments SET drive_sync_status = :status, drive_upload_error = :error, drive_upload_attempts = :attempts, updated_at = :updatedAt WHERE id = :id"
  )
  suspend fun updateDriveUploadStatus(
    id: String,
    status: String,
    error: String,
    attempts: Int,
    updatedAt: Long,
  )

  @Query(
    "UPDATE customer_attachments SET storage_provider = 'GOOGLE_DRIVE', drive_file_id = :driveFileId, drive_folder_id = :driveFolderId, drive_web_view_link = :webViewLink, drive_sync_status = 'UPLOADED', drive_uploaded_at = :uploadedAt, drive_uploaded_by_email = :uploadedByEmail, drive_upload_error = '', file_path = :newPath, local_cache_cleaned = :localCacheCleaned, updated_at = :uploadedAt, sync_state = 'PENDING_UPLOAD', last_modified_device_id = :deviceId WHERE id = :id"
  )
  suspend fun markDriveUploaded(
    id: String,
    driveFileId: String,
    driveFolderId: String,
    webViewLink: String?,
    uploadedAt: Long,
    uploadedByEmail: String,
    newPath: String,
    localCacheCleaned: Boolean,
    deviceId: String,
  )

  @Query("UPDATE customer_attachments SET file_path = :newPath, local_cache_cleaned = :cleaned WHERE id = :id")
  suspend fun updateLocalCachePath(id: String, newPath: String, cleaned: Boolean)
}

@Dao
interface SupplierDao {
  @Query("SELECT * FROM suppliers WHERE is_deleted = 0 ORDER BY LOWER(name) ASC")
  fun observeAllSuppliers(): Flow<List<SupplierEntity>>

  @Query("SELECT * FROM suppliers WHERE id = :id AND is_deleted = 0 LIMIT 1")
  fun observeSupplierById(id: String): Flow<SupplierEntity?>

  @Query("SELECT * FROM suppliers WHERE id = :id AND is_deleted = 0 LIMIT 1")
  suspend fun getSupplierById(id: String): SupplierEntity?

  @Query(
    "SELECT * FROM suppliers WHERE is_deleted = 0 AND is_archived = 0 AND LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1"
  )
  suspend fun findActiveByName(name: String): SupplierEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSupplier(supplier: SupplierEntity)

  @Update
  suspend fun updateSupplier(supplier: SupplierEntity)
}

@Dao
interface PurchaseDao {
  @Query("SELECT * FROM purchases WHERE is_deleted = 0 ORDER BY purchased_at DESC, created_at DESC")
  fun observeAllPurchases(): Flow<List<PurchaseEntity>>

  @Query("SELECT * FROM purchases WHERE id = :id AND is_deleted = 0 LIMIT 1")
  fun observePurchaseById(id: String): Flow<PurchaseEntity?>

  @Query("SELECT * FROM purchases WHERE id = :id AND is_deleted = 0 LIMIT 1")
  suspend fun getPurchaseById(id: String): PurchaseEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPurchase(purchase: PurchaseEntity)

  @Update
  suspend fun updatePurchase(purchase: PurchaseEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPurchaseItems(items: List<PurchaseItemEntity>)

  @Query("DELETE FROM purchase_items WHERE purchase_id = :purchaseId")
  suspend fun deleteItemsForPurchase(purchaseId: String)

  @Query("SELECT * FROM purchase_items WHERE is_deleted = 0 ORDER BY created_at ASC")
  fun observeAllPurchaseItems(): Flow<List<PurchaseItemEntity>>

  @Query(
    "SELECT * FROM purchase_items WHERE purchase_id = :purchaseId AND is_deleted = 0 ORDER BY created_at ASC"
  )
  suspend fun getItemsForPurchase(purchaseId: String): List<PurchaseItemEntity>

  @Query(
    "SELECT * FROM purchase_items WHERE purchase_id = :purchaseId AND is_deleted = 0 ORDER BY created_at ASC"
  )
  fun observeItemsForPurchase(purchaseId: String): Flow<List<PurchaseItemEntity>>
}

@Dao
interface SupplierPaymentDao {
  @Query(
    "SELECT * FROM supplier_payments WHERE is_deleted = 0 ORDER BY paid_at DESC, created_at DESC"
  )
  fun observeAllPayments(): Flow<List<SupplierPaymentEntity>>

  @Query(
    "SELECT * FROM supplier_payments WHERE supplier_id = :supplierId AND is_deleted = 0 ORDER BY paid_at DESC, created_at DESC"
  )
  fun observePaymentsForSupplier(supplierId: String): Flow<List<SupplierPaymentEntity>>

  @Query("SELECT * FROM supplier_payments WHERE id = :id AND is_deleted = 0 LIMIT 1")
  suspend fun getPaymentById(id: String): SupplierPaymentEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertPayment(payment: SupplierPaymentEntity)

  @Query(
    "UPDATE supplier_payments SET is_reversed = 1, reversed_by_payment_id = :reversalId, reversed_at = :reversedAt, updated_at = :reversedAt, sync_state = 'PENDING_UPLOAD', last_modified_device_id = :deviceId WHERE id = :paymentId"
  )
  suspend fun markPaymentReversed(
    paymentId: String,
    reversalId: String,
    reversedAt: Long,
    deviceId: String,
  )
}

@Dao
interface BillAttachmentDao {
  @Query(
    "SELECT * FROM bill_attachments WHERE is_deleted = 0 ORDER BY recorded_at DESC, created_at DESC"
  )
  fun observeAllBills(): Flow<List<BillAttachmentEntity>>

  @Query("SELECT * FROM bill_attachments WHERE id = :id AND is_deleted = 0 LIMIT 1")
  suspend fun getBillById(id: String): BillAttachmentEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBill(bill: BillAttachmentEntity)

  @Query(
    "UPDATE bill_attachments SET purchase_id = :purchaseId, supplier_id = :supplierId, updated_at = :updatedAt, sync_state = 'PENDING_UPLOAD', last_modified_device_id = :deviceId WHERE id = :billId"
  )
  suspend fun linkBillToPurchase(
    billId: String,
    purchaseId: String?,
    supplierId: String?,
    updatedAt: Long,
    deviceId: String,
  )

  @Query(
    "UPDATE bill_attachments SET is_verified = :verified, verified_at = :verifiedAt, verification_note = :note, updated_at = :updatedAt, sync_state = 'PENDING_UPLOAD', last_modified_device_id = :deviceId WHERE id = :billId"
  )
  suspend fun updateVerification(
    billId: String,
    verified: Boolean,
    verifiedAt: Long?,
    note: String,
    updatedAt: Long,
    deviceId: String,
  )

  @Query(
    "SELECT * FROM bill_attachments WHERE is_deleted = 0 AND (drive_sync_status IN ('PENDING_UPLOAD','FAILED','UPLOADING') OR drive_file_id IS NULL OR drive_file_id = '') ORDER BY recorded_at ASC"
  )
  suspend fun getPendingDriveUploads(): List<BillAttachmentEntity>

  @Query(
    "UPDATE bill_attachments SET drive_sync_status = :status, drive_upload_error = :error, drive_upload_attempts = :attempts, updated_at = :updatedAt WHERE id = :id"
  )
  suspend fun updateDriveUploadStatus(
    id: String,
    status: String,
    error: String,
    attempts: Int,
    updatedAt: Long,
  )

  @Query(
    "UPDATE bill_attachments SET storage_provider = 'GOOGLE_DRIVE', drive_file_id = :driveFileId, drive_folder_id = :driveFolderId, drive_web_view_link = :webViewLink, drive_sync_status = 'UPLOADED', drive_uploaded_at = :uploadedAt, drive_uploaded_by_email = :uploadedByEmail, drive_upload_error = '', local_file_path = :newPath, local_cache_cleaned = :localCacheCleaned, updated_at = :uploadedAt, sync_state = 'PENDING_UPLOAD', last_modified_device_id = :deviceId WHERE id = :id"
  )
  suspend fun markDriveUploaded(
    id: String,
    driveFileId: String,
    driveFolderId: String,
    webViewLink: String?,
    uploadedAt: Long,
    uploadedByEmail: String,
    newPath: String,
    localCacheCleaned: Boolean,
    deviceId: String,
  )

  @Query("UPDATE bill_attachments SET local_file_path = :newPath, local_cache_cleaned = :cleaned WHERE id = :id")
  suspend fun updateLocalCachePath(id: String, newPath: String, cleaned: Boolean)
}

@Dao
interface DashboardCountsDao {
  @Query("SELECT COUNT(*) FROM products WHERE is_deleted = 0 AND is_archived = 0")
  fun observeProductCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM categories WHERE is_deleted = 0 AND is_archived = 0")
  fun observeCategoryCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM customers WHERE is_deleted = 0 AND is_archived = 0")
  fun observeCustomerCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM stock_movements WHERE is_deleted = 0")
  fun observeStockMovementCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM purchases WHERE is_deleted = 0")
  fun observePurchaseCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM sales WHERE is_deleted = 0")
  fun observeSaleCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM quick_sales WHERE is_deleted = 0 AND status = 'COMPLETED'")
  fun observeCompletedQuickSaleCount(): Flow<Int>

  @Query(
    "SELECT COALESCE(SUM(total_amount_paise), 0) FROM quick_sales WHERE is_deleted = 0 AND status = 'COMPLETED'"
  )
  fun observeCompletedQuickSalesPaise(): Flow<Long>

  @Query("SELECT COUNT(*) FROM udhaar_entries WHERE is_deleted = 0")
  fun observeUdhaarEntryCount(): Flow<Int>

  @Query("SELECT COALESCE(SUM(total_amount_paise), 0) FROM sales WHERE is_deleted = 0")
  fun observeTotalSalesPaise(): Flow<Long>

  /**
   * Computes total receivable Udhaar due strictly from:
   * opening_balance_paise + SUM(DEBIT) - SUM(CREDIT) per customer, summing positive dues.
   */
  @Query(
    """
    SELECT COALESCE(SUM(CASE WHEN net_due > 0 THEN net_due ELSE 0 END), 0) FROM (
      SELECT (c.opening_balance_paise + COALESCE(SUM(CASE WHEN u.entry_type = 'DEBIT' THEN u.amount_paise WHEN u.entry_type = 'CREDIT' THEN -u.amount_paise ELSE 0 END), 0)) AS net_due
      FROM customers c
      LEFT JOIN udhaar_entries u ON c.id = u.customer_id AND u.is_deleted = 0
      WHERE c.is_deleted = 0
      GROUP BY c.id
    )
    """
  )
  fun observeTotalUdhaarDuePaise(): Flow<Long>

  /**
   * Counts ONLY active TRACKED products whose movement-calculated stock is > 0 and <= reorder_level.
   * NOT_TRACKED products are NEVER counted as low stock.
   */
  @Query(
    """
    SELECT COUNT(*) FROM products p
    LEFT JOIN (
      SELECT product_id, COALESCE(SUM(quantity_delta), 0) AS qty
      FROM stock_movements
      WHERE is_deleted = 0
      GROUP BY product_id
    ) m ON p.id = m.product_id
    WHERE p.is_deleted = 0
      AND p.is_archived = 0
      AND p.stock_tracking_mode = 'TRACKED'
      AND COALESCE(m.qty, 0) > 0
      AND COALESCE(m.qty, 0) <= p.reorder_level
    """
  )
  fun observeLowStockCount(): Flow<Int>

  /**
   * Counts ONLY active TRACKED products whose movement-calculated stock is <= 0.
   * NOT_TRACKED products are NEVER counted as out of stock.
   */
  @Query(
    """
    SELECT COUNT(*) FROM products p
    LEFT JOIN (
      SELECT product_id, COALESCE(SUM(quantity_delta), 0) AS qty
      FROM stock_movements
      WHERE is_deleted = 0
      GROUP BY product_id
    ) m ON p.id = m.product_id
    WHERE p.is_deleted = 0
      AND p.is_archived = 0
      AND p.stock_tracking_mode = 'TRACKED'
      AND COALESCE(m.qty, 0) <= 0
    """
  )
  fun observeOutOfStockCount(): Flow<Int>
}
