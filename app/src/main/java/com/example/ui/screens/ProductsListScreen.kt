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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.Product
import com.example.ui.components.StockStatusBadge
import com.example.ui.util.formatInrFromPaise
import com.example.ui.viewmodel.ProductsListUiState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductsListScreen(
  state: ProductsListUiState,
  onSearchQueryChanged: (String) -> Unit,
  onCategorySelected: (String?) -> Unit,
  onShowArchivedChanged: (Boolean) -> Unit,
  onAddProduct: () -> Unit,
  onOpenProduct: (String) -> Unit,
  onOpenCategories: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = stringResource(R.string.module_products),
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              text = "${state.activeCount} active · ${state.archivedCount} archived",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        actions = {
          IconButton(
            onClick = onOpenCategories,
            modifier = Modifier.testTag("products_open_categories_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Category,
              contentDescription = "Manage categories",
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
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = onAddProduct,
        icon = { Icon(imageVector = Icons.Filled.Add, contentDescription = null) },
        text = { Text("Add Product") },
        modifier = Modifier.testTag("products_add_fab"),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchQueryChanged,
            placeholder = { Text("Search name, SKU, barcode, brand, model, alias") },
            leadingIcon = {
              Icon(imageVector = Icons.Outlined.Search, contentDescription = null)
            },
            trailingIcon = {
              if (state.searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { onSearchQueryChanged("") },
                  modifier = Modifier.testTag("products_clear_search"),
                ) {
                  Icon(imageVector = Icons.Outlined.Close, contentDescription = "Clear search")
                }
              }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().testTag("products_search_input"),
          )
        }

        item {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = !state.showArchived,
              onClick = { onShowArchivedChanged(false) },
              label = { Text("Active (${state.activeCount})") },
              modifier = Modifier.testTag("products_filter_active"),
            )
            FilterChip(
              selected = state.showArchived,
              onClick = { onShowArchivedChanged(true) },
              label = { Text("Archived (${state.archivedCount})") },
              modifier = Modifier.testTag("products_filter_archived"),
            )
          }
        }

        if (state.activeCategories.isNotEmpty()) {
          item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              item {
                FilterChip(
                  selected = state.selectedCategoryId == null,
                  onClick = { onCategorySelected(null) },
                  label = { Text("All Categories") },
                  modifier = Modifier.testTag("products_category_chip_all"),
                )
              }
              items(items = state.activeCategories, key = { it.id }) { category ->
                FilterChip(
                  selected = state.selectedCategoryId == category.id,
                  onClick = {
                    onCategorySelected(
                      if (state.selectedCategoryId == category.id) null else category.id
                    )
                  },
                  label = { Text(category.name) },
                  modifier = Modifier.testTag("products_category_chip_${category.id}"),
                )
              }
            }
          }
        }

        if (state.products.isEmpty()) {
          item {
            EmptyProductsCard(
              showArchived = state.showArchived,
              hasQuery = state.searchQuery.isNotBlank() || state.selectedCategoryId != null,
            )
          }
        } else {
          items(items = state.products, key = { it.id }) { product ->
            ProductSummaryCard(
              product = product,
              onClick = { onOpenProduct(product.id) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ProductSummaryCard(
  product: Product,
  onClick: () -> Unit,
) {
  Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().testTag("product_card_${product.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      ProductThumbnail(imagePath = product.imagePath, name = product.name, isArchived = product.isArchived)

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = product.name,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        val metaParts =
          buildList {
            if (product.categoryName.isNotBlank()) add(product.categoryName)
            if (product.brand.isNotBlank()) add(product.brand)
            if (product.model.isNotBlank()) add(product.model)
          }
        if (metaParts.isNotEmpty()) {
          Text(
            text = metaParts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        val idParts =
          buildList {
            if (product.sku.isNotBlank()) add("SKU: ${product.sku}")
            if (product.barcode.isNotBlank()) add(product.barcode)
          }
        if (idParts.isNotEmpty()) {
          Text(
            text = idParts.joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = formatInrFromPaise(product.sellingPricePaise),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.primary,
            )
            if (product.purchasePricePaise > 0L) {
              Text(
                text = "Cost ${formatInrFromPaise(product.purchasePricePaise, includeDecimals = false)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          StockStatusBadge(product = product)
        }
      }
    }
  }
}

@Composable
private fun ProductThumbnail(
  imagePath: String?,
  name: String,
  isArchived: Boolean,
) {
  val existingImageFile = imagePath?.let(::File)?.takeIf(File::exists)
  Box(
    modifier =
      Modifier.size(64.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(
          if (isArchived) MaterialTheme.colorScheme.surfaceContainerHigh
          else MaterialTheme.colorScheme.primaryContainer
        ),
    contentAlignment = Alignment.Center,
  ) {
    if (existingImageFile != null) {
      AsyncImage(
        model = existingImageFile,
        contentDescription = name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Icon(
        imageVector = Icons.Outlined.Memory,
        contentDescription = null,
        tint =
          if (isArchived) MaterialTheme.colorScheme.onSurfaceVariant
          else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(28.dp),
      )
    }
  }
}

@Composable
private fun EmptyProductsCard(showArchived: Boolean, hasQuery: Boolean) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier =
          Modifier.size(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Outlined.Memory,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(28.dp),
        )
      }
      Text(
        text =
          when {
            hasQuery -> "No products match your search"
            showArchived -> "No archived products"
            else -> "No products added yet"
          },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
      Text(
        text =
          when {
            hasQuery -> "Try searching by name, SKU, barcode, brand, model, or aliases, or clear your category filter."
            showArchived -> "Archived items stay safe here with their full purchase price history."
            else -> "Tap Add Product to add electronics parts and equipment. You can create categories directly from the product form."
          },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(2.dp))
    }
  }
}
