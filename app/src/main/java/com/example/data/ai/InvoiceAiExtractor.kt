package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.DraftImportItem
import com.example.data.model.ExpiryClassifier
import com.example.data.parser.NfeParseResult
import com.example.data.parser.NfeXmlParser
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

class InvoiceAiExtractor {

    private val invoiceSchema = Schema.obj(
        properties = mapOf(
            "supplierName" to Schema.string(description = "Nome do frigorífico ou fornecedor emitente da nota"),
            "invoiceNumber" to Schema.string(description = "Número da nota fiscal (NF-e / DANFE)"),
            "items" to Schema.array(
                description = "Lista de produtos cárneos/itens encontrados na nota fiscal",
                items = Schema.obj(
                    properties = mapOf(
                        "productName" to Schema.string(description = "Descrição do corte ou produto"),
                        "internalCode" to Schema.string(description = "Código do produto na nota ou sigla curta"),
                        "barcode" to Schema.string(description = "Código EAN/GTIN se visível na nota"),
                        "lotNumber" to Schema.string(description = "Número do lote se informado"),
                        "expiryDateIso" to Schema.string(description = "Data de validade no formato YYYY-MM-DD se visível"),
                        "weightKg" to Schema.double(description = "Peso total em kg"),
                        "boxCount" to Schema.integer(description = "Quantidade de caixas"),
                        "baleCount" to Schema.integer(description = "Quantidade de fardos")
                    ),
                    optionalProperties = listOf("internalCode", "barcode", "lotNumber", "expiryDateIso", "boxCount", "baleCount")
                )
            )
        ),
        optionalProperties = listOf("supplierName", "invoiceNumber")
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = invoiceSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary AI model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun extractFromImage(bitmap: Bitmap): NfeParseResult {
        val prompt = content {
            image(bitmap)
            text(INVOICE_EXTRACTION_PROMPT)
        }
        return executeExtraction(prompt)
    }

    suspend fun extractFromPdfBytes(pdfBytes: ByteArray): NfeParseResult {
        require(pdfBytes.size <= MAX_INLINE_BYTES) {
            "O arquivo PDF excede o limite de 18 MB para leitura inteligente."
        }
        val prompt = content {
            inlineData(pdfBytes, "application/pdf")
            text(INVOICE_EXTRACTION_PROMPT)
        }
        return executeExtraction(prompt)
    }

    private suspend fun executeExtraction(promptContent: Content): NfeParseResult {
        if (runCatching { FirebaseApp.getInstance() }.isFailure) {
            throw IllegalStateException("Leitura inteligente por IA indisponível sem google-services.json. Use XML, DANFE ou entrada manual.")
        }
        val jsonText = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }
        if (jsonText.isBlank()) {
            throw IllegalStateException("A leitura inteligente retornou resposta vazia.")
        }
        return parseStructuredJson(jsonText)
    }

    private fun parseStructuredJson(jsonString: String): NfeParseResult {
        val root = JSONObject(jsonString)
        val supplier = root.optString("supplierName", "").trim()
        val invoiceNo = root.optString("invoiceNumber", "").trim()
        val itemsArr = root.optJSONArray("items")
        val defaultExpiry = ExpiryClassifier.startOfDayMillis(
            System.currentTimeMillis() + 30L * 86_400_000L
        )
        val parsedItems = mutableListOf<DraftImportItem>()

        if (itemsArr != null) {
            for (i in 0 until itemsArr.length()) {
                val obj = itemsArr.optJSONObject(i) ?: continue
                val name = obj.optString("productName", "").trim()
                if (name.isEmpty()) continue
                val code = obj.optString("internalCode", "").trim()
                    .ifBlank { "NF-${i + 1}" }
                    .uppercase()
                    .take(32)
                val barcode = obj.optString("barcode", "").trim().take(64)
                val lot = obj.optString("lotNumber", "").trim()
                    .ifBlank { "L-NF-${invoiceNo.ifBlank { "${i + 1}" }}" }
                    .take(64)
                val expiryIso = obj.optString("expiryDateIso", "").trim()
                val expiryMillis = ExpiryClassifier.parseDateBrOrIso(expiryIso) ?: defaultExpiry
                val weightKg = obj.optDouble("weightKg", 0.0).let { if (it.isNaN() || it < 0) 0.0 else it }
                val boxes = obj.optLong("boxCount", 0L).coerceAtLeast(0L)
                val bales = obj.optLong("baleCount", 0L).coerceAtLeast(0L)

                parsedItems.add(
                    DraftImportItem(
                        localKey = UUID.randomUUID().toString(),
                        productName = name.take(120),
                        internalCode = code,
                        barcode = barcode,
                        lotNumber = lot,
                        expiryDateMillis = expiryMillis,
                        weightKg = weightKg,
                        boxCount = boxes,
                        baleCount = bales,
                        supplierName = supplier.take(120),
                        invoiceNumber = invoiceNo.take(64),
                        category = NfeXmlParser.inferCategory(name)
                    )
                )
            }
        }
        return NfeParseResult(
            supplierName = supplier,
            invoiceNumber = invoiceNo,
            items = parsedItems
        )
    }

    private companion object {
        const val TAG = "InvoiceAiExtractor"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        const val MAX_INLINE_BYTES = 18 * 1024 * 1024
        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable", "overloaded", "high demand",
            "resource exhausted", "resource_exhausted",
            "quota", "rate limit", "too many requests", "deadline exceeded"
        )
        const val INVOICE_EXTRACTION_PROMPT =
            "Extraia todos os produtos alimentícios/carnes desta nota fiscal (DANFE). " +
            "Informe o fornecedor/frigorífico, número da NF-e, e para cada item: nome do corte, código do item, " +
            "código EAN se houver, número do lote, data de validade (YYYY-MM-DD), peso em kg, quantidade de caixas e fardos. " +
            "Responda estritamente no schema JSON solicitado."
    }
}
