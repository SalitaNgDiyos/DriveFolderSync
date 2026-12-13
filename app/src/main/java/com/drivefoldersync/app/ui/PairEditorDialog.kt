package com.drivefoldersync.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.drivefoldersync.app.data.ConflictPolicy
import com.drivefoldersync.app.data.SyncDirection
import com.drivefoldersync.app.data.SyncInterval
import com.drivefoldersync.app.data.SyncPairEntity
import com.drivefoldersync.app.drive.DriveFileDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairEditorDialog(
    initialPair: SyncPairEntity?,
    pickedLocalUri: String?,
    pickedLocalLabel: String?,
    driveFolders: List<DriveFileDto>,
    isLoadingDriveFolders: Boolean,
    onPickLocalFolder: () -> Unit,
    onRefreshDriveFolders: () -> Unit,
    onCreateDriveFolder: (String, (DriveFileDto) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (SyncPairEntity) -> Unit
) {
    var name by remember(initialPair) { mutableStateOf(initialPair?.name ?: "") }
    var remoteFolderId by remember(initialPair) { mutableStateOf(initialPair?.remoteFolderId ?: "") }
    var remoteFolderName by remember(initialPair) { mutableStateOf(initialPair?.remoteFolderName ?: "") }
    var direction by remember(initialPair) { mutableStateOf(initialPair?.direction ?: SyncDirection.BIDIRECTIONAL) }
    var conflictPolicy by remember(initialPair) { mutableStateOf(initialPair?.conflictPolicy ?: ConflictPolicy.KEEP_BOTH) }
    var propagateDeletions by remember(initialPair) { mutableStateOf(initialPair?.propagateDeletions ?: false) }
    var wifiOnly by remember(initialPair) { mutableStateOf(initialPair?.wifiOnly ?: true) }
    var chargingOnly by remember(initialPair) { mutableStateOf(initialPair?.chargingOnly ?: false) }
    var interval by remember(initialPair) { mutableStateOf(initialPair?.interval ?: SyncInterval.HOURLY) }

    var driveDropdownExpanded by remember { mutableStateOf(false) }
    var intervalDropdownExpanded by remember { mutableStateOf(false) }
    var newDriveFolderName by remember { mutableStateOf("") }
    var showNewFolderInput by remember { mutableStateOf(false) }

    val effectiveLocalUri = pickedLocalUri ?: initialPair?.localTreeUri.orEmpty()
    val effectiveLocalLabel = pickedLocalLabel ?: initialPair?.localFolderLabel.orEmpty()

    val canSave = effectiveLocalUri.isNotBlank() && remoteFolderId.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialPair == null) "New Sync Folder Pair" else "Edit Sync Folder Pair")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Pair Name (optional)") },
                    placeholder = { Text("e.g., Documents Backup") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Local phone folder picker (SAF)
                Text("1. Phone Folder", style = MaterialTheme.typography.titleSmall)
                OutlinedButton(
                    onClick = onPickLocalFolder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (effectiveLocalLabel.isBlank()) "Choose Phone Folder..."
                        else "Selected: $effectiveLocalLabel"
                    )
                }

                // Google Drive folder picker
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("2. Google Drive Folder", style = MaterialTheme.typography.titleSmall)
                    TextButton(onClick = onRefreshDriveFolders) {
                        Text(if (isLoadingDriveFolders) "Loading..." else "Refresh")
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = driveDropdownExpanded,
                    onExpandedChange = { driveDropdownExpanded = it }
                ) {
                    OutlinedTextField(
                        value = remoteFolderName.ifBlank { "Select a Drive folder" },
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = driveDropdownExpanded) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = driveDropdownExpanded,
                        onDismissRequest = { driveDropdownExpanded = false }
                    ) {
                        driveFolders.forEach { folder ->
                            DropdownMenuItem(
                                text = { Text(folder.name) },
                                onClick = {
                                    remoteFolderId = folder.id
                                    remoteFolderName = folder.name
                                    driveDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                if (!showNewFolderInput) {
                    TextButton(onClick = { showNewFolderInput = true }) {
                        Text("+ Create new folder in Drive root")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newDriveFolderName,
                            onValueChange = { newDriveFolderName = it },
                            label = { Text("New folder name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = newDriveFolderName.isNotBlank(),
                            onClick = {
                                onCreateDriveFolder(newDriveFolderName) { created ->
                                    remoteFolderId = created.id
                                    remoteFolderName = created.name
                                    newDriveFolderName = ""
                                    showNewFolderInput = false
                                }
                            }
                        ) {
                            Text("Create")
                        }
                    }
                }

                // Sync Direction (Bidirectional / Upload Only / Download Only)
                Text("3. Sync Mode", style = MaterialTheme.typography.titleSmall)
                SyncDirection.entries.forEach { mode ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(
                            selected = direction == mode,
                            onClick = { direction = mode }
                        )
                        Column(modifier = Modifier.padding(start = 4.dp)) {
                            Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Conflict Policy (shown for Bidirectional)
                if (direction == SyncDirection.BIDIRECTIONAL) {
                    Spacer(Modifier.height(4.dp))
                    Text("4. Bidirectional Conflict Rule", style = MaterialTheme.typography.titleSmall)
                    ConflictPolicy.entries.forEach { policy ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RadioButton(
                                selected = conflictPolicy == policy,
                                onClick = { conflictPolicy = policy }
                            )
                            Column(modifier = Modifier.padding(start = 4.dp)) {
                                Text(policy.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    policy.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Safety & Network toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sync deletions", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Moves deleted Drive files to Trash instead of keeping them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = propagateDeletions, onCheckedChange = { propagateDeletions = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-sync on Wi-Fi only", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-sync while charging only", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = chargingOnly, onCheckedChange = { chargingOnly = it })
                }

                // Schedule Interval
                Text("Auto-Sync Schedule", style = MaterialTheme.typography.titleSmall)
                ExposedDropdownMenuBox(
                    expanded = intervalDropdownExpanded,
                    onExpandedChange = { intervalDropdownExpanded = it }
                ) {
                    OutlinedTextField(
                        value = interval.label,
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = intervalDropdownExpanded) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = intervalDropdownExpanded,
                        onDismissRequest = { intervalDropdownExpanded = false }
                    ) {
                        SyncInterval.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    interval = option
                                    intervalDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = {
                    val resolvedName = name.trim().ifBlank {
                        "$effectiveLocalLabel <-> $remoteFolderName"
                    }
                    onSave(
                        SyncPairEntity(
                            id = initialPair?.id ?: 0L,
                            name = resolvedName,
                            localTreeUri = effectiveLocalUri,
                            localFolderLabel = effectiveLocalLabel.ifBlank { "Selected Folder" },
                            remoteFolderId = remoteFolderId,
                            remoteFolderName = remoteFolderName,
                            direction = direction,
                            conflictPolicy = conflictPolicy,
                            propagateDeletions = propagateDeletions,
                            wifiOnly = wifiOnly,
                            chargingOnly = chargingOnly,
                            interval = interval,
                            enabled = initialPair?.enabled ?: true,
                            lastSyncTimeMs = initialPair?.lastSyncTimeMs,
                            lastSyncSummary = initialPair?.lastSyncSummary ?: "Never synced"
                        )
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
