package com.drivefoldersync.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.drivefoldersync.app.data.SyncDirection
import com.drivefoldersync.app.data.SyncLogEntity
import com.drivefoldersync.app.data.SyncPairEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    uiState: MainUiState,
    syncPairs: List<SyncPairEntity>,
    syncLogs: List<SyncLogEntity>,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onSyncAllClick: () -> Unit,
    onAddPairClick: () -> Unit,
    onEditPairClick: (SyncPairEntity) -> Unit,
    onDeletePairClick: (SyncPairEntity) -> Unit,
    onTogglePairEnabled: (SyncPairEntity, Boolean) -> Unit,
    onSyncSinglePairClick: (SyncPairEntity) -> Unit,
    onClearLogsClick: () -> Unit,
    onBannerShown: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusBanner) {
        val message = uiState.statusBanner
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            onBannerShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("DriveFolderSync") },
                actions = {
                    if (uiState.signedInEmail != null) {
                        TextButton(
                            enabled = !uiState.isSyncing,
                            onClick = onSyncAllClick
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = "Sync All")
                            Spacer(Modifier.width(4.dp))
                            Text("Sync All")
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (selectedTab == 0 && uiState.signedInEmail != null) {
                FloatingActionButton(onClick = onAddPairClick) {
                    Icon(Icons.Default.Add, contentDescription = "Add Sync Pair")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Sync, contentDescription = "Folders") },
                    label = { Text("Sync Pairs") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.History, contentDescription = "History") },
                    label = { Text("History") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isSyncing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (selectedTab == 0) {
                PairsTab(
                    signedInEmail = uiState.signedInEmail,
                    isSyncing = uiState.isSyncing,
                    syncPairs = syncPairs,
                    onSignInClick = onSignInClick,
                    onSignOutClick = onSignOutClick,
                    onEditPairClick = onEditPairClick,
                    onDeletePairClick = onDeletePairClick,
                    onTogglePairEnabled = onTogglePairEnabled,
                    onSyncSinglePairClick = onSyncSinglePairClick
                )
            } else {
                HistoryTab(
                    logs = syncLogs,
                    onClearLogsClick = onClearLogsClick
                )
            }
        }
    }
}

@Composable
private fun PairsTab(
    signedInEmail: String?,
    isSyncing: Boolean,
    syncPairs: List<SyncPairEntity>,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onEditPairClick: (SyncPairEntity) -> Unit,
    onDeletePairClick: (SyncPairEntity) -> Unit,
    onTogglePairEnabled: (SyncPairEntity, Boolean) -> Unit,
    onSyncSinglePairClick: (SyncPairEntity) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            AccountCard(
                signedInEmail = signedInEmail,
                onSignInClick = onSignInClick,
                onSignOutClick = onSignOutClick
            )
        }

        if (signedInEmail != null && syncPairs.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "No folder pairs configured yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tap the + button to connect a phone folder to Google Drive with bidirectional or one-way sync.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        items(syncPairs, key = { it.id }) { pair ->
            SyncPairCard(
                pair = pair,
                isSyncing = isSyncing,
                onEdit = { onEditPairClick(pair) },
                onDelete = { onDeletePairClick(pair) },
                onToggleEnabled = { onTogglePairEnabled(pair, it) },
                onSyncNow = { onSyncSinglePairClick(pair) }
            )
        }
    }
}

@Composable
private fun AccountCard(
    signedInEmail: String?,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (signedInEmail != null) "Connected to Google Drive" else "Google Drive Not Connected",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = signedInEmail ?: "Sign in to choose Drive folders and start syncing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (signedInEmail == null) {
                Button(onClick = onSignInClick) {
                    Text("Sign In")
                }
            } else {
                OutlinedButton(onClick = onSignOutClick) {
                    Text("Sign Out")
                }
            }
        }
    }
}

@Composable
private fun SyncPairCard(
    pair: SyncPairEntity,
    isSyncing: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSyncNow: () -> Unit
) {
    val directionIcon = when (pair.direction) {
        SyncDirection.BIDIRECTIONAL -> Icons.Default.Sync
        SyncDirection.UPLOAD_ONLY -> Icons.Default.CloudUpload
        SyncDirection.DOWNLOAD_ONLY -> Icons.Default.CloudDownload
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = pair.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = pair.enabled, onCheckedChange = onToggleEnabled)
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Phone: ${pair.localFolderLabel}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Drive: ${pair.remoteFolderName}",
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = onEdit,
                    label = { Text(pair.direction.label) },
                    leadingIcon = { Icon(directionIcon, contentDescription = null) }
                )
                AssistChip(
                    onClick = onEdit,
                    label = { Text(pair.interval.label) }
                )
            }

            if (pair.direction == SyncDirection.BIDIRECTIONAL) {
                Text(
                    text = "Conflicts: ${pair.conflictPolicy.label} • Deletions: ${if (pair.propagateDeletions) "Propagated (Trash)" else "Safe off"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(8.dp))
            val lastSyncFormatted = pair.lastSyncTimeMs?.let { formatTime(it) } ?: "Never"
            Text(
                text = "Last sync: $lastSyncFormatted — ${pair.lastSyncSummary}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete")
                    }
                }
                Button(
                    enabled = !isSyncing && pair.enabled,
                    onClick = onSyncNow
                ) {
                    Icon(Icons.Default.CloudDone, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Sync Now")
                }
            }
        }
    }
}

@Composable
private fun HistoryTab(
    logs: List<SyncLogEntity>,
    onClearLogsClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (logs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onClearLogsClick) {
                    Text("Clear History")
                }
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (logs.isEmpty()) {
                item {
                    Text(
                        "No sync runs recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(logs, key = { it.id }) { log ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = log.pairName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = formatTime(log.timestampMs),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (log.success) log.message else "Failed: ${log.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (log.success) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun formatTime(epochMs: Long): String {
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(epochMs))
}
