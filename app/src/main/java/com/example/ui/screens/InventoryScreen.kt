package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.BatchStatus
import com.example.data.model.ExpiryClassifier
import com.example.data.model.ExpiryTier
import com.example.data.model.MeatBatch
import com.example.data.model.MeatCategory
import com.example.data.model.MovementReason
import com.example.data.model.MovementType
import com.example.data.model.StockMovement
import com.example.ui.components.BatchUrgencyCard
import com.example.ui.components.EmptyColdRoomPlaceholder
import com.example.ui.components.InternalCodeBadge
import com.example.ui.components.ThermalChip
import com.example.ui.components.expiryVisualStyle
import com.example.ui.theme.ColdNavy
import com.example.ui.theme.IceBluePrimary
import com.example.ui.theme.MonoNumericMedium
import com.example.ui.viewmodel.InventoryDashboardData
import java.util.Locale

@Composable
fun InventoryScreen(
    data: InventoryDashboardData,
    searchQuery: String,
    selectedCategory: MeatCategory?,
    selectedExpiryTier: ExpiryTier?,
    includeDepleted: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (MeatCategory?) -> Unit,
    onSelectExpiryTier: (ExpiryTier?) -> Unit,
    onToggleIncludeDepleted: (Boolean) -> Unit,
    onOpenScannerSearch: () -> Unit,
    onOpenManualEntry: () -> Unit,
    onBatchClick: (MeatBatch) -> Unit,
    onQuickExit: (MeatBatch) -> Unit,
    modifier: Modifier = Modifier
) {
    val fefoIdsByProduct = data.activeBatches
        .groupBy { it.internalCode }
        .mapNotNull { (_, list) -> list.minByOrNull { it.expiryDateMillis }?.id }
        .toSet()

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("inventory_screen")
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inventory_search_input"),
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.Search, contentDescription = "Buscar")
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchQueryChange("") },
                                    modifier = Modifier.testTag("inventory_clear_search")
                                ) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Limpar busca")
                                }
                            }
                            IconButton(
                                onClick = onOpenScannerSearch,
                                modifier = Modifier.testTag("inventory_scan_search_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCodeScanner,
                                    contentDescription = stringResource(R.string.cd_scan_barcode),
                                    tint = IceBluePrimary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )

                // Expiry urgency filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedExpiryTier == null,
                        onClick = { onSelectExpiryTier(null) },
                        label = { Text("Todas validades") }
                    )
                    ExpiryTier.entries.forEach { tier ->
                        val visual = expiryVisualStyle(tier)
                        val selected = selectedExpiryTier == tier
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectExpiryTier(if (selected) null else tier) },
                            label = { Text(tier.shortBadge) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = visual.badgeBg,
                                selectedLabelColor = visual.badgeText
                            )
                        )
                    }
                }

                // Category filter chips + Depleted toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { onSelectCategory(null) },
                        label = { Text("Todas carnes") }
                    )
                    MeatCategory.entries.forEach { cat ->
                        val selected = selectedCategory == cat
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCategory(if (selected) null else cat) },
                            label = { Text(cat.labelPt) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${data.filteredBatches.size} lote(s) encontrados",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Mostrar esgotados",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Switch(
                            checked = includeDepleted,
                            onCheckedChange = onToggleIncludeDepleted
                        )
                    }
                }
            }
        }

        if (data.filteredBatches.isEmpty()) {
            EmptyColdRoomPlaceholder(
                title = "Nenhum lote encontrado",
                subtitle = if (searchQuery.isNotBlank() || selectedCategory != null || selectedExpiryTier != null) {
                    "Tente limpar os filtros ou cadastrar uma nova entrada."
                } else {
                    "Cadastre produtos manualmente ou importe uma NF-e."
                },
                actionLabel = "Nova Entrada Manual",
                onAction = onOpenManualEntry
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(data.filteredBatches, key = { it.id }) { batch ->
                    BatchUrgencyCard(
                        batch = batch,
                        isFefoRecommended = fefoIdsByProduct.contains(batch.id),
                        onClick = { onBatchClick(batch) },
                        onQuickExit = { onQuickExit(batch) }
                    )
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }
}

@Composable
fun BatchDetailAndExitDialog(
    batch: MeatBatch,
    movements: List<StockMovement>,
    defaultOperatorName: String,
    initialOpenExitTab: Boolean,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirmExit: (
        removeKg: Double,
        removeBoxes: Long,
        removeBales: Long,
        reason: MovementReason,
        operatorName: String,
        notes: String
    ) -> Unit,
    onDeleteBatch: () -> Unit
) {
    var showExitForm by remember { mutableStateOf(initialOpenExitTab) }
    var kgInput by remember { mutableStateOf("") }
    var boxesInput by remember { mutableStateOf("") }
    var balesInput by remember { mutableStateOf("") }
    var selectedReason by remember { mutableStateOf(MovementReason.VENDA) }
    var operatorName by remember { mutableStateOf(defaultOperatorName) }
    var notes by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    val visual = expiryVisualStyle(batch.expiryTier())
    val batchMovements = movements.filter { it.batchId == batch.id }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InternalCodeBadge(code = batch.internalCode)
                    Surface(color = visual.badgeBg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = "${visual.let { batch.expiryTier().shortBadge }} • ${ExpiryClassifier.formatDaysRemaining(batch.expiryDateMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = visual.badgeText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Text(
                    text = batch.productName,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (showExitForm) "Registrar Baixa do Lote" else "Detalhes & Rastreio",
                        style = MaterialTheme.typography.titleSmall,
                        color = IceBluePrimary
                    )
                    if (batch.statusEnum == BatchStatus.ACTIVE) {
                        TextButton(onClick = { showExitForm = !showExitForm }) {
                            Text(if (showExitForm) "Ver Detalhes" else "Dar Baixa")
                        }
                    }
                }

                if (!showExitForm) {
                    DetailRow("Lote", batch.lotNumber)
                    DetailRow("Validade", ExpiryClassifier.formatDatePtBr(batch.expiryDateMillis))
                    DetailRow(
                        "Saldo Atual",
                        "${String.format(Locale("pt", "BR"), "%.2f", batch.weightKg)} kg • ${batch.boxCount} cx • ${batch.baleCount} fd"
                    )
                    DetailRow(
                        "Recebido Inicial",
                        "${String.format(Locale("pt", "BR"), "%.2f", batch.initialWeightKg)} kg • ${batch.initialBoxCount} cx • ${batch.initialBaleCount} fd"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Temp. Chegada", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ThermalChip(tempCelsius = batch.arrivalTempCelsius)
                    }
                    DetailRow("Quem Recebeu", batch.receivedBy)
                    DetailRow("Data Recebimento", ExpiryClassifier.formatDateTimePtBr(batch.receivedAtMillis))
                    if (batch.productBarcode.isNotBlank()) DetailRow("Cód. Barras Carne", batch.productBarcode)
                    if (batch.boxTrackingCode.isNotBlank()) DetailRow("Rastreio Caixa", batch.boxTrackingCode)
                    if (batch.supplierName.isNotBlank()) DetailRow("Frigorífico", batch.supplierName)
                    if (batch.invoiceNumber.isNotBlank()) DetailRow("Nota Fiscal", batch.invoiceNumber)

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Histórico do Lote (${batchMovements.size})", style = MaterialTheme.typography.titleSmall)
                    if (batchMovements.isEmpty()) {
                        Text(
                            text = "Nenhuma movimentação registrada.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        batchMovements.take(6).forEach { mov ->
                            val sign = if (mov.movementTypeEnum == MovementType.ENTRY) "+" else ""
                            Text(
                                text = "• ${mov.reasonEnum.labelPt}: ${sign}${String.format(Locale("pt", "BR"), "%.1f", mov.deltaKg)} kg | ${mov.deltaBoxes} cx | ${mov.deltaBales} fd (${mov.operatorName})",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                } else {
                    // Stock Exit Form
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Disponível: ${String.format(Locale("pt", "BR"), "%.1f", batch.weightKg)} kg • ${batch.boxCount} cx • ${batch.baleCount} fd",
                                style = MonoNumericMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    kgInput = if (batch.weightKg > 0) String.format(Locale.US, "%.2f", batch.weightKg) else ""
                                    boxesInput = if (batch.boxCount > 0) batch.boxCount.toString() else ""
                                    balesInput = if (batch.baleCount > 0) batch.baleCount.toString() else ""
                                }
                            ) {
                                Text("Total")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            MovementReason.VENDA,
                            MovementReason.DESOSSA,
                            MovementReason.PERDA,
                            MovementReason.AJUSTE
                        ).forEach { reason ->
                            FilterChip(
                                selected = selectedReason == reason,
                                onClick = { selectedReason = reason },
                                label = { Text(reason.labelPt) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = kgInput,
                            onValueChange = { kgInput = it },
                            label = { Text("Kg") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("exit_kg_input")
                        )
                        OutlinedTextField(
                            value = boxesInput,
                            onValueChange = { boxesInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Caixas") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.8f)
                                .testTag("exit_boxes_input")
                        )
                        OutlinedTextField(
                            value = balesInput,
                            onValueChange = { balesInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Fardos") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.8f)
                                .testTag("exit_bales_input")
                        )
                    }

                    OutlinedTextField(
                        value = operatorName,
                        onValueChange = { operatorName = it },
                        label = { Text("Responsável pela baixa") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Observação (opcional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (localError != null) {
                    Text(
                        text = localError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            if (showExitForm) {
                Button(
                    enabled = !isSaving,
                    onClick = {
                        val kg = kgInput.replace(",", ".").toDoubleOrNull() ?: 0.0
                        val cx = boxesInput.toLongOrNull() ?: 0L
                        val fd = balesInput.toLongOrNull() ?: 0L
                        if (kg <= 0.0 && cx <= 0L && fd <= 0L) {
                            localError = "Informe kg, caixas ou fardos para dar baixa."
                        } else if (kg > batch.weightKg + 0.001 || cx > batch.boxCount || fd > batch.baleCount) {
                            localError = "Quantidade informada maior que o saldo do lote."
                        } else if (operatorName.isBlank()) {
                            localError = "Informe quem realizou a baixa."
                        } else {
                            localError = null
                            onConfirmExit(kg, cx, fd, selectedReason, operatorName, notes)
                        }
                    },
                    modifier = Modifier.testTag("confirm_exit_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = ColdNavy)
                ) {
                    Text(if (isSaving) "Salvando..." else "Confirmar Baixa")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Fechar")
                }
            }
        },
        dismissButton = {
            if (!showExitForm) {
                OutlinedButton(
                    onClick = onDeleteBatch,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "Excluir lote", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Excluir")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Cancelar")
                }
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
