package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ExpiryTier
import com.example.data.model.MeatBatch
import com.example.ui.components.BatchUrgencyCard
import com.example.ui.components.EmptyColdRoomPlaceholder
import com.example.ui.components.SyncStatusPill
import com.example.ui.components.expiryVisualStyle
import com.example.ui.theme.ColdNavy
import com.example.ui.theme.IceBluePrimary
import com.example.ui.theme.MonoNumericLarge
import com.example.ui.theme.MonoNumericMedium
import com.example.ui.theme.TempAlertHot
import com.example.ui.viewmodel.ExpiryBucketSummary
import com.example.ui.viewmodel.InventoryDashboardData
import java.util.Locale

@Composable
fun DashboardScreen(
    data: InventoryDashboardData,
    onSelectTier: (ExpiryTier) -> Unit,
    onOpenManualEntry: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenImportNfe: () -> Unit,
    onOpenInventorySearch: () -> Unit,
    onBatchClick: (MeatBatch) -> Unit,
    onQuickExit: (MeatBatch) -> Unit,
    modifier: Modifier = Modifier
) {
    val fefoIdsByProduct = data.activeBatches
        .groupBy { it.internalCode }
        .mapNotNull { (_, list) -> list.minByOrNull { it.expiryDateMillis }?.id }
        .toSet()

    val priorityBatches = data.activeBatches.take(10)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header status card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ColdNavy),
                shape = RoundedCornerShape(22.dp),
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
                                text = "Câmara Fria em Tempo Real",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White
                            )
                            Text(
                                text = "Operador: ${data.preferences.defaultOperatorName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        SyncStatusPill(syncMetadata = data.syncMetadata)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricTile(
                            label = "Peso Ativo",
                            value = String.format(Locale("pt", "BR"), "%.1f kg", data.totalActiveKg),
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "Caixas",
                            value = data.totalActiveBoxes.toString(),
                            modifier = Modifier.weight(0.7f)
                        )
                        MetricTile(
                            label = "Fardos",
                            value = data.totalActiveBales.toString(),
                            modifier = Modifier.weight(0.7f)
                        )
                    }

                    if (data.thermalAlertCount > 0) {
                        Surface(
                            color = TempAlertHot,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Thermostat,
                                    contentDescription = "Alerta térmico",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${data.thermalAlertCount} lote(s) chegaram acima de 7,0°C",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Actions Row (Large glove-friendly buttons)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Ações Rápidas",
                    style = MaterialTheme.typography.titleLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionButton(
                        icon = Icons.Filled.QrCodeScanner,
                        label = "Escanear Código",
                        containerColor = IceBluePrimary,
                        contentColor = Color.White,
                        onClick = onOpenScanner,
                        tag = "dash_btn_scan",
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionButton(
                        icon = Icons.Filled.ReceiptLong,
                        label = "Importar NF-e",
                        containerColor = ColdNavy,
                        contentColor = Color.White,
                        onClick = onOpenImportNfe,
                        tag = "dash_btn_nfe",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionButton(
                        icon = Icons.Filled.AddBox,
                        label = "Entrada Manual",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = ColdNavy,
                        onClick = onOpenManualEntry,
                        tag = "dash_btn_manual",
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionButton(
                        icon = Icons.Filled.Search,
                        label = "Buscar Estoque",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = ColdNavy,
                        onClick = onOpenInventorySearch,
                        tag = "dash_btn_search",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // High-Contrast Expiry Urgency Matrix (3, 7, 15, 30 days + Expired + Safe)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Semáforo de Validades (Toque para Filtrar)",
                    style = MaterialTheme.typography.titleLarge
                )
                val rows = data.expiryBuckets.chunked(2)
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { bucket ->
                            ExpiryUrgencyTile(
                                bucket = bucket,
                                onClick = { onSelectTier(bucket.tier) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Priority FEFO List
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Prioridade de Saída (FEFO)",
                    style = MaterialTheme.typography.titleLarge
                )
                if (data.activeBatches.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = onOpenInventorySearch,
                        modifier = Modifier.height(40.dp)
                    ) {
                        Text("Ver todos (${data.activeBatches.size})")
                    }
                }
            }
        }

        if (priorityBatches.isEmpty()) {
            item {
                EmptyColdRoomPlaceholder(
                    title = "Câmara fria sem lotes ativos",
                    subtitle = "Escaneie uma caixa, importe uma NF-e ou cadastre um corte manualmente para começar.",
                    actionLabel = "Registrar Primeira Entrada",
                    onAction = onOpenManualEntry
                )
            }
        } else {
            items(priorityBatches, key = { it.id }) { batch ->
                BatchUrgencyCard(
                    batch = batch,
                    isFefoRecommended = fefoIdsByProduct.contains(batch.id),
                    onClick = { onBatchClick(batch) },
                    onQuickExit = { onQuickExit(batch) }
                )
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Color.White.copy(alpha = 0.10f),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFCBD5E1)
            )
            Text(
                text = value,
                style = MonoNumericMedium,
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun QuickActionButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .height(54.dp)
            .testTag(tag),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ExpiryUrgencyTile(
    bucket: ExpiryBucketSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visual = expiryVisualStyle(bucket.tier)
    Card(
        modifier = modifier
            .testTag("urgency_tile_${bucket.tier.name}")
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = visual.cardContainer),
        border = BorderStroke(2.dp, visual.stripeColor),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = visual.badgeBg,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = bucket.tier.shortBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = visual.badgeText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Icon(
                    imageVector = visual.icon,
                    contentDescription = bucket.tier.labelPt,
                    tint = visual.stripeColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "${bucket.batchCount} lotes",
                    style = MonoNumericLarge,
                    color = visual.onContainer
                )
                Text(
                    text = String.format(Locale("pt", "BR"), "%.1f kg", bucket.totalKg),
                    style = MonoNumericMedium,
                    color = visual.onContainer
                )
            }
        }
    }
}
