package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.CatalogField
import com.example.data.model.ProductUnit
import com.example.data.model.StockTrackingMode
import com.example.ui.components.CategoryEditorDialog
import com.example.ui.components.SectionHeader
import com.example.ui.viewmodel.ProductFormEvent
import com.example.ui.viewmodel.ProductFormState
import com.example.ui.viewmodel.ProductFormViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProductFormScreen(
  state: ProductFormState,
  viewModel: ProductFormViewModel,
  onSaved: (productId: String, isEdit: Boolean) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }
  var categoryMenuExpanded by remember { mutableStateOf(false) }

  val photoPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
      if (uri != null) {
        viewModel.onImagePicked(uri)
      }
    }

  LaunchedEffect(viewModel.events) {
    viewModel.events.collect { event ->
      when (event) {
        is ProductFormEvent.Saved -> onSaved(event.productId, event.isEdit)
        is ProductFormEvent.Message -> snackbarHostState.showSnackbar(event.text)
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
            text = if (state.isEditMode) "Edit Product" else "Add Product",
            style = MaterialTheme.typography.titleLarge,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("product_form_back_button"),
          ) {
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
      Box(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentAlignment = Alignment.Center,
      ) {
        CircularProgressIndicator()
      }
    } else {
      Box(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentAlignment = Alignment.TopCenter,
      ) {
        LazyColumn(
          modifier = Modifier.fillMaxSize().widthIn(max = 760.dp).imePadding(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          // Image Picker Section
          item {
            FormSectionCard(title = "Product Image") {
              val existingImageFile = state.imagePath?.let(::File)?.takeIf(File::exists)
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
              ) {
                Box(
                  modifier =
                    Modifier.size(84.dp)
                      .clip(RoundedCornerShape(14.dp))
                      .background(MaterialTheme.colorScheme.surfaceContainer),
                  contentAlignment = Alignment.Center,
                ) {
                  when {
                    state.isCopyingImage -> CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    existingImageFile != null -> {
                      AsyncImage(
                        model = existingImageFile,
                        contentDescription = "Selected product image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                      )
                    }
                    else -> {
                      Icon(
                        imageVector = Icons.Outlined.AddPhotoAlternate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(30.dp),
                      )
                    }
                  }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  OutlinedButton(
                    onClick = {
                      photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                      )
                    },
                    enabled = !state.isCopyingImage,
                    modifier = Modifier.testTag("product_pick_image_button"),
                  ) {
                    Text(if (existingImageFile != null) "Change Image" else "Choose Image")
                  }
                  if (existingImageFile != null) {
                    TextButton(
                      onClick = viewModel::onRemoveImage,
                      modifier = Modifier.testTag("product_remove_image_button"),
                    ) {
                      Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                      )
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("Remove")
                    }
                  }
                }
              }
            }
          }

          // Essential Information
          item {
            FormSectionCard(title = "Basic Information") {
              OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::onNameChanged,
                label = { Text("Product Name *") },
                isError = state.errors.containsKey(CatalogField.PRODUCT_NAME),
                supportingText =
                  state.errors[CatalogField.PRODUCT_NAME]?.let { msg -> { Text(msg) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth().testTag("product_name_input"),
              )

              ExposedDropdownMenuBox(
                expanded = categoryMenuExpanded,
                onExpandedChange = { categoryMenuExpanded = !categoryMenuExpanded },
              ) {
                OutlinedTextField(
                  value = state.selectedCategoryName,
                  onValueChange = {},
                  readOnly = true,
                  label = { Text("Category *") },
                  placeholder = { Text("Select or create a category") },
                  trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryMenuExpanded)
                  },
                  isError = state.errors.containsKey(CatalogField.PRODUCT_CATEGORY),
                  supportingText =
                    state.errors[CatalogField.PRODUCT_CATEGORY]?.let { msg -> { Text(msg) } },
                  modifier =
                    Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                      .fillMaxWidth()
                      .testTag("product_category_dropdown"),
                )
                ExposedDropdownMenu(
                  expanded = categoryMenuExpanded,
                  onDismissRequest = { categoryMenuExpanded = false },
                ) {
                  DropdownMenuItem(
                    text = {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                      ) {
                        Icon(
                          imageVector = Icons.Filled.Add,
                          contentDescription = null,
                          tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                          text = "Create New Category",
                          color = MaterialTheme.colorScheme.primary,
                          fontWeight = FontWeight.SemiBold,
                        )
                      }
                    },
                    onClick = {
                      categoryMenuExpanded = false
                      viewModel.openCreateCategoryDialog()
                    },
                    modifier = Modifier.testTag("product_dropdown_create_category"),
                  )
                  if (state.availableCategories.isNotEmpty()) {
                    HorizontalDivider()
                  }
                  state.availableCategories.forEach { category ->
                    DropdownMenuItem(
                      text = {
                        Text(
                          if (category.isArchived) "${category.name} (Archived)" else category.name
                        )
                      },
                      onClick = {
                        viewModel.onCategorySelected(category)
                        categoryMenuExpanded = false
                      },
                      modifier = Modifier.testTag("product_dropdown_category_${category.id}"),
                    )
                  }
                }
              }

              if (state.availableCategories.isEmpty()) {
                TextButton(
                  onClick = viewModel::openCreateCategoryDialog,
                  modifier = Modifier.testTag("product_inline_create_category_button"),
                ) {
                  Icon(imageVector = Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Create your first category")
                }
              }

              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                  text = "Stock Tracking Mode",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val modes =
                  listOf(
                    StockTrackingMode.TRACKED to "Tracked",
                    StockTrackingMode.NOT_TRACKED to "Not Tracked",
                  )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                  modes.forEachIndexed { index, (mode, label) ->
                    SegmentedButton(
                      selected = state.stockTrackingMode == mode,
                      onClick = { viewModel.onTrackingModeSelected(mode) },
                      shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                      modifier = Modifier.testTag("product_tracking_${mode.name.lowercase()}"),
                    ) {
                      Text(text = label, maxLines = 1)
                    }
                  }
                }
                Text(
                  text =
                    if (state.stockTrackingMode == StockTrackingMode.TRACKED) {
                      "Quantity is calculated strictly from recorded stock movements and alerts appear when low or out."
                    } else {
                      "Quantity is unknown or not maintained. This product will never be shown as 0 or out of stock."
                    },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              if (state.stockTrackingMode == StockTrackingMode.TRACKED) {
                if (state.showOpeningStockField) {
                  OutlinedTextField(
                    value = state.openingStockText,
                    onValueChange = viewModel::onOpeningStockChanged,
                    label = {
                      Text(
                        if (state.isEditMode) "Starting Stock Count (Optional)"
                        else "Opening Stock (Optional)"
                      )
                    },
                    placeholder = { Text("0") },
                    isError = state.errors.containsKey(CatalogField.OPENING_STOCK),
                    supportingText = {
                      val error = state.errors[CatalogField.OPENING_STOCK]
                      Text(
                        error
                          ?: "Leave blank to start at 0. Positive quantity is logged as an Opening Stock movement."
                      )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("product_opening_stock_input"),
                  )
                } else {
                  Text(
                    text =
                      "Calculated stock: ${state.currentCalculatedStock ?: 0}. Use the Stock module to add, deduct, or run a physical count.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                OutlinedTextField(
                  value = state.reorderLevelText,
                  onValueChange = viewModel::onReorderLevelChanged,
                  label = { Text("Low Stock Reorder Level") },
                  placeholder = { Text("5") },
                  isError = state.errors.containsKey(CatalogField.REORDER_LEVEL),
                  supportingText =
                    state.errors[CatalogField.REORDER_LEVEL]?.let { msg -> { Text(msg) } },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  modifier = Modifier.fillMaxWidth().testTag("product_reorder_level_input"),
                )
              }
            }
          }

          // Unit & Pricing
          item {
            FormSectionCard(title = "Unit & Pricing (INR)") {
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                  text = "Unit *",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  ProductUnit.entries.forEach { unit ->
                    FilterChip(
                      selected = state.selectedUnit == unit,
                      onClick = { viewModel.onUnitSelected(unit) },
                      label = { Text(unit.label) },
                      modifier = Modifier.testTag("product_unit_${unit.name.lowercase()}"),
                    )
                  }
                }
                if (state.selectedUnit == ProductUnit.CUSTOM) {
                  OutlinedTextField(
                    value = state.customUnitText,
                    onValueChange = viewModel::onCustomUnitChanged,
                    label = { Text("Custom Unit Name *") },
                    placeholder = { Text("e.g., Roll, Coil, Pair, Kg") },
                    isError = state.errors.containsKey(CatalogField.UNIT),
                    supportingText = state.errors[CatalogField.UNIT]?.let { msg -> { Text(msg) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth().testTag("product_custom_unit_input"),
                  )
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                MoneyField(
                  value = state.purchasePriceText,
                  onValueChange = viewModel::onPurchasePriceChanged,
                  label = "Purchase Price",
                  error = state.errors[CatalogField.PURCHASE_PRICE],
                  testTag = "product_purchase_price_input",
                  modifier = Modifier.weight(1f),
                )
                MoneyField(
                  value = state.wholesalePriceText,
                  onValueChange = viewModel::onWholesalePriceChanged,
                  label = "Wholesale Price",
                  error = state.errors[CatalogField.WHOLESALE_PRICE],
                  testTag = "product_wholesale_price_input",
                  modifier = Modifier.weight(1f),
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                MoneyField(
                  value = state.retailPriceText,
                  onValueChange = viewModel::onRetailPriceChanged,
                  label = "Retail Price",
                  error = state.errors[CatalogField.RETAIL_PRICE],
                  testTag = "product_retail_price_input",
                  modifier = Modifier.weight(1f),
                )
                MoneyField(
                  value = state.mrpText,
                  onValueChange = viewModel::onMrpChanged,
                  label = "MRP (Optional)",
                  error = state.errors[CatalogField.MRP],
                  testTag = "product_mrp_input",
                  modifier = Modifier.weight(1f),
                )
              }

              if (state.isPurchasePriceChanged) {
                OutlinedTextField(
                  value = state.priceChangeNote,
                  onValueChange = viewModel::onPriceChangeNoteChanged,
                  label = { Text("Purchase Price Change Note (Optional)") },
                  placeholder = { Text("e.g., New distributor batch rate") },
                  supportingText = {
                    Text("Previous purchase price will be preserved in history automatically.")
                  },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("product_price_note_input"),
                )
              }
            }
          }

          // Identifiers
          item {
            FormSectionCard(title = "Brand & Identifiers") {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                OutlinedTextField(
                  value = state.brand,
                  onValueChange = viewModel::onBrandChanged,
                  label = { Text("Brand") },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                  modifier = Modifier.weight(1f).testTag("product_brand_input"),
                )
                OutlinedTextField(
                  value = state.model,
                  onValueChange = viewModel::onModelChanged,
                  label = { Text("Model") },
                  singleLine = true,
                  modifier = Modifier.weight(1f).testTag("product_model_input"),
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                OutlinedTextField(
                  value = state.sku,
                  onValueChange = viewModel::onSkuChanged,
                  label = { Text("SKU") },
                  isError = state.errors.containsKey(CatalogField.SKU),
                  supportingText = state.errors[CatalogField.SKU]?.let { msg -> { Text(msg) } },
                  singleLine = true,
                  modifier = Modifier.weight(1f).testTag("product_sku_input"),
                )
                OutlinedTextField(
                  value = state.barcode,
                  onValueChange = viewModel::onBarcodeChanged,
                  label = { Text("Barcode") },
                  isError = state.errors.containsKey(CatalogField.BARCODE),
                  supportingText = state.errors[CatalogField.BARCODE]?.let { msg -> { Text(msg) } },
                  singleLine = true,
                  modifier = Modifier.weight(1f).testTag("product_barcode_input"),
                )
              }

              OutlinedTextField(
                value = state.manufacturerPartNumber,
                onValueChange = viewModel::onMpnChanged,
                label = { Text("Manufacturer Part Number (MPN)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("product_mpn_input"),
              )
            }
          }

          // Supplier, Description, Aliases & Notes
          item {
            FormSectionCard(title = "Supplier & Additional Details") {
              OutlinedTextField(
                value = state.supplierName,
                onValueChange = viewModel::onSupplierChanged,
                label = { Text("Supplier") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth().testTag("product_supplier_input"),
              )
              OutlinedTextField(
                value = state.aliases,
                onValueChange = viewModel::onAliasesChanged,
                label = { Text("Aliases / Alternate Names") },
                placeholder = { Text("e.g., 12V Relay, Sugar Cube Relay") },
                supportingText = { Text("Separate alternate shop names with commas for faster search.") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("product_aliases_input"),
              )
              OutlinedTextField(
                value = state.description,
                onValueChange = viewModel::onDescriptionChanged,
                label = { Text("Description") },
                maxLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().testTag("product_description_input"),
              )
              OutlinedTextField(
                value = state.notes,
                onValueChange = viewModel::onNotesChanged,
                label = { Text("Internal Notes") },
                maxLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().testTag("product_notes_input"),
              )
            }
          }

          item {
            Button(
              onClick = viewModel::saveProduct,
              enabled = !state.isSaving && !state.isCopyingImage,
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("product_save_button"),
              shape = MaterialTheme.shapes.medium,
            ) {
              if (state.isSaving) {
                CircularProgressIndicator(
                  modifier = Modifier.size(18.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.onPrimary,
                )
              } else {
                Icon(
                  imageVector = Icons.Outlined.Save,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              }
              Spacer(modifier = Modifier.width(8.dp))
              Text(if (state.isEditMode) "Save Changes" else "Save Product")
            }
          }

          item { Spacer(modifier = Modifier.height(16.dp)) }
        }
      }
    }
  }

  if (state.showCreateCategoryDialog) {
    CategoryEditorDialog(
      title = "Create Category",
      confirmLabel = "Create & Select",
      name = state.newCategoryName,
      description = state.newCategoryDescription,
      nameError = state.newCategoryError,
      isSaving = state.isCreatingCategory,
      onNameChange = viewModel::onNewCategoryNameChanged,
      onDescriptionChange = viewModel::onNewCategoryDescriptionChanged,
      onConfirm = viewModel::createInlineCategory,
      onDismiss = viewModel::dismissCreateCategoryDialog,
    )
  }
}

@Composable
private fun FormSectionCard(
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
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      SectionHeader(title = title)
      content()
    }
  }
}

@Composable
private fun MoneyField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  error: String?,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    prefix = { Text("₹ ") },
    isError = error != null,
    supportingText = error?.let { msg -> { Text(msg) } },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    modifier = modifier.testTag(testTag),
  )
}
