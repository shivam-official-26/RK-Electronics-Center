package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.BackupPreview
import com.example.data.model.CsvExportSection
import com.example.data.model.FullReportSnapshot
import com.example.data.model.ReportPeriod
import com.example.ui.components.StatusPill
import com.example.ui.util.formatIndianInteger
import com.example.ui.util.formatInrFromPaise
import com.example.ui.util.formatShortTimestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.SharedFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
  selectedPeriod: ReportPeriod,
  snapshot: FullReportSnapshot?,
  isWorking: Boolean,
  backupPreview: BackupPreview?,
  messages: SharedFlow<String>,
  onSelectPeriod: (ReportPeriod) -> Unit,
  onExportPdf: (android.content.ContentResolver, android.net.Uri) -> Unit,
  onExportCsv: (android.content.ContentResolver, android.net.Uri, CsvExportSection) -> Unit,
  onExportBackup: (android.content.ContentResolver, android.net.Uri) -> Unit,
  onPickRestoreFile: (android.content.ContentResolver, android.net.Uri) -> Unit,
  onConfirmRestore: () -> Unit,
  onDismissRestore: () -> Unit,
  onOpenCustomerDetail: (String) -> Unit,
  onOpenSupplierDetail: (String) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  var pendingCsvSection by remember { mutableStateOf(CsvExportSection.FULL_SUMMARY) }
  var showCsvDialog by remember { mutableStateOf(false) }

  LaunchedEffect(messages) {
    messages.collect { snackbarHostState.showSnackbar(it) }
  }

  val stamp = remember { SimpleDateFormat("yyyyMMdd_HHmm", Locale.US) }

  val pdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
      if (uri != null) onExportPdf(context.contentResolver, uri)
    }

  val csvLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
      if (uri != null) onExportCsv(context.contentResolver, uri, pendingCsvSection)
    }

  val backupLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
      if (uri != null) onExportBackup(context.contentResolver, uri)
    }

  val restoreLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) onPickRestoreFile(context.contentResolver, uri)
    }

  Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Column(modifier = Modifier.fillMaxSize()) {
      TopAppBar(
        title = {
          Column {
            Text(text = stringResource(R.string.reports_title), style = MaterialTheme.typography.titleLarge)
            snapshot?.let {
              Text(
                text = "${it.period.label} · ${it.periodTitle}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("reports_back_button")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        actions = {
          IconButton(
            onClick = {
              pdfLauncher.launch("RK_Report_${selectedPeriod.name.lowercase()}_${stamp.format(Date())}.pdf")
            },
            enabled = !isWorking && snapshot != null,
            modifier = Modifier.testTag("reports_export_pdf_button"),
          ) {
            Icon(Icons.Outlined.PictureAsPdf, contentDescription = stringResource(R.string.reports_export_pdf))
          }
          IconButton(
            onClick = { showCsvDialog = true },
            enabled = !isWorking && snapshot != null,
            modifier = Modifier.testTag("reports_export_csv_button"),
          ) {
            Icon(Icons.Outlined.TableChart, contentDescription = stringResource(R.string.reports_export_csv))
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )

      if (snapshot == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator()
        }
      } else {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
          LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 800.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            // Period Switcher
            item {
              val periods = ReportPeriod.entries
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                periods.forEachIndexed { idx, period ->
                  SegmentedButton(
                    selected = selectedPeriod == period,
                    onClick = { onSelectPeriod(period) },
                    shape = SegmentedButtonDefaults.itemShape(idx, periods.size),
                    modifier = Modifier.testTag("reports_period_${period.name.lowercase()}"),
                  ) {
                    Text(text = period.label, maxLines = 1)
                  }
                }
              }
            }

            // Explicit Recorded Sales Disclaimer Banner
            item {
              Surface(
                modifier = Modifier.fillMaxWidth().testTag("reports_recorded_sales_disclaimer"),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(12.dp),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                  verticalAlignment = Alignment.Top,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text = stringResource(R.string.recorded_sales_disclaimer_full),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                  )
                }
              }
            }

            // Recorded Sales & Purchases Summary + Trend Chart
            item {
              ReportSectionCard(
                title = stringResource(R.string.reports_sales_purchases_title),
                subtitle = "${snapshot.period.label} · ${snapshot.periodTitle}",
              ) {
                ReportKeyValueRow(
                  label = "Recorded Sales (${snapshot.recordedSales.totalSalesCount} tx)",
                  value = formatInrFromPaise(snapshot.recordedSales.totalRecordedSalesPaise),
                  valueColor = MaterialTheme.colorScheme.primary,
                  emphasize = true,
                )
                ReportKeyValueRow(
                  label = "  • Quick Sales / No-Bill (${snapshot.recordedSales.quickSalesCount})",
                  value = formatInrFromPaise(snapshot.recordedSales.quickSalesPaise),
                )
                ReportKeyValueRow(
                  label = "  • Udhaar Credit Sales (${snapshot.recordedSales.creditSalesCount})",
                  value = formatInrFromPaise(snapshot.recordedSales.creditSalesPaise),
                )
                if (snapshot.recordedSales.billedSalesCount > 0) {
                  ReportKeyValueRow(
                    label = "  • Billed Sales (${snapshot.recordedSales.billedSalesCount})",
                    value = formatInrFromPaise(snapshot.recordedSales.billedSalesPaise),
                  )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ReportKeyValueRow(
                  label = "Confirmed Purchases (${snapshot.confirmedPurchasesCount} bills)",
                  value = formatInrFromPaise(snapshot.confirmedPurchasesPaise),
                  valueColor = MaterialTheme.colorScheme.secondary,
                  emphasize = true,
                )
                ReportKeyValueRow(
                  label = "Supplier Payments Paid (${snapshot.supplierPaymentsCount})",
                  value = formatInrFromPaise(snapshot.supplierPaymentsPaidPaise),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SalesPurchasesBarChart(series = snapshot.chartSeries)
              }
            }

            // Estimated Gross Profit (ONLY where reliable cost & sale prices exist)
            item {
              ReportSectionCard(
                title = stringResource(R.string.reports_gross_profit_title),
                subtitle = stringResource(R.string.reports_gross_profit_subtitle),
              ) {
                if (!snapshot.grossProfit.hasReliableData) {
                  Text(
                    text = stringResource(R.string.reports_gross_profit_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                } else {
                  val profitPositive = snapshot.grossProfit.estimatedGrossProfitPaise >= 0L
                  ReportKeyValueRow(
                    label = "Estimated Gross Profit",
                    value = formatInrFromPaise(snapshot.grossProfit.estimatedGrossProfitPaise),
                    valueColor =
                      if (profitPositive) MaterialTheme.colorScheme.tertiary
                      else MaterialTheme.colorScheme.error,
                    emphasize = true,
                  )
                  ReportKeyValueRow(
                    label = "Gross Margin",
                    value = String.format(Locale.US, "%.1f%%", snapshot.grossProfit.marginPercent),
                  )
                  ReportKeyValueRow(
                    label = "Revenue (with known cost)",
                    value = formatInrFromPaise(snapshot.grossProfit.revenueWithKnownCostPaise),
                  )
                  ReportKeyValueRow(
                    label = "Cost of Sold Items",
                    value = formatInrFromPaise(snapshot.grossProfit.costOfGoodsSoldPaise),
                  )
                  Text(
                    text =
                      "${snapshot.grossProfit.includedItemCount} line item(s) included · " +
                        "${snapshot.grossProfit.excludedItemCount} skipped (missing cost or selling price)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }

            // Stock Valuation (Tracked products only)
            item {
              val valSum = snapshot.stockValuation
              ReportSectionCard(
                title = stringResource(R.string.reports_stock_valuation_title),
                subtitle = "Tracked products only (${valSum.untrackedProductCount} Not Tracked excluded)",
              ) {
                ReportKeyValueRow(
                  label = "Cost Value (On-Hand)",
                  value = formatInrFromPaise(valSum.totalCostValuationPaise),
                  valueColor = MaterialTheme.colorScheme.primary,
                  emphasize = true,
                )
                ReportKeyValueRow(
                  label = "Estimated Retail Value",
                  value = formatInrFromPaise(valSum.totalRetailValuationPaise),
                )
                ReportKeyValueRow(
                  label = "Tracked Active Products",
                  value = formatIndianInteger(valSum.trackedProductCount),
                )
                ReportKeyValueRow(
                  label = "Total Units On Hand",
                  value = formatIndianInteger(valSum.totalTrackedUnitsOnHand),
                )
                if (valSum.trackedMissingCostCount > 0) {
                  Text(
                    text = "${valSum.trackedMissingCostCount} tracked product(s) have no cost price set and are excluded from Cost Value.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                  )
                }
              }
            }

            // Top-Selling Products
            item {
              ReportSectionCard(
                title = stringResource(R.string.reports_top_selling_title),
                subtitle = "By recorded units sold (${snapshot.period.label})",
              ) {
                if (snapshot.topSellingProducts.isEmpty()) {
                  Text(
                    text = "No product sales recorded in this period.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                } else {
                  snapshot.topSellingProducts.forEachIndexed { idx, row ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ReportKeyValueRow(
                      label = "${idx + 1}. ${row.name} (${row.quantitySold} ${row.unit})",
                      value = formatInrFromPaise(row.recordedRevenuePaise),
                    )
                  }
                }
              }
            }

            // Slow-Moving Products
            item {
              ReportSectionCard(
                title = stringResource(R.string.reports_slow_moving_title),
                subtitle = "Active products with 2 or fewer units recorded in the last 30 days",
              ) {
                if (snapshot.slowMovingProducts.isEmpty()) {
                  Text(
                    text = "No slow-moving products flagged.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                } else {
                  snapshot.slowMovingProducts.forEachIndexed { idx, row ->
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val stockLabel = row.currentStock?.let { "Stock: $it ${row.unit}" } ?: "Not Tracked"
                    ReportKeyValueRow(
                      label = "${row.name} · $stockLabel",
                      value = if (row.quantitySold == 0) "No sales" else "${row.quantitySold} sold",
                    )
                  }
                }
              }
            }

            // Customer Outstanding & Payment Collections
            item {
              ReportSectionCard(
                title = stringResource(R.string.reports_customers_title),
                subtitle = "Active collections in ${snapshot.period.label} & live Udhaar balances",
              ) {
                ReportKeyValueRow(
                  label = "Collected in Period (${snapshot.customerPaymentsCount} payments)",
                  value = formatInrFromPaise(snapshot.customerPaymentsCollectedPaise),
                  valueColor = MaterialTheme.colorScheme.tertiary,
                  emphasize = true,
                )
                snapshot.customerCollectionsByMode.forEach { m ->
                  ReportKeyValueRow(
                    label = "  • ${m.modeLabel} (${m.count})",
                    value = formatInrFromPaise(m.amountPaise),
                  )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ReportKeyValueRow(
                  label = "Total Customer Udhaar Outstanding",
                  value = formatInrFromPaise(snapshot.totalCustomerReceivablePaise),
                  valueColor = MaterialTheme.colorScheme.secondary,
                  emphasize = true,
                )
                snapshot.customerOutstandingList.take(8).forEach { c ->
                  Surface(
                    onClick = { onOpenCustomerDetail(c.customerId) },
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    ReportKeyValueRow(
                      label = "${c.name}${if (c.phone.isNotBlank()) " · ${c.phone}" else ""}",
                      value = formatInrFromPaise(c.outstandingPaise),
                    )
                  }
                }
              }
            }

            // Supplier Outstanding
            item {
              ReportSectionCard(
                title = stringResource(R.string.reports_suppliers_title),
                subtitle = "Opening balance + confirmed purchases − net payments",
              ) {
                ReportKeyValueRow(
                  label = "Total Supplier Payable",
                  value = formatInrFromPaise(snapshot.totalSupplierPayablePaise),
                  valueColor = MaterialTheme.colorScheme.secondary,
                  emphasize = true,
                )
                if (snapshot.supplierOutstandingList.isEmpty()) {
                  Text(
                    text = "No outstanding supplier balances.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                } else {
                  snapshot.supplierOutstandingList.take(8).forEach { s ->
                    Surface(
                      onClick = { onOpenSupplierDetail(s.supplierId) },
                      color = MaterialTheme.colorScheme.surface,
                      modifier = Modifier.fillMaxWidth(),
                    ) {
                      ReportKeyValueRow(
                        label = "${s.name}${if (s.phone.isNotBlank()) " · ${s.phone}" else ""}",
                        value = formatInrFromPaise(s.outstandingPaise),
                      )
                    }
                  }
                }
              }
            }

            // Export PDF / CSV & Free Backup / Restore Card
            item {
              ReportSectionCard(
                title = stringResource(R.string.reports_export_backup_title),
                subtitle = stringResource(R.string.reports_export_backup_subtitle),
              ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  Button(
                    onClick = {
                      pdfLauncher.launch("RK_Report_${selectedPeriod.name.lowercase()}_${stamp.format(Date())}.pdf")
                    },
                    enabled = !isWorking,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_pdf_card_button"),
                    shape = MaterialTheme.shapes.medium,
                  ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "PDF Report", maxLines = 1)
                  }
                  OutlinedButton(
                    onClick = { showCsvDialog = true },
                    enabled = !isWorking,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_csv_card_button"),
                    shape = MaterialTheme.shapes.medium,
                  ) {
                    Icon(Icons.Outlined.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Export CSV", maxLines = 1)
                  }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  OutlinedButton(
                    onClick = {
                      backupLauncher.launch("rk_electronics_backup_${stamp.format(Date())}.json")
                    },
                    enabled = !isWorking,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("backup_export_button"),
                    shape = MaterialTheme.shapes.medium,
                  ) {
                    Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Backup JSON", maxLines = 1)
                  }
                  OutlinedButton(
                    onClick = {
                      restoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    enabled = !isWorking,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("backup_restore_button"),
                    shape = MaterialTheme.shapes.medium,
                  ) {
                    Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Restore", maxLines = 1)
                  }
                }

                Text(
                  text = stringResource(R.string.reports_backup_free_note),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
          }
        }
      }
    }

    SnackbarHost(
      hostState = snackbarHostState,
      modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
    )

    if (showCsvDialog) {
      AlertDialog(
        onDismissRequest = { showCsvDialog = false },
        title = { Text("Choose CSV Report") },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CsvExportSection.entries.forEach { section ->
              OutlinedButton(
                onClick = {
                  pendingCsvSection = section
                  showCsvDialog = false
                  csvLauncher.launch("RK_${section.fileSuffix}_${stamp.format(Date())}.csv")
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
              ) {
                Text(text = section.label, maxLines = 1)
              }
            }
          }
        },
        confirmButton = {
          TextButton(onClick = { showCsvDialog = false }) { Text("Close") }
        },
      )
    }

    if (backupPreview != null) {
      AlertDialog(
        onDismissRequest = onDismissRestore,
        title = { Text("Restore Backup?") },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "${backupPreview.shopName} · ${formatShortTimestamp(backupPreview.createdAtMs)}",
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            StatusPill(
              text =
                if (!backupPreview.hasChecksum) "No Checksum"
                else if (backupPreview.checksumValid) "Checksum Verified"
                else "Checksum Failed",
              containerColor =
                if (backupPreview.checksumValid) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.errorContainer,
              contentColor =
                if (backupPreview.checksumValid) MaterialTheme.colorScheme.tertiary
                else MaterialTheme.colorScheme.error,
            )
            Text(
              text =
                "Records: ${backupPreview.totalRecords} total " +
                  "(${backupPreview.productsCount} products, ${backupPreview.customersCount} customers, " +
                  "${backupPreview.suppliersCount} suppliers, ${backupPreview.purchasesCount} purchases, " +
                  "${backupPreview.quickSalesCount} quick sales, ${backupPreview.udhaarEntriesCount} ledger entries).",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "Existing financial and stock events with matching IDs will never be duplicated or overwritten.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        confirmButton = {
          Button(
            onClick = onConfirmRestore,
            enabled = !isWorking && (!backupPreview.hasChecksum || backupPreview.checksumValid),
            modifier = Modifier.testTag("confirm_restore_backup_button"),
          ) {
            Text("Restore Safely")
          }
        },
        dismissButton = {
          TextButton(onClick = onDismissRestore) { Text("Cancel") }
        },
      )
    }
  }
}
