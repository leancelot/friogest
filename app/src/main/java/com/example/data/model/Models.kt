package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class MeatCategory(val labelPt: String) {
    BOVINO("Bovino"),
    SUINO("Suíno"),
    AVES("Aves"),
    EMBUTIDOS("Embutidos"),
    MIUDOS("Miúdos"),
    OUTROS("Outros");

    companion object {
        fun fromRaw(raw: String?): MeatCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BOVINO
    }
}

enum class MeasureUnit(val labelPt: String) {
    KG("Kg"),
    CAIXA("Caixa"),
    FARDO("Fardo");

    companion object {
        fun fromRaw(raw: String?): MeasureUnit =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: KG
    }
}

enum class BatchStatus(val labelPt: String) {
    ACTIVE("Em Estoque"),
    DEPLETED("Esgotado"),
    DISCARDED("Descartado");

    companion object {
        fun fromRaw(raw: String?): BatchStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ACTIVE
    }
}

enum class MovementType(val labelPt: String) {
    ENTRY("Entrada"),
    EXIT("Baixa");

    companion object {
        fun fromRaw(raw: String?): MovementType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ENTRY
    }
}

enum class MovementReason(val labelPt: String, val type: MovementType) {
    RECEBIMENTO("Recebimento Manual", MovementType.ENTRY),
    NFE_IMPORT("Importação NF-e", MovementType.ENTRY),
    VENDA("Venda / Balcão", MovementType.EXIT),
    DESOSSA("Desossa / Produção", MovementType.EXIT),
    PERDA("Perda / Descarte", MovementType.EXIT),
    AJUSTE("Ajuste de Inventário", MovementType.EXIT);

    companion object {
        fun fromRaw(raw: String?): MovementReason =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: RECEBIMENTO
    }
}

enum class ExpiryTier(
    val labelPt: String,
    val shortBadge: String,
    val thresholdDays: Int,
    val priorityOrder: Int
) {
    EXPIRED("Vencidos", "VENCIDO", 0, 0),
    CRITICAL_3D("Crítico ≤ 3 dias", "≤ 3 DIAS", 3, 1),
    URGENT_7D("Urgente ≤ 7 dias", "≤ 7 DIAS", 7, 2),
    WARNING_15D("Atenção ≤ 15 dias", "≤ 15 DIAS", 15, 3),
    MONITOR_30D("Monitorar ≤ 30 dias", "≤ 30 DIAS", 30, 4),
    SAFE("Seguro > 30 dias", "SEGURO", Int.MAX_VALUE, 5)
}

object ExpiryClassifier {
    private val ptBrLocale = Locale("pt", "BR")

    fun startOfDayMillis(timeMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = timeMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun daysUntilExpiry(expiryDateMillis: Long, nowMillis: Long = System.currentTimeMillis()): Int {
        val todayStart = startOfDayMillis(nowMillis)
        val expiryStart = startOfDayMillis(expiryDateMillis)
        val diffMillis = expiryStart - todayStart
        return TimeUnit.MILLISECONDS.toDays(diffMillis).toInt()
    }

    fun classify(expiryDateMillis: Long, nowMillis: Long = System.currentTimeMillis()): ExpiryTier {
        val days = daysUntilExpiry(expiryDateMillis, nowMillis)
        return when {
            days < 0 -> ExpiryTier.EXPIRED
            days <= 3 -> ExpiryTier.CRITICAL_3D
            days <= 7 -> ExpiryTier.URGENT_7D
            days <= 15 -> ExpiryTier.WARNING_15D
            days <= 30 -> ExpiryTier.MONITOR_30D
            else -> ExpiryTier.SAFE
        }
    }

    fun formatDaysRemaining(expiryDateMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val days = daysUntilExpiry(expiryDateMillis, nowMillis)
        return when {
            days < -1 -> "Vencido há ${-days}d"
            days == -1 -> "Venceu ontem"
            days == 0 -> "VENCE HOJE"
            days == 1 -> "Vence amanhã"
            else -> "${days} dias"
        }
    }

    fun formatDatePtBr(timeMillis: Long): String {
        if (timeMillis <= 0L) return "—"
        return SimpleDateFormat("dd/MM/yyyy", ptBrLocale).format(Date(timeMillis))
    }

    fun formatDateTimePtBr(timeMillis: Long): String {
        if (timeMillis <= 0L) return "—"
        return SimpleDateFormat("dd/MM/yyyy HH:mm", ptBrLocale).format(Date(timeMillis))
    }

    fun parseDateBrOrIso(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val patterns = listOf("yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy", "yyMMdd")
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, ptBrLocale).apply { isLenient = false }
                val date = sdf.parse(trimmed)
                if (date != null) return startOfDayMillis(date.time)
            } catch (_: Exception) {
            }
        }
        return null
    }
}

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val userId: String = "",
    val internalCode: String = "",
    val barcode: String = "",
    val name: String = "",
    val category: String = MeatCategory.BOVINO.name,
    val defaultUnit: String = MeasureUnit.KG.name,
    val idealTempMin: Double = -2.0,
    val idealTempMax: Double = 4.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: MeatCategory get() = MeatCategory.fromRaw(category)
    val defaultUnitEnum: MeasureUnit get() = MeasureUnit.fromRaw(defaultUnit)
}

@Keep
@IgnoreExtraProperties
data class MeatBatch(
    @DocumentId val id: String = "",
    val userId: String = "",
    val productId: String = "",
    val productName: String = "",
    val internalCode: String = "",
    val productBarcode: String = "",
    val boxTrackingCode: String = "",
    val lotNumber: String = "",
    val expiryDateMillis: Long = 0L,
    val arrivalTempCelsius: Double = 2.0,
    val weightKg: Double = 0.0,
    val initialWeightKg: Double = 0.0,
    val boxCount: Long = 0L,
    val initialBoxCount: Long = 0L,
    val baleCount: Long = 0L,
    val initialBaleCount: Long = 0L,
    val receivedBy: String = "",
    val receivedAtMillis: Long = 0L,
    val supplierName: String = "",
    val invoiceNumber: String = "",
    val status: String = BatchStatus.ACTIVE.name,
    val notifiedThresholds: List<Long> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val statusEnum: BatchStatus get() = BatchStatus.fromRaw(status)

    fun expiryTier(nowMillis: Long = System.currentTimeMillis()): ExpiryTier =
        ExpiryClassifier.classify(expiryDateMillis, nowMillis)

    fun daysRemaining(nowMillis: Long = System.currentTimeMillis()): Int =
        ExpiryClassifier.daysUntilExpiry(expiryDateMillis, nowMillis)

    fun hasThermalAlert(maxSafeTemp: Double = 7.0): Boolean = arrivalTempCelsius > maxSafeTemp
}

@Keep
@IgnoreExtraProperties
data class StockMovement(
    @DocumentId val id: String = "",
    val userId: String = "",
    val batchId: String = "",
    val productId: String = "",
    val productName: String = "",
    val internalCode: String = "",
    val lotNumber: String = "",
    val movementType: String = MovementType.ENTRY.name,
    val reason: String = MovementReason.RECEBIMENTO.name,
    val deltaKg: Double = 0.0,
    val deltaBoxes: Long = 0L,
    val deltaBales: Long = 0L,
    val operatorName: String = "",
    val notes: String = "",
    val timestampMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val movementTypeEnum: MovementType get() = MovementType.fromRaw(movementType)
    val reasonEnum: MovementReason get() = MovementReason.fromRaw(reason)
}

enum class SyncConnectionState {
    ONLINE_SYNCED,
    SYNCING_PENDING,
    OFFLINE_LOCAL
}

data class SyncMetadataUi(
    val hasPendingWrites: Boolean = false,
    val fromCache: Boolean = false,
    val deviceOnline: Boolean = true,
    val localOnly: Boolean = false
) {
    val state: SyncConnectionState
        get() = when {
            localOnly || !deviceOnline -> SyncConnectionState.OFFLINE_LOCAL
            hasPendingWrites -> SyncConnectionState.SYNCING_PENDING
            else -> SyncConnectionState.ONLINE_SYNCED
        }
}

data class DraftImportItem(
    val localKey: String,
    val productName: String,
    val internalCode: String,
    val barcode: String,
    val boxTrackingCode: String = "",
    val lotNumber: String,
    val expiryDateMillis: Long,
    val weightKg: Double,
    val boxCount: Long,
    val baleCount: Long,
    val arrivalTempCelsius: Double = 2.0,
    val supplierName: String = "",
    val invoiceNumber: String = "",
    val category: MeatCategory = MeatCategory.BOVINO,
    val selected: Boolean = true
)
