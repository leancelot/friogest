package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.InvoiceAiExtractor
import com.example.data.model.DraftImportItem
import com.example.data.model.ExpiryClassifier
import com.example.data.model.MeatCategory
import com.example.data.parser.BarcodeGs1Parser
import com.example.data.parser.NfeXmlParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface ImportNfeUiState {
    data object Idle : ImportNfeUiState
    data class Processing(val message: String) : ImportNfeUiState
    data class Review(
        val sourceLabel: String,
        val supplierName: String,
        val invoiceNumber: String,
        val items: List<DraftImportItem>
    ) : ImportNfeUiState
    data class Error(val message: String) : ImportNfeUiState
}

class ImportNfeViewModel(
    private val aiExtractor: InvoiceAiExtractor = InvoiceAiExtractor()
) : ViewModel() {

    private val _uiState = MutableStateFlow<ImportNfeUiState>(ImportNfeUiState.Idle)
    val uiState: StateFlow<ImportNfeUiState> = _uiState.asStateFlow()

    fun importFromXmlUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.value = ImportNfeUiState.Processing("Lendo arquivo XML da NF-e...")
            try {
                val result = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        NfeXmlParser.parse(stream)
                    } ?: throw IllegalStateException("Não foi possível abrir o arquivo XML.")
                }
                if (result.items.isEmpty()) {
                    _uiState.value = ImportNfeUiState.Error("Nenhum produto encontrado neste arquivo XML.")
                } else {
                    _uiState.value = ImportNfeUiState.Review(
                        sourceLabel = "XML NF-e",
                        supplierName = result.supplierName,
                        invoiceNumber = result.invoiceNumber,
                        items = result.items
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Erro ao ler XML", e)
                _uiState.value = ImportNfeUiState.Error(e.localizedMessage ?: "Falha ao ler XML da NF-e.")
            }
        }
    }

    fun importFromBytes(fileName: String, bytes: ByteArray) {
        viewModelScope.launch {
            val isXml = fileName.lowercase().endsWith(".xml")
            _uiState.value = ImportNfeUiState.Processing(
                if (isXml) "Processando XML do Google Drive..." else "Lendo PDF do Drive com IA..."
            )
            try {
                val result = withContext(Dispatchers.IO) {
                    if (isXml) {
                        NfeXmlParser.parseXmlString(bytes.toString(Charsets.UTF_8))
                    } else {
                        aiExtractor.extractFromPdfBytes(bytes)
                    }
                }
                if (result.items.isEmpty()) {
                    _uiState.value = ImportNfeUiState.Error("Nenhum produto extraído de $fileName.")
                } else {
                    _uiState.value = ImportNfeUiState.Review(
                        sourceLabel = "Google Drive ($fileName)",
                        supplierName = result.supplierName,
                        invoiceNumber = result.invoiceNumber,
                        items = result.items
                    )
                }
            } catch (e: TimeoutCancellationException) {
                _uiState.value = ImportNfeUiState.Error("Tempo limite excedido na leitura da nota. Tente novamente.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Erro ao processar arquivo do Drive", e)
                _uiState.value = ImportNfeUiState.Error(e.localizedMessage ?: "Erro ao processar arquivo do Drive.")
            }
        }
    }

    fun importFromImageUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.value = ImportNfeUiState.Processing("Extraindo itens da foto da DANFE com IA...")
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    decodeScaledBitmap(context, uri)
                } ?: throw IllegalStateException("Não foi possível carregar a imagem selecionada.")

                val result = aiExtractor.extractFromImage(bitmap)
                if (result.items.isEmpty()) {
                    _uiState.value = ImportNfeUiState.Error("Não foi possível identificar itens de carne nesta foto.")
                } else {
                    _uiState.value = ImportNfeUiState.Review(
                        sourceLabel = "Foto DANFE (IA)",
                        supplierName = result.supplierName,
                        invoiceNumber = result.invoiceNumber,
                        items = result.items
                    )
                }
            } catch (e: TimeoutCancellationException) {
                _uiState.value = ImportNfeUiState.Error("Tempo esgotado ao analisar a foto. Verifique a conexão e tente novamente.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Erro na leitura inteligente de foto", e)
                _uiState.value = ImportNfeUiState.Error(e.localizedMessage ?: "Falha ao analisar foto da nota.")
            }
        }
    }

    fun importFromPdfUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.value = ImportNfeUiState.Processing("Analisando PDF da DANFE com IA...")
            try {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Não foi possível abrir o PDF.")
                }
                val result = aiExtractor.extractFromPdfBytes(bytes)
                if (result.items.isEmpty()) {
                    _uiState.value = ImportNfeUiState.Error("Nenhum produto extraído deste PDF.")
                } else {
                    _uiState.value = ImportNfeUiState.Review(
                        sourceLabel = "PDF DANFE (IA)",
                        supplierName = result.supplierName,
                        invoiceNumber = result.invoiceNumber,
                        items = result.items
                    )
                }
            } catch (e: TimeoutCancellationException) {
                _uiState.value = ImportNfeUiState.Error("Tempo esgotado na leitura do PDF.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Erro ao analisar PDF", e)
                _uiState.value = ImportNfeUiState.Error(e.localizedMessage ?: "Falha ao processar PDF da nota.")
            }
        }
    }

    fun startFromDanfeKey(rawKeyOrQr: String) {
        val parsed = BarcodeGs1Parser.parse(rawKeyOrQr)
        val nfeNo = parsed.invoiceNumber?.takeIf { it.isNotBlank() } ?: rawKeyOrQr.takeLast(9)
        val defaultExpiry = ExpiryClassifier.startOfDayMillis(System.currentTimeMillis() + 30L * 86_400_000L)
        _uiState.value = ImportNfeUiState.Review(
            sourceLabel = "Chave DANFE",
            supplierName = "",
            invoiceNumber = nfeNo,
            items = listOf(
                DraftImportItem(
                    localKey = UUID.randomUUID().toString(),
                    productName = "",
                    internalCode = "AC-01",
                    barcode = "",
                    lotNumber = "L-NF-$nfeNo",
                    expiryDateMillis = defaultExpiry,
                    weightKg = 0.0,
                    boxCount = 1L,
                    baleCount = 0L,
                    supplierName = "",
                    invoiceNumber = nfeNo,
                    category = MeatCategory.BOVINO
                )
            )
        )
    }

    fun updateItem(localKey: String, transform: (DraftImportItem) -> DraftImportItem) {
        val current = _uiState.value as? ImportNfeUiState.Review ?: return
        _uiState.value = current.copy(
            items = current.items.map { if (it.localKey == localKey) transform(it) else it }
        )
    }

    fun addEmptyItem() {
        val current = _uiState.value as? ImportNfeUiState.Review ?: return
        val defaultExpiry = ExpiryClassifier.startOfDayMillis(System.currentTimeMillis() + 30L * 86_400_000L)
        val newItem = DraftImportItem(
            localKey = UUID.randomUUID().toString(),
            productName = "",
            internalCode = "AC-${current.items.size + 1}",
            barcode = "",
            lotNumber = "L-NF-${current.invoiceNumber.ifBlank { "01" }}",
            expiryDateMillis = defaultExpiry,
            weightKg = 0.0,
            boxCount = 1L,
            baleCount = 0L,
            supplierName = current.supplierName,
            invoiceNumber = current.invoiceNumber
        )
        _uiState.value = current.copy(items = current.items + newItem)
    }

    fun reset() {
        _uiState.value = ImportNfeUiState.Idle
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        var sampleSize = 1
        while (maxDim / sampleSize > 1600) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    }

    private companion object {
        const val TAG = "ImportNfeVM"
    }
}
