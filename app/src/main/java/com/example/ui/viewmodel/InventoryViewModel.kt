package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.BatchStatus
import com.example.data.model.DraftImportItem
import com.example.data.model.ExpiryTier
import com.example.data.model.MeatBatch
import com.example.data.model.MeatCategory
import com.example.data.model.MeasureUnit
import com.example.data.model.MovementReason
import com.example.data.model.Product
import com.example.data.model.StockMovement
import com.example.data.model.SyncMetadataUi
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.repository.InventoryRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class ExpiryBucketSummary(
    val tier: ExpiryTier,
    val batchCount: Int,
    val totalKg: Double,
    val totalBoxes: Long,
    val totalBales: Long
)

data class InventoryDashboardData(
    val products: List<Product>,
    val activeBatches: List<MeatBatch>,
    val allBatches: List<MeatBatch>,
    val filteredBatches: List<MeatBatch>,
    val movements: List<StockMovement>,
    val expiryBuckets: List<ExpiryBucketSummary>,
    val totalActiveKg: Double,
    val totalActiveBoxes: Long,
    val totalActiveBales: Long,
    val thermalAlertCount: Int,
    val syncMetadata: SyncMetadataUi,
    val preferences: AppPreferences
)

class InventoryViewModel(
    private val repository: InventoryRepository,
    private val prefsRepository: AppPreferencesRepository,
    private val currentUserId: String,
    private val onTriggerExpiryWorker: () -> Unit
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<MeatCategory?>(null)
    val selectedCategory: StateFlow<MeatCategory?> = _selectedCategory.asStateFlow()

    private val _selectedExpiryTier = MutableStateFlow<ExpiryTier?>(null)
    val selectedExpiryTier: StateFlow<ExpiryTier?> = _selectedExpiryTier.asStateFlow()

    private val _includeDepleted = MutableStateFlow(false)
    val includeDepleted: StateFlow<Boolean> = _includeDepleted.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val filterFlow = combine(
        _searchQuery,
        _selectedCategory,
        _selectedExpiryTier,
        _includeDepleted
    ) { query, cat, tier, showDepleted ->
        FilterParams(query, cat, tier, showDepleted)
    }

    private val dataStreamsFlow = combine(
        repository.observeProducts(currentUserId),
        repository.observeBatchesWithMetadata(currentUserId),
        repository.observeMovements(currentUserId),
        repository.observeSyncMetadata(currentUserId),
        prefsRepository.preferencesFlow
    ) { products, batchRes, movements, syncMeta, prefs ->
        RawStreamsBundle(products, batchRes.batches, movements, syncMeta, prefs)
    }

    val uiState: StateFlow<UiState<InventoryDashboardData>> = combine(
        dataStreamsFlow,
        filterFlow
    ) { bundle, filter ->
        val now = System.currentTimeMillis()
        val productsMap = bundle.products.associateBy { it.id }
        val activeBatches = bundle.batches
            .filter { it.statusEnum == BatchStatus.ACTIVE && (it.weightKg > 0.0 || it.boxCount > 0L || it.baleCount > 0L) }
            .sortedBy { it.expiryDateMillis }

        val buckets = ExpiryTier.entries.map { tier ->
            val matching = activeBatches.filter { it.expiryTier(now) == tier }
            ExpiryBucketSummary(
                tier = tier,
                batchCount = matching.size,
                totalKg = matching.sumOf { it.weightKg },
                totalBoxes = matching.sumOf { it.boxCount },
                totalBales = matching.sumOf { it.baleCount }
            )
        }

        val queryLower = filter.query.trim().lowercase()
        val baseBatches = if (filter.includeDepleted) bundle.batches else activeBatches
        val filtered = baseBatches.filter { batch ->
            val matchesQuery = if (queryLower.isEmpty()) {
                true
            } else {
                batch.productName.lowercase().contains(queryLower) ||
                    batch.internalCode.lowercase().contains(queryLower) ||
                    batch.productBarcode.lowercase().contains(queryLower) ||
                    batch.boxTrackingCode.lowercase().contains(queryLower) ||
                    batch.lotNumber.lowercase().contains(queryLower) ||
                    batch.supplierName.lowercase().contains(queryLower)
            }
            val prodCat = productsMap[batch.productId]?.categoryEnum
            val matchesCategory = filter.category == null || prodCat == filter.category
            val matchesTier = filter.tier == null || batch.expiryTier(now) == filter.tier
            matchesQuery && matchesCategory && matchesTier
        }

        InventoryDashboardData(
            products = bundle.products,
            activeBatches = activeBatches,
            allBatches = bundle.batches,
            filteredBatches = filtered,
            movements = bundle.movements,
            expiryBuckets = buckets,
            totalActiveKg = activeBatches.sumOf { it.weightKg },
            totalActiveBoxes = activeBatches.sumOf { it.boxCount },
            totalActiveBales = activeBatches.sumOf { it.baleCount },
            thermalAlertCount = activeBatches.count { it.hasThermalAlert() },
            syncMetadata = bundle.syncMeta,
            preferences = bundle.prefs
        )
    }
        .map<InventoryDashboardData, UiState<InventoryDashboardData>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Erro ao observar estoque", rootError)
            emit(UiState.Error(rootError.message ?: "Falha ao carregar estoque da câmara fria."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectCategory(category: MeatCategory?) {
        _selectedCategory.value = category
    }

    fun selectExpiryTier(tier: ExpiryTier?) {
        _selectedExpiryTier.value = tier
    }

    fun toggleIncludeDepleted(show: Boolean) {
        _includeDepleted.value = show
    }

    fun clearMessage() {
        _actionMessage.value = null
    }

    fun findProductByCodeOrBarcode(codeOrBarcode: String, products: List<Product>): Product? {
        val clean = codeOrBarcode.trim()
        if (clean.isEmpty()) return null
        return products.firstOrNull {
            it.barcode.equals(clean, ignoreCase = true) ||
                it.internalCode.equals(clean, ignoreCase = true)
        }
    }

    fun registerEntry(
        productId: String?,
        productName: String,
        internalCode: String,
        productBarcode: String,
        boxTrackingCode: String,
        lotNumber: String,
        expiryDateMillis: Long,
        arrivalTempCelsius: Double,
        weightKg: Double,
        boxCount: Long,
        baleCount: Long,
        receivedBy: String,
        receivedAtMillis: Long,
        supplierName: String,
        invoiceNumber: String,
        category: MeatCategory,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val res = repository.registerBatchEntry(
                userId = currentUserId,
                productId = productId,
                productName = productName,
                internalCode = internalCode,
                productBarcode = productBarcode,
                boxTrackingCode = boxTrackingCode,
                lotNumber = lotNumber,
                expiryDateMillis = expiryDateMillis,
                arrivalTempCelsius = arrivalTempCelsius,
                weightKg = weightKg,
                boxCount = boxCount,
                baleCount = baleCount,
                receivedBy = receivedBy,
                receivedAtMillis = receivedAtMillis,
                supplierName = supplierName,
                invoiceNumber = invoiceNumber,
                category = category
            )
            _isSaving.value = false
            res.onSuccess {
                prefsRepository.setOperatorName(receivedBy)
                onTriggerExpiryWorker()
                _actionMessage.value = "Entrada registrada na câmara fria!"
                onSuccess()
            }.onFailure { e ->
                _actionMessage.value = e.localizedMessage ?: "Erro ao salvar entrada."
            }
        }
    }

    fun registerExit(
        batch: MeatBatch,
        removeKg: Double,
        removeBoxes: Long,
        removeBales: Long,
        reason: MovementReason,
        operatorName: String,
        notes: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val res = repository.registerStockExit(
                userId = currentUserId,
                batch = batch,
                removeKg = removeKg,
                removeBoxes = removeBoxes,
                removeBales = removeBales,
                reason = reason,
                operatorName = operatorName,
                notes = notes
            )
            _isSaving.value = false
            res.onSuccess {
                prefsRepository.setOperatorName(operatorName)
                _actionMessage.value = "Baixa registrada com sucesso."
                onSuccess()
            }.onFailure { e ->
                _actionMessage.value = e.localizedMessage ?: "Erro ao registrar baixa."
            }
        }
    }

    fun importReviewedItems(
        items: List<DraftImportItem>,
        receivedBy: String,
        receivedAtMillis: Long,
        existingProducts: List<Product>,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val res = repository.importReviewedItems(
                userId = currentUserId,
                items = items,
                receivedBy = receivedBy,
                receivedAtMillis = receivedAtMillis,
                existingProducts = existingProducts
            )
            _isSaving.value = false
            res.onSuccess { count ->
                prefsRepository.setOperatorName(receivedBy)
                onTriggerExpiryWorker()
                _actionMessage.value = "$count lote(s) importado(s) para a câmara fria!"
                onSuccess()
            }.onFailure { e ->
                _actionMessage.value = e.localizedMessage ?: "Falha na importação dos itens."
            }
        }
    }

    fun saveProductCatalogItem(
        existingId: String?,
        internalCode: String,
        barcode: String,
        name: String,
        category: MeatCategory,
        defaultUnit: MeasureUnit,
        idealTempMin: Double,
        idealTempMax: Double,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val res = repository.upsertProduct(
                userId = currentUserId,
                existingId = existingId,
                internalCode = internalCode,
                barcode = barcode,
                name = name,
                category = category,
                defaultUnit = defaultUnit,
                idealTempMin = idealTempMin,
                idealTempMax = idealTempMax
            )
            _isSaving.value = false
            res.onSuccess {
                _actionMessage.value = "Produto salvo no catálogo."
                onSuccess()
            }.onFailure { e ->
                _actionMessage.value = e.localizedMessage ?: "Erro ao salvar produto."
            }
        }
    }

    fun deleteBatch(batchId: String) {
        viewModelScope.launch {
            val res = repository.deleteBatch(currentUserId, batchId)
            res.onSuccess {
                _actionMessage.value = "Lote removido."
            }.onFailure { e ->
                _actionMessage.value = e.localizedMessage ?: "Erro ao excluir lote."
            }
        }
    }

    fun updateOperatorName(name: String) {
        viewModelScope.launch {
            prefsRepository.setOperatorName(name)
            _actionMessage.value = "Operador padrão atualizado."
        }
    }

    fun setAlertThresholdEnabled(days: Int, enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setAlertThresholdEnabled(days, enabled)
            onTriggerExpiryWorker()
        }
    }

    fun triggerExpiryCheckNow() {
        onTriggerExpiryWorker()
        _actionMessage.value = "Verificação de validades (3, 7, 15 e 30 dias) executada."
    }

    private data class FilterParams(
        val query: String,
        val category: MeatCategory?,
        val tier: ExpiryTier?,
        val includeDepleted: Boolean
    )

    private data class RawStreamsBundle(
        val products: List<Product>,
        val batches: List<MeatBatch>,
        val movements: List<StockMovement>,
        val syncMeta: SyncMetadataUi,
        val prefs: AppPreferences
    )

    private companion object {
        const val TAG = "InventoryVM"
    }
}
