package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.drive.DriveFileEntry
import com.example.data.model.DraftImportItem
import com.example.data.model.ExpiryClassifier
import com.example.data.model.Product
import com.example.ui.theme.ColdNavy
import com.example.ui.theme.IceBluePrimary
import com.example.ui.viewmodel.DriveSyncUiState
import com.example.ui.viewmodel.ImportNfeUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportNfeScreen(
    uiState: ImportNfeUiState,
    driveState: DriveSyncUiState,
    existingProducts: List<Product>,
    defaultOperatorName: String,
    scannedDanfeCode: String?,
    onConsumeScannedDanfe: () -> Unit,
    isSaving: Boolean,
    onPickXmlUri: (android.net.Uri) -> Unit,
    onPickImageUri: (android.net.Uri) -> Unit,
    onPickPdfUri: (android.net.Uri) -> Unit,
    onScanDanfe: () -> Unit,
    onConnectDriveInvoices: () -> Unit,
    onSelectDriveInvoice: (DriveFileEntry) -> Unit,
    onUpdateItem: (String, (DraftImportItem) -> DraftImportItem) -> Unit,
    onAddManualItemToImport: () -> Unit,
    onConfirmImport: (List<DraftImportItem>, String, Long) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var receiverName by remember { mutableStateOf(defaultOperatorName) }
    var globalTempText by remember { mutableStateOf("2.0") }

    val xmlPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { onPickXmlUri(it) }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { onPickPdfUri(it) }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { onPickImageUri(it) }
    }

    LaunchedEffect(scannedDanfeCode) {
        if (!scannedDanfeCode.isNullOrBlank()) {
            onConsumeScannedDanfe()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("import_nfe_screen"),
        topBar = {
            TopAppBar(
                title = { Text("Importar Nota Fiscal (NF-e)") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("import_back_btn")) {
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
        when (uiState) {
            is ImportNfeUiState.Idle -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(16.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text(
                            text = "Escolha como deseja puxar os produtos da nota:",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    item {
                        ImportSourceCard(
                            icon = Icons.Filled.Code,
                            title = "Arquivo XML da NF-e (Offline / Rápido)",
                            subtitle = "Extrai produtos, pesos, lotes e validades do XML oficial.",
                            buttonLabel = "Selecionar XML",
                            tag = "import_xml_btn",
                            onClick = { xmlPicker.launch(arrayOf("text/xml", "application/xml", "*/*")) }
                        )
                    }

                    item {
                        ImportSourceCard(
                            icon = Icons.Filled.AutoAwesome,
                            title = "Foto da DANFE (Leitura Inteligente IA)",
                            subtitle = "Usa câmera/galeria para ler automaticamente os cortes e quantidades.",
                            buttonLabel = "Escolher Foto",
                            tag = "import_photo_btn",
                            onClick = {
                                imagePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }

                    item {
                        ImportSourceCard(
                            icon = Icons.Filled.PictureAsPdf,
                            title = "PDF da DANFE (Leitura Inteligente IA)",
                            subtitle = "Extrai a lista de carnes diretamente do PDF da nota fiscal.",
                            buttonLabel = "Selecionar PDF",
                            tag = "import_pdf_btn",
                            onClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                        )
                    }

                    item {
                        ImportSourceCard(
                            icon = Icons.Filled.QrCodeScanner,
                            title = "Código de Barras / Chave DANFE",
                            subtitle = "Escaneie a chave de 44 dígitos ou QR Code da nota para iniciar.",
                            buttonLabel = "Escanear DANFE",
                            tag = "import_scan_danfe_btn",
                            onClick = onScanDanfe
                        )
                    }

                    // Google Drive NF-e Browser
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Filled.CloudDownload, contentDescription = null, tint = ColdNavy)
                                        Text(
                                            text = "Notas Fiscais no Google Drive",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = ColdNavy
                                        )
                                    }
                                    TextButton(onClick = onConnectDriveInvoices) {
                                        Text("Buscar no Drive")
                                    }
                                }

                                when (driveState) {
                                    is DriveSyncUiState.Loading -> {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Text(driveState.message, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    is DriveSyncUiState.Ready -> {
                                        if (driveState.invoices.isEmpty()) {
                                            Text(
                                                text = "Nenhum XML ou PDF encontrado no Drive.",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        } else {
                                            driveState.invoices.take(6).forEach { file ->
                                                OutlinedButton(
                                                    onClick = { onSelectDriveInvoice(file) },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(10.dp)
                                                ) {
                                                    Text(
                                                        text = file.name,
                                                        modifier = Modifier.weight(1f),
                                                        maxLines = 1
                                                    )
                                                    Text("Importar")
                                                }
                                            }
                                        }
                                    }
                                    is DriveSyncUiState.Error -> {
                                        Text(
                                            text = driveState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    DriveSyncUiState.Idle -> {
                                        Text(
                                            text = "Toque em \"Buscar no Drive\" para listar arquivos XML/PDF da sua nuvem.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            is ImportNfeUiState.Processing -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = IceBluePrimary, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(uiState.message, style = MaterialTheme.typography.titleMedium)
                }
            }

            is ImportNfeUiState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Falha na Importação",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = uiState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onReset, modifier = Modifier.height(48.dp)) {
                        Text("Tentar Outro Método")
                    }
                }
            }

            is ImportNfeUiState.Review -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(16.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = ColdNavy),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${uiState.sourceLabel} • NF ${uiState.invoiceNumber.ifBlank { "S/N" }}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                if (uiState.supplierName.isNotBlank()) {
                                    Text(
                                        text = "Fornecedor: ${uiState.supplierName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFBAE6FD)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val darkCardFieldColors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        cursorColor = Color.White,
                                        focusedBorderColor = IceBluePrimary,
                                        unfocusedBorderColor = Color(0xFF475569)
                                    )
                                    OutlinedTextField(
                                        value = receiverName,
                                        onValueChange = { receiverName = it },
                                        label = { Text("Quem recebeu", color = Color(0xFFCBD5E1)) },
                                        colors = darkCardFieldColors,
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = globalTempText,
                                        onValueChange = { globalTempText = it },
                                        label = { Text("Temp °C", color = Color(0xFFCBD5E1)) },
                                        colors = darkCardFieldColors,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(0.6f)
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        val t = globalTempText.replace(",", ".").toDoubleOrNull() ?: 2.0
                                        uiState.items.forEach { item ->
                                            onUpdateItem(item.localKey) { it.copy(arrivalTempCelsius = t) }
                                        }
                                    }
                                ) {
                                    Text("Aplicar temperatura a todos os itens", color = Color(0xFF38BDF8))
                                }
                            }
                        }
                    }

                    items(uiState.items, key = { it.localKey }) { item ->
                        ReviewImportItemCard(
                            item = item,
                            existingProducts = existingProducts,
                            onUpdate = { transform -> onUpdateItem(item.localKey, transform) }
                        )
                    }

                    item {
                        OutlinedButton(
                            onClick = onAddManualItemToImport,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Adicionar Item na Conferência")
                        }
                    }

                    item {
                        val selectedCount = uiState.items.count { it.selected && it.productName.isNotBlank() }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onReset,
                                modifier = Modifier
                                    .weight(0.4f)
                                    .height(54.dp)
                            ) {
                                Text("Descartar")
                            }
                            Button(
                                enabled = !isSaving && selectedCount > 0 && receiverName.isNotBlank(),
                                onClick = {
                                    onConfirmImport(
                                        uiState.items.filter { it.selected && it.productName.isNotBlank() },
                                        receiverName,
                                        System.currentTimeMillis()
                                    )
                                },
                                modifier = Modifier
                                    .weight(0.6f)
                                    .height(54.dp)
                                    .testTag("confirm_import_nfe_btn"),
                                colors = ButtonDefaults.buttonColors(containerColor = ColdNavy)
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (isSaving) "Gravando..." else "Importar ($selectedCount)")
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportSourceCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    buttonLabel: String,
    tag: String,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = IceBluePrimary,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(26.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(
                onClick = onClick,
                modifier = Modifier
                    .height(48.dp)
                    .testTag(tag),
                colors = ButtonDefaults.buttonColors(containerColor = ColdNavy),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(buttonLabel, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ReviewImportItemCard(
    item: DraftImportItem,
    existingProducts: List<Product>,
    onUpdate: ((DraftImportItem) -> DraftImportItem) -> Unit
) {
    var kgStr by remember(item.localKey) {
        mutableStateOf(if (item.weightKg > 0) String.format(Locale.US, "%.2f", item.weightKg) else "")
    }
    var boxStr by remember(item.localKey) {
        mutableStateOf(if (item.boxCount > 0) item.boxCount.toString() else "")
    }
    var baleStr by remember(item.localKey) {
        mutableStateOf(if (item.baleCount > 0) item.baleCount.toString() else "")
    }
    var expiryStr by remember(item.localKey) {
        mutableStateOf(ExpiryClassifier.formatDatePtBr(item.expiryDateMillis))
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = item.selected,
                    onCheckedChange = { checked -> onUpdate { it.copy(selected = checked) } }
                )
                OutlinedTextField(
                    value = item.internalCode,
                    onValueChange = { code ->
                        val matched = existingProducts.firstOrNull {
                            it.internalCode.equals(code.trim(), ignoreCase = true)
                        }
                        onUpdate {
                            it.copy(
                                internalCode = code.uppercase(),
                                productName = matched?.name ?: it.productName
                            )
                        }
                    },
                    label = { Text("Cód. Interno") },
                    singleLine = true,
                    modifier = Modifier.weight(0.45f)
                )
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = item.productName,
                    onValueChange = { name -> onUpdate { it.copy(productName = name) } },
                    label = { Text("Corte / Produto") },
                    singleLine = true,
                    modifier = Modifier.weight(0.75f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = item.lotNumber,
                    onValueChange = { lot -> onUpdate { it.copy(lotNumber = lot) } },
                    label = { Text("Lote") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = expiryStr,
                    onValueChange = { raw ->
                        expiryStr = raw
                        ExpiryClassifier.parseDateBrOrIso(raw)?.let { millis ->
                            onUpdate { it.copy(expiryDateMillis = millis) }
                        }
                    },
                    label = { Text("Validade (dd/MM/aaaa)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = kgStr,
                    onValueChange = { v ->
                        kgStr = v
                        onUpdate { it.copy(weightKg = v.replace(",", ".").toDoubleOrNull() ?: 0.0) }
                    },
                    label = { Text("Kg") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = boxStr,
                    onValueChange = { v ->
                        val clean = v.filter { it.isDigit() }
                        boxStr = clean
                        onUpdate { it.copy(boxCount = clean.toLongOrNull() ?: 0L) }
                    },
                    label = { Text("Cx") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.7f)
                )
                OutlinedTextField(
                    value = baleStr,
                    onValueChange = { v ->
                        val clean = v.filter { it.isDigit() }
                        baleStr = clean
                        onUpdate { it.copy(baleCount = clean.toLongOrNull() ?: 0L) }
                    },
                    label = { Text("Fd") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.7f)
                )
            }
        }
    }
}
