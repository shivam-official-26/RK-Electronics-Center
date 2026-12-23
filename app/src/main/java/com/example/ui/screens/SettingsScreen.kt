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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.model.ModuleType
import com.example.data.model.ThemeMode
import com.example.data.sync.AdminRole
import com.example.data.sync.SyncStatusSnapshot
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.util.formatIndianInteger
import com.example.ui.util.formatShortTimestamp
import com.example.ui.viewmodel.SettingsEvent
import com.example.ui.viewmodel.SettingsFormState
import kotlinx.coroutines.flow.SharedFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  state: SettingsFormState,
  events: SharedFlow<SettingsEvent>,
  adminEmail: String,
  adminRole: AdminRole,
  syncSnapshot: SyncStatusSnapshot,
  onOpenSyncCenter: () -> Unit,
  onSignOut: () -> Unit,
  onShopNameChanged: (String) -> Unit,
  onOwnerNameChanged: (String) -> Unit,
  onPhoneChanged: (String) -> Unit,
  onGstinChanged: (String) -> Unit,
  onStreetAddressChanged: (String) -> Unit,
  onCityStateChanged: (String) -> Unit,
  onLowStockThresholdChanged: (String) -> Unit,
  onDeviceLabelChanged: (String) -> Unit,
  onThemeModeSelected: (ThemeMode) -> Unit,
  onSave: () -> Unit,
  onDiscard: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }
  val savedMessage = stringResource(R.string.settings_saved_message)
  var showSignOutDialog by remember { mutableStateOf(false) }

  LaunchedEffect(events) {
    events.collect { event ->
      when (event) {
        SettingsEvent.Saved -> snackbarHostState.showSnackbar(savedMessage)
      }
    }
  }

  Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Column(modifier = Modifier.fillMaxSize()) {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.titleLarge,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("settings_back_button"),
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

      if (!state.isLoaded) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator()
        }
      } else {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
          LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 760.dp).imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            item {
              Text(
                text = stringResource(R.string.settings_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            item {
              val (pillBg, pillFg, pillIcon) = syncStatusVisuals(syncSnapshot.overallStatus)
              SettingsSectionCard(title = stringResource(R.string.settings_section_account)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = adminRole.label,
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                      text = adminEmail,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  StatusPill(
                    text = syncSnapshot.overallStatus.label,
                    containerColor = pillBg,
                    contentColor = pillFg,
                    leadingIcon = pillIcon,
                  )
                }

                if (syncSnapshot.pendingCount > 0 || syncSnapshot.openConflictCount > 0) {
                  Text(
                    text =
                      buildList {
                        if (syncSnapshot.pendingCount > 0) add("${syncSnapshot.pendingCount} pending")
                        if (syncSnapshot.openConflictCount > 0) {
                          add("${syncSnapshot.openConflictCount} conflict(s) to review")
                        }
                      }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }

                OutlinedButton(
                  onClick = onOpenSyncCenter,
                  modifier =
                    Modifier.fillMaxWidth().height(48.dp).testTag("settings_open_sync_center"),
                  shape = MaterialTheme.shapes.medium,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.CloudSync,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(text = stringResource(R.string.settings_open_sync_center))
                }

                OutlinedButton(
                  onClick = { showSignOutDialog = true },
                  colors =
                    ButtonDefaults.outlinedButtonColors(
                      contentColor = MaterialTheme.colorScheme.error
                    ),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                  modifier =
                    Modifier.fillMaxWidth().height(48.dp).testTag("settings_sign_out_button"),
                  shape = MaterialTheme.shapes.medium,
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(text = stringResource(R.string.settings_sign_out))
                }
              }
            }

            item {
              SettingsSectionCard(title = stringResource(R.string.settings_section_shop)) {
                OutlinedTextField(
                  value = state.shopName,
                  onValueChange = onShopNameChanged,
                  label = { Text(stringResource(R.string.settings_shop_name)) },
                  singleLine = true,
                  isError = state.shopNameError,
                  supportingText =
                    if (state.shopNameError) {
                      { Text(stringResource(R.string.settings_error_shop_name)) }
                    } else null,
                  keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                  modifier = Modifier.fillMaxWidth().testTag("settings_shop_name_input"),
                )

                OutlinedTextField(
                  value = state.ownerName,
                  onValueChange = onOwnerNameChanged,
                  label = { Text(stringResource(R.string.settings_owner_name)) },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                  modifier = Modifier.fillMaxWidth().testTag("settings_owner_name_input"),
                )

                OutlinedTextField(
                  value = state.phoneNumber,
                  onValueChange = onPhoneChanged,
                  label = { Text(stringResource(R.string.settings_phone)) },
                  singleLine = true,
                  isError = state.phoneError,
                  supportingText =
                    if (state.phoneError) {
                      { Text(stringResource(R.string.settings_error_phone)) }
                    } else null,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                  modifier = Modifier.fillMaxWidth().testTag("settings_phone_input"),
                )

                OutlinedTextField(
                  value = state.gstin,
                  onValueChange = onGstinChanged,
                  label = { Text(stringResource(R.string.settings_gstin)) },
                  singleLine = true,
                  keyboardOptions =
                    KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                  modifier = Modifier.fillMaxWidth().testTag("settings_gstin_input"),
                )

                OutlinedTextField(
                  value = state.streetAddress,
                  onValueChange = onStreetAddressChanged,
                  label = { Text(stringResource(R.string.settings_address)) },
                  maxLines = 2,
                  keyboardOptions =
                    KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                  modifier = Modifier.fillMaxWidth().testTag("settings_address_input"),
                )

                OutlinedTextField(
                  value = state.cityState,
                  onValueChange = onCityStateChanged,
                  label = { Text(stringResource(R.string.settings_city_state)) },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                  modifier = Modifier.fillMaxWidth().testTag("settings_city_state_input"),
                )
              }
            }

            item {
              SettingsSectionCard(title = stringResource(R.string.settings_section_preferences)) {
                OutlinedTextField(
                  value = state.lowStockThresholdText,
                  onValueChange = onLowStockThresholdChanged,
                  label = { Text(stringResource(R.string.settings_low_stock)) },
                  singleLine = true,
                  isError = state.thresholdError,
                  supportingText =
                    if (state.thresholdError) {
                      { Text(stringResource(R.string.settings_error_threshold)) }
                    } else null,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                  modifier = Modifier.fillMaxWidth().testTag("settings_low_stock_input"),
                )

                OutlinedTextField(
                  value = state.deviceLabel,
                  onValueChange = onDeviceLabelChanged,
                  label = { Text(stringResource(R.string.settings_device_label)) },
                  supportingText = { Text(stringResource(R.string.settings_device_label_helper)) },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                  modifier = Modifier.fillMaxWidth().testTag("settings_device_label_input"),
                )

                KeyValueRow(
                  label = stringResource(R.string.settings_device_id),
                  value = state.deviceId.ifBlank { "Generating..." },
                )
              }
            }

            item {
              SettingsSectionCard(title = stringResource(R.string.settings_section_appearance)) {
                val options =
                  listOf(
                    ThemeMode.SYSTEM to stringResource(R.string.theme_system),
                    ThemeMode.LIGHT to stringResource(R.string.theme_light),
                    ThemeMode.DARK to stringResource(R.string.theme_dark),
                  )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                  options.forEachIndexed { index, (mode, label) ->
                    SegmentedButton(
                      selected = state.themeMode == mode,
                      onClick = { onThemeModeSelected(mode) },
                      shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                      modifier = Modifier.testTag("theme_option_${mode.name.lowercase()}"),
                    ) {
                      Text(text = label, maxLines = 1)
                    }
                  }
                }
              }
            }

            item {
              Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                  onClick = onSave,
                  enabled = state.isDirty && !state.isSaving,
                  modifier =
                    Modifier.fillMaxWidth().height(50.dp).testTag("settings_save_button"),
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
                  Text(text = stringResource(R.string.settings_save))
                }

                if (state.isDirty) {
                  OutlinedButton(
                    onClick = onDiscard,
                    enabled = !state.isSaving,
                    modifier =
                      Modifier.fillMaxWidth().height(48.dp).testTag("settings_discard_button"),
                    shape = MaterialTheme.shapes.medium,
                  ) {
                    Text(text = stringResource(R.string.settings_reset_unsaved))
                  }
                }
              }
            }

            item {
              SettingsSectionCard(title = stringResource(R.string.settings_section_storage)) {
                KeyValueRow(
                  label = stringResource(R.string.settings_storage_engine),
                  value = stringResource(R.string.settings_storage_engine_value),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                KeyValueRow(
                  label = stringResource(R.string.settings_sync_status),
                  value = stringResource(R.string.settings_sync_status_value),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                KeyValueRow(
                  label = stringResource(R.string.settings_currency),
                  value = stringResource(R.string.settings_currency_value),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                KeyValueRow(
                  label = stringResource(R.string.settings_total_records),
                  value = formatIndianInteger(state.dbSummary.totalBusinessRecords),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                KeyValueRow(
                  label = "Last Saved",
                  value = formatShortTimestamp(state.lastUpdatedAt),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                KeyValueRow(
                  label = stringResource(R.string.settings_app_version),
                  value = BuildConfig.VERSION_NAME,
                )
              }
            }

            item {
              SettingsSectionCard(title = stringResource(R.string.settings_db_breakdown_title)) {
                ModuleType.entries.filter { it != ModuleType.REPORTS }.forEachIndexed {
                  index,
                  module,
                  ->
                  if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                  }
                  KeyValueRow(
                    label = "${stringResource(module.titleRes)} (${module.tableName})",
                    value = formatIndianInteger(state.dbSummary.recordCountFor(module)),
                  )
                }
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

    if (showSignOutDialog) {
      AlertDialog(
        onDismissRequest = { showSignOutDialog = false },
        title = { Text(stringResource(R.string.settings_sign_out_title)) },
        text = { Text(stringResource(R.string.settings_sign_out_body)) },
        confirmButton = {
          TextButton(
            onClick = {
              showSignOutDialog = false
              onSignOut()
            },
            modifier = Modifier.testTag("settings_sign_out_confirm"),
          ) {
            Text(
              text = stringResource(R.string.settings_sign_out),
              color = MaterialTheme.colorScheme.error,
            )
          }
        },
        dismissButton = {
          TextButton(onClick = { showSignOutDialog = false }) {
            Text(text = stringResource(R.string.settings_cancel))
          }
        },
      )
    }
  }
}

@Composable
private fun SettingsSectionCard(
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
private fun KeyValueRow(
  label: String,
  value: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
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
      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}
