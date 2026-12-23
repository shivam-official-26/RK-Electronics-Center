package com.example.data.model

import androidx.annotation.StringRes
import com.example.R

enum class ModuleAccent {
  COBALT,
  COPPER,
  EMERALD,
}

enum class ModuleType(
  val route: String,
  @StringRes val titleRes: Int,
  val shortSubtitle: String,
  val tableName: String,
  val accent: ModuleAccent,
  val plannedCapabilities: List<String>,
) {
  PRODUCTS(
    route = "module_products",
    titleRes = R.string.module_products,
    shortSubtitle = "Parts, SKUs, pricing & GST",
    tableName = "products",
    accent = ModuleAccent.COBALT,
    plannedCapabilities = listOf(
      "Create and edit electronics parts, equipment, and accessories with SKU codes",
      "Track purchase cost, selling price in INR, and applicable GST slab",
      "Assign categories, units (PCS, BOX, MTR), and reorder alert levels",
      "Fast offline search by item name, SKU, or category",
    ),
  ),
  CATEGORIES(
    route = "module_categories",
    titleRes = R.string.module_categories,
    shortSubtitle = "Organize inventory groups",
    tableName = "categories",
    accent = ModuleAccent.COBALT,
    plannedCapabilities = listOf(
      "Group items such as capacitors, relays, cables, LEDs, and power tools",
      "View live product counts per category without internet access",
      "Soft-delete support so category updates sync cleanly across both phones",
    ),
  ),
  CUSTOMERS(
    route = "module_customers",
    titleRes = R.string.module_customers,
    shortSubtitle = "Buyers, dealers & contacts",
    tableName = "customers",
    accent = ModuleAccent.EMERALD,
    plannedCapabilities = listOf(
      "Maintain retail customer, technician, and dealer contact details",
      "Store optional GSTIN and billing address for invoices",
      "See current Udhaar balance linked directly to each customer profile",
    ),
  ),
  STOCK(
    route = "module_stock",
    titleRes = R.string.module_stock,
    shortSubtitle = "Stock in/out & low alerts",
    tableName = "stock_movements",
    accent = ModuleAccent.EMERALD,
    plannedCapabilities = listOf(
      "Audit every stock addition, sale deduction, damage, or manual adjustment",
      "Highlight items falling below the configured low-stock threshold",
      "Append-only movement log designed for conflict-free phone sync",
    ),
  ),
  PURCHASES(
    route = "module_purchases",
    titleRes = R.string.module_purchases,
    shortSubtitle = "Supplier bills & restock",
    tableName = "purchases",
    accent = ModuleAccent.COBALT,
    plannedCapabilities = listOf(
      "Record supplier invoices and wholesale stock purchases",
      "Automatically update product stock levels and latest purchase cost",
      "Track purchase totals by date range offline",
    ),
  ),
  SALES(
    route = "module_sales",
    titleRes = R.string.module_sales,
    shortSubtitle = "Bills, cash, UPI & credit",
    tableName = "sales",
    accent = ModuleAccent.EMERALD,
    plannedCapabilities = listOf(
      "Create itemized counter bills with INR totals and payment mode (Cash, UPI, Udhaar)",
      "Split partial payments directly into the customer's Udhaar ledger",
      "Deduct sold quantities automatically from local inventory",
    ),
  ),
  UDHAAR(
    route = "module_udhaar",
    titleRes = R.string.module_udhaar,
    shortSubtitle = "Credit ledger & collections",
    tableName = "udhaar_entries",
    accent = ModuleAccent.COPPER,
    plannedCapabilities = listOf(
      "Track credit given and repayments received per customer in INR",
      "Keep immutable timestamped entries for transparent accounting",
      "Monitor total outstanding receivables from the Dashboard",
    ),
  ),
  REPORTS(
    route = "module_reports",
    titleRes = R.string.module_reports,
    shortSubtitle = "Sales, stock & ledger views",
    tableName = "local_aggregates",
    accent = ModuleAccent.COPPER,
    plannedCapabilities = listOf(
      "Daily, weekly, and monthly sales and purchase summaries in INR",
      "Low-stock reorder checklist computed directly from Room data",
      "Outstanding Udhaar aging summary without requiring cloud APIs",
    ),
  );

  companion object {
    fun fromRoute(route: String?): ModuleType? = entries.firstOrNull { it.route == route }
  }
}
