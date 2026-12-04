package com.example.data.local

import android.content.Context
import com.example.data.model.BatchStatus
import com.example.data.model.DraftImportItem
import com.example.data.model.MeatBatch
import com.example.data.model.MeatCategory
import com.example.data.model.MeasureUnit
import com.example.data.model.MovementReason
import com.example.data.model.MovementType
import com.example.data.model.Product
import com.example.data.model.StockMovement
import com.example.data.repository.BatchesSnapshotResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class LocalOfflineInventoryStore private constructor(
    private val appContext: Context
) {
    private data class StoreSnapshot(
        val products: List<Product> = emptyList(),
        val batches: List<MeatBatch> = emptyList(),
        val movements: List<StockMovement> = emptyList()
    )

    private val mutex = Mutex()
    private val storeFile: File
        get() = File(appContext.filesDir, FILE_NAME)

    private val stateFlow = MutableStateFlow(loadFromDisk())

    fun observeProducts(): Flow<List<Product>> =
        stateFlow.map { snap -> snap.products.sortedBy { it.name.lowercase() } }

    fun observeBatchesWithMetadata(): Flow<BatchesSnapshotResult> =
        stateFlow.map { snap ->
            BatchesSnapshotResult(
                batches = snap.batches.sortedBy { it.expiryDateMillis },
                hasPendingWrites = false,
                isFromCache = true
            )
        }

    fun observeMovements(): Flow<List<StockMovement>> =
        stateFlow.map { snap ->
            snap.movements.sortedByDescending { it.timestampMillis }.take(200)
        }

    fun getCurrentBatches(): List<MeatBatch> = stateFlow.value.batches

    suspend fun upsertProduct(
        userId: String,
        existingId: String?,
        internalCode: String,
        barcode: String,
        name: String,
        category: MeatCategory,
        defaultUnit: MeasureUnit,
        idealTempMin: Double,
        idealTempMax: Double
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanCode = internalCode.trim().uppercase().take(32)
            val cleanName = name.trim().take(120)
            require(cleanCode.isNotEmpty()) { "Código interno do açougue é obrigatório." }
            require(cleanName.isNotEmpty()) { "Nome do produto é obrigatório." }
            val minT = idealTempMin.coerceIn(-40.0, 25.0)
            val maxT = idealTempMax.coerceIn(minT, 30.0)
            val docId = existingId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()

            mutex.withLock {
                val cur = stateFlow.value
                val newProd = Product(
                    id = docId,
                    userId = userId,
                    internalCode = cleanCode,
                    barcode = barcode.trim().take(64),
                    name = cleanName,
                    category = category.name,
                    defaultUnit = defaultUnit.name,
                    idealTempMin = minT,
                    idealTempMax = maxT
                )
                val updated = cur.products.filterNot { it.id == docId } + newProd
                persistLocked(cur.copy(products = updated))
            }
            docId
        }
    }

    suspend fun registerBatchEntry(
        userId: String,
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
        reason: MovementReason,
        notes: String,
        saveProductToCatalog: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = productName.trim().take(120)
            val cleanCode = internalCode.trim().uppercase().take(32)
            val cleanLot = lotNumber.trim().take(64)
            val cleanReceiver = receivedBy.trim().take(80)
            require(cleanName.isNotEmpty()) { "Informe o nome da carne/produto." }
            require(cleanCode.isNotEmpty()) { "Informe o código interno do açougue." }
            require(cleanLot.isNotEmpty()) { "Informe o número do lote." }
            require(cleanReceiver.isNotEmpty()) { "Informe quem recebeu a mercadoria." }
            require(weightKg > 0.0 || boxCount > 0L || baleCount > 0L) {
                "Informe pelo menos uma quantidade (kg, caixas ou fardos)."
            }

            val resolvedProductId = productId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val batchId = UUID.randomUUID().toString()
            val safeTemp = arrivalTempCelsius.coerceIn(-50.0, 50.0)
            val safeKg = weightKg.coerceAtLeast(0.0)
            val safeBoxes = boxCount.coerceAtLeast(0L)
            val safeBales = baleCount.coerceAtLeast(0L)
            val safeExpiry = expiryDateMillis.coerceAtLeast(0L)
            val safeReceivedAt = receivedAtMillis.coerceAtLeast(1L)
            val cleanBarcode = productBarcode.trim().take(64)

            mutex.withLock {
                val cur = stateFlow.value
                val nextProducts = if (saveProductToCatalog) {
                    val existing = cur.products.firstOrNull { it.id == resolvedProductId }
                    val prod = Product(
                        id = resolvedProductId,
                        userId = userId,
                        internalCode = cleanCode,
                        barcode = cleanBarcode,
                        name = cleanName,
                        category = category.name,
                        defaultUnit = existing?.defaultUnit ?: when {
                            safeKg > 0.0 -> MeasureUnit.KG.name
                            safeBoxes > 0L -> MeasureUnit.CAIXA.name
                            else -> MeasureUnit.FARDO.name
                        },
                        idealTempMin = existing?.idealTempMin ?: -2.0,
                        idealTempMax = existing?.idealTempMax ?: 4.0
                    )
                    cur.products.filterNot { it.id == resolvedProductId } + prod
                } else {
                    cur.products
                }

                val newBatch = MeatBatch(
                    id = batchId,
                    userId = userId,
                    productId = resolvedProductId,
                    productName = cleanName,
                    internalCode = cleanCode,
                    productBarcode = cleanBarcode,
                    boxTrackingCode = boxTrackingCode.trim().take(128),
                    lotNumber = cleanLot,
                    expiryDateMillis = safeExpiry,
                    arrivalTempCelsius = safeTemp,
                    weightKg = safeKg,
                    initialWeightKg = safeKg,
                    boxCount = safeBoxes,
                    initialBoxCount = safeBoxes,
                    baleCount = safeBales,
                    initialBaleCount = safeBales,
                    receivedBy = cleanReceiver,
                    receivedAtMillis = safeReceivedAt,
                    supplierName = supplierName.trim().take(120),
                    invoiceNumber = invoiceNumber.trim().take(64),
                    status = BatchStatus.ACTIVE.name
                )

                val newMovement = StockMovement(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    batchId = batchId,
                    productId = resolvedProductId,
                    productName = cleanName,
                    internalCode = cleanCode,
                    lotNumber = cleanLot,
                    movementType = MovementType.ENTRY.name,
                    reason = reason.name,
                    deltaKg = safeKg,
                    deltaBoxes = safeBoxes,
                    deltaBales = safeBales,
                    operatorName = cleanReceiver,
                    notes = notes.trim().take(300),
                    timestampMillis = safeReceivedAt
                )

                persistLocked(
                    cur.copy(
                        products = nextProducts,
                        batches = cur.batches + newBatch,
                        movements = cur.movements + newMovement
                    )
                )
            }
            batchId
        }
    }

    suspend fun importReviewedItems(
        userId: String,
        items: List<DraftImportItem>,
        receivedBy: String,
        receivedAtMillis: Long,
        existingProducts: List<Product>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val selected = items.filter { it.selected }
            require(selected.isNotEmpty()) { "Selecione ao menos um produto para importar." }
            val cleanReceiver = receivedBy.trim().take(80)
            require(cleanReceiver.isNotEmpty()) { "Informe quem recebeu a nota fiscal." }
            val safeReceivedAt = receivedAtMillis.coerceAtLeast(1L)

            mutex.withLock {
                val cur = stateFlow.value
                val mergedProducts = cur.products.toMutableList()
                val codeToProd = (existingProducts + cur.products)
                    .associateBy { it.internalCode.uppercase() }
                    .toMutableMap()
                val barcodeToProd = (existingProducts + cur.products)
                    .filter { it.barcode.isNotBlank() }
                    .associateBy { it.barcode }
                    .toMutableMap()

                val newBatches = mutableListOf<MeatBatch>()
                val newMovements = mutableListOf<StockMovement>()

                selected.forEach { item ->
                    val cleanCode = item.internalCode.trim().uppercase().ifBlank { "NF-01" }.take(32)
                    val cleanName = item.productName.trim().take(120)
                    val cleanBarcode = item.barcode.trim().take(64)
                    val matched = (cleanBarcode.takeIf { it.isNotEmpty() }?.let { barcodeToProd[it] })
                        ?: codeToProd[cleanCode]
                    val prodId = matched?.id ?: UUID.randomUUID().toString()
                    if (matched == null) {
                        val newProd = Product(
                            id = prodId,
                            userId = userId,
                            internalCode = cleanCode,
                            barcode = cleanBarcode,
                            name = cleanName,
                            category = item.category.name,
                            defaultUnit = if (item.weightKg > 0.0) MeasureUnit.KG.name else MeasureUnit.CAIXA.name
                        )
                        mergedProducts.add(newProd)
                        codeToProd[cleanCode] = newProd
                        if (cleanBarcode.isNotEmpty()) barcodeToProd[cleanBarcode] = newProd
                    }

                    val batchId = UUID.randomUUID().toString()
                    val safeKg = item.weightKg.coerceAtLeast(0.0)
                    val safeBoxes = item.boxCount.coerceAtLeast(0L)
                    val safeBales = item.baleCount.coerceAtLeast(0L)
                    val cleanLot = item.lotNumber.trim().ifBlank { "L-NF" }.take(64)

                    newBatches.add(
                        MeatBatch(
                            id = batchId,
                            userId = userId,
                            productId = prodId,
                            productName = cleanName,
                            internalCode = cleanCode,
                            productBarcode = cleanBarcode,
                            boxTrackingCode = item.boxTrackingCode.trim().take(128),
                            lotNumber = cleanLot,
                            expiryDateMillis = item.expiryDateMillis.coerceAtLeast(0L),
                            arrivalTempCelsius = item.arrivalTempCelsius.coerceIn(-50.0, 50.0),
                            weightKg = safeKg,
                            initialWeightKg = safeKg,
                            boxCount = safeBoxes,
                            initialBoxCount = safeBoxes,
                            baleCount = safeBales,
                            initialBaleCount = safeBales,
                            receivedBy = cleanReceiver,
                            receivedAtMillis = safeReceivedAt,
                            supplierName = item.supplierName.trim().take(120),
                            invoiceNumber = item.invoiceNumber.trim().take(64),
                            status = BatchStatus.ACTIVE.name
                        )
                    )

                    newMovements.add(
                        StockMovement(
                            id = UUID.randomUUID().toString(),
                            userId = userId,
                            batchId = batchId,
                            productId = prodId,
                            productName = cleanName,
                            internalCode = cleanCode,
                            lotNumber = cleanLot,
                            movementType = MovementType.ENTRY.name,
                            reason = MovementReason.NFE_IMPORT.name,
                            deltaKg = safeKg,
                            deltaBoxes = safeBoxes,
                            deltaBales = safeBales,
                            operatorName = cleanReceiver,
                            notes = if (item.invoiceNumber.isNotBlank()) "NF-e ${item.invoiceNumber}" else "Importação NF-e",
                            timestampMillis = safeReceivedAt
                        )
                    )
                }

                persistLocked(
                    cur.copy(
                        products = mergedProducts,
                        batches = cur.batches + newBatches,
                        movements = cur.movements + newMovements
                    )
                )
            }
            selected.size
        }
    }

    suspend fun registerStockExit(
        userId: String,
        batch: MeatBatch,
        removeKg: Double,
        removeBoxes: Long,
        removeBales: Long,
        reason: MovementReason,
        operatorName: String,
        notes: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(batch.id.isNotBlank()) { "Lote inválido." }
            val cleanOperator = operatorName.trim().take(80)
            require(cleanOperator.isNotEmpty()) { "Informe o nome do operador responsável." }
            require(removeKg > 0.0 || removeBoxes > 0L || removeBales > 0L) {
                "Informe a quantidade de saída em kg, caixas ou fardos."
            }
            require(removeKg <= batch.weightKg + 0.001) { "Peso de saída excede o saldo atual do lote." }
            require(removeBoxes <= batch.boxCount) { "Caixas de saída excedem o saldo atual." }
            require(removeBales <= batch.baleCount) { "Fardos de saída excedem o saldo atual." }

            val newKg = (batch.weightKg - removeKg).coerceAtLeast(0.0)
            val newBoxes = (batch.boxCount - removeBoxes).coerceAtLeast(0L)
            val newBales = (batch.baleCount - removeBales).coerceAtLeast(0L)
            val newStatus = when {
                reason == MovementReason.PERDA && newKg <= 0.01 && newBoxes == 0L && newBales == 0L -> BatchStatus.DISCARDED.name
                newKg <= 0.01 && newBoxes == 0L && newBales == 0L -> BatchStatus.DEPLETED.name
                else -> BatchStatus.ACTIVE.name
            }

            mutex.withLock {
                val cur = stateFlow.value
                val updatedBatches = cur.batches.map { existing ->
                    if (existing.id == batch.id) {
                        existing.copy(
                            weightKg = newKg,
                            boxCount = newBoxes,
                            baleCount = newBales,
                            status = newStatus
                        )
                    } else {
                        existing
                    }
                }
                val newMove = StockMovement(
                    id = UUID.randomUUID().toString(),
                    userId = userId,
                    batchId = batch.id,
                    productId = batch.productId,
                    productName = batch.productName,
                    internalCode = batch.internalCode,
                    lotNumber = batch.lotNumber,
                    movementType = MovementType.EXIT.name,
                    reason = reason.name,
                    deltaKg = -removeKg.coerceAtLeast(0.0),
                    deltaBoxes = -removeBoxes.coerceAtLeast(0L),
                    deltaBales = -removeBales.coerceAtLeast(0L),
                    operatorName = cleanOperator,
                    notes = notes.trim().take(300),
                    timestampMillis = System.currentTimeMillis()
                )
                persistLocked(
                    cur.copy(
                        batches = updatedBatches,
                        movements = cur.movements + newMove
                    )
                )
            }
        }
    }

    suspend fun markThresholdsNotified(
        batchId: String,
        thresholds: List<Long>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (batchId.isBlank()) return@runCatching
            mutex.withLock {
                val cur = stateFlow.value
                val updated = cur.batches.map { b ->
                    if (b.id == batchId) b.copy(notifiedThresholds = thresholds.distinct().take(10)) else b
                }
                persistLocked(cur.copy(batches = updated))
            }
        }
    }

    suspend fun deleteBatch(batchId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(batchId.isNotBlank())
            mutex.withLock {
                val cur = stateFlow.value
                persistLocked(cur.copy(batches = cur.batches.filterNot { it.id == batchId }))
            }
        }
    }

    suspend fun restoreBackupData(
        userId: String,
        products: List<Product>,
        batches: List<MeatBatch>
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            mutex.withLock {
                val cur = stateFlow.value
                val prodMap = cur.products.associateBy { it.id }.toMutableMap()
                products.take(150).forEach { p ->
                    val pid = p.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                    prodMap[pid] = p.copy(id = pid, userId = userId)
                    count++
                }
                val batchMap = cur.batches.associateBy { it.id }.toMutableMap()
                batches.take(250).forEach { b ->
                    val bid = b.id.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                    batchMap[bid] = b.copy(id = bid, userId = userId)
                    count++
                }
                persistLocked(
                    cur.copy(
                        products = prodMap.values.toList(),
                        batches = batchMap.values.toList()
                    )
                )
            }
            count
        }
    }

    private fun loadFromDisk(): StoreSnapshot {
        val file = storeFile
        if (!file.exists()) return StoreSnapshot()
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val prods = mutableListOf<Product>()
            val prodArr = root.optJSONArray("products")
            if (prodArr != null) {
                for (i in 0 until prodArr.length()) {
                    val o = prodArr.optJSONObject(i) ?: continue
                    prods.add(
                        Product(
                            id = o.optString("id"),
                            userId = o.optString("userId"),
                            internalCode = o.optString("internalCode"),
                            barcode = o.optString("barcode"),
                            name = o.optString("name"),
                            category = o.optString("category", MeatCategory.BOVINO.name),
                            defaultUnit = o.optString("defaultUnit", MeasureUnit.KG.name),
                            idealTempMin = o.optDouble("idealTempMin", -2.0),
                            idealTempMax = o.optDouble("idealTempMax", 4.0)
                        )
                    )
                }
            }

            val batches = mutableListOf<MeatBatch>()
            val batchArr = root.optJSONArray("batches")
            if (batchArr != null) {
                for (i in 0 until batchArr.length()) {
                    val o = batchArr.optJSONObject(i) ?: continue
                    val thArr = o.optJSONArray("notifiedThresholds")
                    val thList = buildList {
                        if (thArr != null) {
                            for (j in 0 until thArr.length()) add(thArr.optLong(j))
                        }
                    }
                    batches.add(
                        MeatBatch(
                            id = o.optString("id"),
                            userId = o.optString("userId"),
                            productId = o.optString("productId"),
                            productName = o.optString("productName"),
                            internalCode = o.optString("internalCode"),
                            productBarcode = o.optString("productBarcode"),
                            boxTrackingCode = o.optString("boxTrackingCode"),
                            lotNumber = o.optString("lotNumber"),
                            expiryDateMillis = o.optLong("expiryDateMillis"),
                            arrivalTempCelsius = o.optDouble("arrivalTempCelsius", 2.0),
                            weightKg = o.optDouble("weightKg", 0.0),
                            initialWeightKg = o.optDouble("initialWeightKg", 0.0),
                            boxCount = o.optLong("boxCount", 0L),
                            initialBoxCount = o.optLong("initialBoxCount", 0L),
                            baleCount = o.optLong("baleCount", 0L),
                            initialBaleCount = o.optLong("initialBaleCount", 0L),
                            receivedBy = o.optString("receivedBy"),
                            receivedAtMillis = o.optLong("receivedAtMillis"),
                            supplierName = o.optString("supplierName"),
                            invoiceNumber = o.optString("invoiceNumber"),
                            status = o.optString("status", BatchStatus.ACTIVE.name),
                            notifiedThresholds = thList
                        )
                    )
                }
            }

            val moves = mutableListOf<StockMovement>()
            val movArr = root.optJSONArray("movements")
            if (movArr != null) {
                for (i in 0 until movArr.length()) {
                    val o = movArr.optJSONObject(i) ?: continue
                    moves.add(
                        StockMovement(
                            id = o.optString("id"),
                            userId = o.optString("userId"),
                            batchId = o.optString("batchId"),
                            productId = o.optString("productId"),
                            productName = o.optString("productName"),
                            internalCode = o.optString("internalCode"),
                            lotNumber = o.optString("lotNumber"),
                            movementType = o.optString("movementType", MovementType.ENTRY.name),
                            reason = o.optString("reason", MovementReason.RECEBIMENTO.name),
                            deltaKg = o.optDouble("deltaKg", 0.0),
                            deltaBoxes = o.optLong("deltaBoxes", 0L),
                            deltaBales = o.optLong("deltaBales", 0L),
                            operatorName = o.optString("operatorName"),
                            notes = o.optString("notes"),
                            timestampMillis = o.optLong("timestampMillis")
                        )
                    )
                }
            }

            StoreSnapshot(products = prods, batches = batches, movements = moves)
        }.getOrDefault(StoreSnapshot())
    }

    private fun persistLocked(snapshot: StoreSnapshot) {
        val root = JSONObject()
        val prodArr = JSONArray()
        snapshot.products.forEach { p ->
            prodArr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("userId", p.userId)
                    put("internalCode", p.internalCode)
                    put("barcode", p.barcode)
                    put("name", p.name)
                    put("category", p.category)
                    put("defaultUnit", p.defaultUnit)
                    put("idealTempMin", p.idealTempMin)
                    put("idealTempMax", p.idealTempMax)
                }
            )
        }
        root.put("products", prodArr)

        val batchArr = JSONArray()
        snapshot.batches.forEach { b ->
            batchArr.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("userId", b.userId)
                    put("productId", b.productId)
                    put("productName", b.productName)
                    put("internalCode", b.internalCode)
                    put("productBarcode", b.productBarcode)
                    put("boxTrackingCode", b.boxTrackingCode)
                    put("lotNumber", b.lotNumber)
                    put("expiryDateMillis", b.expiryDateMillis)
                    put("arrivalTempCelsius", b.arrivalTempCelsius)
                    put("weightKg", b.weightKg)
                    put("initialWeightKg", b.initialWeightKg)
                    put("boxCount", b.boxCount)
                    put("initialBoxCount", b.initialBoxCount)
                    put("baleCount", b.baleCount)
                    put("initialBaleCount", b.initialBaleCount)
                    put("receivedBy", b.receivedBy)
                    put("receivedAtMillis", b.receivedAtMillis)
                    put("supplierName", b.supplierName)
                    put("invoiceNumber", b.invoiceNumber)
                    put("status", b.status)
                    put("notifiedThresholds", JSONArray(b.notifiedThresholds))
                }
            )
        }
        root.put("batches", batchArr)

        val movArr = JSONArray()
        snapshot.movements.takeLast(500).forEach { m ->
            movArr.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("userId", m.userId)
                    put("batchId", m.batchId)
                    put("productId", m.productId)
                    put("productName", m.productName)
                    put("internalCode", m.internalCode)
                    put("lotNumber", m.lotNumber)
                    put("movementType", m.movementType)
                    put("reason", m.reason)
                    put("deltaKg", m.deltaKg)
                    put("deltaBoxes", m.deltaBoxes)
                    put("deltaBales", m.deltaBales)
                    put("operatorName", m.operatorName)
                    put("notes", m.notes)
                    put("timestampMillis", m.timestampMillis)
                }
            )
        }
        root.put("movements", movArr)

        storeFile.parentFile?.mkdirs()
        storeFile.writeText(root.toString(), Charsets.UTF_8)
        stateFlow.value = snapshot
    }

    companion object {
        private const val FILE_NAME = "friogest_offline_store.json"

        @Volatile
        private var instance: LocalOfflineInventoryStore? = null

        fun getInstance(context: Context): LocalOfflineInventoryStore {
            return instance ?: synchronized(this) {
                instance ?: LocalOfflineInventoryStore(context.applicationContext).also {
                    instance = it
                }
            }
        }
    }
}
