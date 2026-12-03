package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Output
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ExpiryClassifier
import com.example.data.model.ExpiryTier
import com.example.data.model.MeatBatch
import com.example.data.model.SyncConnectionState
import com.example.data.model.SyncMetadataUi
import com.example.ui.theme.ColdNavy
import com.example.ui.theme.ExpiryCritical3dBg
import com.example.ui.theme.ExpiryCritical3dContainer
import com.example.ui.theme.ExpiryCritical3dOnContainer
import com.example.ui.theme.ExpiryExpiredBg
import com.example.ui.theme.ExpiryExpiredContainer
import com.example.ui.theme.ExpiryMonitor30dBg
import com.example.ui.theme.ExpiryMonitor30dContainer
import com.example.ui.theme.ExpiryMonitor30dOnContainer
import com.example.ui.theme.ExpirySafeBg
import com.example.ui.theme.ExpirySafeContainer
import com.example.ui.theme.ExpirySafeOnContainer
import com.example.ui.theme.ExpiryUrgent7dBg
import com.example.ui.theme.ExpiryUrgent7dContainer
import com.example.ui.theme.ExpiryUrgent7dOnContainer
import com.example.ui.theme.ExpiryWarning15dBg
import com.example.ui.theme.ExpiryWarning15dContainer
import com.example.ui.theme.ExpiryWarning15dOnBg
import com.example.ui.theme.MonoCodeBadge
import com.example.ui.theme.MonoNumericMedium
import com.example.ui.theme.SyncOfflineAmber
import com.example.ui.theme.SyncOnlineGreen
import com.example.ui.theme.SyncPendingBlue
import com.example.ui.theme.TempAlertHot
import com.example.ui.theme.TempColdOk
import java.util.Locale

data class TierVisualStyle(
    val stripeColor: Color,
    val badgeBg: Color,
    val badgeText: Color,
    val cardContainer: Color,
    val onContainer: Color,
    val icon: ImageVector
)

fun expiryVisualStyle(tier: ExpiryTier): TierVisualStyle = when (tier) {
    ExpiryTier.EXPIRED -> TierVisualStyle(
        stripeColor = ExpiryExpiredBg,
        badgeBg = ExpiryExpiredBg,
        badgeText = Color.White,
        cardContainer = ExpiryExpiredContainer,
        onContainer = ExpiryExpiredBg,
        icon = Icons.Filled.Error
    )
    ExpiryTier.CRITICAL_3D -> TierVisualStyle(
        stripeColor = ExpiryCritical3dBg,
        badgeBg = ExpiryCritical3dBg,
        badgeText = Color.White,
        cardContainer = ExpiryCritical3dContainer,
        onContainer = ExpiryCritical3dOnContainer,
        icon = Icons.Filled.Warning
    )
    ExpiryTier.URGENT_7D -> TierVisualStyle(
        stripeColor = ExpiryUrgent7dBg,
        badgeBg = ExpiryUrgent7dBg,
        badgeText = Color.White,
        cardContainer = ExpiryUrgent7dContainer,
        onContainer = ExpiryUrgent7dOnContainer,
        icon = Icons.Filled.Warning
    )
    ExpiryTier.WARNING_15D -> TierVisualStyle(
        stripeColor = ExpiryWarning15dBg,
        badgeBg = ExpiryWarning15dBg,
        badgeText = ExpiryWarning15dOnBg,
        cardContainer = ExpiryWarning15dContainer,
        onContainer = ExpiryWarning15dOnBg,
        icon = Icons.Filled.Schedule
    )
    ExpiryTier.MONITOR_30D -> TierVisualStyle(
        stripeColor = ExpiryMonitor30dBg,
        badgeBg = ExpiryMonitor30dBg,
        badgeText = Color.White,
        cardContainer = ExpiryMonitor30dContainer,
        onContainer = ExpiryMonitor30dOnContainer,
        icon = Icons.Filled.Schedule
    )
    ExpiryTier.SAFE -> TierVisualStyle(
        stripeColor = ExpirySafeBg,
        badgeBg = ExpirySafeBg,
        badgeText = Color.White,
        cardContainer = ExpirySafeContainer,
        onContainer = ExpirySafeOnContainer,
        icon = Icons.Filled.CheckCircle
    )
}

@Composable
fun SyncStatusPill(
    syncMetadata: SyncMetadataUi,
    modifier: Modifier = Modifier
) {
    val (bg, icon, text) = when (syncMetadata.state) {
        SyncConnectionState.ONLINE_SYNCED -> Triple(
            SyncOnlineGreen,
            Icons.Filled.CloudDone,
            "Online • Sincronizado"
        )
        SyncConnectionState.SYNCING_PENDING -> Triple(
            SyncPendingBlue,
            Icons.Filled.CloudSync,
            "Sincronizando pendências..."
        )
        SyncConnectionState.OFFLINE_LOCAL -> Triple(
            SyncOfflineAmber,
            Icons.Filled.CloudOff,
            "Offline • Salvo no aparelho"
        )
    }

    Surface(
        modifier = modifier.testTag("sync_status_pill"),
        color = bg.copy(alpha = 0.16f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, bg.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                tint = bg,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = bg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun InternalCodeBadge(
    code: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = ColdNavy,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = code.ifBlank { "S/CÓD" },
            style = MonoCodeBadge,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}

@Composable
fun ThermalChip(
    tempCelsius: Double,
    modifier: Modifier = Modifier
) {
    val isHot = tempCelsius > 7.0
    val color = if (isHot) TempAlertHot else TempColdOk
    val bg = color.copy(alpha = 0.12f)
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (isHot) Icons.Filled.Thermostat else Icons.Filled.AcUnit,
                contentDescription = if (isHot) "Temperatura acima do ideal" else "Temperatura segura",
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = String.format(Locale("pt", "BR"), "%.1f°C", tempCelsius),
                style = MonoCodeBadge,
                color = color
            )
        }
    }
}

@Composable
fun BatchUrgencyCard(
    batch: MeatBatch,
    isFefoRecommended: Boolean,
    onClick: () -> Unit,
    onQuickExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = batch.expiryTier()
    val visual = expiryVisualStyle(tier)
    val daysText = ExpiryClassifier.formatDaysRemaining(batch.expiryDateMillis)
    val dateText = ExpiryClassifier.formatDatePtBr(batch.expiryDateMillis)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("batch_card_${batch.id}")
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.5.dp, visual.stripeColor.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // Bold high-visibility urgency left stripe
            Box(
                modifier = Modifier
                    .width(9.dp)
                    .fillMaxHeight()
                    .background(visual.stripeColor)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InternalCodeBadge(code = batch.internalCode)
                        if (isFefoRecommended) {
                            Surface(
                                color = Color(0xFF0F766E),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "FEFO",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    // Strong high-contrast expiry pill
                    Surface(
                        color = visual.badgeBg,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = visual.icon,
                                contentDescription = tier.labelPt,
                                tint = visual.badgeText,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "${tier.shortBadge} • $daysText",
                                style = MaterialTheme.typography.labelSmall,
                                color = visual.badgeText
                            )
                        }
                    }
                }

                Text(
                    text = batch.productName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Quantity & Temperature metrics row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = visual.cardContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (batch.weightKg > 0.0) {
                                Text(
                                    text = String.format(Locale("pt", "BR"), "%.1f kg", batch.weightKg),
                                    style = MonoNumericMedium,
                                    color = visual.onContainer
                                )
                            }
                            if (batch.boxCount > 0L) {
                                Text(
                                    text = "${batch.boxCount} cx",
                                    style = MonoNumericMedium,
                                    color = visual.onContainer
                                )
                            }
                            if (batch.baleCount > 0L) {
                                Text(
                                    text = "${batch.baleCount} fd",
                                    style = MonoNumericMedium,
                                    color = visual.onContainer
                                )
                            }
                        }
                    }
                    ThermalChip(tempCelsius = batch.arrivalTempCelsius)
                }

                // Lot, expiry date, receiver & quick exit action
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Lote ${batch.lotNumber} • Val: $dateText",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val supplierLabel = if (batch.supplierName.isNotBlank()) " • ${batch.supplierName}" else ""
                        Text(
                            text = "Rec: ${batch.receivedBy} (${ExpiryClassifier.formatDatePtBr(batch.receivedAtMillis)})$supplierLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (batch.boxTrackingCode.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCode2,
                                    contentDescription = "Rastreio da caixa",
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Caixa: ${batch.boxTrackingCode}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = onQuickExit,
                        modifier = Modifier.testTag("quick_exit_${batch.id}"),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ColdNavy,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Output,
                            contentDescription = "Dar baixa",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Baixa", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyColdRoomPlaceholder(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_freezer),
            contentDescription = stringResource(R.string.cd_empty_freezer),
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(170.dp)
                .clip(RoundedCornerShape(18.dp)),
            contentScale = ContentScale.Crop
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionLabel != null && onAction != null) {
            Button(
                onClick = onAction,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("empty_state_action_button")
            ) {
                Text(actionLabel)
            }
        }
    }
}
