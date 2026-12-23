package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PurchaseBillStore
import com.example.data.model.PurchaseItemDraft
import com.example.data.repository.PurchaseCalculator
import com.example.ui.components.BillCaptureButtonsRow
import com.example.ui.util.formatFileSize
import com.example.ui.util.formatInrFromPaise
import com.example.ui.util.parseRupeesToPaise
import com.example.ui.viewmodel.PurchaseFormUiState
import com.example.ui.viewmodel.PurchaseFormViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseFormScreen(
  state: PurchaseFormUiState,
  viewModel: PurchaseFormViewModel,
  billStore: PurchaseBillStore,
  onCreateSupplier: () -> Unit,
  onSaved: (purchaseId: String) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var supplierMenuExpanded by remember { mutableStateOf(false) }
  var productSearch by remember { mutableStateOf("") }
  var localError by remember { mutableStateOf<String?>(null) }

  val parsedDraftItems =
    state.lines.map { line ->
      PurchaseItemDraft(
        productId = line.product.id,
        quantity = line.quantity,
        unitRatePaise = parseRupeesToPaise(line.rateInput) ?: 0L,
        discountPaise = parseRupeesToPaise(line.discountInput) ?: 0L,
        taxRatePercent = line.taxPercentInput.trim().toIntOrNull()?.coerceIn(0, 100) ?: 0,
      )
    }
  val overallDiscountPaise = parseRupeesToPaise(state.overallDiscountInput) ?: 0L
  val billTaxOverridePaise =
    if (state.billTaxOverrideInput.isBlank()) null else parseRupeesToPaise(state.billTaxOverrideInput)
  val extraChargesPaise = parseRupeesToPaise(state.extraChargesInput) ?: 0L

  val totals =
    PurchaseCalculator.calculateTotals(
      items = parsedDraftItems,
      overallDiscountPaise = overallDiscountPaise,
      billTaxOverridePaise = billTaxOverridePaise,
      extraChargesPaise = extraChargesPaise,
    )

  fun submit(confirmImmediately: Boolean) {
    localError = null
    if (state.selectedSupplierId.isNullOrBlank()) {
      localError = "Select or add a supplier first"
      return
    }
    if (state.lines.isEmpty()) {
      localError = "Add at least one product line item"
      return
    }
    val validatedLines = mutableListOf<PurchaseItemDraft>()
    for (line in state.lines) {
      val rate = parseRupeesToPaise(line.rateInput)
      if (rate == null || rate <= 0L) {
        localError = "Enter a valid rate above ₹0 for ${line.product.name}"
        return
      }
      val disc = if (line.discountInput.isBlank()) 0L else (parseRupeesToPaise(line.discountInput) ?: -1L)
      if (disc < 0L) {
        localError = "Enter a valid discount for ${line.product.name}"
        return
      }
      val taxPct = line.taxPercentInput.trim().ifEmpty { "0" }.toIntOrNull()
      if (taxPct == null || taxPct !in 0..100) {
        localError = "Enter a GST/tax rate between 0 and 100 for ${line.product.name}"
        return
      }
      validatedLines +=
        PurchaseItemDraft(
          productId = line.product.id,
          quantity = line.quantity,
          unitRatePaise = rate,
          discountPaise = disc,
          taxRatePercent = taxPct,
        )
    }
    viewModel.save(
      confirmImmediately = confirmImmediately,
      parsedItems = validatedLines,
      overallDiscountPaise = overallDiscountPaise,
      billTaxOverridePaise = billTaxOverridePaise,
      extraChargesPaise = extraChargesPaise,
      onSaved = onSaved,
    )
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = if (state.existingPurchaseId != null) "Edit Draft Purchase" else "New Purchase",
            style = MaterialTheme.typography.titleLarge,
          )
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("purchase_form_back")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )
    },
  ) { innerPadding ->
    if (state.isLoading) {
      Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
      }
      return@Scaffold
    }

    Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
      Column(
        modifier =
          Modifier.fillMaxSize()
            .widthIn(max = 760.dp)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        val displayError = localError ?: state.errorMessage
        if (displayError != null) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = displayError,
              color = MaterialTheme.colorScheme.onErrorContainer,
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.padding(12.dp),
            )
          }
        }

        // Supplier & Bill No
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Supplier & Bill", style = MaterialTheme.typography.titleMedium)
              TextButton(onClick = onCreateSupplier) {
                Text("+ New Supplier")
              }
            }
            val selectedSupplier = state.suppliers.firstOrNull { it.id == state.selectedSupplierId }
            ExposedDropdownMenuBox(
              expanded = supplierMenuExpanded,
              onExpandedChange = { supplierMenuExpanded = it },
            ) {
              OutlinedTextField(
                value = selectedSupplier?.name ?: if (state.suppliers.isEmpty()) "No suppliers yet" else "Select supplier",
                onValueChange = {},
                readOnly = true,
                label = { Text("Supplier *") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = supplierMenuExpanded) },
                modifier =
                  Modifier.fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .testTag("purchase_supplier_dropdown"),
              )
              ExposedDropdownMenu(
                expanded = supplierMenuExpanded,
                onDismissRequest = { supplierMenuExpanded = false },
              ) {
                state.suppliers.forEach { supplier ->
                  DropdownMenuItem(
                    text = { Text(supplier.name) },
                    onClick = {
                      viewModel.selectSupplier(supplier.id)
                      supplierMenuExpanded = false
                    },
                  )
                }
              }
            }
            OutlinedTextField(
              value = state.invoiceNumber,
              onValueChange = viewModel::onInvoiceNumberChanged,
              label = { Text("Supplier Bill / Invoice No. (Optional)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("purchase_invoice_input"),
            )
          }
        }

        // Line Items Builder
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Purchase Items", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
              value = productSearch,
              onValueChange = { productSearch = it },
              label = { Text("Search product to add") },
              leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("purchase_product_search"),
            )
            val matched =
              state.products.filter { it.matchesSearchQuery(productSearch) }.take(if (productSearch.isBlank()) 4 else 8)
            matched.forEach { product ->
              Surface(
                onClick = { viewModel.addProduct(product) },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(product.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                      text = (if (product.isTracked) "Tracked" else "Not Tracked") + " · ${product.unit}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Icon(Icons.Outlined.Add, contentDescription = "Add item", tint = MaterialTheme.colorScheme.primary)
                }
              }
            }

            if (state.lines.isNotEmpty()) {
              HorizontalDivider()
              state.lines.forEachIndexed { idx, line ->
                val calc = totals.lines.getOrNull(idx)
                Surface(
                  shape = RoundedCornerShape(10.dp),
                  color = MaterialTheme.colorScheme.surfaceContainer,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(line.product.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                          text =
                            if (line.product.isTracked) "Will add +${line.quantity} ${line.product.unit} on Confirm"
                            else "Not Tracked · no stock change",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                      IconButton(onClick = { viewModel.removeLine(idx) }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Remove line", modifier = Modifier.size(18.dp))
                      }
                    }

                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                          onClick = {
                            if (line.quantity > 1) viewModel.updateLine(idx) { it.copy(quantity = it.quantity - 1) }
                          }
                        ) { Icon(Icons.Outlined.Remove, contentDescription = "Decrease") }
                        Text(line.quantity.toString(), style = MaterialTheme.typography.titleSmall)
                        IconButton(
                          onClick = { viewModel.updateLine(idx) { it.copy(quantity = it.quantity + 1) } }
                        ) { Icon(Icons.Outlined.Add, contentDescription = "Increase") }
                      }
                      OutlinedTextField(
                        value = line.rateInput,
                        onValueChange = { v -> viewModel.updateLine(idx) { it.copy(rateInput = v) } },
                        label = { Text("Rate (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                      )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      OutlinedTextField(
                        value = line.discountInput,
                        onValueChange = { v -> viewModel.updateLine(idx) { it.copy(discountInput = v) } },
                        label = { Text("Disc (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                      )
                      OutlinedTextField(
                        value = line.taxPercentInput,
                        onValueChange = { v -> viewModel.updateLine(idx) { it.copy(taxPercentInput = v) } },
                        label = { Text("GST %") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(0.8f),
                      )
                    }

                    if (calc != null) {
                      Text(
                        text =
                          "Line total: ${formatInrFromPaise(calc.lineTotalPaise)} (Tax: ${formatInrFromPaise(calc.lineTaxPaise)})",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                      )
                    }
                  }
                }
              }
            }
          }
        }

        // Discounts, Taxes, Extra Charges
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discounts, Tax & Charges", style = MaterialTheme.typography.titleMedium)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedTextField(
                value = state.overallDiscountInput,
                onValueChange = viewModel::onOverallDiscountChanged,
                label = { Text("Bill Discount (₹)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = state.billTaxOverrideInput,
                onValueChange = viewModel::onBillTaxOverrideChanged,
                label = { Text("Tax Override (₹)") },
                placeholder = { Text("Auto") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
              )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedTextField(
                value = state.extraChargesInput,
                onValueChange = viewModel::onExtraChargesChanged,
                label = { Text("Extra Charges (₹)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = state.extraChargesNote,
                onValueChange = viewModel::onExtraChargesNoteChanged,
                label = { Text("Charge Type") },
                placeholder = { Text("Freight / Packing") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }
            OutlinedTextField(
              value = state.notes,
              onValueChange = viewModel::onNotesChanged,
              label = { Text("Notes (Optional)") },
              maxLines = 2,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }

        // Bill Attachments
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Attach Supplier Bill (Optional)", style = MaterialTheme.typography.titleMedium)
            if (state.prelinkedBillId != null) {
              Text(
                text = "1 existing uploaded bill will be linked when you save.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            BillCaptureButtonsRow(
              billStore = billStore,
              onBillCaptured = viewModel::addBillDraft,
              onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            )
            state.newBills.forEachIndexed { idx, draft ->
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(draft.displayName, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(formatFileSize(draft.fileSizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { viewModel.removeBillDraft(idx) }) {
                  Icon(Icons.Outlined.Close, contentDescription = "Remove bill", modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }

        // Live Totals Summary
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TotalRow("Subtotal", formatInrFromPaise(totals.subtotalPaise))
            if (totals.itemDiscountsPaise + totals.overallDiscountPaise > 0L) {
              TotalRow("Discounts", "−${formatInrFromPaise(totals.itemDiscountsPaise + totals.overallDiscountPaise)}")
            }
            TotalRow("Tax / GST", formatInrFromPaise(totals.taxAmountPaise))
            if (totals.extraChargesPaise > 0L) {
              TotalRow("Extra Charges", formatInrFromPaise(totals.extraChargesPaise))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Grand Total", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onPrimaryContainer)
              Text(
                formatInrFromPaise(totals.totalAmountPaise),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("purchase_grand_total"),
              )
            }
            Text(
              text = "Draft saves without changing stock or balance. Confirm adds stock for TRACKED items only.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
            )
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedButton(
            onClick = { submit(confirmImmediately = false) },
            enabled = !state.isSaving,
            modifier = Modifier.weight(1f).height(50.dp).testTag("purchase_save_draft_button"),
          ) {
            Text("Save Draft")
          }
          Button(
            onClick = { submit(confirmImmediately = true) },
            enabled = !state.isSaving,
            modifier = Modifier.weight(1f).height(50.dp).testTag("purchase_confirm_button"),
          ) {
            if (state.isSaving) {
              CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            } else {
              Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Confirm")
            }
          }
        }

        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun TotalRow(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
    Text(value, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onPrimaryContainer)
  }
}
