package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.drive.DriveFileEntry
import com.example.data.model.ExpiryClassifier
import com.example.ui.components.SyncStatusPill
import com.example.ui.theme.ColdNavy
import com.example.ui.theme.IceBluePrimary
import com.example.ui.viewmodel.DriveSyncUiState
import com.example.ui.viewmodel.InventoryDashboardData

@Composable
fun CloudAndAlertsScreen(
    data: InventoryDashboardData,
    userEmail: String,
    userName: String,
    driveState: DriveSyncUiState,
    onBackupNow: () -> Unit,
    onRefreshDrive: () -> Unit,
    onRestoreBackup: (DriveFileEntry) -> Unit,
    onToggleAlertThreshold: (Int, Boolean) -> Unit,
    onCheckAlertsNow: () -> Unit,
    onSaveOperatorName: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var operatorDraft by remember(data.preferences.defaultOperatorName) {
        mutableStateOf(data.preferences.defaultOperatorName)
    }
    var pendingRestoreFile by remember { mutableStateOf<DriveFileEntry?>(null) }

    var hasNotifPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("cloud_alerts_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Account & Realtime Firestore Sync Status
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ColdNavy),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = userName.ifBlank { "Conta Conectada" },
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Text(
                                text = userEmail.ifBlank { "Autenticado com Google" },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        SyncStatusPill(syncMetadata = data.syncMetadata)
                    }

                    Text(
                        text = "Banco de dados persistente offline + sincronização automática em tempo real na nuvem Firebase.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1)
                    )

                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("cloud_sign_out_btn"),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = stringResource(R.string.sign_out),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.sign_out))
                    }
                }
            }
        }

        // Google Drive Backup & Restore Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Backup, contentDescription = null, tint = IceBluePrimary)
                        Text(
                            text = "Backup e Restauração no Google Drive",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (data.preferences.lastDriveBackupName.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Último backup: ${data.preferences.lastDriveBackupName} (${ExpiryClassifier.formatDateTimePtBr(data.preferences.lastDriveBackupMillis)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onBackupNow,
                            enabled = driveState !is DriveSyncUiState.Loading,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("drive_backup_now_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = ColdNavy)
                        ) {
                            Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Backup Agora", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onRefreshDrive,
                            enabled = driveState !is DriveSyncUiState.Loading,
                            modifier = Modifier
                                .weight(0.9f)
                                .height(48.dp)
                                .testTag("drive_refresh_btn")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Listar Drive", maxLines = 1)
                        }
                    }

                    when (driveState) {
                        is DriveSyncUiState.Loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text(driveState.message, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        is DriveSyncUiState.Error -> {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = driveState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        is DriveSyncUiState.Ready -> {
                            driveState.statusMessage?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = IceBluePrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (driveState.backups.isEmpty()) {
                                Text(
                                    text = "Nenhum backup encontrado na pasta FrioGest Backups do Drive.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        DriveSyncUiState.Idle -> {
                            Text(
                                text = "Salve cópias JSON + CSV do estoque e restaure quando precisar.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (driveState is DriveSyncUiState.Ready && driveState.backups.isNotEmpty()) {
            items(driveState.backups, key = { it.id }) { file ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null, tint = IceBluePrimary)
                            Column {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${file.sizeBytes / 1024} KB",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { pendingRestoreFile = file },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("drive_restore_${file.id}")
                        ) {
                            Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Restaurar")
                        }
                    }
                }
            }
        }

        // Push Notifications Configuration (3, 7, 15, 30 days + Expired)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = ColdNavy)
                        Text(
                            text = "Alertas Push de Validade",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Ative a permissão de notificações para receber alertas em 3, 7, 15 e 30 dias.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Permitir")
                                }
                            }
                        }
                    }

                    AlertSwitchRow(
                        label = "Lotes vencidos (0 dias)",
                        checked = data.preferences.notifyExpired,
                        tag = "toggle_alert_0d",
                        onCheckedChange = { onToggleAlertThreshold(0, it) }
                    )
                    AlertSwitchRow(
                        label = "Crítico: 3 dias antes",
                        checked = data.preferences.notify3Days,
                        tag = "toggle_alert_3d",
                        onCheckedChange = { onToggleAlertThreshold(3, it) }
                    )
                    AlertSwitchRow(
                        label = "Urgente: 7 dias antes",
                        checked = data.preferences.notify7Days,
                        tag = "toggle_alert_7d",
                        onCheckedChange = { onToggleAlertThreshold(7, it) }
                    )
                    AlertSwitchRow(
                        label = "Atenção: 15 dias antes",
                        checked = data.preferences.notify15Days,
                        tag = "toggle_alert_15d",
                        onCheckedChange = { onToggleAlertThreshold(15, it) }
                    )
                    AlertSwitchRow(
                        label = "Monitorar: 30 dias antes",
                        checked = data.preferences.notify30Days,
                        tag = "toggle_alert_30d",
                        onCheckedChange = { onToggleAlertThreshold(30, it) }
                    )

                    HorizontalDivider()

                    Button(
                        onClick = {
                            if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            onCheckAlertsNow()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("alerts_check_now_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = IceBluePrimary)
                    ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Verificar e Enviar Alertas Agora")
                    }
                }
            }
        }

        // Default Operator Preference
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Person, contentDescription = null, tint = ColdNavy)
                        Text(
                            text = "Responsável Padrão pelo Recebimento",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = operatorDraft,
                            onValueChange = { operatorDraft = it },
                            label = { Text("Nome do operador") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("default_operator_input")
                        )
                        Button(
                            onClick = {
                                if (operatorDraft.isNotBlank()) {
                                    onSaveOperatorName(operatorDraft.trim())
                                }
                            },
                            enabled = operatorDraft.isNotBlank(),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("save_operator_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = ColdNavy)
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = "Salvar operador")
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    pendingRestoreFile?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingRestoreFile = null },
            title = { Text("Restaurar Backup do Drive?") },
            text = {
                Text("Os produtos e lotes de \"${file.name}\" serão importados e sincronizados com o estoque atual.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestoreFile = null
                        onRestoreBackup(file)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ColdNavy)
                ) {
                    Text("Confirmar Restauração")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreFile = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun AlertSwitchRow(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}
