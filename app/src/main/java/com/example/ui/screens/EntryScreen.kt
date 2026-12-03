package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ExpiryClassifier
import com.example.data.model.MeatCategory
import com.example.data.model.Product
import com.example.data.parser.BarcodeGs1Parser
import com.example.ui.components.ThermalChip
import com.example.ui.theme.ColdNavy
import com.example.ui.theme.IceBluePrimary
import com.example.ui.theme.TempAlertHot
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryScreen(
    products: List<Product>,
    defaultOperatorName: String,
    scannedMeatBarcode: String?,
    scannedBoxBarcode: String?,
    onConsumeScannedMeat: () -> Unit,
    onConsumeScannedBox: () -> Unit,
    isSaving: Boolean,
    onLaunchScanner: (ScanTargetMode) -> Unit,
    onSaveEntry: (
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
        category: MeatCategory
    ) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var matchedProductId by rememberSaveable { mutableStateOf<String?>(null) }
    var internalCode by rememberSaveable { mutableStateOf("") }
    var productName by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf(MeatCategory.BOVINO) }
    var productBarcode by rememberSaveable { mutableStateOf("") }
    var boxTrackingCode by rememberSaveable { mutableStateOf("") }
    var lotNumber by rememberSaveable { mutableStateOf("") }
    var expiryDateMillis by rememberSaveable {
        mutableLongStateOf(ExpiryClassifier.startOfDayMillis(System.currentTimeMillis() + 30L * 86_400_000L))
    }
    var arrivalTempText by rememberSaveable { mutableStateOf("2.0") }
    var weightKgText by rememberSaveable { mutableStateOf("") }
    var boxCountText by rememberSaveable { mutableStateOf("") }
    var baleCountText by rememberSaveable { mutableStateOf("") }
    var receivedBy by rememberSaveable { mutableStateOf(defaultOperatorName) }
    var receivedAtMillis by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var supplierName by rememberSaveable { mutableStateOf("") }
    var invoiceNumber by rememberSaveable { mutableStateOf("") }
    var formNotice by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }

    var showExpiryPicker by remember { mutableStateOf(false) }
    var showReceivedPicker by remember { mutableStateOf(false) }

    fun applyProductMatch(product: Product) {
        matchedProductId = product.id
        internalCode = product.internalCode
        productName = product.name
        selectedCategory = product.categoryEnum
        if (product.barcode.isNotBlank()) productBarcode = product.barcode
        formNotice = "Produto encontrado no catálogo: ${product.internalCode} - ${product.name}"
    }

    // Apply scanned meat barcode
    LaunchedEffect(scannedMeatBarcode) {
        if (!scannedMeatBarcode.isNullOrBlank()) {
            val parsed = BarcodeGs1Parser.parse(scannedMeatBarcode)
            val code = parsed.gtinOrEan ?: parsed.rawValue
            productBarcode = code
            if (parsed.weightKg != null && weightKgText.isBlank()) {
                weightKgText = String.format(Locale.US, "%.2f", parsed.weightKg)
            }
            val match = products.firstOrNull {
                it.barcode.equals(code, ignoreCase = true) ||
                    it.internalCode.equals(code, ignoreCase = true)
            }
            if (match != null) {
                applyProductMatch(match)
            } else {
                formNotice = "Código da carne lido: $code. Complete ou associe ao código interno."
            }
            onConsumeScannedMeat()
        }
    }

    // Apply scanned box tracking barcode (with GS1-128 auto-fill!)
    LaunchedEffect(scannedBoxBarcode) {
        if (!scannedBoxBarcode.isNullOrBlank()) {
            val parsed = BarcodeGs1Parser.parse(scannedBoxBarcode)
            boxTrackingCode = parsed.boxTrackingCode ?: parsed.rawValue
            parsed.lotNumber?.let { lotNumber = it }
            parsed.expiryDateMillis?.let { expiryDateMillis = it }
            parsed.weightKg?.let { weightKgText = String.format(Locale.US, "%.2f", it) }
            parsed.gtinOrEan?.let { gtin ->
                if (productBarcode.isBlank()) productBarcode = gtin
                val match = products.firstOrNull { it.barcode == gtin || it.barcode == gtin.trimStart('0') }
                if (match != null) applyProductMatch(match)
            }
            formNotice = "Rastreio da caixa lido (${parsed.kind.labelPt})"
            onConsumeScannedBox()
        }
    }

    val matchingCatalogSuggestions = remember(internalCode, productName, products) {
        val q = internalCode.trim().ifBlank { productName.trim() }
        if (q.isEmpty()) products.take(5)
        else products.filter {
            it.internalCode.contains(q, ignoreCase = true) ||
                it.name.contains(q, ignoreCase = true)
        }.take(5)
    }

    val parsedTemp = arrivalTempText.replace(",", ".").toDoubleOrNull() ?: 2.0

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("entry_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Nova Entrada na Câmara Fria") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("entry_back_btn")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ColdNavy,
                    titleContentColor = Color.White
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Dual Barcode Scanner Strip
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Leitura Rápida por Câmera",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onLaunchScanner(ScanTargetMode.MEAT_BARCODE) },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("entry_scan_meat_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = IceBluePrimary)
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cód. Carne", maxLines = 1)
                        }
                        Button(
                            onClick = { onLaunchScanner(ScanTargetMode.BOX_TRACKING) },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("entry_scan_box_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = ColdNavy)
                        ) {
                            Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rastreio Caixa", maxLines = 1)
                        }
                    }
                    if (formNotice != null) {
                        Text(
                            text = formNotice!!,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Quick suggestions from catalog by internal butcher code
            if (matchingCatalogSuggestions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Atalhos do Catálogo (Cód. Interno)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        matchingCatalogSuggestions.forEach { prod ->
                            FilterChip(
                                selected = matchedProductId == prod.id,
                                onClick = { applyProductMatch(prod) },
                                label = { Text("${prod.internalCode} • ${prod.name}") }
                            )
                        }
                    }
                }
            }

            // Product Identification
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = internalCode,
                    onValueChange = {
                        internalCode = it.uppercase()
                        matchedProductId = products.firstOrNull { p ->
                            p.internalCode.equals(it.trim(), ignoreCase = true)
                        }?.id
                    },
                    label = { Text("Cód. Interno *") },
                    placeholder = { Text("Ex: AC-01") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.42f)
                        .testTag("entry_internal_code_input")
                )
                OutlinedTextField(
                    value = productName,
                    onValueChange = { productName = it },
                    label = { Text("Nome da Carne / Corte *") },
                    placeholder = { Text("Ex: Picanha Bovina") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.58f)
                        .testTag("entry_product_name_input")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MeatCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.labelPt) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = productBarcode,
                    onValueChange = { productBarcode = it },
                    label = { Text("Cód. Barras Carne") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("entry_meat_barcode_input")
                )
                OutlinedTextField(
                    value = boxTrackingCode,
                    onValueChange = { boxTrackingCode = it },
                    label = { Text("Rastreio da Caixa") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("entry_box_tracking_input")
                )
            }

            // Lot & Expiry
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = lotNumber,
                    onValueChange = { lotNumber = it },
                    label = { Text("Lote *") },
                    placeholder = { Text("Ex: L2026-01") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.45f)
                        .testTag("entry_lot_input")
                )
                OutlinedButton(
                    onClick = { showExpiryPicker = true },
                    modifier = Modifier
                        .weight(0.55f)
                        .height(56.dp)
                        .testTag("entry_expiry_button"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Val: ${ExpiryClassifier.formatDatePtBr(expiryDateMillis)}")
                }
            }

            // Quick expiry presets
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(3, 7, 15, 30, 60, 90).forEach { days ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            expiryDateMillis = ExpiryClassifier.startOfDayMillis(
                                System.currentTimeMillis() + days * 86_400_000L
                            )
                        },
                        label = { Text("+$days dias") }
                    )
                }
            }

            // Temperature + Quantities
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = arrivalTempText,
                    onValueChange = { arrivalTempText = it },
                    label = { Text("Temp. Chegada (°C) *") },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Thermostat,
                            contentDescription = null,
                            tint = if (parsedTemp > 7.0) TempAlertHot else IceBluePrimary
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("entry_temp_input")
                )
                Column(horizontalAlignment = Alignment.End) {
                    ThermalChip(tempCelsius = parsedTemp)
                    if (parsedTemp > 7.0) {
                        Text(
                            text = "Acima de 7°C!",
                            style = MaterialTheme.typography.labelSmall,
                            color = TempAlertHot
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = weightKgText,
                    onValueChange = { weightKgText = it },
                    label = { Text("Peso (kg)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.1f)
                        .testTag("entry_kg_input")
                )
                OutlinedTextField(
                    value = boxCountText,
                    onValueChange = { boxCountText = it.filter { c -> c.isDigit() } },
                    label = { Text("Caixas") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("entry_boxes_input")
                )
                OutlinedTextField(
                    value = baleCountText,
                    onValueChange = { baleCountText = it.filter { c -> c.isDigit() } },
                    label = { Text("Fardos") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("entry_bales_input")
                )
            }

            // Receiver & Date + Optional Supplier/Invoice
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = receivedBy,
                    onValueChange = { receivedBy = it },
                    label = { Text("Quem Recebeu *") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("entry_receiver_input")
                )
                OutlinedButton(
                    onClick = { showReceivedPicker = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("entry_received_date_btn"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Dia: ${ExpiryClassifier.formatDatePtBr(receivedAtMillis)}")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = supplierName,
                    onValueChange = { supplierName = it },
                    label = { Text("Frigorífico (opcional)") },
                    placeholder = { Text("Livre p/ entrada manual") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("entry_supplier_input")
                )
                OutlinedTextField(
                    value = invoiceNumber,
                    onValueChange = { invoiceNumber = it },
                    label = { Text("Nº NF-e (opcional)") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.8f)
                        .testTag("entry_nfe_input")
                )
            }

            if (formError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = formError!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                enabled = !isSaving,
                onClick = {
                    val kg = weightKgText.replace(",", ".").toDoubleOrNull() ?: 0.0
                    val boxes = boxCountText.toLongOrNull() ?: 0L
                    val bales = baleCountText.toLongOrNull() ?: 0L
                    val temp = arrivalTempText.replace(",", ".").toDoubleOrNull()
                    when {
                        internalCode.isBlank() -> formError = "Informe o código interno do açougue."
                        productName.isBlank() -> formError = "Informe o nome do corte ou produto."
                        lotNumber.isBlank() -> formError = "Informe o número do lote."
                        temp == null -> formError = "Temperatura de chegada inválida."
                        kg <= 0.0 && boxes <= 0L && bales <= 0L -> formError = "Informe quantidade em kg, caixas ou fardos."
                        receivedBy.isBlank() -> formError = "Informe quem recebeu o produto."
                        else -> {
                            formError = null
                            onSaveEntry(
                                matchedProductId,
                                productName,
                                internalCode,
                                productBarcode,
                                boxTrackingCode,
                                lotNumber,
                                expiryDateMillis,
                                temp,
                                kg,
                                boxes,
                                bales,
                                receivedBy,
                                receivedAtMillis,
                                supplierName,
                                invoiceNumber,
                                selectedCategory
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("entry_save_button"),
                colors = ButtonDefaults.buttonColors(containerColor = ColdNavy),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isSaving) "Salvando na Câmara Fria..." else "Salvar Entrada no Estoque",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showExpiryPicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = expiryDateMillis)
        DatePickerDialog(
            onDismissRequest = { showExpiryPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let {
                            expiryDateMillis = ExpiryClassifier.startOfDayMillis(it + 12 * 3_600_000L)
                        }
                        showExpiryPicker = false
                    }
                ) { Text("Confirmar") }
            },
            dismissButton = {
                TextButton(onClick = { showExpiryPicker = false }) { Text("Cancelar") }
            }
        ) {
            DatePicker(state = state)
        }
    }

    if (showReceivedPicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = receivedAtMillis)
        DatePickerDialog(
            onDismissRequest = { showReceivedPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let {
                            receivedAtMillis = ExpiryClassifier.startOfDayMillis(it + 12 * 3_600_000L)
                        }
                        showReceivedPicker = false
                    }
                ) { Text("Confirmar") }
            },
            dismissButton = {
                TextButton(onClick = { showReceivedPicker = false }) { Text("Cancelar") }
            }
        ) {
            DatePicker(state = state)
        }
    }
}
