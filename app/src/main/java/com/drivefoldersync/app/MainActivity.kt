package com.drivefoldersync.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.documentfile.provider.DocumentFile
import com.drivefoldersync.app.data.SyncPairEntity
import com.drivefoldersync.app.ui.DriveFolderSyncTheme
import com.drivefoldersync.app.ui.MainScreen
import com.drivefoldersync.app.ui.MainViewModel
import com.drivefoldersync.app.ui.PairEditorDialog

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            DriveFolderSyncTheme {
                val uiState by viewModel.uiState.collectAsState()
                val syncPairs by viewModel.syncPairs.collectAsState()
                val syncLogs by viewModel.syncLogs.collectAsState()

                var showEditor by remember { mutableStateOf(false) }
                var editingPair by remember { mutableStateOf<SyncPairEntity?>(null) }
                var pickedLocalUri by remember { mutableStateOf<String?>(null) }
                var pickedLocalLabel by remember { mutableStateOf<String?>(null) }

                val signInLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) {
                    viewModel.refreshAccountState()
                }

                val folderPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { uri: Uri? ->
                    if (uri != null) {
                        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        try {
                            contentResolver.takePersistableUriPermission(uri, flags)
                        } catch (_: SecurityException) {
                            // Some providers grant implicit persistable access
                        }
                        pickedLocalUri = uri.toString()
                        pickedLocalLabel = DocumentFile.fromTreeUri(this@MainActivity, uri)?.name
                            ?: uri.lastPathSegment
                            ?: "Phone Folder"
                    }
                }

                MainScreen(
                    uiState = uiState,
                    syncPairs = syncPairs,
                    syncLogs = syncLogs,
                    onSignInClick = { signInLauncher.launch(viewModel.getSignInIntent()) },
                    onSignOutClick = { viewModel.signOut() },
                    onSyncAllClick = { viewModel.syncAllNow() },
                    onAddPairClick = {
                        editingPair = null
                        pickedLocalUri = null
                        pickedLocalLabel = null
                        viewModel.loadDriveFolders()
                        showEditor = true
                    },
                    onEditPairClick = { pair ->
                        editingPair = pair
                        pickedLocalUri = null
                        pickedLocalLabel = null
                        viewModel.loadDriveFolders()
                        showEditor = true
                    },
                    onDeletePairClick = { viewModel.deletePair(it) },
                    onTogglePairEnabled = { pair, enabled -> viewModel.togglePairEnabled(pair, enabled) },
                    onSyncSinglePairClick = { viewModel.syncPairNow(it) },
                    onClearLogsClick = { viewModel.clearLogs() },
                    onBannerShown = { viewModel.dismissBanner() }
                )

                if (showEditor) {
                    PairEditorDialog(
                        initialPair = editingPair,
                        pickedLocalUri = pickedLocalUri,
                        pickedLocalLabel = pickedLocalLabel,
                        driveFolders = uiState.driveFolders,
                        isLoadingDriveFolders = uiState.isLoadingDriveFolders,
                        onPickLocalFolder = { folderPickerLauncher.launch(null) },
                        onRefreshDriveFolders = { viewModel.loadDriveFolders() },
                        onCreateDriveFolder = { folderName, onCreated ->
                            viewModel.createDriveFolder(folderName, onCreated)
                        },
                        onDismiss = { showEditor = false },
                        onSave = { pair ->
                            viewModel.savePair(pair)
                            showEditor = false
                        }
                    )
                }
            }
        }
    }
}
