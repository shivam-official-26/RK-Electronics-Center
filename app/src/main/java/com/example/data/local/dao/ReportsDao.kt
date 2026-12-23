package com.example.data.local.dao

import androidx.room.Dao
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
 * Read-only query DAO backing Dashboard live summaries, Reports analytics, and
 * zero-cost local JSON Backup exports across all business tables.
 */
@Dao
interface ReportsDao {
  // Reactive streams for Dashboard & Reports
  @Query("SELECT * FROM sales WHERE is_deleted = 0 ORDER BY sold_at DESC")
  fun observeAllSales(): Flow<List<SaleEntity>>

  @Query("SELECT * FROM purchase_price_history WHERE is_deleted = 0 ORDER BY recorded_at ASC")
  fun observeAllPriceHistory(): Flow<List<PurchasePriceHistoryEntity>>

  // One-shot full-table reads for Backup export (preserves soft-deleted audit records too)
  @Query("SELECT * FROM categories")
  suspend fun dumpCategories(): List<CategoryEntity>

  @Query("SELECT * FROM products")
  suspend fun dumpProducts(): List<ProductEntity>

  @Query("SELECT * FROM purchase_price_history")
  suspend fun dumpPriceHistory(): List<PurchasePriceHistoryEntity>

  @Query("SELECT * FROM customers")
  suspend fun dumpCustomers(): List<CustomerEntity>

  @Query("SELECT * FROM stock_movements")
  suspend fun dumpStockMovements(): List<StockMovementEntity>

  @Query("SELECT * FROM quick_sales")
  suspend fun dumpQuickSales(): List<QuickSaleEntity>

  @Query("SELECT * FROM quick_sale_items")
  suspend fun dumpQuickSaleItems(): List<QuickSaleItemEntity>

  @Query("SELECT * FROM quick_sale_audit_logs")
  suspend fun dumpQuickSaleAuditLogs(): List<QuickSaleAuditLogEntity>

  @Query("SELECT * FROM suppliers")
  suspend fun dumpSuppliers(): List<SupplierEntity>

  @Query("SELECT * FROM purchases")
  suspend fun dumpPurchases(): List<PurchaseEntity>

  @Query("SELECT * FROM purchase_items")
  suspend fun dumpPurchaseItems(): List<PurchaseItemEntity>

  @Query("SELECT * FROM supplier_payments")
  suspend fun dumpSupplierPayments(): List<SupplierPaymentEntity>

  @Query("SELECT * FROM bill_attachments")
  suspend fun dumpBillAttachments(): List<BillAttachmentEntity>

  @Query("SELECT * FROM sales")
  suspend fun dumpSales(): List<SaleEntity>

  @Query("SELECT * FROM udhaar_entries")
  suspend fun dumpUdhaarEntries(): List<UdhaarEntryEntity>

  @Query("SELECT * FROM udhaar_sale_items")
  suspend fun dumpUdhaarSaleItems(): List<UdhaarSaleItemEntity>

  @Query("SELECT * FROM customer_attachments")
  suspend fun dumpCustomerAttachments(): List<CustomerAttachmentEntity>
}
