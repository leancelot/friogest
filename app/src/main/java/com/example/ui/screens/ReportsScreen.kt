package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ExpiryClassifier
import com.example.data.model.ExpiryTier
import com.example.data.model.MeatBatch
import com.example.data.model.MovementType
import com.example.data.model.StockMovement
import com.example.ui.components.InternalCodeBadge
import com.example.ui.components.ThermalChip
import com.example.ui.components.expiryVisualStyle
import com.example.ui.theme.ColdNavy
import com.example.ui.theme.ExpiryCritical3dBg
import com.example.ui.theme.ExpiryExpiredBg
import com.example.ui.theme.IceBluePrimary
import com.example.ui.theme.MonoNumericLarge
import com.example.ui.theme.MonoNumericMedium
import com.example.ui.theme.SyncOnlineGreen
import com.example.ui.theme.TempAlertHot
import com.example.ui.viewmodel.ExpiryBucketSummary
import com.example.ui.viewmodel.InventoryDashboardData
import java.util.Locale

@Composable
fun ReportsScreen(
    data: InventoryDashboardData,
    csvBuilder: (List<MeatBatch>) -> String,
    onSelectTierInInventory: (ExpiryTier) -> Unit,
    onBatchClick: (MeatBatch) -> Unit,
    onUploadReportToDrive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val brLocale = Locale("pt", "BR")

    val riskTiers = setOf(
        ExpiryTier.EXPIRED,
        ExpiryTier.CRITICAL_3D,
        ExpiryTier.URGENT_7D,
        ExpiryTier.WARNING_15D
    )
    val kgAtRisk = data.expiryBuckets
        .filter { it.tier in riskTiers }
        .sumOf { it.totalKg }
    val batchesAtRisk = data.expiryBuckets
        .filter { it.tier in riskTiers }
        .sumOf { it.batchCount }
    val expiredKg = data.expiryBuckets
        .firstOrNull { it.tier == ExpiryTier.EXPIRED }
        ?.totalKg ?: 0.0
    val thermalAlerts = data.activeBatches.filter { it.hasThermalAlert() }
    val recentMovements = data.movements.take(20)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("reports_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Real-time Summary Header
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
                    Text(
                        text = "Relatório de Validades em Tempo Real",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SummaryStatBox(
                            label = "Em Risco (≤ 15d)",
                            value = String.format(brLocale, "%.1f kg", kgAtRisk),
                            sub = "$batchesAtRisk lote(s)",
                            accent = if (batchesAtRisk > 0) Color(0xFFFCA5A5) else Color(0xFF86EFAC),
                            modifier = Modifier.weight(1f)
                        )
                        SummaryStatBox(
                            label = "Já Vencido",
                            value = String.format(brLocale, "%.1f kg", expiredKg),
                            sub = "${data.expiryBuckets.firstOrNull { it.tier == ExpiryTier.EXPIRED }?.batchCount ?: 0} lote(s)",
                            accent = if (expiredKg > 0) Color(0xFFF87171) else Color(0xFF94A3B8),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val csv = csvBuilder(data.activeBatches)
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_SUBJECT, "Relatório de Validades FrioGest")
                                    putExtra(Intent.EXTRA_TEXT, csv)
                                }
                                context.startActivity(
                                    Intent.createChooser(sendIntent, "Compartilhar Relatório CSV")
                                )
                            },
                            enabled = data.activeBatches.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("reports_export_csv_btn"),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f))
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Exportar CSV", maxLines = 1)
                        }

                        Button(
                            onClick = onUploadReportToDrive,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("reports_drive_upload_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = IceBluePrimary,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Salvar no Drive", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Visual Expiry Distribution Chart
        item {
            ExpiryDistributionChartCard(
                buckets = data.expiryBuckets,
                onBucketClick = onSelectTierInInventory
            )
        }

        // Thermal Alerts Section
        if (thermalAlerts.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ExpiryCritical3dBg.copy(alpha = 0.08f)),
                    border = BorderStroke(1.5.dp, TempAlertHot.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Thermostat,
                                contentDescription = "Alerta térmico",
                                tint = TempAlertHot
                            )
                            Text(
                                text = "Ocorrências de Temperatura na Chegada (> 7,0 °C)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TempAlertHot,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        thermalAlerts.forEach { batch ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onBatchClick(batch) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            InternalCodeBadge(code = batch.internalCode)
                                            Text(
                                                text = batch.productName,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = "Lote ${batch.lotNumber} • Rec: ${batch.receivedBy}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    ThermalChip(tempCelsius = batch.arrivalTempCelsius)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Movement Audit Log Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.History, contentDescription = null, tint = ColdNavy)
                Text(
                    text = "Histórico de Movimentações (${data.movements.size})",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }

        if (recentMovements.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Nenhuma movimentação registrada ainda. Entradas e baixas aparecerão aqui em tempo real.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(recentMovements, key = { it.id }) { mov ->
                MovementAuditCard(movement = mov)
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun SummaryStatBox(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Color.White.copy(alpha = 0.10f),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFFCBD5E1)
            )
            Text(
                text = value,
                style = MonoNumericLarge,
                color = accent,
                maxLines = 1
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF94A3B8)
            )
        }
    }
}

@Composable
private fun ExpiryDistributionChartCard(
    buckets: List<ExpiryBucketSummary>,
    onBucketClick: (ExpiryTier) -> Unit
) {
    val maxKg = (buckets.maxOfOrNull { it.totalKg } ?: 0.0).coerceAtLeast(1.0)
    val brLocale = Locale("pt", "BR")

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
                Icon(Icons.Filled.Warning, contentDescription = null, tint = ExpiryExpiredBg)
                Text(
                    text = "Distribuição de Peso por Faixa de Validade",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            // Custom Compose Canvas Bar Chart
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .testTag("expiry_bar_chart")
            ) {
                val count = buckets.size.coerceAtLeast(1)
                val gap = 14.dp.toPx()
                val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(12f)
                val chartHeight = size.height - 8.dp.toPx()

                buckets.forEachIndexed { index, bucket ->
                    val ratio = (bucket.totalKg / maxKg).toFloat().coerceIn(0f, 1f)
                    val barHeight = if (bucket.totalKg > 0.0) (chartHeight * ratio).coerceAtLeast(10.dp.toPx()) else 4.dp.toPx()
                    val x = index * (barWidth + gap)
                    val y = size.height - barHeight
                    val barColor = when (bucket.tier) {
                        ExpiryTier.EXPIRED -> Color(0xFFB71C1C)
                        ExpiryTier.CRITICAL_3D -> Color(0xFFD32F2F)
                        ExpiryTier.URGENT_7D -> Color(0xFFE65100)
                        ExpiryTier.WARNING_15D -> Color(0xFFF9A825)
                        ExpiryTier.MONITOR_30D -> Color(0xFF0277BD)
                        ExpiryTier.SAFE -> Color(0xFF1B5E20)
                    }
                    drawRoundRect(
                        color = barColor.copy(alpha = 0.14f),
                        topLeft = Offset(x, 0f),
                        size = Size(barWidth, size.height),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                }
            }

            HorizontalDivider()

            buckets.forEach { bucket ->
                val visual = expiryVisualStyle(bucket.tier)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onBucketClick(bucket.tier) }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(color = visual.badgeBg, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = bucket.tier.shortBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = visual.badgeText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = "${bucket.batchCount} lote(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "${String.format(brLocale, "%.1f kg", bucket.totalKg)} • ${bucket.totalBoxes} cx • ${bucket.totalBales} fd",
                        style = MonoNumericMedium,
                        color = visual.onContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun MovementAuditCard(movement: StockMovement) {
    val isEntry = movement.movementTypeEnum == MovementType.ENTRY
    val accent = if (isEntry) SyncOnlineGreen else ExpiryCritical3dBg
    val brLocale = Locale("pt", "BR")

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = accent.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(
                    imageVector = if (isEntry) Icons.Filled.TrendingUp else Icons.Filled.TrendingDown,
                    contentDescription = movement.movementTypeEnum.labelPt,
                    tint = accent,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InternalCodeBadge(code = movement.internalCode)
                    Text(
                        text = movement.productName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${movement.reasonEnum.labelPt} • Lote ${movement.lotNumber} • ${movement.operatorName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (movement.notes.isNotBlank()) {
                    Text(
                        text = movement.notes,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                val sign = if (movement.deltaKg > 0) "+" else ""
                Text(
                    text = "$sign${String.format(brLocale, "%.1f", movement.deltaKg)} kg",
                    style = MonoNumericMedium,
                    color = accent
                )
                Text(
                    text = "${movement.deltaBoxes} cx • ${movement.deltaBales} fd",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = ExpiryClassifier.formatDateTimePtBr(movement.timestampMillis),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
