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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.Sync
import com.example.data.drive.DriveConnectionSnapshot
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.SyncConflictEntity
import com.example.data.local.entity.SyncFailureEntity
import com.example.data.sync.AdminRole
import com.example.data.sync.OverallSyncStatus
import com.example.data.sync.PRIMARY_OWNER_EMAIL
import com.example.data.sync.SyncStatusSnapshot
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.util.formatShortTimestamp
import kotlinx.coroutines.flow.SharedFlow

@Composable
fun syncStatusVisuals(status: OverallSyncStatus): Triple<Color, Color, ImageVector> =
  when (status) {
    OverallSyncStatus.SYNCED ->
      Triple(
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.tertiary,
        Icons.Outlined.CloudDone,
      )
    OverallSyncStatus.PENDING ->
      Triple(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.primary,
        Icons.Outlined.CloudUpload,
      )
    OverallSyncStatus.OFFLINE ->
      Triple(
        MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.colorScheme.onSurfaceVariant,
        Icons.Outlined.CloudOff,
      )
    OverallSyncStatus.FAILED ->
      Triple(
        MaterialTheme.colorScheme.errorContainer,
        MaterialTheme.colorScheme.error,
        Icons.Outlined.ErrorOutline,
      )
    OverallSyncStatus.CONFLICT_REVIEW ->
      Triple(
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.secondary,
        Icons.Outlined.MergeType,
      )
  }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncCenterScreen(
  snapshot: SyncStatusSnapshot,
  driveConnection: DriveConnectionSnapshot,
  adminEmail: String,
  adminRole: AdminRole,
  isBusy: Boolean,
  messages: SharedFlow<String>,
  onSyncNow: () -> Unit,
  onOpenSharedDocuments: () -> Unit,
  onResolveConflict: (conflictId: String, keepLocal: Boolean, note: String) -> Unit,
  onUpdateCoAdmin: (email: String, coAdminName: String, ownerName: String) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(messages) {
    messages.collect { snackbarHostState.showSnackbar(it) }
  }

  val openConflicts = remember(snapshot.conflicts) { snapshot.conflicts.filter { it.status == "OPEN" } }
  val resolvedConflicts =
    remember(snapshot.conflicts) { snapshot.conflicts.filter { it.status != "OPEN" }.take(5) }

  Box(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Column(modifier = Modifier.fillMaxSize()) {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.sync_center_title),
            style = MaterialTheme.typography.titleLarge,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("sync_center_back_button"),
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

      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
          modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          item {
            SyncStatusHeroCard(
              snapshot = snapshot,
              adminEmail = adminEmail,
              adminRole = adminRole,
              isBusy = isBusy,
              onSyncNow = onSyncNow,
            )
          }

          if (openConflicts.isNotEmpty()) {
            item {
              SectionHeader(
                title = stringResource(R.string.sync_conflicts_open_title, openConflicts.size),
                subtitle = stringResource(R.string.sync_conflicts_open_subtitle),
              )
            }
            items(openConflicts, key = { it.id }) { conflict ->
              ConflictReviewCard(
                conflict = conflict,
                isBusy = isBusy,
                onKeepLocal = { note -> onResolveConflict(conflict.id, true, note) },
                onAcceptRemote = { note -> onResolveConflict(conflict.id, false, note) },
              )
            }
          }

          if (snapshot.failures.isNotEmpty()) {
            item {
              SectionHeader(
                title = stringResource(R.string.sync_failed_queue_title, snapshot.failures.size),
                subtitle = stringResource(R.string.sync_failed_queue_subtitle),
              )
            }
            items(snapshot.failures, key = { it.recordKey }) { failure ->
              FailureQueueRow(failure = failure)
            }
          }

          item {
            AuthorizedAdminsCard(
              adminRole = adminRole,
              currentCoAdminEmail = snapshot.coAdminEmail,
              currentCoAdminName = snapshot.coAdminName,
              currentOwnerName = snapshot.ownerName,
              isBusy = isBusy,
              onSaveCoAdmin = onUpdateCoAdmin,
            )
          }

          if (resolvedConflicts.isNotEmpty()) {
            item {
              SectionHeader(title = stringResource(R.string.sync_conflicts_resolved_title))
            }
            items(resolvedConflicts, key = { "res_${it.id}" }) { conflict ->
              ResolvedConflictRow(conflict = conflict)
            }
          }

          item {
            Card(
              onClick = onOpenSharedDocuments,
              modifier = Modifier.fillMaxWidth().testTag("sync_center_shared_docs_card"),
              shape = MaterialTheme.shapes.medium,
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Box(
                  modifier =
                    Modifier.size(40.dp)
                      .clip(CircleShape)
                      .background(MaterialTheme.colorScheme.primaryContainer),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.FolderShared,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                  )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = "Shared Google Drive Documents",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text =
                      "${driveConnection.queue.uploadedCount} uploaded · ${driveConnection.queue.pendingCount} pending · ${driveConnection.queue.failedCount} failed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Text(
                  text = "Open",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }
          }

          item {
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
              Text(
                text = stringResource(R.string.sync_free_tier_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp),
              )
            }
          }

          item { Spacer(modifier = Modifier.height(16.dp)) }
        }
      }
    }

    SnackbarHost(
      hostState = snackbarHostState,
      modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
    )
  }
}

@Composable
private fun SyncStatusHeroCard(
  snapshot: SyncStatusSnapshot,
  adminEmail: String,
  adminRole: AdminRole,
  isBusy: Boolean,
  onSyncNow: () -> Unit,
) {
  val (pillBg, pillFg, pillIcon) = syncStatusVisuals(snapshot.overallStatus)

  Card(
    modifier = Modifier.fillMaxWidth().testTag("sync_status_hero_card"),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.sync_status_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = adminRole.label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = adminEmail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StatusPill(
          text = snapshot.overallStatus.label,
          containerColor = pillBg,
          contentColor = pillFg,
          leadingIcon = pillIcon,
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SyncStatChip(
          label = stringResource(R.string.sync_stat_pending),
          value = snapshot.pendingCount.toString(),
          modifier = Modifier.weight(1f),
        )
        SyncStatChip(
          label = stringResource(R.string.sync_stat_failed),
          value = snapshot.failedCount.toString(),
          modifier = Modifier.weight(1f),
        )
        SyncStatChip(
          label = stringResource(R.string.sync_stat_conflicts),
          value = snapshot.openConflictCount.toString(),
          modifier = Modifier.weight(1f),
        )
      }

      val lastSyncedText =
        snapshot.lastSyncedAt?.let { formatShortTimestamp(it) }
          ?: stringResource(R.string.sync_never_synced)
      Text(
        text = stringResource(R.string.sync_last_synced_fmt, lastSyncedText),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (snapshot.lastError.isNotBlank()) {
        Text(
          text = snapshot.lastError,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }

      Button(
        onClick = onSyncNow,
        enabled = !isBusy && !snapshot.isSyncing && snapshot.isOnline,
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("sync_now_button"),
        shape = MaterialTheme.shapes.medium,
      ) {
        if (isBusy || snapshot.isSyncing) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(text = stringResource(R.string.sync_in_progress))
        } else {
          Icon(
            imageVector = Icons.Outlined.Sync,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text =
              if (snapshot.isOnline) stringResource(R.string.sync_now_button)
              else stringResource(R.string.sync_waiting_network)
          )
        }
      }
    }
  }
}

@Composable
private fun SyncStatChip(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun ConflictReviewCard(
  conflict: SyncConflictEntity,
  isBusy: Boolean,
  onKeepLocal: (String) -> Unit,
  onAcceptRemote: (String) -> Unit,
) {
  var note by rememberSaveable(conflict.id) { mutableStateOf("") }

  Card(
    modifier = Modifier.fillMaxWidth().testTag("conflict_card_${conflict.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = conflict.recordLabel,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        StatusPill(
          text = conflict.recordType,
          containerColor = MaterialTheme.colorScheme.secondaryContainer,
          contentColor = MaterialTheme.colorScheme.secondary,
        )
      }

      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = stringResource(R.string.sync_conflict_this_phone),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = conflict.localSummary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = stringResource(R.string.sync_conflict_other_phone),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = conflict.remoteSummary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      OutlinedTextField(
        value = note,
        onValueChange = { note = it },
        label = { Text(stringResource(R.string.sync_conflict_note_label)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
          onClick = { onKeepLocal(note) },
          enabled = !isBusy,
          modifier = Modifier.weight(1f).height(48.dp),
          shape = MaterialTheme.shapes.medium,
        ) {
          Text(text = stringResource(R.string.sync_keep_local), maxLines = 1)
        }
        OutlinedButton(
          onClick = { onAcceptRemote(note) },
          enabled = !isBusy,
          modifier = Modifier.weight(1f).height(48.dp),
          shape = MaterialTheme.shapes.medium,
        ) {
          Text(text = stringResource(R.string.sync_accept_remote), maxLines = 1)
        }
      }
    }
  }
}

@Composable
private fun FailureQueueRow(failure: SyncFailureEntity) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Icon(
        imageVector = Icons.Outlined.ErrorOutline,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
        modifier = Modifier.size(20.dp),
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = failure.recordLabel,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = failure.lastError.ifBlank { "Waiting to retry upload" },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
        Text(
          text =
            "Attempt ${failure.retryCount} · Saved safely on this phone" +
              if (failure.isImmutableEvent) " · Audit event" else "",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun ResolvedConflictRow(conflict: SyncConflictEntity) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Outlined.CheckCircle,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.size(18.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = conflict.recordLabel,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
          color = MaterialTheme.colorScheme.onSurface,
        )
        val resolutionLabel =
          if (conflict.status == "RESOLVED_LOCAL") "Kept this phone's version"
          else "Accepted other phone's version"
        Text(
          text =
            if (conflict.resolutionNote.isNotBlank()) "$resolutionLabel · ${conflict.resolutionNote}"
            else resolutionLabel,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun AuthorizedAdminsCard(
  adminRole: AdminRole,
  currentCoAdminEmail: String,
  currentCoAdminName: String,
  currentOwnerName: String,
  isBusy: Boolean,
  onSaveCoAdmin: (email: String, coAdminName: String, ownerName: String) -> Unit,
) {
  var coEmailInput by rememberSaveable(currentCoAdminEmail) { mutableStateOf(currentCoAdminEmail) }
  var coNameInput by rememberSaveable(currentCoAdminName) {
    mutableStateOf(currentCoAdminName.ifBlank { "Father" })
  }
  var ownerNameInput by rememberSaveable(currentOwnerName) {
    mutableStateOf(currentOwnerName.ifBlank { "Shop Owner" })
  }

  Card(
    modifier = Modifier.fillMaxWidth().testTag("authorized_admins_card"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier.size(36.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.AdminPanelSettings,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
        }
        Column {
          Text(
            text = stringResource(R.string.sync_admins_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = stringResource(R.string.sync_admins_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "Admin 1 · Shop Owner",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = PRIMARY_OWNER_EMAIL,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
          color = MaterialTheme.colorScheme.onSurface,
        )
      }

      if (adminRole == AdminRole.OWNER) {
        OutlinedTextField(
          value = ownerNameInput,
          onValueChange = { ownerNameInput = it },
          label = { Text(stringResource(R.string.sync_owner_name_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = coEmailInput,
          onValueChange = { coEmailInput = it },
          label = { Text(stringResource(R.string.sync_coadmin_email_label)) },
          supportingText = { Text(stringResource(R.string.sync_coadmin_email_helper)) },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          modifier = Modifier.fillMaxWidth().testTag("coadmin_email_input"),
        )
        OutlinedTextField(
          value = coNameInput,
          onValueChange = { coNameInput = it },
          label = { Text(stringResource(R.string.sync_coadmin_name_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Button(
          onClick = { onSaveCoAdmin(coEmailInput, coNameInput, ownerNameInput) },
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_coadmin_button"),
          shape = MaterialTheme.shapes.medium,
        ) {
          Text(text = stringResource(R.string.sync_save_coadmin))
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "Admin 2 · ${currentCoAdminName.ifBlank { "Co-Admin (Father)" }}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = currentCoAdminEmail.ifBlank { "Not configured" },
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = stringResource(R.string.sync_coadmin_readonly_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}
