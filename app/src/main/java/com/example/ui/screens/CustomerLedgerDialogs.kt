package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.CustomerAttachmentDraft
import com.example.data.model.LedgerEntry
import com.example.data.model.LedgerEntryType
import com.example.data.model.PaymentMethod
import com.example.data.model.Product
import com.example.data.model.UdhaarSaleItemDraft
import com.example.ui.components.AttachmentDraftChip
import com.example.ui.components.ledgerPalette
import com.example.ui.util.formatInrFromPaise
import com.example.ui.util.formatPaiseForInput
import com.example.ui.util.parseRupeesToPaise
import com.example.ui.viewmodel.CustomerLedgerViewModel
import kotlinx.coroutines.launch

private data class CreditCartLine(
  val product: Product,
  val quantity: Int,
  val unitPriceInput: String,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebitEntryDialog(
  availableProducts: List<Product>,
  viewModel: CustomerLedgerViewModel,
  isBusy: Boolean,
  onDismiss: () -> Unit,
) {
  val palette = ledgerPalette()
  val scope = rememberCoroutineScope()
  var isProductSale by remember { mutableStateOf(availableProducts.isNotEmpty()) }
  var amountInput by remember { mutableStateOf("") }
  var referenceInput by remember { mutableStateOf("") }
  var noteInput by remember { mutableStateOf("") }
  var productSearch by remember { mutableStateOf("") }
  var alsoDeductStock by remember { mutableStateOf(false) }
  var errorText by remember { mutableStateOf<String?>(null) }

  val cartLines = remember { mutableStateListOf<CreditCartLine>() }
  val attachments = remember { mutableStateListOf<CustomerAttachmentDraft>() }

  val photoPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        scope.launch {
          viewModel.importAttachment(uri, forcePdfHint = false)?.let { attachments.add(it) }
        }
      }
    }
  val pdfPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        scope.launch {
          viewModel.importAttachment(uri, forcePdfHint = true)?.let { attachments.add(it) }
        }
      }
    }

  val totalProductPaise =
    cartLines.sumOf { line ->
      val unit = parseRupeesToPaise(line.unitPriceInput) ?: 0L
      line.quantity.toLong() * unit
    }
  val hasTrackedInCart = cartLines.any { it.product.isTracked }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(max = 720.dp),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surface,
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Add Debit Entry (RED)",
              style = MaterialTheme.typography.titleLarge,
              color = palette.debit,
            )
            Text(
              text = "Goods given or money owed by customer",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Outlined.Close, contentDescription = "Close")
          }
        }

        Column(
          modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
              selected = isProductSale,
              onClick = {
                isProductSale = true
                errorText = null
              },
              shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
              modifier = Modifier.testTag("debit_mode_product"),
            ) {
              Text("Credit Sale")
            }
            SegmentedButton(
              selected = !isProductSale,
              onClick = {
                isProductSale = false
                errorText = null
              },
              shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
              modifier = Modifier.testTag("debit_mode_manual"),
            ) {
              Text("Manual Debit")
            }
          }

          if (errorText != null) {
            Surface(
              shape = MaterialTheme.shapes.small,
              color = palette.debitContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = errorText!!,
                color = palette.onDebitContainer,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(10.dp),
              )
            }
          }

          if (isProductSale) {
            OutlinedTextField(
              value = productSearch,
              onValueChange = { productSearch = it },
              label = { Text("Search product to add") },
              leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("credit_sale_product_search"),
            )

            val matched =
              availableProducts
                .filter { it.matchesSearchQuery(productSearch) }
                .take(if (productSearch.isBlank()) 4 else 8)
            if (matched.isEmpty()) {
              Text(
                text = "No matching products. Switch to Manual Debit or add products first.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                matched.forEach { product ->
                  val defaultPrice =
                    product.sellingPricePaise.takeIf { it > 0L }
                      ?: product.wholesalePricePaise.takeIf { it > 0L }
                      ?: 0L
                  Surface(
                    onClick = {
                      val existingIdx = cartLines.indexOfFirst { it.product.id == product.id }
                      if (existingIdx >= 0) {
                        val old = cartLines[existingIdx]
                        cartLines[existingIdx] = old.copy(quantity = old.quantity + 1)
                      } else {
                        cartLines.add(
                          CreditCartLine(
                            product = product,
                            quantity = 1,
                            unitPriceInput = formatPaiseForInput(defaultPrice),
                          )
                        )
                      }
                      errorText = null
                    },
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
                        Text(
                          text = product.name,
                          style = MaterialTheme.typography.bodyMedium,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                          text =
                            if (defaultPrice > 0L)
                              "${formatInrFromPaise(defaultPrice)} / ${product.unit}"
                            else "Unit: ${product.unit} · Enter price",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                      Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Add product",
                        tint = MaterialTheme.colorScheme.primary,
                      )
                    }
                  }
                }
              }
            }

            if (cartLines.isNotEmpty()) {
              HorizontalDivider()
              Text(
                text = "Selected Items (${cartLines.size})",
                style = MaterialTheme.typography.titleSmall,
              )
              cartLines.forEachIndexed { idx, line ->
                Surface(
                  shape = RoundedCornerShape(10.dp),
                  color = MaterialTheme.colorScheme.surfaceContainer,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Text(
                        text = line.product.name,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      IconButton(onClick = { cartLines.removeAt(idx) }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Remove item", modifier = Modifier.size(18.dp))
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
                            if (line.quantity > 1) {
                              cartLines[idx] = line.copy(quantity = line.quantity - 1)
                            }
                          }
                        ) {
                          Icon(Icons.Outlined.Remove, contentDescription = "Decrease quantity")
                        }
                        Text(
                          text = line.quantity.toString(),
                          style = MaterialTheme.typography.titleSmall,
                          modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        IconButton(
                          onClick = { cartLines[idx] = line.copy(quantity = line.quantity + 1) }
                        ) {
                          Icon(Icons.Outlined.Add, contentDescription = "Increase quantity")
                        }
                      }
                      OutlinedTextField(
                        value = line.unitPriceInput,
                        onValueChange = { newVal ->
                          cartLines[idx] = line.copy(unitPriceInput = newVal)
                        },
                        label = { Text("Rate (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                      )
                    }
                  }
                }
              }

              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .background(palette.debitContainer, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Total Debit Amount",
                  style = MaterialTheme.typography.titleSmall,
                  color = palette.onDebitContainer,
                )
                Text(
                  text = formatInrFromPaise(totalProductPaise),
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                  color = palette.debit,
                )
              }

              if (hasTrackedInCart) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Checkbox(
                    checked = alsoDeductStock,
                    onCheckedChange = { alsoDeductStock = it },
                    modifier = Modifier.testTag("credit_sale_deduct_stock_checkbox"),
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Also record stock deduction (separate)",
                      style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    )
                    Text(
                      text =
                        "Stock movements stay separate from customer ledger. Unchecked by default.",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
            }
          } else {
            OutlinedTextField(
              value = amountInput,
              onValueChange = {
                amountInput = it
                errorText = null
              },
              label = { Text("Debit Amount (₹) *") },
              placeholder = { Text("0.00") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              modifier = Modifier.fillMaxWidth().testTag("manual_debit_amount_input"),
            )
          }

          OutlinedTextField(
            value = referenceInput,
            onValueChange = { referenceInput = it },
            label = { Text("Bill / Slip Ref (Optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = noteInput,
            onValueChange = { noteInput = it },
            label = { Text("Notes / Details (Optional)") },
            maxLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth().testTag("debit_note_input"),
          )

          AttachmentPickerRow(
            attachments = attachments,
            onPickPhoto = {
              photoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            },
            onPickPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
            onRemove = { attachments.removeAt(it) },
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
            Text("Cancel")
          }
          Button(
            onClick = {
              if (isProductSale) {
                val parsedItems = mutableListOf<UdhaarSaleItemDraft>()
                for (line in cartLines) {
                  val pricePaise = parseRupeesToPaise(line.unitPriceInput)
                  if (pricePaise == null || pricePaise <= 0L) {
                    errorText = "Enter a valid rate above ₹0 for ${line.product.name}"
                    return@Button
                  }
                  parsedItems +=
                    UdhaarSaleItemDraft(
                      productId = line.product.id,
                      quantity = line.quantity,
                      unitPricePaise = pricePaise,
                    )
                }
                viewModel.recordProductCreditSale(
                  items = parsedItems,
                  referenceNumber = referenceInput,
                  note = noteInput,
                  alsoDeductTrackedStock = alsoDeductStock,
                  attachments = attachments.toList(),
                ) { err ->
                  if (err != null) errorText = err else onDismiss()
                }
              } else {
                val parsed = parseRupeesToPaise(amountInput)
                if (parsed == null || parsed <= 0L) {
                  errorText = "Enter a valid amount greater than ₹0"
                  return@Button
                }
                viewModel.recordManualDebit(
                  amountPaise = parsed,
                  referenceNumber = referenceInput,
                  note = noteInput,
                  attachments = attachments.toList(),
                ) { err ->
                  if (err != null) errorText = err else onDismiss()
                }
              }
            },
            enabled = !isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = palette.debit),
            modifier = Modifier.weight(1f).testTag("debit_save_button"),
          ) {
            Text("Save Debit")
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaymentEntryDialog(
  currentOutstandingPaise: Long,
  viewModel: CustomerLedgerViewModel,
  isBusy: Boolean,
  onDismiss: () -> Unit,
) {
  val palette = ledgerPalette()
  val scope = rememberCoroutineScope()
  var amountInput by remember { mutableStateOf("") }
  var selectedMethod by remember { mutableStateOf(PaymentMethod.CASH) }
  var referenceInput by remember { mutableStateOf("") }
  var noteInput by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }
  val attachments = remember { mutableStateListOf<CustomerAttachmentDraft>() }

  val photoPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        scope.launch {
          viewModel.importAttachment(uri, forcePdfHint = false)?.let { attachments.add(it) }
        }
      }
    }
  val pdfPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        scope.launch {
          viewModel.importAttachment(uri, forcePdfHint = true)?.let { attachments.add(it) }
        }
      }
    }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(max = 680.dp),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surface,
    ) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Receive Payment (GREEN)",
              style = MaterialTheme.typography.titleLarge,
              color = palette.credit,
            )
            Text(
              text = "Current due: ${formatInrFromPaise(currentOutstandingPaise.coerceAtLeast(0L))}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Outlined.Close, contentDescription = "Close")
          }
        }

        Column(
          modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (errorText != null) {
            Surface(
              shape = MaterialTheme.shapes.small,
              color = MaterialTheme.colorScheme.errorContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = errorText!!,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(10.dp),
              )
            }
          }

          OutlinedTextField(
            value = amountInput,
            onValueChange = {
              amountInput = it
              errorText = null
            },
            label = { Text("Payment Amount (₹) *") },
            placeholder = { Text("0.00") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth().testTag("payment_amount_input"),
          )

          if (currentOutstandingPaise > 0L) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              AssistChip(
                onClick = { amountInput = formatPaiseForInput(currentOutstandingPaise) },
                label = { Text("Full Due") },
              )
              AssistChip(
                onClick = { amountInput = formatPaiseForInput(currentOutstandingPaise / 2L) },
                label = { Text("50% Partial") },
              )
            }
          }

          Text(text = "Payment Method", style = MaterialTheme.typography.titleSmall)
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            PaymentMethod.entries.forEach { method ->
              FilterChip(
                selected = selectedMethod == method,
                onClick = { selectedMethod = method },
                label = { Text(method.label) },
                modifier = Modifier.testTag("payment_method_${method.name.lowercase()}"),
              )
            }
          }

          OutlinedTextField(
            value = referenceInput,
            onValueChange = { referenceInput = it },
            label = { Text("UTR / Receipt / Cheque Ref (Optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )

          OutlinedTextField(
            value = noteInput,
            onValueChange = { noteInput = it },
            label = { Text("Notes (Optional)") },
            maxLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
          )

          AttachmentPickerRow(
            attachments = attachments,
            onPickPhoto = {
              photoPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            },
            onPickPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
            onRemove = { attachments.removeAt(it) },
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
            Text("Cancel")
          }
          Button(
            onClick = {
              val parsed = parseRupeesToPaise(amountInput)
              if (parsed == null || parsed <= 0L) {
                errorText = "Enter a valid amount greater than ₹0"
                return@Button
              }
              viewModel.recordPayment(
                amountPaise = parsed,
                paymentMethod = selectedMethod,
                referenceNumber = referenceInput,
                note = noteInput,
                attachments = attachments.toList(),
              ) { err ->
                if (err != null) errorText = err else onDismiss()
              }
            },
            enabled = !isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = palette.credit),
            modifier = Modifier.weight(1f).testTag("payment_save_button"),
          ) {
            Text("Save Payment")
          }
        }
      }
    }
  }
}

@Composable
fun ReverseEntryDialog(
  entry: LedgerEntry,
  isBusy: Boolean,
  onConfirm: (reason: String, onError: (String?) -> Unit) -> Unit,
  onDismiss: () -> Unit,
) {
  var reason by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Reverse Transaction") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text =
            "This keeps the original ${entry.entryKind.label} (${formatInrFromPaise(entry.amountPaise)} ${entry.entryType.label}) intact and appends an opposite reversal entry. Financial reversals do not alter stock movements.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = reason,
          onValueChange = {
            reason = it
            errorText = null
          },
          label = { Text("Reason for reversal *") },
          isError = errorText != null,
          supportingText = errorText?.let { { Text(it) } },
          maxLines = 3,
          modifier = Modifier.fillMaxWidth().testTag("reverse_reason_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(reason) { err ->
            if (err != null) errorText = err else onDismiss()
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("reverse_confirm_button"),
      ) {
        Text("Append Reversal")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun AdjustmentEntryDialog(
  referenceEntry: LedgerEntry?,
  isBusy: Boolean,
  onConfirm: (
    type: LedgerEntryType,
    amountPaise: Long,
    reason: String,
    note: String,
    onError: (String?) -> Unit,
  ) -> Unit,
  onDismiss: () -> Unit,
) {
  val palette = ledgerPalette()
  var entryType by remember {
    mutableStateOf(referenceEntry?.entryType ?: LedgerEntryType.DEBIT)
  }
  var amountInput by remember { mutableStateOf("") }
  var reason by remember { mutableStateOf("") }
  var note by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Ledger Adjustment") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text =
            "Record an explicit adjustment entry without overwriting prior transactions. Adjustments affect only the financial ledger.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          SegmentedButton(
            selected = entryType == LedgerEntryType.DEBIT,
            onClick = { entryType = LedgerEntryType.DEBIT },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
          ) {
            Text("Debit (+Due)")
          }
          SegmentedButton(
            selected = entryType == LedgerEntryType.CREDIT,
            onClick = { entryType = LedgerEntryType.CREDIT },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
          ) {
            Text("Credit (-Due)")
          }
        }
        OutlinedTextField(
          value = amountInput,
          onValueChange = {
            amountInput = it
            errorText = null
          },
          label = { Text("Adjustment Amount (₹) *") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          modifier = Modifier.fillMaxWidth().testTag("adjustment_amount_input"),
        )
        OutlinedTextField(
          value = reason,
          onValueChange = {
            reason = it
            errorText = null
          },
          label = { Text("Reason *") },
          maxLines = 2,
          modifier = Modifier.fillMaxWidth().testTag("adjustment_reason_input"),
        )
        OutlinedTextField(
          value = note,
          onValueChange = { note = it },
          label = { Text("Note (Optional)") },
          maxLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
        if (errorText != null) {
          Text(
            text = errorText!!,
            color = palette.debit,
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val parsed = parseRupeesToPaise(amountInput)
          if (parsed == null || parsed <= 0L) {
            errorText = "Enter a valid amount greater than ₹0"
            return@Button
          }
          onConfirm(entryType, parsed, reason, note) { err ->
            if (err != null) errorText = err else onDismiss()
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("adjustment_confirm_button"),
      ) {
        Text("Save Adjustment")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttachmentPickerRow(
  attachments: List<CustomerAttachmentDraft>,
  onPickPhoto: () -> Unit,
  onPickPdf: () -> Unit,
  onRemove: (Int) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = "Handwritten Bill / Receipt (Optional)",
      style = MaterialTheme.typography.labelLarge,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedButton(onClick = onPickPhoto, modifier = Modifier.weight(1f)) {
        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Photo")
      }
      OutlinedButton(onClick = onPickPdf, modifier = Modifier.weight(1f)) {
        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("PDF")
      }
    }
    if (attachments.isNotEmpty()) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        attachments.forEachIndexed { idx, draft ->
          AttachmentDraftChip(draft = draft, onRemove = { onRemove(idx) })
        }
      }
    }
  }
}
