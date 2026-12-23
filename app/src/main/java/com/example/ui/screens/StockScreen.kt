package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Product
import com.example.data.model.ProductUnit
import com.example.data.model.StockMovementRecord
import com.example.ui.components.StockStatusBadge
import com.example.ui.util.formatIndianInteger
import com.example.ui.util.formatShortTimestamp
import com.example.ui.viewmodel.StockActionType
import com.example.ui.viewmodel.StockEvent
import com.example.ui.viewmodel.StockFilter
import com.example.ui.viewmodel.StockUiState
import com.example.ui.viewmodel.StockViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockScreen(
  state: StockUiState,
  viewModel: StockViewModel,
  onOpenQuickStockOut: () -> Unit,
  onOpenProductDetail: (String) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(viewModel.events) {
    viewModel.events.collect { event ->
      when (event) {
        is StockEvent.Message -> snackbarHostState.showSnackbar(event.text)
      }
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.module_stock),
            style = MaterialTheme.typography.titleLarge,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("stock_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        actions = {
          IconButton(
            onClick = onOpenQuickStockOut,
            modifier = Modifier.testTag("stock_quick_out_icon"),
          ) {
            Icon(
              imageVector = Icons.Outlined.FlashOn,
              contentDescription = "Quick Stock Out",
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
    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      PrimaryTabRow(
        selectedTabIndex = state.selectedTab,
        containerColor = MaterialTheme.colorScheme.surface,
      ) {
        Tab(
          selected = state.selectedTab == 0,
          onClick = { viewModel.onTabSelected(0) },
          text = { Text("Inventory") },
          modifier = Modifier.testTag("stock_tab_inventory"),
        )
        Tab(
          selected = state.selectedTab == 1,
          onClick = { viewModel.onTabSelected(1) },
          text = { Text("Movements (${state.movements.size})") },
          modifier = Modifier.testTag("stock_tab_movements"),
        )
      }

      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
          modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              StockSummaryChip(
                label = "Out",
                count = state.outOfStockCount,
                bg = MaterialTheme.colorScheme.errorContainer,
                fg = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
              )
              StockSummaryChip(
                label = "Low",
                count = state.lowStockCount,
                bg = MaterialTheme.colorScheme.secondaryContainer,
                fg = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f),
              )
              StockSummaryChip(
                label = "Tracked",
                count = state.trackedCount,
                bg = MaterialTheme.colorScheme.primaryContainer,
                fg = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
              )
              StockSummaryChip(
                label = "Untracked",
                count = state.notTrackedCount,
                bg = MaterialTheme.colorScheme.surfaceContainerHigh,
                fg = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
              )
            }
          }

          item {
            Button(
              onClick = onOpenQuickStockOut,
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("stock_open_quick_out_button"),
              shape = MaterialTheme.shapes.medium,
            ) {
              Icon(imageVector = Icons.Outlined.FlashOn, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Quick Stock Out / No-Bill Sale")
            }
          }

          item {
            OutlinedTextField(
              value = state.searchQuery,
              onValueChange = viewModel::onSearchQueryChanged,
              placeholder = {
                Text(
                  if (state.selectedTab == 0) "Search name, SKU, barcode, brand, model, alias"
                  else "Search product, note, or transaction ID"
                )
              },
              leadingIcon = { Icon(imageVector = Icons.Outlined.Search, contentDescription = null) },
              trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                  IconButton(
                    onClick = { viewModel.onSearchQueryChanged("") },
                    modifier = Modifier.testTag("stock_clear_search"),
                  ) {
                    Icon(imageVector = Icons.Outlined.Close, contentDescription = "Clear search")
                  }
                }
              },
              singleLine = true,
              shape = MaterialTheme.shapes.medium,
              modifier = Modifier.fillMaxWidth().testTag("stock_search_input"),
            )
          }

          if (state.selectedTab == 0) {
            item {
              LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(StockFilter.entries) { filter ->
                  FilterChip(
                    selected = state.selectedFilter == filter,
                    onClick = { viewModel.onFilterSelected(filter) },
                    label = { Text(filter.label) },
                    modifier = Modifier.testTag("stock_filter_${filter.name.lowercase()}"),
                  )
                }
              }
            }

            if (state.products.isEmpty()) {
              item {
                EmptyStockStateCard(
                  title = "No matching products",
                  body =
                    "Add products first or change your filter. Only Tracked products appear in Low Stock or Out of Stock alerts.",
                )
              }
            } else {
              items(items = state.products, key = { it.id }) { product ->
                StockProductCard(
                  product = product,
                  onOpenDetail = { onOpenProductDetail(product.id) },
                  onAdjust = { viewModel.openAdjustDialog(product, StockActionType.ADD) },
                  onCount = { viewModel.openAdjustDialog(product, StockActionType.PHYSICAL_COUNT) },
                  onReorder = { viewModel.openReorderDialog(product) },
                  onStartTracking = { viewModel.openStartTrackingDialog(product) },
                )
              }
            }
          } else {
            if (state.movements.isEmpty()) {
              item {
                EmptyStockStateCard(
                  title = "No stock movements recorded",
                  body =
                    "Opening stock, manual additions, deductions, physical counts, Quick Stock Out deductions, and undo reversals appear here.",
                )
              }
            } else {
              items(items = state.movements, key = { it.id }) { movement ->
                MovementAuditCard(movement = movement)
              }
            }
          }

          item { Spacer(modifier = Modifier.height(12.dp)) }
        }
      }
    }
  }

  // Stock Adjustment / Physical Count Dialog
  state.adjustDialog.product?.let { product ->
    val d = state.adjustDialog
    val currentStock = product.calculatedStock ?: 0
    val parsed = d.quantityText.toIntOrNull()
    val preview =
      when {
        parsed == null -> null
        d.actionType == StockActionType.ADD -> "$currentStock -> ${currentStock + parsed} (+$parsed)"
        d.actionType == StockActionType.DEDUCT -> "$currentStock -> ${currentStock - parsed} (-$parsed)"
        else -> {
          val delta = parsed - currentStock
          val sign = if (delta >= 0) "+" else ""
          "$currentStock -> $parsed ($sign$delta adjustment)"
        }
      }

    AlertDialog(
      onDismissRequest = { if (!d.isSaving) viewModel.dismissAdjustDialog() },
      title = { Text(product.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Current calculated stock: ${formatIndianInteger(currentStock)} ${ProductUnit.displayLabel(product.unit)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            StockActionType.entries.forEachIndexed { index, action ->
              SegmentedButton(
                selected = d.actionType == action,
                onClick = { viewModel.onAdjustActionChanged(action) },
                shape = SegmentedButtonDefaults.itemShape(index, StockActionType.entries.size),
                modifier = Modifier.testTag("stock_dialog_action_${action.name.lowercase()}"),
              ) {
                Text(action.label, maxLines = 1)
              }
            }
          }
          OutlinedTextField(
            value = d.quantityText,
            onValueChange = viewModel::onAdjustQuantityChanged,
            label = {
              Text(
                if (d.actionType == StockActionType.PHYSICAL_COUNT) "Counted Quantity *"
                else "Quantity *"
              )
            },
            isError = d.error != null,
            supportingText = {
              val text = d.error ?: preview
              if (text != null) Text(text)
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("stock_dialog_quantity_input"),
          )
          OutlinedTextField(
            value = d.note,
            onValueChange = viewModel::onAdjustNoteChanged,
            label = { Text("Reason / Note (Optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("stock_dialog_note_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = viewModel::submitAdjustment,
          enabled = !d.isSaving,
          modifier = Modifier.testTag("stock_dialog_confirm_button"),
        ) {
          Text("Record")
        }
      },
      dismissButton = {
        TextButton(onClick = viewModel::dismissAdjustDialog, enabled = !d.isSaving) {
          Text("Cancel")
        }
      },
    )
  }

  // Reorder Level Dialog
  state.reorderDialog.product?.let { product ->
    val d = state.reorderDialog
    AlertDialog(
      onDismissRequest = { if (!d.isSaving) viewModel.dismissReorderDialog() },
      title = { Text("Reorder Level") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Alert when ${product.name} drops to or below this quantity.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = d.thresholdText,
            onValueChange = viewModel::onReorderThresholdChanged,
            label = { Text("Minimum Stock Alert Level") },
            isError = d.error != null,
            supportingText = d.error?.let { e -> { Text(e) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("reorder_dialog_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = viewModel::submitReorderLevel,
          enabled = !d.isSaving,
          modifier = Modifier.testTag("reorder_dialog_confirm_button"),
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = viewModel::dismissReorderDialog, enabled = !d.isSaving) {
          Text("Cancel")
        }
      },
    )
  }

  // Switch NOT_TRACKED -> TRACKED Dialog
  state.startTrackingDialog.product?.let { product ->
    val d = state.startTrackingDialog
    AlertDialog(
      onDismissRequest = { if (!d.isSaving) viewModel.dismissStartTrackingDialog() },
      title = { Text("Start Tracking Stock") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Enter the actual counted quantity on hand for ${product.name} so stock is never assumed to be zero.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = d.initialStockText,
            onValueChange = viewModel::onStartTrackingInitialChanged,
            label = { Text("Current Counted Stock *") },
            isError = d.error != null,
            supportingText = d.error?.let { e -> { Text(e) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("start_tracking_qty_input"),
          )
          OutlinedTextField(
            value = d.reorderLevelText,
            onValueChange = viewModel::onStartTrackingReorderChanged,
            label = { Text("Low Stock Reorder Level") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().testTag("start_tracking_reorder_input"),
          )
          OutlinedTextField(
            value = d.note,
            onValueChange = viewModel::onStartTrackingNoteChanged,
            label = { Text("Note (Optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = viewModel::submitStartTracking,
          enabled = !d.isSaving,
          modifier = Modifier.testTag("start_tracking_confirm_button"),
        ) {
          Text("Enable Tracking")
        }
      },
      dismissButton = {
        TextButton(onClick = viewModel::dismissStartTrackingDialog, enabled = !d.isSaving) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
private fun StockSummaryChip(
  label: String,
  count: Int,
  bg: Color,
  fg: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = MaterialTheme.shapes.medium,
    color = bg,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = formatIndianInteger(count),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = fg,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun StockProductCard(
  product: Product,
  onOpenDetail: () -> Unit,
  onAdjust: () -> Unit,
  onCount: () -> Unit,
  onReorder: () -> Unit,
  onStartTracking: () -> Unit,
) {
  Card(
    onClick = onOpenDetail,
    modifier = Modifier.fillMaxWidth().testTag("stock_product_card_${product.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = product.name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val meta =
            listOf(product.categoryName, product.sku).filter { it.isNotBlank() }.joinToString(" · ")
          if (meta.isNotBlank()) {
            Text(
              text = meta,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Spacer(modifier = Modifier.width(8.dp))
        StockStatusBadge(product = product)
      }

      if (product.isTracked) {
        Text(
          text = "Reorder alert at ≤ ${formatIndianInteger(product.reorderLevel)} ${ProductUnit.displayLabel(product.unit)}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onAdjust,
            modifier = Modifier.weight(1f).height(48.dp).testTag("stock_adjust_${product.id}"),
            contentPadding = PaddingValues(horizontal = 8.dp),
          ) {
            Text("Add / Deduct", maxLines = 1)
          }
          OutlinedButton(
            onClick = onCount,
            modifier = Modifier.weight(1f).height(48.dp).testTag("stock_count_${product.id}"),
            contentPadding = PaddingValues(horizontal = 8.dp),
          ) {
            Text("Count", maxLines = 1)
          }
          IconButton(
            onClick = onReorder,
            modifier = Modifier.testTag("stock_reorder_${product.id}"),
          ) {
            Icon(imageVector = Icons.Outlined.Tune, contentDescription = "Set reorder level")
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Quantity unknown · Not maintained",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          TextButton(
            onClick = onStartTracking,
            modifier = Modifier.testTag("stock_enable_tracking_${product.id}"),
          ) {
            Text("Track Stock")
          }
        }
      }
    }
  }
}

@Composable
private fun MovementAuditCard(movement: StockMovementRecord) {
  val sign = if (movement.quantityDelta >= 0) "+" else ""
  val isPositive = movement.quantityDelta >= 0
  Card(
    modifier = Modifier.fillMaxWidth().testTag("movement_card_${movement.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier.size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
              if (isPositive) MaterialTheme.colorScheme.tertiaryContainer
              else MaterialTheme.colorScheme.secondaryContainer
            ),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "$sign${movement.quantityDelta}",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          color =
            if (isPositive) MaterialTheme.colorScheme.tertiary
            else MaterialTheme.colorScheme.secondary,
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = movement.productName,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text =
            buildString {
              append(movement.type.label)
              if (movement.previousQuantity != null && movement.countedQuantity != null) {
                append(" · ${movement.previousQuantity} -> ${movement.countedQuantity}")
              }
            },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
        if (!movement.referenceId.isNullOrBlank()) {
          Text(
            text = "Ref: ${movement.referenceId}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (movement.note.isNotBlank()) {
          Text(
            text = movement.note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Text(
          text = formatShortTimestamp(movement.recordedAt),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun EmptyStockStateCard(title: String, body: String) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.Inventory2,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(32.dp),
      )
      Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
      Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
