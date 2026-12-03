package com.example.data.drive

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.data.model.BatchStatus
import com.example.data.model.ExpiryClassifier
import com.example.data.model.MeatBatch
import com.example.data.model.MeatCategory
import com.example.data.model.MeasureUnit
import com.example.data.model.Product
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class DriveFileEntry(
    val id: String,
    val name: String,
    val mimeType: String,
    val modifiedTime: String,
    val sizeBytes: Long
)

sealed interface DriveAuthState {
    data class Authorized(val accessToken: String) : DriveAuthState
    data class NeedsConsent(val pendingIntent: PendingIntent) : DriveAuthState
}

data class ParsedBackupPayload(
    val products: List<Product>,
    val batches: List<MeatBatch>
)

class GoogleDriveSyncService(
    private val context: Context
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val driveScopes = listOf(
        Scope("https://www.googleapis.com/auth/drive.file"),
        Scope("https://www.googleapis.com/auth/drive.readonly")
    )

    suspend fun requestDriveAccess(): DriveAuthState {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(driveScopes)
            .build()
        val result = Identity.getAuthorizationClient(context)
            .authorize(request)
            .await()

        return if (result.hasResolution() && result.pendingIntent != null) {
            DriveAuthState.NeedsConsent(result.pendingIntent!!)
        } else {
            val token = result.accessToken
                ?: throw IllegalStateException("Não foi possível obter token de acesso do Google Drive.")
            DriveAuthState.Authorized(token)
        }
    }

    fun extractTokenFromConsentResult(data: Intent?): String? {
        val result = Identity.getAuthorizationClient(context)
            .getAuthorizationResultFromIntent(data)
        return result.accessToken
    }

    suspend fun uploadFullBackupAndReport(
        accessToken: String,
        products: List<Product>,
        batches: List<MeatBatch>
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        val folderId = ensureBackupFolder(accessToken)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())

        val jsonName = "friogest_backup_$stamp.json"
        val jsonPayload = serializeBackupJson(products, batches)
        uploadFileMultipart(
            accessToken = accessToken,
            folderId = folderId,
            fileName = jsonName,
            mimeType = "application/json",
            bytes = jsonPayload.toByteArray(Charsets.UTF_8)
        )

        val csvName = "friogest_validades_$stamp.csv"
        val csvPayload = buildExpiryCsvReport(batches)
        uploadFileMultipart(
            accessToken = accessToken,
            folderId = folderId,
            fileName = csvName,
            mimeType = "text/csv",
            bytes = csvPayload.toByteArray(Charsets.UTF_8)
        )

        jsonName to csvName
    }

    suspend fun listBackupFiles(accessToken: String): List<DriveFileEntry> =
        listDriveFilesByQuery(
            accessToken = accessToken,
            query = "trashed = false and name contains 'friogest_backup_' and mimeType = 'application/json'"
        )

    suspend fun listInvoiceFilesOnDrive(accessToken: String): List<DriveFileEntry> =
        listDriveFilesByQuery(
            accessToken = accessToken,
            query = "trashed = false and (mimeType = 'application/xml' or mimeType = 'text/xml' or mimeType = 'application/pdf' or name contains '.xml' or name contains '.XML' or name contains '.pdf')"
        )

    suspend fun downloadFileBytes(accessToken: String, fileId: String): ByteArray =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Falha ao baixar arquivo do Drive (${resp.code}).")
                }
                resp.body?.bytes() ?: ByteArray(0)
            }
        }

    fun parseBackupJson(jsonString: String): ParsedBackupPayload {
        val root = JSONObject(jsonString)
        val products = mutableListOf<Product>()
        val batches = mutableListOf<MeatBatch>()

        val prodArr = root.optJSONArray("products")
        if (prodArr != null) {
            for (i in 0 until prodArr.length()) {
                val obj = prodArr.optJSONObject(i) ?: continue
                products.add(
                    Product(
                        id = obj.optString("id", ""),
                        internalCode = obj.optString("internalCode", ""),
                        barcode = obj.optString("barcode", ""),
                        name = obj.optString("name", ""),
                        category = MeatCategory.fromRaw(obj.optString("category")).name,
                        defaultUnit = MeasureUnit.fromRaw(obj.optString("defaultUnit")).name,
                        idealTempMin = obj.optDouble("idealTempMin", -2.0),
                        idealTempMax = obj.optDouble("idealTempMax", 4.0)
                    )
                )
            }
        }

        val batchArr = root.optJSONArray("batches")
        if (batchArr != null) {
            for (i in 0 until batchArr.length()) {
                val obj = batchArr.optJSONObject(i) ?: continue
                batches.add(
                    MeatBatch(
                        id = obj.optString("id", ""),
                        productId = obj.optString("productId", ""),
                        productName = obj.optString("productName", ""),
                        internalCode = obj.optString("internalCode", ""),
                        productBarcode = obj.optString("productBarcode", ""),
                        boxTrackingCode = obj.optString("boxTrackingCode", ""),
                        lotNumber = obj.optString("lotNumber", ""),
                        expiryDateMillis = obj.optLong("expiryDateMillis", 0L),
                        arrivalTempCelsius = obj.optDouble("arrivalTempCelsius", 2.0),
                        weightKg = obj.optDouble("weightKg", 0.0),
                        initialWeightKg = obj.optDouble("initialWeightKg", 0.0),
                        boxCount = obj.optLong("boxCount", 0L),
                        initialBoxCount = obj.optLong("initialBoxCount", 0L),
                        baleCount = obj.optLong("baleCount", 0L),
                        initialBaleCount = obj.optLong("initialBaleCount", 0L),
                        receivedBy = obj.optString("receivedBy", ""),
                        receivedAtMillis = obj.optLong("receivedAtMillis", System.currentTimeMillis()),
                        supplierName = obj.optString("supplierName", ""),
                        invoiceNumber = obj.optString("invoiceNumber", ""),
                        status = BatchStatus.fromRaw(obj.optString("status")).name
                    )
                )
            }
        }
        return ParsedBackupPayload(products = products, batches = batches)
    }

    fun buildExpiryCsvReport(batches: List<MeatBatch>): String {
        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM for Excel
        sb.appendLine("CodigoInterno;Produto;Lote;Validade;DiasRestantes;StatusValidade;Kg;Caixas;Fardos;TempChegadaC;QuemRecebeu;DataRecebimento;RastreioCaixa;Fornecedor;NFe")
        batches.sortedBy { it.expiryDateMillis }.forEach { b ->
            val days = b.daysRemaining()
            val tier = b.expiryTier().labelPt
            sb.append(csvEsc(b.internalCode)).append(';')
                .append(csvEsc(b.productName)).append(';')
                .append(csvEsc(b.lotNumber)).append(';')
                .append(csvEsc(ExpiryClassifier.formatDatePtBr(b.expiryDateMillis))).append(';')
                .append(days).append(';')
                .append(csvEsc(tier)).append(';')
                .append(String.format(Locale.US, "%.2f", b.weightKg)).append(';')
                .append(b.boxCount).append(';')
                .append(b.baleCount).append(';')
                .append(String.format(Locale.US, "%.1f", b.arrivalTempCelsius)).append(';')
                .append(csvEsc(b.receivedBy)).append(';')
                .append(csvEsc(ExpiryClassifier.formatDateTimePtBr(b.receivedAtMillis))).append(';')
                .append(csvEsc(b.boxTrackingCode)).append(';')
                .append(csvEsc(b.supplierName)).append(';')
                .append(csvEsc(b.invoiceNumber))
                .append('\n')
        }
        return sb.toString()
    }

    private fun csvEsc(value: String): String {
        val clean = value.replace("\"", "\"\"").replace("\n", " ")
        return "\"$clean\""
    }

    private fun serializeBackupJson(products: List<Product>, batches: List<MeatBatch>): String {
        val root = JSONObject()
        root.put("exportedAtMillis", System.currentTimeMillis())
        root.put("app", "FrioGest")

        val prodArray = JSONArray()
        products.forEach { p ->
            prodArray.put(
                JSONObject().apply {
                    put("id", p.id)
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
        root.put("products", prodArray)

        val batchArray = JSONArray()
        batches.forEach { b ->
            batchArray.put(
                JSONObject().apply {
                    put("id", b.id)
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
                }
            )
        }
        root.put("batches", batchArray)
        return root.toString(2)
    }

    private suspend fun listDriveFilesByQuery(
        accessToken: String,
        query: String
    ): List<DriveFileEntry> = withContext(Dispatchers.IO) {
        val encodedQ = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?q=$encodedQ&orderBy=modifiedTime%20desc&pageSize=25&fields=files(id,name,mimeType,modifiedTime,size)"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Erro ao consultar Google Drive (${resp.code}).")
            }
            val body = resp.body?.string().orEmpty()
            val filesArr = JSONObject(body).optJSONArray("files") ?: return@use emptyList()
            (0 until filesArr.length()).mapNotNull { idx ->
                val f = filesArr.optJSONObject(idx) ?: return@mapNotNull null
                DriveFileEntry(
                    id = f.optString("id"),
                    name = f.optString("name"),
                    mimeType = f.optString("mimeType"),
                    modifiedTime = f.optString("modifiedTime"),
                    sizeBytes = f.optString("size", "0").toLongOrNull() ?: 0L
                )
            }
        }
    }

    private fun ensureBackupFolder(accessToken: String): String {
        val q = URLEncoder.encode(
            "name = 'FrioGest Backups' and mimeType = 'application/vnd.google-apps.folder' and trashed = false",
            "UTF-8"
        )
        val searchReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?q=$q&fields=files(id)")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        httpClient.newCall(searchReq).execute().use { resp ->
            if (resp.isSuccessful) {
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("files")
                if (arr != null && arr.length() > 0) {
                    val id = arr.getJSONObject(0).optString("id")
                    if (id.isNotBlank()) return id
                }
            }
        }

        val metadata = JSONObject().apply {
            put("name", "FrioGest Backups")
            put("mimeType", "application/vnd.google-apps.folder")
        }.toString()

        val createReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files")
            .header("Authorization", "Bearer $accessToken")
            .post(metadata.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        httpClient.newCall(createReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Não foi possível criar pasta de backup no Google Drive (${resp.code}).")
            }
            return JSONObject(resp.body?.string().orEmpty()).getString("id")
        }
    }

    private fun uploadFileMultipart(
        accessToken: String,
        folderId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ) {
        val metadataJson = JSONObject().apply {
            put("name", fileName)
            put("parents", JSONArray().put(folderId))
        }.toString()

        val multipartBody = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadataJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(bytes.toRequestBody(mimeType.toMediaType()))
            .build()

        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart")
            .header("Authorization", "Bearer $accessToken")
            .post(multipartBody)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Falha ao enviar $fileName para o Drive (${resp.code}).")
            }
        }
    }
}
