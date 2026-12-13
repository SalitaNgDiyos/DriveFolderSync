package com.drivefoldersync.app.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.drivefoldersync.app.auth.GoogleAuthManager
import com.drivefoldersync.app.data.SyncDatabase
import com.drivefoldersync.app.data.SyncLogEntity
import com.drivefoldersync.app.data.SyncPairEntity
import com.drivefoldersync.app.drive.DriveApiClient
import com.drivefoldersync.app.drive.DriveFileDto
import com.drivefoldersync.app.local.LocalSafStorage
import com.drivefoldersync.app.sync.SyncEngine
import com.drivefoldersync.app.sync.SyncWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val signedInEmail: String? = null,
    val isSyncing: Boolean = false,
    val statusBanner: String? = null,
    val driveFolders: List<DriveFileDto> = emptyList(),
    val isLoadingDriveFolders: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = SyncDatabase.getInstance(application)
    private val authManager = GoogleAuthManager(application)
    private val driveClient = DriveApiClient { authManager.getAccessToken() }
    private val localStorage = LocalSafStorage(application)
    private val syncEngine = SyncEngine(db, localStorage, driveClient)

    private val _uiState = MutableStateFlow(
        MainUiState(signedInEmail = authManager.getSignedInAccount()?.email)
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val syncPairs: StateFlow<List<SyncPairEntity>> = db.syncPairDao()
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val syncLogs: StateFlow<List<SyncLogEntity>> = db.syncLogDao()
        .observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun getSignInIntent(): Intent = authManager.getSignInIntent()

    fun refreshAccountState() {
        val email = authManager.getSignedInAccount()?.email
        _uiState.value = _uiState.value.copy(signedInEmail = email)
        if (email != null) {
            loadDriveFolders()
        }
    }

    fun signOut() {
        viewModelScope.launch {
            try {
                authManager.signOut()
            } catch (_: Exception) {
                // Ignore sign-out errors and reset UI state
            }
            _uiState.value = _uiState.value.copy(
                signedInEmail = null,
                driveFolders = emptyList(),
                statusBanner = "Signed out of Google Drive"
            )
        }
    }

    fun loadDriveFolders() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingDriveFolders = true)
            try {
                val folders = driveClient.listFolders("root").sortedBy { it.name.lowercase() }
                _uiState.value = _uiState.value.copy(
                    driveFolders = folders,
                    isLoadingDriveFolders = false
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoadingDriveFolders = false,
                    statusBanner = "Could not load Drive folders: ${e.localizedMessage}"
                )
            }
        }
    }

    fun createDriveFolder(name: String, onCreated: (DriveFileDto) -> Unit) {
        viewModelScope.launch {
            try {
                val created = driveClient.createFolder(name.trim(), "root")
                loadDriveFolders()
                onCreated(created)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    statusBanner = "Failed to create Drive folder: ${e.localizedMessage}"
                )
            }
        }
    }

    fun savePair(pair: SyncPairEntity) {
        viewModelScope.launch {
            val savedId = if (pair.id == 0L) {
                db.syncPairDao().insert(pair)
            } else {
                db.syncPairDao().update(pair)
                pair.id
            }
            val updated = pair.copy(id = savedId)
            SyncWorker.scheduleForPair(getApplication(), updated)
            _uiState.value = _uiState.value.copy(statusBanner = "Saved sync pair \"${updated.name}\"")
        }
    }

    fun deletePair(pair: SyncPairEntity) {
        viewModelScope.launch {
            SyncWorker.cancelForPair(getApplication(), pair.id)
            db.syncPairDao().delete(pair)
            _uiState.value = _uiState.value.copy(statusBanner = "Removed \"${pair.name}\"")
        }
    }

    fun togglePairEnabled(pair: SyncPairEntity, enabled: Boolean) {
        val updated = pair.copy(enabled = enabled)
        savePair(updated)
    }

    fun syncPairNow(pair: SyncPairEntity) {
        viewModelScope.launch {
            if (_uiState.value.signedInEmail == null) {
                _uiState.value = _uiState.value.copy(statusBanner = "Sign in to Google Drive first.")
                return@launch
            }
            _uiState.value = _uiState.value.copy(isSyncing = true, statusBanner = "Syncing ${pair.name}...")
            val summary = syncEngine.syncPair(pair)
            _uiState.value = _uiState.value.copy(
                isSyncing = false,
                statusBanner = "${pair.name}: ${summary.message}"
            )
        }
    }

    fun syncAllNow() {
        viewModelScope.launch {
            if (_uiState.value.signedInEmail == null) {
                _uiState.value = _uiState.value.copy(statusBanner = "Sign in to Google Drive first.")
                return@launch
            }
            val enabled = db.syncPairDao().getEnabledPairs()
            if (enabled.isEmpty()) {
                _uiState.value = _uiState.value.copy(statusBanner = "No enabled folder pairs to sync.")
                return@launch
            }
            _uiState.value = _uiState.value.copy(isSyncing = true, statusBanner = "Syncing ${enabled.size} folder(s)...")
            var failures = 0
            for (pair in enabled) {
                val summary = syncEngine.syncPair(pair)
                if (!summary.success) failures++
            }
            _uiState.value = _uiState.value.copy(
                isSyncing = false,
                statusBanner = if (failures == 0) {
                    "Finished syncing ${enabled.size} folder pair(s)."
                } else {
                    "Completed with $failures error(s). Check History tab."
                }
            )
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            db.syncLogDao().clearAll()
        }
    }

    fun dismissBanner() {
        _uiState.value = _uiState.value.copy(statusBanner = null)
    }
}
