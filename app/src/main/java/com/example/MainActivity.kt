package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.app.ActivityCompat
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.AppUpdateManager
import com.example.core.AppUpdateUiState
import com.example.core.LicenseStatus
import com.example.ui.AuthGateState
import com.example.ui.NexoViewModel
import com.example.ui.components.AppUpdateDialog
import com.example.ui.screens.AuditsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FinanceScreen
import com.example.ui.screens.InventoryFilterMode
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.LicenseGateScreen
import com.example.ui.screens.ManagementScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SalesScreen
import com.example.ui.screens.ShiftCloseScreen
import com.example.ui.theme.NexoContableTheme
import kotlinx.coroutines.flow.collectLatest
import java.io.File

object NexoRoutes {
  const val DASHBOARD = "dashboard"
  const val SALES = "sales"
  const val INVENTORY = "inventory"
  const val FINANCE = "finance"
  const val REPORTS = "reports"
  const val MANAGEMENT = "management"
  const val AUDITS = "audits"
  const val SHIFT_CLOSE = "shift_close"
}

private data class NavItem(
  val route: String,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

private val NAV_ITEMS = listOf(
  NavItem(NexoRoutes.DASHBOARD, "Inicio", Icons.Filled.Home, Icons.Outlined.Home, "nav_dashboard"),
  NavItem(NexoRoutes.SALES, "Ventas", Icons.Filled.PointOfSale, Icons.Outlined.PointOfSale, "nav_sales"),
  NavItem(NexoRoutes.INVENTORY, "Inventario", Icons.Filled.Inventory2, Icons.Outlined.Inventory2, "nav_inventory"),
  NavItem(NexoRoutes.FINANCE, "Finanzas", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "nav_finance"),
  NavItem(NexoRoutes.REPORTS, "Informes", Icons.Filled.Assessment, Icons.Outlined.Assessment, "nav_reports"),
  NavItem(NexoRoutes.MANAGEMENT, "Gestión", Icons.Filled.Settings, Icons.Outlined.Settings, "nav_management"),
)

class MainActivity : ComponentActivity() {
  private fun requestAllPermissions() {
    val permissions = mutableListOf(Manifest.permission.CAMERA)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      permissions += Manifest.permission.BLUETOOTH_CONNECT
      permissions += Manifest.permission.BLUETOOTH_SCAN
      permissions += Manifest.permission.BLUETOOTH_ADVERTISE
    } else {
      permissions += Manifest.permission.BLUETOOTH
      permissions += Manifest.permission.BLUETOOTH_ADMIN
      permissions += Manifest.permission.ACCESS_FINE_LOCATION
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      permissions += Manifest.permission.POST_NOTIFICATIONS
    }
    val missing = permissions.filter {
      androidx.core.content.ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
    }
    if (missing.isNotEmpty()) {
      ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1001)
    }
  }

  private var nexoViewModel: NexoViewModel? = null
  private val scanBuffer = StringBuilder()
  private var scanFirstTime = 0L

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    requestAllPermissions()
    val container = (application as NexoApplication).container

    setContent {
      NexoContableTheme {
        val viewModel: NexoViewModel = viewModel(factory = NexoViewModel.factory(container))
        nexoViewModel = viewModel
        NexoContableRoot(viewModel = viewModel)
      }
    }
  }

  /** Captura de pistola lectora HID: rafaga de caracteres + Enter. */
  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    val vm = nexoViewModel
    if (event.action == KeyEvent.ACTION_DOWN && vm != null) {
      when (event.keyCode) {
        KeyEvent.KEYCODE_ENTER -> {
          val code = scanBuffer.toString().trim()
          val elapsed = System.currentTimeMillis() - scanFirstTime
          val looksLikeScan = code.length >= 3 && elapsed <= 1_000L &&
            code.all { it.isLetterOrDigit() }
          scanBuffer.setLength(0)
          if (looksLikeScan) {
            vm.handleHardwareScan(code)
            return true
          }
        }
        else -> {
          val ch = event.unicodeChar
          if (ch > 0 && !Character.isISOControl(ch)) {
            if (scanBuffer.isEmpty()) scanFirstTime = System.currentTimeMillis()
            scanBuffer.append(ch.toChar())
          }
        }
      }
    }
    return super.dispatchKeyEvent(event)
  }
}

@Composable
fun NexoContableRoot(viewModel: NexoViewModel) {
  val state by viewModel.appState.collectAsStateWithLifecycle()
  val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
  val period by viewModel.dashboardPeriod.collectAsStateWithLifecycle()
  val saleCart by viewModel.saleCart.collectAsStateWithLifecycle()
  val saleCartTabs by viewModel.saleCartTabs.collectAsStateWithLifecycle()
  val activeSaleCartIndex by viewModel.activeSaleCartIndex.collectAsStateWithLifecycle()
  val purchaseCart by viewModel.purchaseCart.collectAsStateWithLifecycle()
  val lastCompletedSale by viewModel.lastCompletedSale.collectAsStateWithLifecycle()
  val lastCompletedPurchase by viewModel.lastCompletedPurchase.collectAsStateWithLifecycle()
  val pendingBackupPreview by viewModel.pendingBackupPreview.collectAsStateWithLifecycle()
  val licenseReserve by viewModel.licenseReserve.collectAsStateWithLifecycle()
  val activeShift by viewModel.activeShift.collectAsStateWithLifecycle()
  val workShifts by viewModel.workShifts.collectAsStateWithLifecycle()
  val printerMac by viewModel.ticketPrinterMac.collectAsStateWithLifecycle()
  val printerPaperWidthMm by viewModel.printerPaperWidthMm.collectAsStateWithLifecycle()
  val printerEncoding by viewModel.printerEncoding.collectAsStateWithLifecycle()
  val scannedInventoryProduct by viewModel.scannedInventoryProduct.collectAsStateWithLifecycle()
  val scannedCloseProduct by viewModel.scannedCloseProduct.collectAsStateWithLifecycle()
  val scannedProductCode by viewModel.scannedProductCode.collectAsStateWithLifecycle()
  val updateState by viewModel.updateState.collectAsStateWithLifecycle()

  val rootContext = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val snackbarHostState = remember { SnackbarHostState() }
  var readOnlyBypassExpiredGate by remember { mutableStateOf(false) }
  var autoLaunchedInstallerPath by remember { mutableStateOf<String?>(null) }

  val launchApkInstaller: (String) -> Unit = { path ->
    runCatching {
      val intent = AppUpdateManager.createInstallApkIntent(rootContext, File(path))
      rootContext.startActivity(intent)
    }.onFailure { err ->
      viewModel.notifyMessage(err.message ?: "No se pudo abrir el instalador de Android.")
    }
  }

  LaunchedEffect(updateState) {
    when (val cur = updateState) {
      is AppUpdateUiState.ReadyToInstall -> {
        if (autoLaunchedInstallerPath != cur.apkFilePath) {
          autoLaunchedInstallerPath = cur.apkFilePath
          launchApkInstaller(cur.apkFilePath)
        }
      }
      AppUpdateUiState.Idle -> autoLaunchedInstallerPath = null
      else -> Unit
    }
  }

  DisposableEffect(lifecycleOwner, rootContext) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.recheckInstallPermissionAndProceed(rootContext)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(state.licenseStatus.canWrite) {
    if (state.licenseStatus.canWrite) {
      readOnlyBypassExpiredGate = false
    }
  }

  LaunchedEffect(Unit) {
    viewModel.messages.collectLatest { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  when (val auth = state.authState) {
    AuthGateState.Loading -> {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
      }
    }

    AuthGateState.NeedsSetup, is AuthGateState.NeedsLogin -> {
      Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets.safeDrawing,
      ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          AuthScreen(
            authState = auth,
            isBusy = isBusy,
            onSetupBusiness = viewModel::setupBusiness,
            onLogin = viewModel::login,
          )
        }
      }
    }

    is AuthGateState.Authenticated -> {
      val expiredLicense = state.licenseStatus as? LicenseStatus.Expired
      if (expiredLicense != null && !readOnlyBypassExpiredGate) {
        Scaffold(
          snackbarHost = { SnackbarHost(snackbarHostState) },
          contentWindowInsets = WindowInsets.safeDrawing,
        ) { innerPadding ->
          Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            LicenseGateScreen(
              state = state,
              expiredStatus = expiredLicense,
              isBusy = isBusy,
              reserve = licenseReserve,
              onRequestLicenseCode = viewModel::requestLicenseCode,
              onActivateLicenseCode = viewModel::activateLicenseCode,
              onContinueReadOnly = { readOnlyBypassExpiredGate = true },
            )
          }
        }
      } else {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = backStackEntry?.destination
        val isAuditsRoute = currentDestination?.route == NexoRoutes.AUDITS
        val appContext = LocalContext.current
        LaunchedEffect(currentDestination?.route) {
          viewModel.setCurrentRoute(currentDestination?.route ?: NexoRoutes.DASHBOARD)
        }
        LaunchedEffect(
          state.products,
          state.licenseStatus,
          state.systemNotificationsEnabled,
          state.alertPrefsState,
        ) {
          viewModel.syncSystemNotifications(appContext)
        }
        LaunchedEffect(auth.username) {
          viewModel.checkAppUpdateIfNeeded(appContext)
          while (true) {
            kotlinx.coroutines.delay(AppUpdateManager.RECHECK_INTERVAL_MS)
            viewModel.checkAppUpdateIfNeeded(appContext)
          }
        }
        DisposableEffect(auth.username, appContext) {
          val cm = appContext.getSystemService(ConnectivityManager::class.java)
          val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
              viewModel.checkAppUpdateIfNeeded(appContext)
            }
          }
          val registered = runCatching {
            cm?.registerDefaultNetworkCallback(callback)
            cm != null
          }.getOrDefault(false)
          onDispose {
            if (registered) {
              runCatching { cm?.unregisterNetworkCallback(callback) }
            }
          }
        }

        var inventoryFilterMode by remember { mutableStateOf(InventoryFilterMode.ALL) }
        var managementSubTab by remember { mutableIntStateOf(0) }
        var auditsInitialTab by remember { mutableIntStateOf(0) }
        var externalNewProductCode by remember { mutableStateOf<String?>(null) }

        val visibleNavItems = remember(auth.isSeller) {
          if (auth.isSeller) {
            listOf(
              NavItem(NexoRoutes.DASHBOARD, "Inicio", Icons.Filled.Home, Icons.Outlined.Home, "nav_dashboard"),
              NavItem(NexoRoutes.SALES, "Ventas", Icons.Filled.PointOfSale, Icons.Outlined.PointOfSale, "nav_sales"),
              NavItem(NexoRoutes.FINANCE, "Gastos", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "nav_finance"),
            )
          } else {
            NAV_ITEMS
          }
        }

        LaunchedEffect(auth.isSeller, currentDestination?.route) {
          val route = currentDestination?.route
          if (auth.isSeller && route != null && route !in setOf(NexoRoutes.DASHBOARD, NexoRoutes.SALES, NexoRoutes.FINANCE)) {
            navController.navigate(NexoRoutes.DASHBOARD) {
              popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
              launchSingleTop = true
            }
          }
        }

        val navigateSingleTop: (String) -> Unit = { route ->
          navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
              saveState = true
            }
            launchSingleTop = true
            restoreState = true
          }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
          val useRail = maxWidth >= 600.dp

          Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
              if (!useRail && !isAuditsRoute) {
                NavigationBar {
                  val bottomItems = visibleNavItems.filterNot { it.route == NexoRoutes.REPORTS }
                  bottomItems.forEach { item ->
                    val selected = currentDestination?.hierarchy?.any {
                      it.route == item.route || (!auth.isSeller && item.route == NexoRoutes.MANAGEMENT && currentDestination.route == NexoRoutes.REPORTS)
                    } == true
                    NavigationBarItem(
                      selected = selected,
                      onClick = {
                        if (item.route == NexoRoutes.INVENTORY) inventoryFilterMode = InventoryFilterMode.ALL
                        navigateSingleTop(item.route)
                      },
                      icon = {
                        Icon(
                          if (selected) item.selectedIcon else item.unselectedIcon,
                          contentDescription = item.label,
                        )
                      },
                      label = {
                        Text(
                          item.label,
                          maxLines = 1,
                          softWrap = false,
                          overflow = TextOverflow.Ellipsis,
                        )
                      },
                      modifier = Modifier.testTag(item.testTag),
                    )
                  }
                }
              }
            },
          ) { innerPadding ->
            Row(
              modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            ) {
              if (useRail && !isAuditsRoute) {
                NavigationRail {
                  visibleNavItems.forEach { item ->
                    val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
                    NavigationRailItem(
                      selected = selected,
                      onClick = {
                        if (item.route == NexoRoutes.INVENTORY) inventoryFilterMode = InventoryFilterMode.ALL
                        navigateSingleTop(item.route)
                      },
                      icon = {
                        Icon(
                          if (selected) item.selectedIcon else item.unselectedIcon,
                          contentDescription = item.label,
                        )
                      },
                      label = { Text(item.label) },
                      modifier = Modifier.testTag(item.testTag),
                    )
                  }
                }
              }

              NavHost(
                navController = navController,
                startDestination = NexoRoutes.DASHBOARD,
                enterTransition = { fadeIn(animationSpec = tween(110)) },
                exitTransition = { fadeOut(animationSpec = tween(80)) },
                popEnterTransition = { fadeIn(animationSpec = tween(110)) },
                popExitTransition = { fadeOut(animationSpec = tween(80)) },
                modifier = Modifier.weight(1f).fillMaxSize(),
              ) {
                composable(NexoRoutes.DASHBOARD) {
                  DashboardScreen(
                    state = state,
                    period = period,
                    activeShift = activeShift,
                    workShifts = workShifts,
                    onOpenShift = viewModel::openShift,
                    onCloseShiftRequested = { navController.navigate(NexoRoutes.SHIFT_CLOSE) },
                    onSelectPeriod = viewModel::setDashboardPeriod,
                    onNavigateToLowStock = {
                      inventoryFilterMode = InventoryFilterMode.LOW_STOCK
                      navigateSingleTop(NexoRoutes.INVENTORY)
                    },
                    onNavigateToOutOfStock = {
                      inventoryFilterMode = InventoryFilterMode.OUT_OF_STOCK
                      navigateSingleTop(NexoRoutes.INVENTORY)
                    },
                    onNavigateToReports = {
                      navigateSingleTop(NexoRoutes.REPORTS)
                    },
                    onNavigateToLicense = {
                      managementSubTab = 1
                      navigateSingleTop(NexoRoutes.MANAGEMENT)
                    },
                    onMarkAlertsSeen = viewModel::markDashboardAlertsSeen,
                    onDismissLicenseAlert = viewModel::dismissLicenseAlert,
                    onDismissOutOfStockAlert = viewModel::dismissOutOfStockAlert,
                    onDismissLowStockAlert = viewModel::dismissLowStockAlert,
                    onDismissAllAlerts = viewModel::dismissAllDashboardAlerts,
                    onEnableSystemNotifications = viewModel::setSystemNotificationsEnabled,
                    onNavigateToSales = { navigateSingleTop(NexoRoutes.SALES) },
                    onNavigateToExpenses = { navigateSingleTop(NexoRoutes.FINANCE) },
                    onLogout = {
                      readOnlyBypassExpiredGate = false
                      viewModel.logout()
                    },
                  )
                }

                composable(NexoRoutes.SALES) {
                  SalesScreen(
                    state = state,
                    cart = saleCart,
                    lastCompletedSale = lastCompletedSale,
                    isBusy = isBusy,
                    saleCartTabs = saleCartTabs,
                    activeSaleCartIndex = activeSaleCartIndex,
                    printerPaperWidthMm = printerPaperWidthMm,
                    onSelectSaleCart = viewModel::selectSaleCart,
                    onCreateSaleCart = viewModel::createSaleCart,
                    onCloseSaleCart = viewModel::closeSaleCart,
                    onAddToCart = { product -> viewModel.addToSaleCart(product) },
                    onAddToCartWithQty = { product, qty -> viewModel.addToSaleCart(product, qty) },
                    onUpdateCartQty = viewModel::updateSaleCartQty,
                    onRemoveFromCart = viewModel::removeFromSaleCart,
                    onClearCart = viewModel::clearSaleCart,
                    onConfirmSale = viewModel::confirmSale,
                    onOpenReceipt = viewModel::openReceipt,
                    onDismissReceipt = viewModel::dismissReceiptDialog,
                    onShareReceiptPdf = viewModel::shareReceiptPdf,
                    onPrintReceiptPdf = viewModel::printReceiptPdf,
                    onPrintTicket = viewModel::printTicket,
                    onBarcodeNotFoundCreateProduct = { code ->
                      if (!auth.isSeller) {
                        externalNewProductCode = code
                        inventoryFilterMode = InventoryFilterMode.ALL
                        navigateSingleTop(NexoRoutes.INVENTORY)
                      }
                    },
                    onMessage = viewModel::notifyMessage,
                    activeShift = activeShift,
                    onProcessSaleReturn = viewModel::processSaleReturn,
                    onPrintPartialCut = viewModel::printPartialCutTicket,
                    onVerifyAdminPassword = viewModel::verifyAdminPassword,
                  )
                }

                composable(NexoRoutes.INVENTORY) {
                  if (!auth.isSeller) {
                  InventoryScreen(
                    state = state,
                    isBusy = isBusy,
                    initialFilterMode = inventoryFilterMode,
                    externalNewProductCode = externalNewProductCode,
                    onClearExternalNewProductCode = { externalNewProductCode = null },
                    scannedProduct = scannedInventoryProduct,
                    onClearScannedProduct = viewModel::clearScannedInventoryProduct,
                    onCreateTempCameraUri = viewModel::createTempCameraUri,
                    onSaveProductImageUri = viewModel::saveProductImageFromUri,
                    onSaveProductImageFile = viewModel::saveProductImageFromFile,
                    onSaveProduct = viewModel::saveProduct,
                    onRecordMovement = viewModel::recordInventoryMovement,
                    onAdjustStock = viewModel::adjustStock,
                    onScanResult = viewModel::handleHardwareScan,
                    onVerifyAdminPassword = viewModel::verifyAdminPassword,
                    onDecodeCropBitmapFromUri = viewModel::decodeProductBitmapFromUri,
                    onDecodeCropBitmapFromFile = viewModel::decodeProductBitmapFromFile,
                    onSaveCroppedBitmap = viewModel::saveCroppedProductBitmap,
                    onAddCategory = viewModel::addCategory,
                    onRenameCategory = viewModel::renameCategory,
                    onRemoveCategory = viewModel::removeCategory,
                    printerPaperWidthMm = printerPaperWidthMm,
                    onPrintAvailableInventoryTicket = viewModel::printInventoryStockTicket,
                    onSaveAvailableInventoryPdf = viewModel::saveAvailableInventoryPdfToUri,
                    onShareAvailableInventoryPdf = viewModel::shareAvailableInventoryPdf,
                    onPrintAvailableInventoryPdf = viewModel::printAvailableInventoryPdf,
                    onSetProductActive = viewModel::setProductActive,
                    onMessage = viewModel::notifyMessage,
                  )
                  }
                }

                composable(NexoRoutes.FINANCE) {
                  FinanceScreen(
                    state = state,
                    purchaseCart = purchaseCart,
                    activeShift = activeShift,
                    isBusy = isBusy,
                    lastCompletedPurchase = lastCompletedPurchase,
                    printerPaperWidthMm = printerPaperWidthMm,
                    scannedProductCode = scannedProductCode,
                    onClearScannedProductCode = viewModel::clearScannedProductCode,
                    onPurchaseDialogVisibilityChanged = viewModel::setPurchaseEntryDialogOpen,
                    onAddToPurchaseCart = viewModel::addToPurchaseCart,
                    onRemoveFromPurchaseCart = viewModel::removeFromPurchaseCart,
                    onConfirmPurchase = viewModel::confirmPurchase,
                    onMarkPurchasePaid = viewModel::markPurchaseAsPaid,
                    onDismissPurchaseReceipt = viewModel::dismissPurchaseReceiptDialog,
                    onOpenPurchaseReceipt = viewModel::openPurchaseReceipt,
                    onSharePurchasePdf = viewModel::sharePurchasePdf,
                    onSavePurchasePdfToUri = viewModel::savePurchasePdfToUri,
                    onPrintPurchasePdf = viewModel::printPurchasePdf,
                    onPrintPurchaseTicket = viewModel::printPurchaseTicket,
                    onCreateProduct = viewModel::createProductForPurchase,
                    onCreateTempCameraUri = viewModel::createTempCameraUri,
                    onSaveProductImageUri = viewModel::saveProductImageFromUri,
                    onSaveProductImageFile = viewModel::saveProductImageFromFile,
                    onDecodeCropBitmapFromUri = viewModel::decodeProductBitmapFromUri,
                    onDecodeCropBitmapFromFile = viewModel::decodeProductBitmapFromFile,
                    onSaveCroppedBitmap = viewModel::saveCroppedProductBitmap,
                    onAddCategory = viewModel::addCategory,
                    onUpdateProductSalePrice = viewModel::updateProductSalePrice,
                    onRecordExpense = viewModel::recordExpense,
                    onRecordManualCash = viewModel::recordManualCashMovement,
                    onUpdateOpeningCash = viewModel::updateOpeningCashBalance,
                    onVerifyAdminPassword = viewModel::verifyAdminPassword,
                    onOpenAudits = { tab ->
                      auditsInitialTab = tab
                      navController.navigate(NexoRoutes.AUDITS)
                    },
                    onMessage = viewModel::notifyMessage,
                  )
                }

                composable(NexoRoutes.REPORTS) {
                  if (!auth.isSeller) {
                    ReportsScreen(
                      state = state,
                      isBusy = isBusy,
                      buildPayload = viewModel::buildReportPayload,
                      onSharePdf = viewModel::shareReportPdf,
                      onSavePdfToUri = viewModel::saveReportPdfToUri,
                      onPrintPdf = viewModel::printReportPdf,
                    )
                  }
                }

                composable(NexoRoutes.MANAGEMENT) {
                  if (!auth.isSeller) {
                    ManagementScreen(
                      state = state,
                      isBusy = isBusy,
                      initialSubTab = managementSubTab,
                      pendingBackupPreview = pendingBackupPreview,
                      onOpenReports = { navController.navigate(NexoRoutes.REPORTS) },
                      onExportBackup = viewModel::exportBackupToUri,
                      onInspectBackup = viewModel::inspectBackupUri,
                      onCancelBackupRestore = viewModel::cancelBackupRestore,
                      onConfirmBackupRestore = viewModel::confirmBackupRestore,
                      reserve = licenseReserve,
                      onRequestLicenseCode = viewModel::requestLicenseCode,
                      onActivateLicenseCode = viewModel::activateLicenseCode,
                      printerMac = printerMac,
                      printerPaperWidthMm = printerPaperWidthMm,
                      printerEncoding = printerEncoding,
                      onSelectPrinter = viewModel::setTicketPrinterMac,
                      onSelectPrinterPaperWidthMm = viewModel::setPrinterPaperWidthMm,
                      onSelectPrinterEncoding = viewModel::setPrinterEncoding,
                      onPrintTestTicket = viewModel::printTestTicket,
                      systemNotificationsEnabled = state.systemNotificationsEnabled,
                      onToggleSystemNotifications = viewModel::setSystemNotificationsEnabled,
                      onSaveSettings = viewModel::updateBusinessSettings,
                      onChangePassword = viewModel::changePassword,
                      onVerifyAdminPassword = viewModel::verifyAdminPassword,
                      onCreateSeller = viewModel::createSellerUser,
                      onSetUserActive = viewModel::setUserActive,
                      onResetUserPassword = viewModel::resetUserPassword,
                      onLogout = {
                        readOnlyBypassExpiredGate = false
                        viewModel.logout()
                      },
                    )
                  }
                }

                composable(NexoRoutes.AUDITS) {
                  if (!auth.isSeller) {
                    AuditsScreen(
                      state = state,
                      isBusy = isBusy,
                      initialTab = auditsInitialTab,
                      onBack = { navController.popBackStack() },
                      onComputeCashSnapshot = viewModel::computeCashAuditSnapshot,
                      onSaveCashDenomination = viewModel::saveCashDenomination,
                      onDeleteCashDenomination = viewModel::deleteCashDenomination,
                      onSaveCashAudit = viewModel::saveCashAudit,
                      onBuildInventoryAuditDraft = viewModel::buildInventoryAuditDraft,
                      onSaveInventoryAudit = viewModel::saveInventoryAudit,
                      onSaveQrImageUri = viewModel::saveQrImageFromUri,
                      onSavePaymentAccount = viewModel::savePaymentAccount,
                      onDeletePaymentAccount = viewModel::deletePaymentAccount,
                    )
                  }
                }
                composable(NexoRoutes.SHIFT_CLOSE) {
                  if (!auth.isSeller) {
                    ShiftCloseScreen(
                      state = state,
                      isBusy = isBusy,
                      activeShift = activeShift,
                      workShifts = workShifts,
                      printerPaperWidthMm = printerPaperWidthMm,
                      scannedProduct = scannedCloseProduct,
                      onClearScannedProduct = viewModel::clearScannedCloseProduct,
                      onScanResult = viewModel::handleHardwareScan,
                      onRecordExpense = viewModel::recordExpense,
                      onAdjustStock = viewModel::adjustStock,
                      onRecordWriteOff = viewModel::recordShiftWriteOff,
                      onDownloadPdf = viewModel::saveShiftPdfToUri,
                      onBack = { navController.popBackStack() },
                      onCloseShift = viewModel::closeShift,
                      onReopenShift = viewModel::reopenLastShift,
                      onPrintTicket = viewModel::printShiftTicket,
                      onSharePdf = viewModel::shareShiftPdf,
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  AppUpdateDialog(
    updateState = updateState,
    onStartDownload = { viewModel.startApkUpdateDownload(rootContext) },
    onCancelDownload = viewModel::cancelApkUpdateDownload,
    onPostpone = viewModel::postponeApkUpdate,
    onOpenInstallPermissionSettings = {
      runCatching {
        rootContext.startActivity(AppUpdateManager.createUnknownSourcesSettingsIntent(rootContext))
      }.onFailure {
        viewModel.notifyMessage("Abre Ajustes > Aplicaciones > Nexo Contable para permitir fuentes desconocidas.")
      }
    },
    onLaunchInstaller = launchApkInstaller,
  )
}
