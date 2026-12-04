package com.example

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlowSafe
import com.example.auth.currentFirebaseUserOrNull
import com.example.auth.signOut
import com.example.data.drive.GoogleDriveSyncService
import com.example.data.firebase.FirestoreProvider
import com.example.data.firebase.configureAppCheck
import com.example.data.firebase.isFirebaseInitialized
import com.example.data.model.MeatBatch
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.repository.InventoryRepository
import com.example.notifications.ExpiryAlertWorker
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BarcodeScannerScreen
import com.example.ui.screens.BatchDetailAndExitDialog
import com.example.ui.screens.CloudAndAlertsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EntryScreen
import com.example.ui.screens.ImportNfeScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.ScanTargetMode
import com.example.ui.theme.ColdNavy
import com.example.ui.theme.FrioGestTheme
import com.example.ui.theme.IceBluePrimary
import com.example.ui.viewmodel.DriveSyncViewModel
import com.example.ui.viewmodel.ImportNfeViewModel
import com.example.ui.viewmodel.InventoryDashboardData
import com.example.ui.viewmodel.InventoryViewModel
import com.example.ui.viewmodel.UiState

private object Routes {
    const val DASHBOARD = "dashboard"
    const val INVENTORY = "inventory"
    const val REPORTS = "reports"
    const val CLOUD = "cloud"
    const val ENTRY = "entry"
    const val IMPORT_NFE = "import_nfe"
    const val SCANNER_BASE = "scanner"
    const val SCANNER_ROUTE = "scanner/{mode}"
}

private enum class MainTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
    val testTag: String
) {
    DASHBOARD(Routes.DASHBOARD, R.string.nav_dashboard, Icons.Filled.Dashboard, "nav_dashboard"),
    INVENTORY(Routes.INVENTORY, R.string.nav_inventory, Icons.Filled.Inventory2, "nav_inventory"),
    REPORTS(Routes.REPORTS, R.string.nav_reports, Icons.Filled.Assessment, "nav_reports"),
    CLOUD(Routes.CLOUD, R.string.nav_sync, Icons.Filled.CloudSync, "nav_cloud")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Mandatory: App Check must be configured before Firebase operations or Compose content.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            FrioGestTheme {
                FrioGestRoot()
            }
        }
    }
}

private data class AppSession(
    val uid: String,
    val email: String,
    val displayName: String,
    val isOfflineLocalMode: Boolean
)

@Composable
private fun FrioGestRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val firebaseConfigured = remember(context) { isFirebaseInitialized(context) }
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }
    val currentUser by remember(context, firebaseConfigured) {
        authStateFlowSafe(context)
    }.collectAsStateWithLifecycle(initialValue = currentFirebaseUserOrNull(context))
    var offlineModeEnabled by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(firebaseConfigured) {
        if (firebaseConfigured) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val activeSession: AppSession? = when {
        currentUser != null -> {
            val u = currentUser!!
            AppSession(
                uid = u.uid,
                email = u.email.orEmpty(),
                displayName = u.displayName.orEmpty(),
                isOfflineLocalMode = false
            )
        }
        !firebaseConfigured && offlineModeEnabled -> AppSession(
            uid = "offline_local",
            email = "Modo Offline Local (no aparelho)",
            displayName = "Câmara Fria Local",
            isOfflineLocalMode = true
        )
        else -> null
    }

    if (activeSession == null) {
        AuthScreen(
            firebaseConfigured = firebaseConfigured,
            onAuthSuccess = {},
            onEnterOfflineMode = { offlineModeEnabled = true }
        )
    } else {
        key(activeSession.uid) {
            AuthenticatedAppShell(
                session = activeSession,
                credentialManager = credentialManager,
                onExitOfflineMode = { offlineModeEnabled = false }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedAppShell(
    session: AppSession,
    credentialManager: CredentialManager?,
    onExitOfflineMode: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val driveService = remember(appContext) { GoogleDriveSyncService(appContext) }
    val repository = remember(appContext, session.isOfflineLocalMode) {
        if (session.isOfflineLocalMode) {
            InventoryRepository(db = null, appContext = appContext)
        } else {
            InventoryRepository(FirestoreProvider.getDatabase(appContext), appContext)
        }
    }
    val prefsRepository = remember(appContext) { AppPreferencesRepository(appContext) }

    val inventoryViewModel: InventoryViewModel = viewModel(
        key = "inv_${session.uid}",
        factory = viewModelFactory {
            initializer {
                InventoryViewModel(
                    repository = repository,
                    prefsRepository = prefsRepository,
                    currentUserId = session.uid,
                    onTriggerExpiryWorker = {
                        runCatching { ExpiryAlertWorker.runImmediateCheck(appContext) }
                    }
                )
            }
        }
    )

    val importNfeViewModel: ImportNfeViewModel = viewModel(
        key = "nfe_${session.uid}",
        factory = viewModelFactory {
            initializer { ImportNfeViewModel() }
        }
    )

    val driveSyncViewModel: DriveSyncViewModel = viewModel(
        key = "drv_${session.uid}",
        factory = viewModelFactory {
            initializer {
                DriveSyncViewModel(
                    driveService = driveService,
                    inventoryRepository = repository,
                    prefsRepository = prefsRepository,
                    currentUserId = session.uid
                )
            }
        }
    )

    LaunchedEffect(session.uid) {
        runCatching { ExpiryAlertWorker.schedulePeriodic(appContext) }
    }

    val uiState by inventoryViewModel.uiState.collectAsStateWithLifecycle()
    val searchQuery by inventoryViewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by inventoryViewModel.selectedCategory.collectAsStateWithLifecycle()
    val selectedExpiryTier by inventoryViewModel.selectedExpiryTier.collectAsStateWithLifecycle()
    val includeDepleted by inventoryViewModel.includeDepleted.collectAsStateWithLifecycle()
    val actionMessage by inventoryViewModel.actionMessage.collectAsStateWithLifecycle()
    val isSaving by inventoryViewModel.isSaving.collectAsStateWithLifecycle()

    val importNfeState by importNfeViewModel.uiState.collectAsStateWithLifecycle()
    val driveState by driveSyncViewModel.uiState.collectAsStateWithLifecycle()
    val pendingConsent by driveSyncViewModel.pendingConsent.collectAsStateWithLifecycle()

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        driveSyncViewModel.onConsentResult(result.resultCode == Activity.RESULT_OK, result.data)
    }

    LaunchedEffect(pendingConsent) {
        pendingConsent?.let { pendingIntent ->
            consentLauncher.launch(IntentSenderRequest.Builder(pendingIntent).build())
        }
    }

    LaunchedEffect(actionMessage) {
        actionMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            inventoryViewModel.clearMessage()
        }
    }

    var scannedMeatBarcode by remember { mutableStateOf<String?>(null) }
    var scannedBoxBarcode by remember { mutableStateOf<String?>(null) }
    var scannedDanfeCode by remember { mutableStateOf<String?>(null) }
    var scannerReturnRoute by remember { mutableStateOf(Routes.ENTRY) }

    var selectedBatchDialog by remember { mutableStateOf<MeatBatch?>(null) }
    var openExitTabInDialog by remember { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val isMainTabRoute = currentRoute in MainTab.entries.map { it.route }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openScanner(mode: ScanTargetMode, returnTo: String) {
        scannerReturnRoute = returnTo
        navController.navigate("${Routes.SCANNER_BASE}/${mode.name}")
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets.navigationBars,
            topBar = {
                if (isMainTabRoute) {
                    TopAppBar(
                        title = { Text(stringResource(R.string.app_name)) },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = ColdNavy,
                            titleContentColor = Color.White
                        )
                    )
                }
            },
            bottomBar = {
                if (isMainTabRoute && !useNavRail) {
                    NavigationBar {
                        MainTab.entries.forEach { tab ->
                            val label = stringResource(tab.labelRes)
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = { navigateToTab(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = label) },
                                label = { Text(label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (currentRoute == Routes.DASHBOARD || currentRoute == Routes.INVENTORY) {
                    Box {
                        ExtendedFloatingActionButton(
                            onClick = { showFabMenu = true },
                            icon = { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_add_entry)) },
                            text = { Text("Nova Entrada") },
                            containerColor = IceBluePrimary,
                            contentColor = Color.White,
                            modifier = Modifier.testTag("main_fab_add")
                        )
                        DropdownMenu(
                            expanded = showFabMenu,
                            onDismissRequest = { showFabMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Entrada Manual Livre") },
                                leadingIcon = { Icon(Icons.Filled.AddBox, contentDescription = null) },
                                onClick = {
                                    showFabMenu = false
                                    navController.navigate(Routes.ENTRY)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Importar NF-e (XML / Foto / PDF / Drive)") },
                                leadingIcon = { Icon(Icons.Filled.ReceiptLong, contentDescription = null) },
                                onClick = {
                                    showFabMenu = false
                                    navController.navigate(Routes.IMPORT_NFE)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Escanear Carne ou Caixa") },
                                leadingIcon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null) },
                                onClick = {
                                    showFabMenu = false
                                    openScanner(ScanTargetMode.BOX_TRACKING, Routes.ENTRY)
                                }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isMainTabRoute && useNavRail) {
                    NavigationRail {
                        Spacer(Modifier.height(12.dp))
                        MainTab.entries.forEach { tab ->
                            val label = stringResource(tab.labelRes)
                            NavigationRailItem(
                                selected = currentRoute == tab.route,
                                onClick = { navigateToTab(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = label) },
                                label = { Text(label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = Routes.DASHBOARD,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(Routes.DASHBOARD) {
                        StateContent(uiState = uiState) { data ->
                            DashboardScreen(
                                data = data,
                                onSelectTier = { tier ->
                                    inventoryViewModel.selectExpiryTier(tier)
                                    navigateToTab(Routes.INVENTORY)
                                },
                                onOpenManualEntry = { navController.navigate(Routes.ENTRY) },
                                onOpenScanner = { openScanner(ScanTargetMode.SEARCH_LOOKUP, Routes.INVENTORY) },
                                onOpenImportNfe = { navController.navigate(Routes.IMPORT_NFE) },
                                onOpenInventorySearch = { navigateToTab(Routes.INVENTORY) },
                                onBatchClick = { batch ->
                                    selectedBatchDialog = batch
                                    openExitTabInDialog = false
                                },
                                onQuickExit = { batch ->
                                    selectedBatchDialog = batch
                                    openExitTabInDialog = true
                                }
                            )
                        }
                    }

                    composable(Routes.INVENTORY) {
                        StateContent(uiState = uiState) { data ->
                            InventoryScreen(
                                data = data,
                                searchQuery = searchQuery,
                                selectedCategory = selectedCategory,
                                selectedExpiryTier = selectedExpiryTier,
                                includeDepleted = includeDepleted,
                                onSearchQueryChange = inventoryViewModel::updateSearchQuery,
                                onSelectCategory = inventoryViewModel::selectCategory,
                                onSelectExpiryTier = inventoryViewModel::selectExpiryTier,
                                onToggleIncludeDepleted = inventoryViewModel::toggleIncludeDepleted,
                                onOpenScannerSearch = { openScanner(ScanTargetMode.SEARCH_LOOKUP, Routes.INVENTORY) },
                                onOpenManualEntry = { navController.navigate(Routes.ENTRY) },
                                onBatchClick = { batch ->
                                    selectedBatchDialog = batch
                                    openExitTabInDialog = false
                                },
                                onQuickExit = { batch ->
                                    selectedBatchDialog = batch
                                    openExitTabInDialog = true
                                }
                            )
                        }
                    }

                    composable(Routes.REPORTS) {
                        StateContent(uiState = uiState) { data ->
                            ReportsScreen(
                                data = data,
                                csvBuilder = driveService::buildExpiryCsvReport,
                                onSelectTierInInventory = { tier ->
                                    inventoryViewModel.selectExpiryTier(tier)
                                    navigateToTab(Routes.INVENTORY)
                                },
                                onBatchClick = { batch ->
                                    selectedBatchDialog = batch
                                    openExitTabInDialog = false
                                },
                                onUploadReportToDrive = {
                                    driveSyncViewModel.backupNow(data.products, data.allBatches)
                                    navigateToTab(Routes.CLOUD)
                                }
                            )
                        }
                    }

                    composable(Routes.CLOUD) {
                        StateContent(uiState = uiState) { data ->
                            CloudAndAlertsScreen(
                                data = data,
                                userEmail = session.email,
                                userName = session.displayName,
                                driveState = driveState,
                                onBackupNow = { driveSyncViewModel.backupNow(data.products, data.allBatches) },
                                onRefreshDrive = driveSyncViewModel::connectAndLoadFiles,
                                onRestoreBackup = driveSyncViewModel::restoreBackup,
                                onToggleAlertThreshold = inventoryViewModel::setAlertThresholdEnabled,
                                onCheckAlertsNow = inventoryViewModel::triggerExpiryCheckNow,
                                onSaveOperatorName = inventoryViewModel::updateOperatorName,
                                onSignOut = {
                                    if (session.isOfflineLocalMode) {
                                        onExitOfflineMode()
                                    } else {
                                        signOut(
                                            context = appContext,
                                            credentialManager = credentialManager,
                                            scope = scope
                                        )
                                    }
                                }
                            )
                        }
                    }

                    composable(Routes.ENTRY) {
                        val successData = (uiState as? UiState.Success)?.data
                        EntryScreen(
                            products = successData?.products.orEmpty(),
                            defaultOperatorName = successData?.preferences?.defaultOperatorName ?: "Conferente",
                            scannedMeatBarcode = scannedMeatBarcode,
                            scannedBoxBarcode = scannedBoxBarcode,
                            onConsumeScannedMeat = { scannedMeatBarcode = null },
                            onConsumeScannedBox = { scannedBoxBarcode = null },
                            isSaving = isSaving,
                            onLaunchScanner = { mode -> openScanner(mode, Routes.ENTRY) },
                            onSaveEntry = { productId, productName, internalCode, productBarcode,
                                            boxTrackingCode, lotNumber, expiryDateMillis,
                                            arrivalTempCelsius, weightKg, boxCount, baleCount,
                                            receivedBy, receivedAtMillis, supplierName,
                                            invoiceNumber, category ->
                                inventoryViewModel.registerEntry(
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
                                    onSuccess = { navController.popBackStack() }
                                )
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Routes.IMPORT_NFE) {
                        val successData = (uiState as? UiState.Success)?.data
                        ImportNfeScreen(
                            uiState = importNfeState,
                            driveState = driveState,
                            existingProducts = successData?.products.orEmpty(),
                            defaultOperatorName = successData?.preferences?.defaultOperatorName ?: "Conferente",
                            scannedDanfeCode = scannedDanfeCode,
                            onConsumeScannedDanfe = { scannedDanfeCode = null },
                            isSaving = isSaving,
                            onPickXmlUri = { uri -> importNfeViewModel.importFromXmlUri(appContext, uri) },
                            onPickImageUri = { uri -> importNfeViewModel.importFromImageUri(appContext, uri) },
                            onPickPdfUri = { uri -> importNfeViewModel.importFromPdfUri(appContext, uri) },
                            onScanDanfe = { openScanner(ScanTargetMode.DANFE_KEY, Routes.IMPORT_NFE) },
                            onConnectDriveInvoices = driveSyncViewModel::connectAndLoadFiles,
                            onSelectDriveInvoice = { file ->
                                driveSyncViewModel.downloadDriveInvoice(file) { name, bytes ->
                                    importNfeViewModel.importFromBytes(name, bytes)
                                }
                            },
                            onUpdateItem = importNfeViewModel::updateItem,
                            onAddManualItemToImport = importNfeViewModel::addEmptyItem,
                            onConfirmImport = { items, receiver, receivedAt ->
                                inventoryViewModel.importReviewedItems(
                                    items = items,
                                    receivedBy = receiver,
                                    receivedAtMillis = receivedAt,
                                    existingProducts = successData?.products.orEmpty(),
                                    onSuccess = {
                                        importNfeViewModel.reset()
                                        navController.popBackStack()
                                    }
                                )
                            },
                            onReset = importNfeViewModel::reset,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(
                        route = Routes.SCANNER_ROUTE,
                        arguments = listOf(navArgument("mode") { type = NavType.StringType })
                    ) { entry ->
                        val modeName = entry.arguments?.getString("mode") ?: ScanTargetMode.MEAT_BARCODE.name
                        val mode = ScanTargetMode.entries.firstOrNull { it.name == modeName }
                            ?: ScanTargetMode.MEAT_BARCODE
                        BarcodeScannerScreen(
                            mode = mode,
                            onBarcodeDetected = { raw ->
                                when (mode) {
                                    ScanTargetMode.MEAT_BARCODE -> {
                                        scannedMeatBarcode = raw
                                        navController.popBackStack()
                                        if (scannerReturnRoute == Routes.ENTRY &&
                                            navController.currentDestination?.route != Routes.ENTRY
                                        ) {
                                            navController.navigate(Routes.ENTRY)
                                        }
                                    }
                                    ScanTargetMode.BOX_TRACKING -> {
                                        scannedBoxBarcode = raw
                                        navController.popBackStack()
                                        if (scannerReturnRoute == Routes.ENTRY &&
                                            navController.currentDestination?.route != Routes.ENTRY
                                        ) {
                                            navController.navigate(Routes.ENTRY)
                                        }
                                    }
                                    ScanTargetMode.DANFE_KEY -> {
                                        scannedDanfeCode = raw
                                        importNfeViewModel.startFromDanfeKey(raw)
                                        navController.popBackStack()
                                    }
                                    ScanTargetMode.SEARCH_LOOKUP -> {
                                        inventoryViewModel.updateSearchQuery(raw)
                                        navController.popBackStack()
                                        navigateToTab(Routes.INVENTORY)
                                    }
                                }
                            },
                            onClose = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    selectedBatchDialog?.let { batch ->
        val successData = (uiState as? UiState.Success)?.data
        val liveBatch = successData?.allBatches?.firstOrNull { it.id == batch.id } ?: batch
        BatchDetailAndExitDialog(
            batch = liveBatch,
            movements = successData?.movements.orEmpty(),
            defaultOperatorName = successData?.preferences?.defaultOperatorName ?: "Conferente",
            initialOpenExitTab = openExitTabInDialog,
            isSaving = isSaving,
            onDismiss = { selectedBatchDialog = null },
            onConfirmExit = { removeKg, removeBoxes, removeBales, reason, operatorName, notes ->
                inventoryViewModel.registerExit(
                    batch = liveBatch,
                    removeKg = removeKg,
                    removeBoxes = removeBoxes,
                    removeBales = removeBales,
                    reason = reason,
                    operatorName = operatorName,
                    notes = notes,
                    onSuccess = { selectedBatchDialog = null }
                )
            },
            onDeleteBatch = {
                inventoryViewModel.deleteBatch(liveBatch.id)
                selectedBatchDialog = null
            }
        )
    }
}

@Composable
private fun StateContent(
    uiState: UiState<InventoryDashboardData>,
    content: @Composable (InventoryDashboardData) -> Unit
) {
    when (uiState) {
        is UiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = IceBluePrimary,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Carregando câmara fria...",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = uiState.message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        is UiState.Success -> content(uiState.data)
    }
}
