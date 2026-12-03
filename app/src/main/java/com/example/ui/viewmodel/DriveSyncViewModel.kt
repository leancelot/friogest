package com.example.ui.viewmodel

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.drive.DriveAuthState
import com.example.data.drive.DriveFileEntry
import com.example.data.drive.GoogleDriveSyncService
import com.example.data.model.MeatBatch
import com.example.data.model.Product
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.repository.InventoryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface DriveSyncUiState {
    data object Idle : DriveSyncUiState
    data class Loading(val message: String) : DriveSyncUiState
    data class Ready(
        val backups: List<DriveFileEntry>,
        val invoices: List<DriveFileEntry>,
        val statusMessage: String? = null
    ) : DriveSyncUiState
    data class Error(val message: String) : DriveSyncUiState
}

class DriveSyncViewModel(
    private val driveService: GoogleDriveSyncService,
    private val inventoryRepository: InventoryRepository,
    private val prefsRepository: AppPreferencesRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _uiState = MutableStateFlow<DriveSyncUiState>(DriveSyncUiState.Idle)
    val uiState: StateFlow<DriveSyncUiState> = _uiState.asStateFlow()

    private val _pendingConsent = MutableStateFlow<PendingIntent?>(null)
    val pendingConsent: StateFlow<PendingIntent?> = _pendingConsent.asStateFlow()

    private var cachedToken: String? = null
    private var pendingAction: (suspend (String) -> Unit)? = null

    fun connectAndLoadFiles() {
        runAuthorized { token ->
            refreshListsInternal(token, statusMsg = "Conectado ao Google Drive.")
        }
    }

    fun backupNow(products: List<Product>, batches: List<MeatBatch>) {
        runAuthorized { token ->
            _uiState.value = DriveSyncUiState.Loading("Enviando backup JSON e relatório CSV para o Google Drive...")
            val (jsonName, csvName) = driveService.uploadFullBackupAndReport(token, products, batches)
            prefsRepository.recordDriveBackup(jsonName)
            refreshListsInternal(
                token,
                statusMsg = "Backup salvo no Drive: $jsonName e $csvName"
            )
        }
    }

    fun restoreBackup(file: DriveFileEntry) {
        runAuthorized { token ->
            _uiState.value = DriveSyncUiState.Loading("Baixando e restaurando ${file.name}...")
            val bytes = driveService.downloadFileBytes(token, file.id)
            val parsed = driveService.parseBackupJson(bytes.toString(Charsets.UTF_8))
            val res = inventoryRepository.restoreBackupData(
                userId = currentUserId,
                products = parsed.products,
                batches = parsed.batches
            )
            res.onSuccess { count ->
                refreshListsInternal(token, statusMsg = "$count registro(s) restaurado(s) para o estoque.")
            }.onFailure { e ->
                _uiState.value = DriveSyncUiState.Error(e.localizedMessage ?: "Falha ao restaurar backup.")
            }
        }
    }

    fun downloadDriveInvoice(file: DriveFileEntry, onBytesReady: (String, ByteArray) -> Unit) {
        runAuthorized { token ->
            _uiState.value = DriveSyncUiState.Loading("Baixando ${file.name} do Drive...")
            val bytes = driveService.downloadFileBytes(token, file.id)
            refreshListsInternal(token, statusMsg = "Nota ${file.name} carregada para conferência.")
            onBytesReady(file.name, bytes)
        }
    }

    fun onConsentResult(resultCodeOk: Boolean, data: Intent?) {
        _pendingConsent.value = null
        if (!resultCodeOk) {
            pendingAction = null
            _uiState.value = DriveSyncUiState.Error("Permissão ao Google Drive cancelada.")
            return
        }
        val token = try {
            driveService.extractTokenFromConsentResult(data)
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao obter token após consentimento", e)
            null
        }
        if (token.isNullOrBlank()) {
            pendingAction = null
            _uiState.value = DriveSyncUiState.Error("Não foi possível obter autorização do Google Drive.")
            return
        }
        cachedToken = token
        val action = pendingAction
        pendingAction = null
        if (action != null) {
            viewModelScope.launch {
                try {
                    action(token)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Erro na ação do Drive", e)
                    _uiState.value = DriveSyncUiState.Error(e.localizedMessage ?: "Erro no Google Drive.")
                }
            }
        }
    }

    private fun runAuthorized(action: suspend (String) -> Unit) {
        viewModelScope.launch {
            _uiState.value = DriveSyncUiState.Loading("Verificando autorização do Google Drive...")
            try {
                when (val auth = driveService.requestDriveAccess()) {
                    is DriveAuthState.Authorized -> {
                        cachedToken = auth.accessToken
                        action(auth.accessToken)
                    }
                    is DriveAuthState.NeedsConsent -> {
                        pendingAction = action
                        _pendingConsent.value = auth.pendingIntent
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Falha de autorização Drive", e)
                _uiState.value = DriveSyncUiState.Error(
                    e.localizedMessage ?: "Falha ao conectar com o Google Drive."
                )
            }
        }
    }

    private suspend fun refreshListsInternal(token: String, statusMsg: String? = null) {
        val backups = driveService.listBackupFiles(token)
        val invoices = driveService.listInvoiceFilesOnDrive(token)
        _uiState.value = DriveSyncUiState.Ready(
            backups = backups,
            invoices = invoices,
            statusMessage = statusMsg
        )
    }

    private companion object {
        const val TAG = "DriveSyncVM"
    }
}
