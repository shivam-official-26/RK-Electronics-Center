package com.example.data.repository

import com.example.data.local.dao.CategoryDao
import com.example.data.local.dao.CustomerDao
import com.example.data.local.dao.ProductDao
import com.example.data.local.dao.PurchaseDao
import com.example.data.local.dao.QuickSaleDao
import com.example.data.local.dao.ReportsDao
import com.example.data.local.dao.SupplierDao
import com.example.data.local.dao.SupplierPaymentDao
import com.example.data.local.dao.UdhaarDao
import com.example.data.model.EnhancedDashboardData
import com.example.data.model.FullReportSnapshot
import com.example.data.model.ReportPeriod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

interface ReportsRepository {
  val enhancedDashboard: Flow<EnhancedDashboardData>

  fun observeReport(period: ReportPeriod): Flow<FullReportSnapshot>
}

class OfflineFirstReportsRepository(
  categoryDao: CategoryDao,
  productDao: ProductDao,
  quickSaleDao: QuickSaleDao,
  customerDao: CustomerDao,
  udhaarDao: UdhaarDao,
  supplierDao: SupplierDao,
  purchaseDao: PurchaseDao,
  supplierPaymentDao: SupplierPaymentDao,
  reportsDao: ReportsDao,
) : ReportsRepository {

  private val catalogPart =
    combine(
      categoryDao.observeAllCategories(),
      productDao.observeAllProducts(),
      productDao.observeAllStockMovements(),
      reportsDao.observeAllPriceHistory(),
    ) { categories, products, movements, priceHistory ->
      CatalogPart(categories, products, movements, priceHistory)
    }

  private val salesPart =
    combine(
      quickSaleDao.observeAllQuickSales(),
      quickSaleDao.observeAllQuickSaleItems(),
      reportsDao.observeAllSales(),
    ) { quickSales, quickSaleItems, sales ->
      SalesPart(quickSales, quickSaleItems, sales)
    }

  private val customerPart =
    combine(
      customerDao.observeAllCustomers(),
      udhaarDao.observeAllEntriesChronological(),
      udhaarDao.observeAllSaleItems(),
    ) { customers, udhaarEntries, udhaarSaleItems ->
      CustomerPart(customers, udhaarEntries, udhaarSaleItems)
    }

  private val supplierPart =
    combine(
      supplierDao.observeAllSuppliers(),
      purchaseDao.observeAllPurchases(),
      purchaseDao.observeAllPurchaseItems(),
      supplierPaymentDao.observeAllPayments(),
    ) { suppliers, purchases, purchaseItems, payments ->
      SupplierPart(suppliers, purchases, purchaseItems, payments)
    }

  private val dataset: Flow<RawAnalyticsDataset> =
    combine(catalogPart, salesPart, customerPart, supplierPart) { cat, sal, cust, sup ->
      RawAnalyticsDataset(
        categories = cat.categories,
        products = cat.products,
        stockMovements = cat.movements,
        priceHistory = cat.priceHistory,
        quickSales = sal.quickSales,
        quickSaleItems = sal.quickSaleItems,
        sales = sal.sales,
        customers = cust.customers,
        udhaarEntries = cust.udhaarEntries,
        udhaarSaleItems = cust.udhaarSaleItems,
        suppliers = sup.suppliers,
        purchases = sup.purchases,
        purchaseItems = sup.purchaseItems,
        supplierPayments = sup.payments,
      )
    }

  override val enhancedDashboard: Flow<EnhancedDashboardData> =
    dataset.map { AnalyticsCalculator.computeDashboard(it) }

  override fun observeReport(period: ReportPeriod): Flow<FullReportSnapshot> =
    dataset.map { AnalyticsCalculator.computeReport(it, period) }

  private data class CatalogPart(
    val categories: List<com.example.data.local.entity.CategoryEntity>,
    val products: List<com.example.data.local.entity.ProductEntity>,
    val movements: List<com.example.data.local.entity.StockMovementEntity>,
    val priceHistory: List<com.example.data.local.entity.PurchasePriceHistoryEntity>,
  )

  private data class SalesPart(
    val quickSales: List<com.example.data.local.entity.QuickSaleEntity>,
    val quickSaleItems: List<com.example.data.local.entity.QuickSaleItemEntity>,
    val sales: List<com.example.data.local.entity.SaleEntity>,
  )

  private data class CustomerPart(
    val customers: List<com.example.data.local.entity.CustomerEntity>,
    val udhaarEntries: List<com.example.data.local.entity.UdhaarEntryEntity>,
    val udhaarSaleItems: List<com.example.data.local.entity.UdhaarSaleItemEntity>,
  )

  private data class SupplierPart(
    val suppliers: List<com.example.data.local.entity.SupplierEntity>,
    val purchases: List<com.example.data.local.entity.PurchaseEntity>,
    val purchaseItems: List<com.example.data.local.entity.PurchaseItemEntity>,
    val payments: List<com.example.data.local.entity.SupplierPaymentEntity>,
  )
}
