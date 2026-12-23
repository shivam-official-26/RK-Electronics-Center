package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

/**
 * Reusable dialog for creating or renaming/editing a category.
 * Shared between CategoriesScreen and the inline "+ Create Category" action in ProductFormScreen.
 */
@Composable
fun CategoryEditorDialog(
  title: String,
  confirmLabel: String,
  name: String,
  description: String,
  nameError: String?,
  isSaving: Boolean,
  onNameChange: (String) -> Unit,
  onDescriptionChange: (String) -> Unit,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = { if (!isSaving) onDismiss() },
    title = { Text(text = title, style = MaterialTheme.typography.titleLarge) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = onNameChange,
          label = { Text("Category Name *") },
          singleLine = true,
          isError = nameError != null,
          supportingText = nameError?.let { error -> { Text(error) } },
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
          modifier = Modifier.fillMaxWidth().testTag("category_dialog_name_input"),
        )
        OutlinedTextField(
          value = description,
          onValueChange = onDescriptionChange,
          label = { Text("Description (Optional)") },
          maxLines = 3,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
          modifier = Modifier.fillMaxWidth().testTag("category_dialog_description_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        enabled = !isSaving,
        modifier = Modifier.testTag("category_dialog_confirm_button"),
      ) {
        if (isSaving) {
          CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
        } else {
          Text(text = confirmLabel)
        }
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isSaving,
        modifier = Modifier.testTag("category_dialog_cancel_button"),
      ) {
        Text(text = "Cancel")
      }
    },
  )
}

@Composable
fun ConfirmArchiveDialog(
  title: String,
  message: String,
  confirmLabel: String,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(text = title, style = MaterialTheme.typography.titleLarge) },
    text = { Text(text = message, style = MaterialTheme.typography.bodyMedium) },
    confirmButton = {
      Button(
        onClick = onConfirm,
        modifier = Modifier.testTag("confirm_archive_button"),
      ) {
        Text(text = confirmLabel)
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("cancel_archive_button"),
      ) {
        Text(text = "Cancel")
      }
    },
  )
}
