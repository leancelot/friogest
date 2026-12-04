package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.data.firebase.FirestoreProvider
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.firebase.isFirebaseInitialized
import com.example.data.local.LocalOfflineInventoryStore
import com.example.data.model.BatchStatus
import com.example.data.model.DraftImportItem
import com.example.data.model.MeatBatch
import com.example.data.model.MeatCategory
import com.example.data.model.MeasureUnit
import com.example.data.model.MovementReason
import com.example.data.model.MovementType
import com.example.data.model.Product
import com.example.data.model.StockMovement
import com.example.data.model.SyncMetadataUi
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class BatchesSnapshotResult(
    val batches: List<MeatBatch>,
    val hasPendingWrites: Boolean,
    val isFromCache: Boolean
)

class InventoryRepository(
    private val db: FirebaseFirestore?,
    private val appContext: Context,
    private val auth: FirebaseAuth? = if (db != null) runCatching { Firebase.auth }.getOrNull() else null,
    private val localStore: LocalOfflineInventoryStore? = if (db == null) LocalOfflineInventoryStore.getInstance(appContext) else null
) {
    constructor(context: Context) : this(
        db = if (isFirebaseInitialized(context)) FirestoreProvider.getDatabase(context) else null,
        appContext = context.applicationContext
    )

    private val isLocalOnly: Boolean
        get() = db == null || localStore != null

    private fun requireFirestore(): FirebaseFirestore =
        db ?: throw IllegalStateException("Firestore indisponível em modo offline local.")

    private fun requireUserId(): String =
        auth?.currentUser?.uid
            ?: throw IllegalStateException("Usuário precisa estar conectado com Google para acessar a nuvem.")

    private fun usersCollection(uid: String) = requireFirestore().collection("users").document(uid)

    fun observeProducts(userId: String): Flow<List<Product>> {
        localStore?.let { return it.observeProducts() }
        return flow {
            val path = "users/$userId/products"
            emitAll(
                usersCollection(userId).collection("products")
                    .orderBy("name", Query.Direction.ASCENDING)
                    .snapshots()
                    .map { snapshot ->
                        snapshot.toObjects(
                            Product::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                    .catch { error ->
                        handleFlowError(error, OperationType.LIST, path, userId)
                    }
            )
        }
    }

    fun observeBatchesWithMetadata(userId: String): Flow<BatchesSnapshotResult> {
        localStore?.let { return it.observeBatchesWithMetadata() }
        return flow {
            val path = "users/$userId/batches"
            emitAll(
                usersCollection(userId).collection("batches")
                    .orderBy("expiryDateMillis", Query.Direction.ASCENDING)
                    .snapshots(MetadataChanges.INCLUDE)
                    .map { snapshot ->
                        BatchesSnapshotResult(
                            batches = snapshot.toObjects(
                                MeatBatch::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            ),
                            hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                            isFromCache = snapshot.metadata.isFromCache
                        )
                    }
                    .catch { error ->
                        handleFlowError(error, OperationType.LIST, path, userId)
                    }
            )
        }
    }

    fun observeMovements(userId: String): Flow<List<StockMovement>> {
        localStore?.let { return it.observeMovements() }
        return flow {
            val path = "users/$userId/movements"
            emitAll(
                usersCollection(userId).collection("movements")
                    .orderBy("timestampMillis", Query.Direction.DESCENDING)
                    .limit(200)
                    .snapshots()
                    .map { snapshot ->
                        snapshot.toObjects(
                            StockMovement::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                    .catch { error ->
                        handleFlowError(error, OperationType.LIST, path, userId)
                    }
            )
        }
    }

    fun observeDeviceOnline(): Flow<Boolean> = callbackFlow {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        fun checkOnline(): Boolean {
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        trySend(checkOnline())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(checkOnline())
            }

            override fun onLost(network: Network) {
                trySend(checkOnline())
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }
        }
        var registered = false
        try {
            cm.registerDefaultNetworkCallback(callback)
            registered = true
        } catch (_: Exception) {
        }
        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }

    fun observeSyncMetadata(userId: String): Flow<SyncMetadataUi> =
        combine(
            observeBatchesWithMetadata(userId).map { it.hasPendingWrites to it.isFromCache },
            observeDeviceOnline()
        ) { (pending, cached), online ->
            SyncMetadataUi(
                hasPendingWrites = pending,
                fromCache = cached,
                deviceOnline = online,
                localOnly = isLocalOnly
            )
        }.catch {
            emit(SyncMetadataUi(deviceOnline = false, localOnly = isLocalOnly))
        }

    private fun handleFlowError(
        error: Throwable,
        op: OperationType,
        path: String,
        expectedUid: String
    ): Nothing {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth?.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
        throw error
    }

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
    ): Result<String> {
        localStore?.let {
            return it.upsertProduct(
                userId = userId,
                existingId = existingId,
                internalCode = internalCode,
                barcode = barcode,
                name = name,
                category = category,
                defaultUnit = defaultUnit,
                idealTempMin = idealTempMin,
                idealTempMax = idealTempMax
            )
        }
        val docId = existingId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val path = "users/$userId/products/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val cleanCode = internalCode.trim().uppercase().take(32)
            val cleanName = name.trim().take(120)
            require(cleanCode.isNotEmpty()) { "Código interno do açougue é obrigatório." }
            require(cleanName.isNotEmpty()) { "Nome do produto é obrigatório." }
            val minT = idealTempMin.coerceIn(-40.0, 25.0)
            val maxT = idealTempMax.coerceIn(minT, 30.0)
            val docRef = usersCollection(uid).collection("products").document(docId)

            if (existingId.isNullOrBlank()) {
                val payload = mapOf(
                    "userId" to uid,
                    "internalCode" to cleanCode,
                    "barcode" to barcode.trim().take(64),
                    "name" to cleanName,
                    "category" to category.name,
                    "defaultUnit" to defaultUnit.name,
                    "idealTempMin" to minT,
                    "idealTempMax" to maxT,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val payload = mapOf(
                    "internalCode" to cleanCode,
                    "barcode" to barcode.trim().take(64),
                    "name" to cleanName,
                    "category" to category.name,
                    "defaultUnit" to defaultUnit.name,
                    "idealTempMin" to minT,
                    "idealTempMax" to maxT,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(payload).await()
            }
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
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
        reason: MovementReason = MovementReason.RECEBIMENTO,
        notes: String = "",
        saveProductToCatalog: Boolean = true
    ): Result<String> {
        localStore?.let {
            return it.registerBatchEntry(
                userId = userId,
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
                category = category,
                reason = reason,
                notes = notes,
                saveProductToCatalog = saveProductToCatalog
            )
        }
        val batchId = UUID.randomUUID().toString()
        val path = "users/$userId/batches/$batchId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }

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
            val cleanBarcode = productBarcode.trim().take(64)
            val cleanTracking = boxTrackingCode.trim().take(128)
            val cleanSupplier = supplierName.trim().take(120)
            val cleanInvoice = invoiceNumber.trim().take(64)
            val safeTemp = arrivalTempCelsius.coerceIn(-50.0, 50.0)
            val safeKg = weightKg.coerceAtLeast(0.0)
            val safeBoxes = boxCount.coerceAtLeast(0L)
            val safeBales = baleCount.coerceAtLeast(0L)
            val safeExpiry = expiryDateMillis.coerceAtLeast(0L)
            val safeReceivedAt = receivedAtMillis.coerceAtLeast(1L)

            val writeBatch = requireFirestore().batch()
            val userDoc = usersCollection(uid)

            if (saveProductToCatalog) {
                val prodRef = userDoc.collection("products").document(resolvedProductId)
                if (productId.isNullOrBlank()) {
                    writeBatch.set(
                        prodRef,
                        mapOf(
                            "userId" to uid,
                            "internalCode" to cleanCode,
                            "barcode" to cleanBarcode,
                            "name" to cleanName,
                            "category" to category.name,
                            "defaultUnit" to when {
                                safeKg > 0.0 -> MeasureUnit.KG.name
                                safeBoxes > 0L -> MeasureUnit.CAIXA.name
                                else -> MeasureUnit.FARDO.name
                            },
                            "idealTempMin" to -2.0,
                            "idealTempMax" to 4.0,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    writeBatch.update(
                        prodRef,
                        mapOf(
                            "internalCode" to cleanCode,
                            "barcode" to cleanBarcode,
                            "name" to cleanName,
                            "category" to category.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            val batchRef = userDoc.collection("batches").document(batchId)
            writeBatch.set(
                batchRef,
                mapOf(
                    "userId" to uid,
                    "productId" to resolvedProductId,
                    "productName" to cleanName,
                    "internalCode" to cleanCode,
                    "productBarcode" to cleanBarcode,
                    "boxTrackingCode" to cleanTracking,
                    "lotNumber" to cleanLot,
                    "expiryDateMillis" to safeExpiry,
                    "arrivalTempCelsius" to safeTemp,
                    "weightKg" to safeKg,
                    "initialWeightKg" to safeKg,
                    "boxCount" to safeBoxes,
                    "initialBoxCount" to safeBoxes,
                    "baleCount" to safeBales,
                    "initialBaleCount" to safeBales,
                    "receivedBy" to cleanReceiver,
                    "receivedAtMillis" to safeReceivedAt,
                    "supplierName" to cleanSupplier,
                    "invoiceNumber" to cleanInvoice,
                    "status" to BatchStatus.ACTIVE.name,
                    "notifiedThresholds" to emptyList<Long>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val movRef = userDoc.collection("movements").document(UUID.randomUUID().toString())
            writeBatch.set(
                movRef,
                mapOf(
                    "userId" to uid,
                    "batchId" to batchId,
                    "productId" to resolvedProductId,
                    "productName" to cleanName,
                    "internalCode" to cleanCode,
                    "lotNumber" to cleanLot,
                    "movementType" to MovementType.ENTRY.name,
                    "reason" to reason.name,
                    "deltaKg" to safeKg,
                    "deltaBoxes" to safeBoxes,
                    "deltaBales" to safeBales,
                    "operatorName" to cleanReceiver,
                    "notes" to notes.trim().take(300),
                    "timestampMillis" to safeReceivedAt,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            writeBatch.commit().await()
            Result.success(batchId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun importReviewedItems(
        userId: String,
        items: List<DraftImportItem>,
        receivedBy: String,
        receivedAtMillis: Long,
        existingProducts: List<Product>
    ): Result<Int> {
        localStore?.let {
            return it.importReviewedItems(
                userId = userId,
                items = items,
                receivedBy = receivedBy,
                receivedAtMillis = receivedAtMillis,
                existingProducts = existingProducts
            )
        }
        val path = "users/$userId/batches"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val selected = items.filter { it.selected }
            require(selected.isNotEmpty()) { "Selecione ao menos um produto para importar." }
            val cleanReceiver = receivedBy.trim().take(80)
            require(cleanReceiver.isNotEmpty()) { "Informe quem recebeu a nota fiscal." }

            val userDoc = usersCollection(uid)
            val writeBatch = requireFirestore().batch()
            val safeReceivedAt = receivedAtMillis.coerceAtLeast(1L)

            val codeToProd = existingProducts.associateBy { it.internalCode.uppercase() }.toMutableMap()
            val barcodeToProd = existingProducts
                .filter { it.barcode.isNotBlank() }
                .associateBy { it.barcode }
                .toMutableMap()

            selected.forEach { item ->
                val cleanCode = item.internalCode.trim().uppercase().ifBlank { "NF-01" }.take(32)
                val cleanName = item.productName.trim().take(120)
                val cleanBarcode = item.barcode.trim().take(64)
                val matched = (cleanBarcode.takeIf { it.isNotEmpty() }?.let { barcodeToProd[it] })
                    ?: codeToProd[cleanCode]

                val prodId = matched?.id ?: UUID.randomUUID().toString()
                if (matched == null) {
                    val prodRef = userDoc.collection("products").document(prodId)
                    writeBatch.set(
                        prodRef,
                        mapOf(
                            "userId" to uid,
                            "internalCode" to cleanCode,
                            "barcode" to cleanBarcode,
                            "name" to cleanName,
                            "category" to item.category.name,
                            "defaultUnit" to if (item.weightKg > 0.0) MeasureUnit.KG.name else MeasureUnit.CAIXA.name,
                            "idealTempMin" to -2.0,
                            "idealTempMax" to 4.0,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val newProd = Product(
                        id = prodId,
                        userId = uid,
                        internalCode = cleanCode,
                        barcode = cleanBarcode,
                        name = cleanName,
                        category = item.category.name
                    )
                    codeToProd[cleanCode] = newProd
                    if (cleanBarcode.isNotEmpty()) barcodeToProd[cleanBarcode] = newProd
                }

                val batchId = UUID.randomUUID().toString()
                val safeKg = item.weightKg.coerceAtLeast(0.0)
                val safeBoxes = item.boxCount.coerceAtLeast(0L)
                val safeBales = item.baleCount.coerceAtLeast(0L)
                val cleanLot = item.lotNumber.trim().ifBlank { "L-NF" }.take(64)

                writeBatch.set(
                    userDoc.collection("batches").document(batchId),
                    mapOf(
                        "userId" to uid,
                        "productId" to prodId,
                        "productName" to cleanName,
                        "internalCode" to cleanCode,
                        "productBarcode" to cleanBarcode,
                        "boxTrackingCode" to item.boxTrackingCode.trim().take(128),
                        "lotNumber" to cleanLot,
                        "expiryDateMillis" to item.expiryDateMillis.coerceAtLeast(0L),
                        "arrivalTempCelsius" to item.arrivalTempCelsius.coerceIn(-50.0, 50.0),
                        "weightKg" to safeKg,
                        "initialWeightKg" to safeKg,
                        "boxCount" to safeBoxes,
                        "initialBoxCount" to safeBoxes,
                        "baleCount" to safeBales,
                        "initialBaleCount" to safeBales,
                        "receivedBy" to cleanReceiver,
                        "receivedAtMillis" to safeReceivedAt,
                        "supplierName" to item.supplierName.trim().take(120),
                        "invoiceNumber" to item.invoiceNumber.trim().take(64),
                        "status" to BatchStatus.ACTIVE.name,
                        "notifiedThresholds" to emptyList<Long>(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                writeBatch.set(
                    userDoc.collection("movements").document(UUID.randomUUID().toString()),
                    mapOf(
                        "userId" to uid,
                        "batchId" to batchId,
                        "productId" to prodId,
                        "productName" to cleanName,
                        "internalCode" to cleanCode,
                        "lotNumber" to cleanLot,
                        "movementType" to MovementType.ENTRY.name,
                        "reason" to MovementReason.NFE_IMPORT.name,
                        "deltaKg" to safeKg,
                        "deltaBoxes" to safeBoxes,
                        "deltaBales" to safeBales,
                        "operatorName" to cleanReceiver,
                        "notes" to if (item.invoiceNumber.isNotBlank()) "NF-e ${item.invoiceNumber}" else "Importação NF-e",
                        "timestampMillis" to safeReceivedAt,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            writeBatch.commit().await()
            Result.success(selected.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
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
    ): Result<Unit> {
        localStore?.let {
            return it.registerStockExit(
                userId = userId,
                batch = batch,
                removeKg = removeKg,
                removeBoxes = removeBoxes,
                removeBales = removeBales,
                reason = reason,
                operatorName = operatorName,
                notes = notes
            )
        }
        val path = "users/$userId/batches/${batch.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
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

            val writeBatch = requireFirestore().batch()
            val userDoc = usersCollection(uid)

            writeBatch.update(
                userDoc.collection("batches").document(batch.id),
                mapOf(
                    "weightKg" to newKg,
                    "boxCount" to newBoxes,
                    "baleCount" to newBales,
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            writeBatch.set(
                userDoc.collection("movements").document(UUID.randomUUID().toString()),
                mapOf(
                    "userId" to uid,
                    "batchId" to batch.id,
                    "productId" to batch.productId,
                    "productName" to batch.productName,
                    "internalCode" to batch.internalCode,
                    "lotNumber" to batch.lotNumber,
                    "movementType" to MovementType.EXIT.name,
                    "reason" to reason.name,
                    "deltaKg" to -removeKg.coerceAtLeast(0.0),
                    "deltaBoxes" to -removeBoxes.coerceAtLeast(0L),
                    "deltaBales" to -removeBales.coerceAtLeast(0L),
                    "operatorName" to cleanOperator,
                    "notes" to notes.trim().take(300),
                    "timestampMillis" to System.currentTimeMillis(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )

            writeBatch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markThresholdsNotified(
        userId: String,
        batchId: String,
        thresholds: List<Long>
    ): Result<Unit> {
        localStore?.let { return it.markThresholdsNotified(batchId, thresholds) }
        val path = "users/$userId/batches/$batchId"
        return try {
            val uid = requireUserId()
            if (uid != userId || batchId.isBlank()) return Result.success(Unit)
            usersCollection(uid).collection("batches").document(batchId)
                .update(
                    mapOf(
                        "notifiedThresholds" to thresholds.distinct().take(10),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBatch(userId: String, batchId: String): Result<Unit> {
        localStore?.let { return it.deleteBatch(batchId) }
        val path = "users/$userId/batches/$batchId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(batchId.isNotBlank())
            usersCollection(uid).collection("batches").document(batchId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun restoreBackupData(
        userId: String,
        products: List<Product>,
        batches: List<MeatBatch>
    ): Result<Int> {
        localStore?.let { return it.restoreBackupData(userId, products, batches) }
        val path = "users/$userId/batches"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val userDoc = usersCollection(uid)
            val existingProductIds = userDoc.collection("products").get().await().documents.map { it.id }.toSet()
            val existingBatchIds = userDoc.collection("batches").get().await().documents.map { it.id }.toSet()
            val writeBatch = requireFirestore().batch()
            var count = 0

            products.take(150).forEach { p ->
                val pid = p.id.takeIf { it.isNotBlank() && it.matches(Regex("^[a-zA-Z0-9_\\-]+$")) }
                    ?: UUID.randomUUID().toString()
                val minT = p.idealTempMin.coerceIn(-40.0, 25.0)
                val maxT = p.idealTempMax.coerceIn(minT, 30.0)
                val prodRef = userDoc.collection("products").document(pid)
                val mutableFields = mapOf(
                    "internalCode" to p.internalCode.trim().uppercase().ifBlank { "AC-00" }.take(32),
                    "barcode" to p.barcode.trim().take(64),
                    "name" to p.name.trim().ifBlank { "Produto" }.take(120),
                    "category" to MeatCategory.fromRaw(p.category).name,
                    "defaultUnit" to MeasureUnit.fromRaw(p.defaultUnit).name,
                    "idealTempMin" to minT,
                    "idealTempMax" to maxT,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (existingProductIds.contains(pid)) {
                    writeBatch.update(prodRef, mutableFields)
                } else {
                    writeBatch.set(
                        prodRef,
                        mutableFields + mapOf(
                            "userId" to uid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                count++
            }

            batches.take(250).forEach { b ->
                val bid = b.id.takeIf { it.isNotBlank() && it.matches(Regex("^[a-zA-Z0-9_\\-]+$")) }
                    ?: UUID.randomUUID().toString()
                val batchRef = userDoc.collection("batches").document(bid)
                val safeWeight = b.weightKg.coerceAtLeast(0.0)
                val safeBoxes = b.boxCount.coerceAtLeast(0L)
                val safeBales = b.baleCount.coerceAtLeast(0L)
                val mutableBatchFields = mapOf(
                    "productName" to b.productName.ifBlank { "Corte" }.take(120),
                    "internalCode" to b.internalCode.ifBlank { "AC-00" }.take(32),
                    "productBarcode" to b.productBarcode.take(64),
                    "boxTrackingCode" to b.boxTrackingCode.take(128),
                    "lotNumber" to b.lotNumber.ifBlank { "L-BACKUP" }.take(64),
                    "expiryDateMillis" to b.expiryDateMillis.coerceAtLeast(0L),
                    "arrivalTempCelsius" to b.arrivalTempCelsius.coerceIn(-50.0, 50.0),
                    "weightKg" to safeWeight,
                    "boxCount" to safeBoxes,
                    "baleCount" to safeBales,
                    "supplierName" to b.supplierName.take(120),
                    "invoiceNumber" to b.invoiceNumber.take(64),
                    "status" to BatchStatus.fromRaw(b.status).name,
                    "notifiedThresholds" to b.notifiedThresholds.take(10),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (existingBatchIds.contains(bid)) {
                    writeBatch.update(batchRef, mutableBatchFields)
                } else {
                    writeBatch.set(
                        batchRef,
                        mutableBatchFields + mapOf(
                            "userId" to uid,
                            "productId" to b.productId.ifBlank { "MANUAL" }.take(128),
                            "initialWeightKg" to b.initialWeightKg.coerceAtLeast(safeWeight),
                            "initialBoxCount" to b.initialBoxCount.coerceAtLeast(safeBoxes),
                            "initialBaleCount" to b.initialBaleCount.coerceAtLeast(safeBales),
                            "receivedBy" to b.receivedBy.ifBlank { "Backup" }.take(80),
                            "receivedAtMillis" to b.receivedAtMillis.coerceAtLeast(1L),
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                count++
            }

            if (count > 0) {
                writeBatch.commit().await()
            }
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
