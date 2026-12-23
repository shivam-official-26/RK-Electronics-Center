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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.Product
import com.example.data.model.ProductUnit
import com.example.data.model.PurchasePriceRecord
import com.example.data.model.StockMovementRecord
import com.example.ui.components.ConfirmArchiveDialog
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.StockStatusBadge
import com.example.ui.util.formatIndianInteger
import com.example.ui.util.formatInrFromPaise
import com.example.ui.util.formatShortTimestamp
import com.example.ui.viewmodel.ProductDetailEvent
import com.example.ui.viewmodel.ProductDetailUiState
import java.io.File
import kotlinx.coroutines.flow.SharedFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductDetailScreen(
  uiState: ProductDetailUiState,
  events: SharedFlow<ProductDetailEvent>,
  onEdit: (String) -> Unit,
  onOpenStock: () -> Unit,
  onRequestArchiveToggle: () -> Unit,
  onConfirmArchiveToggle: () -> Unit,
  onDismissArchiveDialog: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(events) {
    events.collect { event ->
      when (event) {
        is ProductDetailEvent.Message -> snackbarHostState.showSnackbar(event.text)
      }
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = { Text("Product Details", style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("product_detail_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        actions = {
          if (uiState is ProductDetailUiState.Ready) {
            IconButton(
              onClick = { onEdit(uiState.product.id) },
              modifier = Modifier.testTag("product_detail_edit_icon"),
            ) {
              Icon(imageVector = Icons.Outlined.Edit, contentDescription = "Edit product")
            }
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
    when (uiState) {
      ProductDetailUiState.Loading -> {
        Box(
          modifier = Modifier.fillMaxSize().padding(innerPadding),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator()
        }
      }
      ProductDetailUiState.NotFound -> {
        Box(
          modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "Product not found.",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      is ProductDetailUiState.Ready -> {
        ProductDetailBody(
          product = uiState.product,
          priceHistory = uiState.priceHistory,
          stockMovements = uiState.stockMovements,
          onEdit = { onEdit(uiState.product.id) },
          onOpenStock = onOpenStock,
          onRequestArchiveToggle = onRequestArchiveToggle,
          modifier = Modifier.padding(innerPadding),
        )

        if (uiState.showArchiveDialog) {
          val isArchiving = !uiState.product.isArchived
          ConfirmArchiveDialog(
            title = if (isArchiving) "Archive Product?" else "Restore Product?",
            message =
              if (isArchiving) {
                "Archive \"${uiState.product.name}\"? Its purchase price history and stock records will be preserved."
              } else {
                "Restore \"${uiState.product.name}\" to the active product catalog?"
              },
            confirmLabel = if (isArchiving) "Archive" else "Restore",
            onConfirm = onConfirmArchiveToggle,
            onDismiss = onDismissArchiveDialog,
          )
        }
      }
    }
  }
}

@Composable
private fun ProductDetailBody(
  product: Product,
  priceHistory: List<PurchasePriceRecord>,
  stockMovements: List<StockMovementRecord>,
  onEdit: () -> Unit,
  onOpenStock: () -> Unit,
  onRequestArchiveToggle: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            val existingImageFile = product.imagePath?.let(::File)?.takeIf(File::exists)
            if (existingImageFile != null) {
              AsyncImage(
                model = existingImageFile,
                contentDescription = product.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(210.dp),
              )
            } else {
              Box(
                modifier =
                  Modifier.fillMaxWidth()
                    .height(120.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Outlined.Memory,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(44.dp),
                )
              }
            }

            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(
                  text = if (product.isArchived) "Archived" else "Active",
                  containerColor =
                    if (product.isArchived) MaterialTheme.colorScheme.surfaceContainerHigh
                    else MaterialTheme.colorScheme.tertiaryContainer,
                  contentColor =
                    if (product.isArchived) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.tertiary,
                )
                if (product.categoryName.isNotBlank()) {
                  StatusPill(
                    text = product.categoryName,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                  )
                }
              }

              Text(
                text = product.name,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )

              val brandModel = listOf(product.brand, product.model).filter { it.isNotBlank() }
              if (brandModel.isNotEmpty()) {
                Text(
                  text = brandModel.joinToString(" · "),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = if (product.isTracked) "Calculated Stock" else "Stock Mode",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StockStatusBadge(product = product)
              }
              if (product.isTracked) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "Reorder Level",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text =
                      "${formatIndianInteger(product.reorderLevel)} ${ProductUnit.displayLabel(product.unit)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }
              } else {
                Text(
                  text = "Quantity is unknown or not maintained for this product.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }

      item {
        DetailSectionCard(title = "Pricing (INR)") {
          DetailRow("Retail Price", formatInrFromPaise(product.sellingPricePaise), bold = true)
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          DetailRow("Wholesale Price", formatInrFromPaise(product.wholesalePricePaise))
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          DetailRow("Current Purchase Price", formatInrFromPaise(product.purchasePricePaise))
          if (product.mrpPaise != null && product.mrpPaise > 0L) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DetailRow("MRP", formatInrFromPaise(product.mrpPaise))
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          DetailRow("Unit", ProductUnit.displayLabel(product.unit))
        }
      }

      item {
        DetailSectionCard(title = "Purchase Price History") {
          if (priceHistory.isEmpty()) {
            Text(
              text = "No purchase price history recorded yet.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            priceHistory.forEachIndexed { index, record ->
              if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              }
              Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Box(
                  modifier =
                    Modifier.size(32.dp)
                      .clip(RoundedCornerShape(8.dp))
                      .background(
                        if (index == 0) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer
                      ),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint =
                      if (index == 0) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                  )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text(
                      text = formatInrFromPaise(record.pricePaise),
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (index == 0) {
                      Text(
                        text = "Latest",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                      )
                    }
                  }
                  Text(
                    text = formatShortTimestamp(record.recordedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  val extra =
                    listOf(record.supplierName, record.note).filter { it.isNotBlank() }.joinToString(" · ")
                  if (extra.isNotBlank()) {
                    Text(
                      text = extra,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
            }
          }
        }
      }

      item {
        DetailSectionCard(title = "Identifiers & Specifications") {
          DetailRow("SKU", product.sku.ifBlank { "—" })
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          DetailRow("Barcode", product.barcode.ifBlank { "—" })
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          DetailRow("Manufacturer Part No.", product.manufacturerPartNumber.ifBlank { "—" })
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          DetailRow("Supplier", product.supplierName.ifBlank { "—" })
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          DetailRow("Aliases", product.aliases.ifBlank { "—" })
          if (product.description.isNotBlank()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = "Description",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = product.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
          if (product.notes.isNotBlank()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = "Notes",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = product.notes,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }
      }

      item {
        DetailSectionCard(title = "Stock Movements") {
          if (!product.isTracked && stockMovements.isEmpty()) {
            Text(
              text = "Stock tracking is turned off. No stock movements are recorded for this product.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else if (stockMovements.isEmpty()) {
            Text(
              text = "No stock movements recorded yet.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            stockMovements.take(6).forEachIndexed { index, movement ->
              if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
              }
              val sign = if (movement.quantityDelta >= 0) "+" else ""
              Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = movement.type.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text =
                      listOf(formatShortTimestamp(movement.recordedAt), movement.note)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = "$sign${movement.quantityDelta}",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  color =
                    if (movement.quantityDelta >= 0) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.secondary,
                )
              }
            }
          }
          OutlinedButton(
            onClick = onOpenStock,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("product_detail_open_stock"),
            shape = MaterialTheme.shapes.medium,
          ) {
            Text(if (product.isTracked) "Manage Stock & Physical Count" else "Open Stock Module")
          }
        }
      }

      item {
        DetailSectionCard(title = "Sync & Record Info") {
          DetailRow("Tracking Mode", product.stockTrackingMode.label)
          if (product.isTracked) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DetailRow(
              "Opening Stock",
              "${formatIndianInteger(product.openingStock)} ${ProductUnit.displayLabel(product.unit)}",
            )
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          DetailRow("Created", formatShortTimestamp(product.createdAt))
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          DetailRow("Last Updated", formatShortTimestamp(product.updatedAt))
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          DetailRow("Sync Status", product.syncState.ifBlank { "PENDING_UPLOAD" })
        }
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Button(
            onClick = onEdit,
            modifier = Modifier.weight(1f).height(48.dp).testTag("product_detail_edit_button"),
            shape = MaterialTheme.shapes.medium,
          ) {
            Icon(imageVector = Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Edit Product")
          }
          OutlinedButton(
            onClick = onRequestArchiveToggle,
            modifier = Modifier.weight(1f).height(48.dp).testTag("product_detail_archive_button"),
            shape = MaterialTheme.shapes.medium,
          ) {
            Icon(
              imageVector =
                if (product.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (product.isArchived) "Restore" else "Archive")
          }
        }
      }

      item { Spacer(modifier = Modifier.height(12.dp)) }
    }
  }
}

@Composable
private fun DetailSectionCard(
  title: String,
  content: @Composable () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SectionHeader(title = title)
      content()
    }
  }
}

@Composable
private fun DetailRow(label: String, value: String, bold: Boolean = false) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.weight(1f),
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = value,
      style =
        MaterialTheme.typography.bodyMedium.copy(
          fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
        ),
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}
