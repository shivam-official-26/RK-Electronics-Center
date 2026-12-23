package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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
import kotlinx.coroutines.flow.Flow

/**
 * Parameterized DAO dedicated to offline-first two-admin synchronization.
 * Immutable events always use OnConflictStrategy.IGNORE so duplicate sync deliveries
 * can never duplicate or overwrite historical stock or financial records.
 */
@Dao
interface SyncOutboxDao {
  // --- Live total pending count across all business tables ---
  @Query(
    """
    SELECT
      (SELECT COUNT(*) FROM categories WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM products WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM customers WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM suppliers WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM purchases WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM bill_attachments WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM customer_attachments WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM stock_movements WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM purchase_price_history WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM quick_sales WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM quick_sale_items WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM quick_sale_audit_logs WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM purchase_items WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM supplier_payments WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM sales WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM udhaar_entries WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')) +
      (SELECT COUNT(*) FROM udhaar_sale_items WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED'))
    """
  )
  fun observePendingCount(): Flow<Int>

  // --- Mutable Master Entities (pending reads) ---
  @Query("SELECT * FROM categories WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingCategories(): List<CategoryEntity>

  @Query("SELECT * FROM categories WHERE id = :id")
  suspend fun getCategoryById(id: String): CategoryEntity?

  @Query("UPDATE categories SET sync_state = :state WHERE id = :id")
  suspend fun setCategorySyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCategory(entity: CategoryEntity)

  @Query("SELECT * FROM products WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingProducts(): List<ProductEntity>

  @Query("SELECT * FROM products WHERE id = :id")
  suspend fun getProductById(id: String): ProductEntity?

  @Query("UPDATE products SET sync_state = :state WHERE id = :id")
  suspend fun setProductSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertProduct(entity: ProductEntity)

  @Query("SELECT * FROM customers WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingCustomers(): List<CustomerEntity>

  @Query("SELECT * FROM customers WHERE id = :id")
  suspend fun getCustomerById(id: String): CustomerEntity?

  @Query("UPDATE customers SET sync_state = :state WHERE id = :id")
  suspend fun setCustomerSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCustomer(entity: CustomerEntity)

  @Query("SELECT * FROM suppliers WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingSuppliers(): List<SupplierEntity>

  @Query("SELECT * FROM suppliers WHERE id = :id")
  suspend fun getSupplierById(id: String): SupplierEntity?

  @Query("UPDATE suppliers SET sync_state = :state WHERE id = :id")
  suspend fun setSupplierSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSupplier(entity: SupplierEntity)

  @Query("SELECT * FROM purchases WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingPurchases(): List<PurchaseEntity>

  @Query("SELECT * FROM purchases WHERE id = :id")
  suspend fun getPurchaseById(id: String): PurchaseEntity?

  @Query("UPDATE purchases SET sync_state = :state WHERE id = :id")
  suspend fun setPurchaseSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPurchase(entity: PurchaseEntity)

  @Query("SELECT * FROM bill_attachments WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingBillAttachments(): List<BillAttachmentEntity>

  @Query("SELECT * FROM bill_attachments WHERE id = :id")
  suspend fun getBillAttachmentById(id: String): BillAttachmentEntity?

  @Query("UPDATE bill_attachments SET sync_state = :state WHERE id = :id")
  suspend fun setBillAttachmentSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBillAttachment(entity: BillAttachmentEntity)

  @Query("SELECT * FROM customer_attachments WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingCustomerAttachments(): List<CustomerAttachmentEntity>

  @Query("SELECT * FROM customer_attachments WHERE id = :id")
  suspend fun getCustomerAttachmentById(id: String): CustomerAttachmentEntity?

  @Query("UPDATE customer_attachments SET sync_state = :state WHERE id = :id")
  suspend fun setCustomerAttachmentSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCustomerAttachment(entity: CustomerAttachmentEntity)

  // --- Immutable Financial & Stock Events (INSERT IGNORE for idempotency) ---
  @Query("SELECT * FROM stock_movements WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingStockMovements(): List<StockMovementEntity>

  @Query("UPDATE stock_movements SET sync_state = :state WHERE id = :id")
  suspend fun setStockMovementSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertStockMovementIgnore(entity: StockMovementEntity)

  @Query("SELECT * FROM purchase_price_history WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingPriceHistory(): List<PurchasePriceHistoryEntity>

  @Query("UPDATE purchase_price_history SET sync_state = :state WHERE id = :id")
  suspend fun setPriceHistorySyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertPriceHistoryIgnore(entity: PurchasePriceHistoryEntity)

  @Query("SELECT * FROM quick_sales WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingQuickSales(): List<QuickSaleEntity>

  @Query("UPDATE quick_sales SET sync_state = :state WHERE id = :id")
  suspend fun setQuickSaleSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertQuickSaleIgnore(entity: QuickSaleEntity)

  @Query("SELECT * FROM quick_sale_items WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingQuickSaleItems(): List<QuickSaleItemEntity>

  @Query("UPDATE quick_sale_items SET sync_state = :state WHERE id = :id")
  suspend fun setQuickSaleItemSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertQuickSaleItemIgnore(entity: QuickSaleItemEntity)

  @Query("SELECT * FROM quick_sale_audit_logs WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingQuickSaleAuditLogs(): List<QuickSaleAuditLogEntity>

  @Query("UPDATE quick_sale_audit_logs SET sync_state = :state WHERE id = :id")
  suspend fun setQuickSaleAuditLogSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertQuickSaleAuditLogIgnore(entity: QuickSaleAuditLogEntity)

  @Query("SELECT * FROM purchase_items WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingPurchaseItems(): List<PurchaseItemEntity>

  @Query("UPDATE purchase_items SET sync_state = :state WHERE id = :id")
  suspend fun setPurchaseItemSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertPurchaseItemIgnore(entity: PurchaseItemEntity)

  @Query("SELECT * FROM supplier_payments WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingSupplierPayments(): List<SupplierPaymentEntity>

  @Query("UPDATE supplier_payments SET sync_state = :state WHERE id = :id")
  suspend fun setSupplierPaymentSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertSupplierPaymentIgnore(entity: SupplierPaymentEntity)

  @Query("SELECT * FROM sales WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingSales(): List<SaleEntity>

  @Query("UPDATE sales SET sync_state = :state WHERE id = :id")
  suspend fun setSaleSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertSaleIgnore(entity: SaleEntity)

  @Query("SELECT * FROM udhaar_entries WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingUdhaarEntries(): List<UdhaarEntryEntity>

  @Query("UPDATE udhaar_entries SET sync_state = :state WHERE id = :id")
  suspend fun setUdhaarEntrySyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertUdhaarEntryIgnore(entity: UdhaarEntryEntity)

  @Query("SELECT * FROM udhaar_sale_items WHERE sync_state IN ('LOCAL_ONLY','PENDING_UPLOAD','FAILED')")
  suspend fun getPendingUdhaarSaleItems(): List<UdhaarSaleItemEntity>

  @Query("UPDATE udhaar_sale_items SET sync_state = :state WHERE id = :id")
  suspend fun setUdhaarSaleItemSyncState(id: String, state: String)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertUdhaarSaleItemIgnore(entity: UdhaarSaleItemEntity)
}
