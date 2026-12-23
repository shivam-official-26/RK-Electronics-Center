package com.example.data.export

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.model.CsvExportSection
import com.example.data.model.FullReportSnapshot
import com.example.ui.util.formatInrFromPaise
import com.example.ui.util.formatShortTimestamp
import java.io.OutputStream
import java.math.BigDecimal
import java.util.Locale

object ReportExporter {

  private const val DISCLAIMER =
    "Note: Recorded sales reflect transactions logged in this app only, not necessarily total shop turnover."

  fun generateCsv(
    snapshot: FullReportSnapshot,
    section: CsvExportSection,
    shopName: String,
  ): String =
    buildString {
      appendLine(row("Shop", shopName))
      appendLine(row("Report", "${section.label} (${snapshot.period.label} - ${snapshot.periodTitle})"))
      appendLine(row("Generated", formatShortTimestamp(snapshot.generatedAtMs)))
      appendLine(row("Disclaimer", DISCLAIMER))
      appendLine()

      when (section) {
        CsvExportSection.FULL_SUMMARY -> {
          appendLine(row("Summary Metric", "Amount (INR)", "Count / Note"))
          appendLine(row("Recorded Sales Total", inrPlain(snapshot.recordedSales.totalRecordedSalesPaise), "${snapshot.recordedSales.totalSalesCount} tx"))
          appendLine(row("  Quick Sales (No-Bill)", inrPlain(snapshot.recordedSales.quickSalesPaise), "${snapshot.recordedSales.quickSalesCount} tx"))
          appendLine(row("  Udhaar Credit Sales", inrPlain(snapshot.recordedSales.creditSalesPaise), "${snapshot.recordedSales.creditSalesCount} tx"))
          appendLine(row("  Billed Sales", inrPlain(snapshot.recordedSales.billedSalesPaise), "${snapshot.recordedSales.billedSalesCount} tx"))
          appendLine(row("Confirmed Purchases", inrPlain(snapshot.confirmedPurchasesPaise), "${snapshot.confirmedPurchasesCount} bills"))
          appendLine(row("Customer Payments Collected", inrPlain(snapshot.customerPaymentsCollectedPaise), "${snapshot.customerPaymentsCount} payments"))
          appendLine(row("Supplier Payments Paid", inrPlain(snapshot.supplierPaymentsPaidPaise), "${snapshot.supplierPaymentsCount} payments"))
          appendLine(
            row(
              "Estimated Gross Profit",
              if (snapshot.grossProfit.hasReliableData) inrPlain(snapshot.grossProfit.estimatedGrossProfitPaise) else "N/A",
              "Included ${snapshot.grossProfit.includedItemCount}, skipped ${snapshot.grossProfit.excludedItemCount} (missing cost/price)",
            )
          )
          appendLine(row("Customer Udhaar Outstanding", inrPlain(snapshot.totalCustomerReceivablePaise), "${snapshot.customerOutstandingList.size} customers"))
          appendLine(row("Supplier Outstanding", inrPlain(snapshot.totalSupplierPayablePaise), "${snapshot.supplierOutstandingList.size} suppliers"))
          appendLine()
          appendLine(row("Period", "Recorded Sales (INR)", "Confirmed Purchases (INR)"))
          snapshot.chartSeries.forEach { pt ->
            appendLine(row(pt.label, inrPlain(pt.recordedSalesPaise), inrPlain(pt.purchasesPaise)))
          }
        }
        CsvExportSection.STOCK_VALUATION -> {
          appendLine(row("Tracked Products", snapshot.stockValuation.trackedProductCount.toString()))
          appendLine(row("Not Tracked (Excluded)", snapshot.stockValuation.untrackedProductCount.toString()))
          appendLine(row("Total Cost Value (INR)", inrPlain(snapshot.stockValuation.totalCostValuationPaise)))
          appendLine(row("Total Retail Value (INR)", inrPlain(snapshot.stockValuation.totalRetailValuationPaise)))
          appendLine()
          appendLine(row("Product", "Unit", "Qty On Hand", "Unit Cost (INR)", "Unit Retail (INR)", "Cost Value (INR)", "Retail Value (INR)"))
          snapshot.stockValuation.items.forEach { item ->
            appendLine(
              row(
                item.name,
                item.unit,
                item.quantity.toString(),
                item.unitCostPaise?.let { inrPlain(it) } ?: "Not set",
                inrPlain(item.unitRetailPaise),
                item.costValuePaise?.let { inrPlain(it) } ?: "Not set",
                inrPlain(item.retailValuePaise),
              )
            )
          }
        }
        CsvExportSection.CUSTOMER_OUTSTANDING -> {
          appendLine(row("Total Receivable (INR)", inrPlain(snapshot.totalCustomerReceivablePaise)))
          appendLine()
          appendLine(row("Customer", "Phone", "Total Debits (INR)", "Total Credits (INR)", "Outstanding (INR)"))
          snapshot.customerOutstandingList.forEach { c ->
            appendLine(
              row(
                c.name,
                c.phone,
                inrPlain(c.totalDebitsPaise),
                inrPlain(c.totalCreditsPaise),
                inrPlain(c.outstandingPaise),
              )
            )
          }
        }
        CsvExportSection.SUPPLIER_OUTSTANDING -> {
          appendLine(row("Total Payable (INR)", inrPlain(snapshot.totalSupplierPayablePaise)))
          appendLine()
          appendLine(row("Supplier", "Phone", "Confirmed Purchases (INR)", "Net Paid (INR)", "Outstanding (INR)"))
          snapshot.supplierOutstandingList.forEach { s ->
            appendLine(
              row(
                s.name,
                s.phone,
                inrPlain(s.confirmedPurchasesPaise),
                inrPlain(s.totalPaidNetPaise),
                inrPlain(s.outstandingPaise),
              )
            )
          }
        }
        CsvExportSection.PRODUCT_MOVEMENT -> {
          appendLine(row("Section", "Product", "Unit", "Qty Sold", "Recorded Revenue (INR)", "Current Stock"))
          snapshot.topSellingProducts.forEach { p ->
            appendLine(
              row(
                "Top Selling (${snapshot.period.label})",
                p.name,
                p.unit,
                p.quantitySold.toString(),
                inrPlain(p.recordedRevenuePaise),
                p.currentStock?.toString() ?: "Not Tracked",
              )
            )
          }
          snapshot.slowMovingProducts.forEach { p ->
            appendLine(
              row(
                "Slow Moving (30d)",
                p.name,
                p.unit,
                p.quantitySold.toString(),
                inrPlain(p.recordedRevenuePaise),
                p.currentStock?.toString() ?: "Not Tracked",
              )
            )
          }
        }
      }
    }

  fun writePdfReport(
    snapshot: FullReportSnapshot,
    shopName: String,
    outputStream: OutputStream,
  ) {
    val document = PdfDocument()
    val pageWidth = 595 // A4 width in PostScript points
    val pageHeight = 842
    val margin = 36f
    val maxY = pageHeight - 44f

    var pageNumber = 1
    var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var canvas = page.canvas
    var y = 44f

    val titlePaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(15, 76, 129)
        textSize = 18f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      }
    val headingPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(15, 27, 42)
        textSize = 12f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      }
    val bodyPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(40, 52, 66)
        textSize = 9.5f
      }
    val subtlePaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(100, 116, 139)
        textSize = 8.5f
      }
    val rightPaint =
      Paint(bodyPaint).apply {
        textAlign = Paint.Align.RIGHT
      }
    val linePaint =
      Paint().apply {
        color = Color.rgb(214, 224, 234)
        strokeWidth = 0.8f
      }

    fun newPageIfNeeded(requiredSpace: Float) {
      if (y + requiredSpace > maxY) {
        canvas.drawText("Page $pageNumber", pageWidth - margin, pageHeight - 20f, rightPaint)
        document.finishPage(page)
        pageNumber++
        page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        canvas = page.canvas
        y = 44f
      }
    }

    fun drawKeyValue(label: String, value: String) {
      newPageIfNeeded(16f)
      canvas.drawText(label, margin, y, bodyPaint)
      canvas.drawText(value, pageWidth - margin, y, rightPaint)
      y += 14f
    }

    fun drawSectionTitle(title: String) {
      newPageIfNeeded(28f)
      y += 8f
      canvas.drawText(title, margin, y, headingPaint)
      y += 5f
      canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
      y += 14f
    }

    // Header
    canvas.drawText(shopName.ifBlank { "RK Electronics Center" }, margin, y, titlePaint)
    y += 16f
    canvas.drawText(
      "Business Report · ${snapshot.period.label} (${snapshot.periodTitle})",
      margin,
      y,
      headingPaint,
    )
    y += 12f
    canvas.drawText("Generated: ${formatShortTimestamp(snapshot.generatedAtMs)}", margin, y, subtlePaint)
    y += 12f
    canvas.drawText(DISCLAIMER, margin, y, subtlePaint)
    y += 16f

    // Core KPIs
    drawSectionTitle("Recorded Sales & Purchases Summary")
    drawKeyValue(
      "Recorded Sales (${snapshot.recordedSales.totalSalesCount} tx)",
      formatInrFromPaise(snapshot.recordedSales.totalRecordedSalesPaise),
    )
    drawKeyValue(
      "  • Quick Sales / No-Bill (${snapshot.recordedSales.quickSalesCount})",
      formatInrFromPaise(snapshot.recordedSales.quickSalesPaise),
    )
    drawKeyValue(
      "  • Udhaar Credit Sales (${snapshot.recordedSales.creditSalesCount})",
      formatInrFromPaise(snapshot.recordedSales.creditSalesPaise),
    )
    drawKeyValue(
      "  • Billed Sales (${snapshot.recordedSales.billedSalesCount})",
      formatInrFromPaise(snapshot.recordedSales.billedSalesPaise),
    )
    drawKeyValue(
      "Confirmed Purchases (${snapshot.confirmedPurchasesCount} bills)",
      formatInrFromPaise(snapshot.confirmedPurchasesPaise),
    )
    drawKeyValue(
      "Customer Payments Collected (${snapshot.customerPaymentsCount})",
      formatInrFromPaise(snapshot.customerPaymentsCollectedPaise),
    )
    drawKeyValue(
      "Supplier Payments Paid (${snapshot.supplierPaymentsCount})",
      formatInrFromPaise(snapshot.supplierPaymentsPaidPaise),
    )

    // Profit
    drawSectionTitle("Estimated Gross Profit")
    if (snapshot.grossProfit.hasReliableData) {
      drawKeyValue("Revenue (Items with Known Cost)", formatInrFromPaise(snapshot.grossProfit.revenueWithKnownCostPaise))
      drawKeyValue("Cost of Sold Items", formatInrFromPaise(snapshot.grossProfit.costOfGoodsSoldPaise))
      drawKeyValue(
        "Estimated Gross Profit (${String.format(Locale.US, "%.1f", snapshot.grossProfit.marginPercent)}%)",
        formatInrFromPaise(snapshot.grossProfit.estimatedGrossProfitPaise),
      )
      drawKeyValue(
        "Items Included / Skipped",
        "${snapshot.grossProfit.includedItemCount} included · ${snapshot.grossProfit.excludedItemCount} skipped",
      )
    } else {
      drawKeyValue("Status", "Not enough reliable cost & sale price data in this period")
    }

    // Stock Valuation
    drawSectionTitle("Tracked Stock Valuation")
    drawKeyValue("Tracked Active Products", snapshot.stockValuation.trackedProductCount.toString())
    drawKeyValue("Not Tracked (Excluded)", snapshot.stockValuation.untrackedProductCount.toString())
    drawKeyValue("Total Tracked Units On Hand", snapshot.stockValuation.totalTrackedUnitsOnHand.toString())
    drawKeyValue("Cost Valuation", formatInrFromPaise(snapshot.stockValuation.totalCostValuationPaise))
    drawKeyValue("Retail Valuation", formatInrFromPaise(snapshot.stockValuation.totalRetailValuationPaise))

    // Collections by payment mode
    if (snapshot.customerCollectionsByMode.isNotEmpty()) {
      drawSectionTitle("Customer Collections by Payment Mode")
      snapshot.customerCollectionsByMode.forEach { m ->
        drawKeyValue("${m.modeLabel} (${m.count} tx)", formatInrFromPaise(m.amountPaise))
      }
    }

    // Top Selling
    if (snapshot.topSellingProducts.isNotEmpty()) {
      drawSectionTitle("Top-Selling Products (${snapshot.period.label})")
      snapshot.topSellingProducts.take(10).forEach { p ->
        drawKeyValue(
          "${p.name.take(40)} (${p.quantitySold} ${p.unit})",
          formatInrFromPaise(p.recordedRevenuePaise),
        )
      }
    }

    // Slow Moving
    if (snapshot.slowMovingProducts.isNotEmpty()) {
      drawSectionTitle("Slow-Moving Products (Last 30 Days)")
      snapshot.slowMovingProducts.take(10).forEach { p ->
        val stockStr = p.currentStock?.let { "Stock: $it ${p.unit}" } ?: "Not Tracked"
        drawKeyValue("${p.name.take(40)} · $stockStr", "${p.quantitySold} sold")
      }
    }

    // Customer Outstanding
    drawSectionTitle("Customer Udhaar Outstanding")
    drawKeyValue("Total Receivable", formatInrFromPaise(snapshot.totalCustomerReceivablePaise))
    snapshot.customerOutstandingList.take(20).forEach { c ->
      drawKeyValue("${c.name.take(36)} ${if (c.phone.isNotBlank()) "· ${c.phone}" else ""}", formatInrFromPaise(c.outstandingPaise))
    }

    // Supplier Outstanding
    drawSectionTitle("Supplier Outstanding")
    drawKeyValue("Total Payable", formatInrFromPaise(snapshot.totalSupplierPayablePaise))
    snapshot.supplierOutstandingList.take(20).forEach { s ->
      drawKeyValue("${s.name.take(36)} ${if (s.phone.isNotBlank()) "· ${s.phone}" else ""}", formatInrFromPaise(s.outstandingPaise))
    }

    canvas.drawText("Page $pageNumber", pageWidth - margin, pageHeight - 20f, rightPaint)
    document.finishPage(page)
    document.writeTo(outputStream)
    document.close()
  }

  private fun inrPlain(paise: Long): String =
    BigDecimal(paise).movePointLeft(2).toPlainString()

  private fun row(vararg cells: String): String =
    cells.joinToString(",") { escapeCsv(it) }

  private fun escapeCsv(value: String): String {
    val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
    val escaped = value.replace("\"", "\"\"")
    return if (needsQuotes) "\"$escaped\"" else escaped
  }
}
