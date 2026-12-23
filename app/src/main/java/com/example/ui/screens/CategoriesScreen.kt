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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Unarchive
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Category
import com.example.ui.components.CategoryEditorDialog
import com.example.ui.components.ConfirmArchiveDialog
import com.example.ui.viewmodel.CategoriesEvent
import com.example.ui.viewmodel.CategoriesUiState
import kotlinx.coroutines.flow.SharedFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(
  state: CategoriesUiState,
  events: SharedFlow<CategoriesEvent>,
  onSearchQueryChanged: (String) -> Unit,
  onShowArchivedChanged: (Boolean) -> Unit,
  onOpenCreate: () -> Unit,
  onOpenEdit: (Category) -> Unit,
  onDialogNameChanged: (String) -> Unit,
  onDialogDescriptionChanged: (String) -> Unit,
  onDialogSave: () -> Unit,
  onDialogDismiss: () -> Unit,
  onRequestArchiveToggle: (Category) -> Unit,
  onConfirmArchiveToggle: () -> Unit,
  onDismissArchiveDialog: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(events) {
    events.collect { event ->
      when (event) {
        is CategoriesEvent.Message -> snackbarHostState.showSnackbar(event.text)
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
            text = stringResource(R.string.module_categories),
            style = MaterialTheme.typography.titleLarge,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("categories_back_button"),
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
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = onOpenCreate,
        icon = { Icon(imageVector = Icons.Filled.Add, contentDescription = null) },
        text = { Text(text = "New Category") },
        modifier = Modifier.testTag("categories_add_fab"),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchQueryChanged,
            placeholder = { Text("Search categories") },
            leadingIcon = {
              Icon(imageVector = Icons.Outlined.Search, contentDescription = null)
            },
            trailingIcon = {
              if (state.searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { onSearchQueryChanged("") },
                  modifier = Modifier.testTag("categories_clear_search"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Clear search",
                  )
                }
              }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().testTag("categories_search_input"),
          )
        }

        item {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = !state.showArchived,
              onClick = { onShowArchivedChanged(false) },
              label = { Text("Active (${state.activeCount})") },
              modifier = Modifier.testTag("categories_filter_active"),
            )
            FilterChip(
              selected = state.showArchived,
              onClick = { onShowArchivedChanged(true) },
              label = { Text("Archived (${state.archivedCount})") },
              modifier = Modifier.testTag("categories_filter_archived"),
            )
          }
        }

        if (state.categories.isEmpty()) {
          item {
            EmptyCategoriesCard(
              showArchived = state.showArchived,
              hasQuery = state.searchQuery.isNotBlank(),
            )
          }
        } else {
          items(items = state.categories, key = { it.id }) { category ->
            CategoryCard(
              category = category,
              onEdit = { onOpenEdit(category) },
              onToggleArchive = { onRequestArchiveToggle(category) },
            )
          }
        }
      }
    }
  }

  if (state.dialogVisible) {
    CategoryEditorDialog(
      title = if (state.editingCategory == null) "Create Category" else "Edit Category",
      confirmLabel = if (state.editingCategory == null) "Create" else "Save",
      name = state.nameInput,
      description = state.descriptionInput,
      nameError = state.nameError,
      isSaving = state.isSaving,
      onNameChange = onDialogNameChanged,
      onDescriptionChange = onDialogDescriptionChanged,
      onConfirm = onDialogSave,
      onDismiss = onDialogDismiss,
    )
  }

  state.archiveTarget?.let { target ->
    val isArchiving = !target.isArchived
    val message =
      if (isArchiving) {
        if (target.productCount > 0) {
          "\"${target.name}\" currently has ${target.productCount} active product(s). Existing products will keep their link, and the category will be hidden from new product selection until restored."
        } else {
          "Archive \"${target.name}\"? You can restore it anytime from the Archived tab."
        }
      } else {
        "Restore \"${target.name}\" so administrators can select it again when adding or editing products?"
      }

    ConfirmArchiveDialog(
      title = if (isArchiving) "Archive Category?" else "Restore Category?",
      message = message,
      confirmLabel = if (isArchiving) "Archive" else "Restore",
      onConfirm = onConfirmArchiveToggle,
      onDismiss = onDismissArchiveDialog,
    )
  }
}

@Composable
private fun CategoryCard(
  category: Category,
  onEdit: () -> Unit,
  onToggleArchive: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("category_card_${category.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier.size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
              if (category.isArchived) MaterialTheme.colorScheme.surfaceContainerHigh
              else MaterialTheme.colorScheme.primaryContainer
            ),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Outlined.Category,
          contentDescription = null,
          tint =
            if (category.isArchived) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(21.dp),
        )
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = category.name,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (category.description.isNotBlank()) {
          Text(
            text = category.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Surface(
          shape = RoundedCornerShape(50),
          color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
          Text(
            text =
              if (category.productCount == 1) "1 active product"
              else "${category.productCount} active products",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          )
        }
      }

      IconButton(
        onClick = onEdit,
        modifier = Modifier.testTag("category_edit_${category.id}"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Edit,
          contentDescription = "Edit ${category.name}",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(
        onClick = onToggleArchive,
        modifier = Modifier.testTag("category_archive_${category.id}"),
      ) {
        Icon(
          imageVector =
            if (category.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
          contentDescription =
            if (category.isArchived) "Restore ${category.name}" else "Archive ${category.name}",
          tint =
            if (category.isArchived) MaterialTheme.colorScheme.tertiary
            else MaterialTheme.colorScheme.secondary,
        )
      }
    }
  }
}

@Composable
private fun EmptyCategoriesCard(showArchived: Boolean, hasQuery: Boolean) {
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
          imageVector = Icons.Outlined.Category,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(28.dp),
        )
      }
      Text(
        text =
          when {
            hasQuery -> "No matching categories"
            showArchived -> "No archived categories"
            else -> "No categories created yet"
          },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
      Text(
        text =
          when {
            hasQuery -> "Try a different search term or switch between Active and Archived."
            showArchived -> "Archived categories will appear here and can be restored anytime."
            else -> "Create custom categories like Relays, Capacitors, LEDs, Cables, or Power Tools to organize your inventory."
          },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(2.dp))
    }
  }
}
