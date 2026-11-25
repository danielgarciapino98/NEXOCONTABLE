package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.DashboardPeriod
import com.example.core.Formatters
import com.example.core.LicenseCodeVault
import com.example.core.LicenseReserveState
import com.example.core.LicenseStatus
import com.example.core.TicketPrinter
import com.example.core.LocalImageStore
import com.example.data.backup.BackupManager
import com.example.data.backup.BackupPreview
import com.example.data.local.BusinessConfigEntity
import com.example.data.local.CashAuditEntity
import com.example.data.local.CashDenominationEntity
import com.example.data.local.CashMovementEntity
import com.example.data.local.ExpenseCategory
import com.example.data.local.ExpenseEntity
import com.example.data.local.InventoryAuditWithItems
import com.example.data.local.InventoryMovementEntity
import com.example.data.local.MovementType
import com.example.data.local.PaymentAccountEntity
import com.example.data.local.PaymentMethod
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseWithItems
import com.example.data.local.SaleWithItems
import com.example.data.local.WorkShiftEntity
import com.example.data.pdf.PdfGenerator
import com.example.data.pdf.ReportPayload
import com.example.data.pdf.ReportType
import com.example.data.repository.CashAuditSnapshot
import com.example.data.repository.CashSummary
import com.example.data.repository.InventoryAuditDraftLine
import com.example.data.repository.NexoRepository
import com.example.data.repository.PurchaseCartLine
import com.example.data.repository.SaleCartLine
import com.example.data.repository.ShiftStockAdjustment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets

sealed interface AuthGateState {
  data object Loading : AuthGateState
  data object NeedsSetup : AuthGateState
  data class NeedsLogin(
    val businessName: String,
    val ownerName: String,
    val usernameHint: String = "admin",
  ) : AuthGateState
  data class Authenticated(val username: String) : AuthGateState
}

data class NexoAppState(
  val authState: AuthGateState = AuthGateState.Loading,
  val config: BusinessConfigEntity? = null,
  val licenseStatus: LicenseStatus = LicenseStatus.Trial(0L, 0L, 14),
  val products: List<ProductEntity> = emptyList(),
  val movements: List<InventoryMovementEntity> = emptyList(),
  val sales: List<SaleWithItems> = emptyList(),
  val purchases: List<PurchaseWithItems> = emptyList(),
  val expenses: List<ExpenseEntity> = emptyList(),
  val cashMovements: List<CashMovementEntity> = emptyList(),
  val cashSummary: CashSummary = CashSummary(0L, 0L, 0L, 0L, 0L, 0L),
  val paymentAccounts: List<PaymentAccountEntity> = emptyList(),
  val cashDenominations: List<CashDenominationEntity> = emptyList(),
  val cashAudits: List<CashAuditEntity> = emptyList(),
  val inventoryAudits: List<InventoryAuditWithItems> = emptyList(),
) {
  val hasMovements: Boolean
    get() = sales.isNotEmpty() || purchases.isNotEmpty() || expenses.isNotEmpty() ||
      movements.isNotEmpty() || cashMovements.isNotEmpty()
}

data class SaleCartEntry(
  val product: ProductEntity,
  val quantity: Double,
)

data class PurchaseCartEntry(
  val product: ProductEntity,
  val quantity: Double,
  val unitCostCents: Long,
)

class NexoViewModel(
  private val repository: NexoRepository,
  private val backupManager: BackupManager,
  private val pdfGenerator: PdfGenerator,
  private val imageStore: LocalImageStore,
  private val licenseVault: LicenseCodeVault? = null,
) : ViewModel() {

  init {
    viewModelScope.launch {
      runCatching { repository.syncObservedTime() }
    }
  }

  private val baseDataFlow = combine(
    repository.businessConfigFlow,
    repository.loggedInUsernameFlow,
    repository.productsFlow,
    repository.movementsFlow,
    repository.usersFlow,
  ) { config, username, products, movements, users ->
    Penta(config, username, products, movements, users.firstOrNull()?.username ?: "admin")
  }

  private val financeDataFlow = combine(
    repository.salesFlow,
    repository.purchasesFlow,
    repository.expensesFlow,
    repository.cashMovementsFlow,
    repository.maxObservedTimeMsFlow,
  ) { sales, purchases, expenses, cash, maxObservedMs ->
    Penta(sales, purchases, expenses, cash, maxObservedMs)
  }

  private val auditDataFlow = combine(
    repository.paymentAccountsFlow,
    repository.cashDenominationsFlow,
    repository.cashAuditsFlow,
    repository.inventoryAuditsFlow,
  ) { accounts, denoms, cashAudits, invAudits ->
    Quad(accounts, denoms, cashAudits, invAudits)
  }

  private val licenseStateFlow: Flow<LicenseReserveState> =
    licenseVault?.state ?: flowOf(LicenseReserveState())

  private val clockFlow: Flow<Long> = flow {
    while (true) {
      emit(System.currentTimeMillis())
      delay(60_000L)
    }
  }

  val ticketPrinterMac: StateFlow<String?> = repository.ticketPrinterMacFlow.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = null,
  )

  val activeShift: StateFlow<WorkShiftEntity?> = repository.activeShiftFlow.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = null,
  )

  val workShifts: StateFlow<List<WorkShiftEntity>> = repository.workShiftsFlow.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = emptyList(),
  )

  val licenseReserve: StateFlow<LicenseReserveState> = licenseVault?.state
    ?: MutableStateFlow(LicenseReserveState()).asStateFlow()

  val appState: StateFlow<NexoAppState> = combine(
    baseDataFlow,
    financeDataFlow,
    auditDataFlow,
    licenseStateFlow,
    clockFlow,
  ) { base, fin, aud, _, nowMs ->
    val config = base.first
    val loggedUser = base.second
    val authState = when {
      config == null -> AuthGateState.NeedsSetup
      loggedUser.isNullOrBlank() -> AuthGateState.NeedsLogin(config.businessName, config.ownerName, base.fifth)
      else -> AuthGateState.Authenticated(loggedUser)
    }
    val licenseStatus = repository.evaluateLicense(
      config = config,
      nowMs = nowMs,
      maxObservedPrefMs = fin.fifth,
    )
    val cashSummary = repository.computeCashSummary(fin.fourth)

    NexoAppState(
      authState = authState,
      config = config,
      licenseStatus = licenseStatus,
      products = base.third,
      movements = base.fourth,
      sales = fin.first,
      purchases = fin.second,
      expenses = fin.third,
      cashMovements = fin.fourth,
      cashSummary = cashSummary,
      paymentAccounts = aud.first,
      cashDenominations = aud.second,
      cashAudits = aud.third,
      inventoryAudits = aud.fourth,
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5000),
    initialValue = NexoAppState(),
  )

  private var currentRoute: String = "dashboard"
  private val _scannedInventoryProduct = MutableStateFlow<ProductEntity?>(null)
  val scannedInventoryProduct: StateFlow<ProductEntity?> = _scannedInventoryProduct.asStateFlow()

  private val _scannedCloseProduct = MutableStateFlow<ProductEntity?>(null)
  val scannedCloseProduct: StateFlow<ProductEntity?> = _scannedCloseProduct.asStateFlow()

  fun clearScannedInventoryProduct() {
    _scannedInventoryProduct.value = null
  }

  fun clearScannedCloseProduct() {
    _scannedCloseProduct.value = null
  }

  private val _scannedProductCode = MutableStateFlow<String?>(null)
  val scannedProductCode: StateFlow<String?> = _scannedProductCode.asStateFlow()

  fun clearScannedProductCode() {
    _scannedProductCode.value = null
  }

  fun setCurrentRoute(route: String) {
    currentRoute = route
  }

  /** Procesa un código leído por la pistola OTG (HID). */
  fun handleHardwareScan(code: String) {
    val product = appState.value.products.firstOrNull {
      it.code.equals(code, ignoreCase = true)
    }
    if (product != null) {
      notify("Producto: ${product.name}")
      when (currentRoute) {
        "sales" -> addToSaleCart(product)
        "inventory" -> _scannedInventoryProduct.value = product
        "shift_close" -> _scannedCloseProduct.value = product
        "finance" -> _scannedProductCode.value = code
      }
    } else {
      if (currentRoute == "finance") _scannedProductCode.value = code
      notify("Código $code no encontrado")
    }
  }

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private val _dashboardPeriod = MutableStateFlow(DashboardPeriod.DAY)
  val dashboardPeriod: StateFlow<DashboardPeriod> = _dashboardPeriod.asStateFlow()

  private val _saleCart = MutableStateFlow<List<SaleCartEntry>>(emptyList())
  val saleCart: StateFlow<List<SaleCartEntry>> = _saleCart.asStateFlow()

  private val _purchaseCart = MutableStateFlow<List<PurchaseCartEntry>>(emptyList())
  val purchaseCart: StateFlow<List<PurchaseCartEntry>> = _purchaseCart.asStateFlow()

  private val _lastCompletedSale = MutableStateFlow<SaleWithItems?>(null)
  val lastCompletedSale: StateFlow<SaleWithItems?> = _lastCompletedSale.asStateFlow()

  private val _pendingBackupPreview = MutableStateFlow<BackupPreview?>(null)
  val pendingBackupPreview: StateFlow<BackupPreview?> = _pendingBackupPreview.asStateFlow()

  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val messages = _messages.asSharedFlow()

  private fun notify(msg: String) {
    _messages.tryEmit(msg)
  }

  fun notifyMessage(msg: String) {
    notify(msg)
  }

  fun setDashboardPeriod(period: DashboardPeriod) {
    _dashboardPeriod.value = period
  }

  fun setupBusiness(
    businessName: String,
    ownerName: String,
    username: String,
    password: String,
    currencyCode: String,
    currencySymbol: String,
    initialCashCents: Long,
  ) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.setupBusinessAndAdmin(
          businessName = businessName,
          ownerName = ownerName,
          username = username,
          password = password,
          currencyCode = currencyCode,
          currencySymbol = currencySymbol,
          initialCashCents = initialCashCents,
        ).onFailure { notify(it.message ?: "Error al configurar el negocio") }
          .onSuccess { notify("Negocio configurado correctamente") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun login(username: String, password: String) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.login(username, password)
          .onFailure { notify(it.message ?: "Credenciales inválidas") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun logout() {
    viewModelScope.launch {
      _saleCart.value = emptyList()
      _purchaseCart.value = emptyList()
      repository.logout()
    }
  }

  suspend fun verifyAdminPassword(password: String): Boolean {
    return repository.verifyAdminPassword(password)
  }

  fun createTempCameraUri(): Pair<Uri, File>? {
    return runCatching { imageStore.createTempCameraUri() }
      .onFailure { notify(it.message ?: "No se pudo preparar la cámara") }
      .getOrNull()
  }

  fun saveProductImageFromUri(uri: Uri, onSaved: (String) -> Unit) {
    viewModelScope.launch {
      imageStore.saveProductImageFromUri(uri)
        .onSuccess(onSaved)
        .onFailure { notify(it.message ?: "No se pudo guardar la imagen") }
    }
  }

  fun saveProductImageFromFile(tempFile: File, onSaved: (String) -> Unit) {
    viewModelScope.launch {
      imageStore.saveProductImageFromFile(tempFile)
        .onSuccess(onSaved)
        .onFailure { notify(it.message ?: "No se pudo procesar la foto") }
    }
  }

  fun saveQrImageFromUri(uri: Uri, onSaved: (String) -> Unit) {
    viewModelScope.launch {
      imageStore.saveOriginalQrImageFromUri(uri)
        .onSuccess(onSaved)
        .onFailure { notify(it.message ?: "No se pudo guardar el código QR") }
    }
  }

  fun saveProduct(
    existingId: Long?,
    code: String,
    name: String,
    description: String,
    category: String,
    costPriceCents: Long,
    salePriceCents: Long,
    initialStock: Double,
    minStock: Double,
    imagePath: String? = null,
    keepExistingImageWhenNull: Boolean = true,
    onSaved: () -> Unit,
  ) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.saveProduct(
          existingId = existingId,
          code = code,
          name = name,
          description = description,
          category = category,
          costPriceCents = costPriceCents,
          salePriceCents = salePriceCents,
          initialStock = initialStock,
          minStock = minStock,
          performedBy = user,
          imagePath = imagePath,
          keepExistingImageWhenNull = keepExistingImageWhenNull,
        ).onSuccess {
          notify(if (existingId == null) "Producto registrado" else "Producto actualizado")
          onSaved()
        }.onFailure {
          notify(it.message ?: "Error guardando producto")
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  /** Crea un producto desde una entrada de inventario y lo devuelve para agregarlo a la línea. */
  fun createProductForPurchase(
    code: String,
    name: String,
    description: String,
    category: String,
    costPriceCents: Long,
    salePriceCents: Long,
    initialStock: Double,
    minStock: Double,
    onCreated: (ProductEntity) -> Unit,
  ) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.saveProduct(
          existingId = null,
          code = code,
          name = name,
          description = description,
          category = category,
          costPriceCents = costPriceCents,
          salePriceCents = salePriceCents,
          initialStock = initialStock,
          minStock = minStock,
          performedBy = user,
        ).onSuccess { product ->
          addToPurchaseCart(product, 1.0, product.costPriceCents)
          notify("Producto ${product.code} creado y agregado a la entrada")
          onCreated(product)
        }.onFailure {
          notify(it.message ?: "No se pudo crear el producto")
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun adjustStock(
    productId: Long,
    newStock: Double,
    reason: String,
    note: String,
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    val product = appState.value.products.firstOrNull { it.id == productId } ?: return
    val delta = newStock - product.stock
    if (kotlin.math.abs(delta) < 0.0001) {
      notify("La existencia no cambió")
      return
    }
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.recordInventoryMovement(
          productId = productId,
          type = MovementType.ADJUSTMENT,
          quantity = delta,
          reason = "$reason${if (note.isBlank()) "" else " - ${note.trim()}"}",
          performedBy = user,
        ).onSuccess {
          notify("Ajuste registrado: $reason")
          onDone()
        }.onFailure {
          notify(it.message ?: "No se pudo registrar el ajuste")
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  /** Baja/merma registrada dentro de un turno, vinculada al cierre. */
  fun recordShiftWriteOff(
    shiftId: Long,
    productId: Long,
    quantity: Double,
    reason: String,
    note: String,
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    val product = appState.value.products.firstOrNull { it.id == productId } ?: return
    if (quantity <= 0.0 || quantity > product.stock + 0.0001) {
      notify("Cantidad de baja inválida")
      return
    }
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.recordInventoryMovement(
          productId = productId,
          type = MovementType.LOSS,
          quantity = quantity,
          reason = "$reason${if (note.isBlank()) "" else " - ${note.trim()}"}",
          performedBy = user,
          unitCostCents = product.costPriceCents,
          referenceType = "CUADRE_TURNO",
          referenceId = shiftId,
        ).onSuccess {
          notify("Baja registrada y descontada del inventario")
          onDone()
        }.onFailure {
          notify(it.message ?: "No se pudo registrar la baja")
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun recordInventoryMovement(
    productId: Long,
    type: MovementType,
    quantity: Double,
    reason: String,
    allowNegativeAuthorized: Boolean,
    unitCostCents: Long? = null,
    timestamp: Long? = null,
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.recordInventoryMovement(
          productId = productId,
          type = type,
          quantity = quantity,
          reason = reason,
          performedBy = user,
          allowNegativeAuthorized = allowNegativeAuthorized,
          unitCostCents = unitCostCents,
          timestamp = timestamp,
        ).onSuccess {
          notify("Movimiento de inventario registrado")
          onDone()
        }.onFailure {
          notify(it.message ?: "No se pudo registrar el movimiento")
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  // POS Sale Cart
  fun addToSaleCart(product: ProductEntity, quantity: Double = 1.0): Boolean {
    if (quantity <= 0.0 || !quantity.isFinite()) {
      notify("La cantidad debe ser mayor a cero")
      return false
    }
    val liveProduct = appState.value.products.find { it.id == product.id } ?: product
    if (liveProduct.stock <= 0.0) {
      notify("${liveProduct.name} está agotado y no tiene existencias disponibles")
      return false
    }
    val current = _saleCart.value.toMutableList()
    val idx = current.indexOfFirst { it.product.id == liveProduct.id }
    if (idx >= 0) {
      val nextQty = current[idx].quantity + quantity
      if (nextQty > liveProduct.stock + 0.0001) {
        notify("Stock máximo disponible alcanzado para ${liveProduct.name} (${Formatters.formatQuantity(liveProduct.stock)})")
        return false
      }
      current[idx] = current[idx].copy(product = liveProduct, quantity = nextQty)
    } else {
      if (quantity > liveProduct.stock + 0.0001) {
        notify("Cantidad supera el stock disponible (${Formatters.formatQuantity(liveProduct.stock)})")
        return false
      }
      current.add(SaleCartEntry(liveProduct, quantity))
    }
    _saleCart.value = current
    return true
  }

  fun updateSaleCartQty(productId: Long, newQty: Double) {
    if (newQty <= 0.0) {
      removeFromSaleCart(productId)
      return
    }
    val current = _saleCart.value.toMutableList()
    val idx = current.indexOfFirst { it.product.id == productId }
    if (idx >= 0) {
      val product = appState.value.products.find { it.id == productId } ?: current[idx].product
      if (newQty > product.stock + 0.0001) {
        notify("Cantidad supera el stock disponible (${Formatters.formatQuantity(product.stock)})")
        return
      }
      current[idx] = current[idx].copy(product = product, quantity = newQty)
      _saleCart.value = current
    }
  }

  fun removeFromSaleCart(productId: Long) {
    _saleCart.value = _saleCart.value.filterNot { it.product.id == productId }
  }

  fun clearSaleCart() {
    _saleCart.value = emptyList()
  }

  fun confirmSale(
    discountCents: Long,
    paymentMethod: PaymentMethod,
    amountPaidCents: Long,
    notes: String,
    customerName: String = "",
    paymentAccountId: Long? = null,
    onDone: () -> Unit = {},
  ) {
    if (_isBusy.value) return
    val lines = _saleCart.value.map { SaleCartLine(it.product.id, it.quantity) }
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.confirmSale(
          lines = lines,
          discountCents = discountCents,
          paymentMethod = paymentMethod,
          amountPaidCents = amountPaidCents,
          notes = notes,
          performedBy = user,
          customerName = customerName,
          paymentAccountId = paymentAccountId,
        ).onSuccess { sale ->
          _saleCart.value = emptyList()
          _lastCompletedSale.value = sale
          notify("Venta ${sale.sale.receiptNumber} confirmada")
          onDone()
        }.onFailure {
          notify(it.message ?: "Error al confirmar la venta")
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun dismissReceiptDialog() {
    _lastCompletedSale.value = null
  }

  fun openReceipt(sale: SaleWithItems) {
    _lastCompletedSale.value = sale
  }

  // Purchase Cart
  fun addToPurchaseCart(product: ProductEntity, quantity: Double, unitCostCents: Long) {
    if (quantity <= 0.0 || unitCostCents < 0L) {
      notify("Ingresa cantidad y costo unitario válidos")
      return
    }
    val current = _purchaseCart.value.toMutableList()
    val idx = current.indexOfFirst { it.product.id == product.id }
    if (idx >= 0) {
      current[idx] = PurchaseCartEntry(product, quantity, unitCostCents)
    } else {
      current.add(PurchaseCartEntry(product, quantity, unitCostCents))
    }
    _purchaseCart.value = current
  }

  fun removeFromPurchaseCart(productId: Long) {
    _purchaseCart.value = _purchaseCart.value.filterNot { it.product.id == productId }
  }

  fun confirmPurchase(
    supplierName: String,
    purchaseDate: Long,
    paymentMethod: PaymentMethod,
    notes: String,
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    val lines = _purchaseCart.value.map { PurchaseCartLine(it.product.id, it.quantity, it.unitCostCents) }
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.confirmPurchase(
          supplierName = supplierName,
          purchaseDate = purchaseDate,
          lines = lines,
          paymentMethod = paymentMethod,
          notes = notes,
          performedBy = user,
        ).onSuccess {
          _purchaseCart.value = emptyList()
          notify("Compra registrada y costo promedio actualizado")
          onDone()
        }.onFailure {
          notify(it.message ?: "Error al registrar compra")
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun markPurchaseAsPaid(purchaseId: Long, method: PaymentMethod, onDone: () -> Unit = {}) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.markPurchaseAsPaid(purchaseId, method, user)
          .onSuccess { notify("Pago de entrada registrado en caja"); onDone() }
          .onFailure { notify(it.message ?: "Error al registrar pago") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun recordExpense(
    category: ExpenseCategory,
    concept: String,
    amountCents: Long,
    expenseDate: Long,
    paymentMethod: PaymentMethod,
    notes: String,
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.recordExpense(
          category = category,
          concept = concept,
          amountCents = amountCents,
          expenseDate = expenseDate,
          paymentMethod = paymentMethod,
          notes = notes,
          performedBy = user,
        ).onSuccess {
          notify("Gasto registrado")
          onDone()
        }.onFailure {
          notify(it.message ?: "Error al registrar gasto")
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun recordManualCashMovement(
    isIncome: Boolean,
    amountCents: Long,
    description: String,
    paymentMethod: PaymentMethod = PaymentMethod.CASH,
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.recordManualCashMovement(isIncome, amountCents, description, user, paymentMethod)
          .onSuccess {
            notify(if (isIncome) "Entrada registrada correctamente" else "Salida registrada correctamente")
            onDone()
          }
          .onFailure { notify(it.message ?: "Error al registrar movimiento de caja") }
      } catch (e: Exception) {
        notify(e.message ?: "Error inesperado en movimiento de caja")
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun openShift(openingCashCents: Long, notes: String, onDone: () -> Unit) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.openShift(openingCashCents, notes, user)
          .onSuccess { notify("Turno abierto correctamente"); onDone() }
          .onFailure { notify(it.message ?: "No se pudo abrir el turno") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun closeShift(
    shiftId: Long,
    countedCashCents: Long,
    breakdownJson: String,
    notes: String,
    stockDifferenceCents: Long = 0L,
    reportedTransferCents: Long = 0L,
    stockAdjustments: List<ShiftStockAdjustment> = emptyList(),
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.closeShift(
          shiftId = shiftId,
          countedCashCents = countedCashCents,
          breakdownJson = breakdownJson,
          notes = notes,
          username = user,
          stockDifferenceCents = stockDifferenceCents,
          reportedTransferCents = reportedTransferCents,
          stockAdjustments = stockAdjustments,
        )
          .onSuccess { notify("Turno cerrado y cuadre guardado"); onDone() }
          .onFailure { notify(it.message ?: "No se pudo cerrar el turno") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun reopenLastShift(shiftId: Long, onDone: () -> Unit = {}) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.reopenLastShift(shiftId, user)
          .onSuccess {
            notify("Turno #$shiftId reabierto correctamente")
            onDone()
          }
          .onFailure { notify(it.message ?: "No se pudo reabrir el turno") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun updateOpeningCashBalance(newBalanceCents: Long, onDone: () -> Unit) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.setOpeningCashBalance(newBalanceCents, user)
          .onSuccess {
            notify("Saldo inicial actualizado")
            onDone()
          }
          .onFailure { notify(it.message ?: "Error actualizando saldo inicial") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  // Settings & License
  fun updateBusinessSettings(
    businessName: String,
    ownerName: String,
    currencyCode: String,
    currencySymbol: String,
    dateFormatPattern: String,
    reportHeaderInfo: String,
    reportFooterNote: String,
    inventoryValuationMethod: String,
  ) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.updateBusinessSettings(
          businessName = businessName,
          ownerName = ownerName,
          currencyCode = currencyCode,
          currencySymbol = currencySymbol,
          dateFormatPattern = dateFormatPattern,
          reportHeaderInfo = reportHeaderInfo,
          reportFooterNote = reportFooterNote,
          inventoryValuationMethod = inventoryValuationMethod,
        ).onSuccess { notify("Configuración guardada") }
          .onFailure { notify(it.message ?: "Error al guardar configuración") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun changePassword(currentPassword: String, newPassword: String, onDone: () -> Unit) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.changeAdminPassword(currentPassword, newPassword)
          .onSuccess {
            notify("Contraseña actualizada correctamente")
            onDone()
          }
          .onFailure { notify(it.message ?: "No se pudo cambiar la contraseña") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun requestLicenseCode(onRequested: (Int) -> Unit) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.requestLicenseCode()
          .onSuccess { number ->
            notify("Código solicitado: $number")
            onRequested(number)
          }
          .onFailure { notify(it.message ?: "No se pudo solicitar un código") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun activateLicenseCode(number: Int, pastedCode: String, onActivated: () -> Unit) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.activateLicenseCode(number, pastedCode)
          .onSuccess {
            notify("Licencia activada por un mes")
            onActivated()
          }
          .onFailure { notify(it.message ?: "Código de licencia inválido") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  // PDF Generation, Sharing, Printing & Saving
  fun buildReportPayload(type: ReportType, fromMs: Long, toMs: Long): ReportPayload? {
    val state = appState.value
    val cfg = state.config ?: return null
    return pdfGenerator.buildReportPayload(
      type = type,
      config = cfg,
      fromMs = fromMs,
      toMs = toMs,
      products = state.products,
      sales = state.sales,
      purchases = state.purchases,
      expenses = state.expenses,
      movements = state.movements,
      cashMovements = state.cashMovements,
      cashSummaryAllTime = state.cashSummary,
    )
  }

  fun shareReceiptPdf(sale: SaleWithItems) {
    val cfg = appState.value.config ?: return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        runCatching {
          val file = pdfGenerator.generateReceiptPdf(sale, cfg)
          pdfGenerator.sharePdf(file, "Compartir comprobante ${sale.sale.receiptNumber}")
        }.onFailure { notify("No se pudo generar el comprobante PDF: ${it.message}") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun printTicket(sale: SaleWithItems) {
    val config = appState.value.config ?: return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        val mac = repository.getTicketPrinterMac()
        val lines = TicketPrinter.salePreview(sale, config).lines()
        TicketPrinter(mac).printText(lines)
          .onSuccess { notify("Ticket de venta enviado a la impresora") }
          .onFailure { notify("No se pudo imprimir: ${it.message}") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  private fun buildShiftReportLines(shift: WorkShiftEntity): List<String> {
    val cfg = appState.value.config
    val sym = cfg?.currencySymbol ?: "CUP "
    val df = cfg?.dateFormatPattern ?: "dd/MM/yyyy"
    val lines = mutableListOf<String>()
    cfg?.businessName?.takeIf { it.isNotBlank() }?.let { lines += it }
    lines += "CIERRE DE TURNO #${shift.id}"
    lines += "Usuario: ${shift.username}"
    lines += "Abierto: ${Formatters.formatDateTime(shift.openedAt, df)}"
    shift.closedAt?.let { lines += "Cerrado: ${Formatters.formatDateTime(it, df)}" }
    lines += "--------------------------------"
    lines += "Fondo inicial: ${Formatters.formatMoney(shift.openingCashCents, sym)}"
    val json = runCatching { org.json.JSONObject(shift.summaryJson) }.getOrNull()
    if (json != null) {
      val salesCash = json.optLong("salesCashCents", 0L)
      val salesTransf = json.optLong("salesTransferCents", 0L) + json.optLong("salesTransfermovilCents", 0L)
      val salesCard = json.optLong("salesCardCents", 0L)
      val manualIn = json.optLong("manualInCents", 0L)
      val expensesCash = json.optLong("expensesCashCents", json.optLong("expensesCents", 0L))
      val purchaseCash = json.optLong("purchasePaymentsCents", 0L)
      val manualOut = json.optLong("manualOutCents", 0L)
      val reportedTransf = json.optLong("reportedTransferCents", 0L)
      val expectedTransf = json.optLong("transfersCents", salesTransf)
      val stockDiff = json.optLong("stockDifferenceCents", 0L)
      val writeOffs = json.optLong("writeOffCents", 0L)

      lines += "Ventas efectivo (${json.optInt("salesCount", 0)} ops): ${Formatters.formatMoney(salesCash, sym)}"
      if (manualIn > 0L) lines += "Entradas caja: ${Formatters.formatMoney(manualIn, sym)}"
      if (expensesCash > 0L) lines += "Gastos efectivo: ${Formatters.formatMoney(expensesCash, sym)}"
      if (purchaseCash > 0L) lines += "Compras efectivo: ${Formatters.formatMoney(purchaseCash, sym)}"
      if (manualOut > 0L) lines += "Salidas caja: ${Formatters.formatMoney(manualOut, sym)}"
      if (salesTransf > 0L || reportedTransf > 0L) {
        lines += "Transferencias sistema: ${Formatters.formatMoney(expectedTransf, sym)}"
        lines += "Transferencias report.: ${Formatters.formatMoney(reportedTransf, sym)}"
      }
      if (salesCard > 0L) lines += "Ventas tarjeta: ${Formatters.formatMoney(salesCard, sym)}"
      if (writeOffs != 0L) lines += "Bajas / mermas (costo): ${Formatters.formatMoney(writeOffs, sym)}"
      if (stockDiff != 0L) lines += "Dif. conteo fisico: ${Formatters.formatMoney(stockDiff, sym)}"
    }
    lines += "--------------------------------"
    lines += "Esperado efectivo: ${Formatters.formatMoney(shift.expectedCashCents ?: 0L, sym)}"
    lines += "Contado efectivo: ${Formatters.formatMoney(shift.countedCashCents ?: 0L, sym)}"
    lines += "Diferencia efectivo: ${Formatters.formatMoney(shift.differenceCents ?: 0L, sym)}"
    if (shift.notes.isNotBlank()) lines += "Notas: ${shift.notes}"
    return lines
  }

  fun printShiftTicket(shiftId: Long) {
    viewModelScope.launch {
      _isBusy.value = true
      try {
        val shift = repository.getShift(shiftId) ?: return@launch
        val lines = buildShiftReportLines(shift)
        val mac = repository.getTicketPrinterMac()
        TicketPrinter(mac).printText(lines)
          .onSuccess { notify("Ticket de cierre enviado") }
          .onFailure { notify("No se pudo imprimir: ${it.message}") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun saveShiftPdfToUri(context: Context, uri: Uri, shiftId: Long) {
    val st = appState.value
    val cfg = st.config ?: return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        val shift = repository.getShift(shiftId) ?: return@launch
        val file = pdfGenerator.generateShiftReportPdf(
          shift = shift,
          config = cfg,
          sales = st.sales,
          purchases = st.purchases,
          expenses = st.expenses,
          cashMovements = st.cashMovements,
          inventoryMovements = st.movements,
        )
        withContext(Dispatchers.IO) {
          context.contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out) }
          } ?: error("No se pudo abrir la ubicación elegida")
        }
        notify("Balance PDF del turno guardado")
      } catch (e: Exception) {
        notify("No se pudo guardar el PDF: ${e.message}")
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun shareShiftPdf(shiftId: Long) {
    val st = appState.value
    val cfg = st.config ?: return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        val shift = repository.getShift(shiftId) ?: return@launch
        val file = pdfGenerator.generateShiftReportPdf(
          shift = shift,
          config = cfg,
          sales = st.sales,
          purchases = st.purchases,
          expenses = st.expenses,
          cashMovements = st.cashMovements,
          inventoryMovements = st.movements,
        )
        pdfGenerator.sharePdf(file, "Balance de turno ${shift.id}")
      } catch (e: Exception) {
        notify("No se pudo generar el PDF: ${e.message}")
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun printTestTicket() {
    val config = appState.value.config ?: return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        val mac = repository.getTicketPrinterMac()
        TicketPrinter(mac).printTest(config)
          .onSuccess { notify("Ticket de prueba enviado") }
          .onFailure { notify("No se pudo imprimir: ${it.message}") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun setTicketPrinterMac(mac: String?, onDone: () -> Unit) {
    viewModelScope.launch {
      repository.setTicketPrinterMac(mac)
      notify(if (mac.isNullOrBlank()) "Impresora desvinculada" else "Impresora guardada")
      onDone()
    }
  }

  fun printReceiptPdf(activityContext: Context, sale: SaleWithItems) {
    val cfg = appState.value.config ?: return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        runCatching {
          val file = pdfGenerator.generateReceiptPdf(sale, cfg)
          pdfGenerator.printPdf(activityContext, file, "Comprobante ${sale.sale.receiptNumber}")
        }.onFailure { notify("No se pudo imprimir: ${it.message}") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun shareReportPdf(payload: ReportPayload) {
    viewModelScope.launch {
      _isBusy.value = true
      try {
        runCatching {
          val file = pdfGenerator.generateReportPdf(payload)
          pdfGenerator.sharePdf(file, "Compartir ${payload.type.title}")
        }.onFailure { notify("No se pudo generar el PDF: ${it.message}") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun printReportPdf(activityContext: Context, payload: ReportPayload) {
    viewModelScope.launch {
      _isBusy.value = true
      try {
        runCatching {
          val file = pdfGenerator.generateReportPdf(payload)
          pdfGenerator.printPdf(activityContext, file, payload.type.title)
        }.onFailure { notify("No se pudo imprimir el informe: ${it.message}") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun saveReportPdfToUri(context: Context, uri: Uri, payload: ReportPayload) {
    viewModelScope.launch {
      _isBusy.value = true
      try {
        runCatching {
          val tempFile = pdfGenerator.generateReportPdf(payload)
          withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
              tempFile.inputStream().use { it.copyTo(out) }
            } ?: error("No se pudo abrir la ubicación elegida")
          }
        }.onSuccess { notify("Informe PDF guardado correctamente") }
          .onFailure { notify("Error al guardar PDF: ${it.message}") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  // Backup Export & Verified Restore
  fun exportBackupToUri(context: Context, uri: Uri) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        runCatching {
          val json = backupManager.createBackupJson()
          withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
              out.write(json.toByteArray(StandardCharsets.UTF_8))
            } ?: error("No se pudo escribir en la ubicación seleccionada")
          }
        }.onSuccess { notify("Copia de seguridad guardada con verificación SHA-256") }
          .onFailure { notify("Error al crear copia: ${it.message}") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun inspectBackupUri(context: Context, uri: Uri) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        val raw = runCatching {
          withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
              ?: error("No se pudo leer el archivo")
          }
        }
        if (raw.isFailure) {
          notify("Error leyendo archivo: ${raw.exceptionOrNull()?.message}")
          return@launch
        }
        backupManager.validateBackup(raw.getOrThrow())
          .onSuccess { _pendingBackupPreview.value = it }
          .onFailure { notify(it.message ?: "Archivo de copia inválido") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun cancelBackupRestore() {
    _pendingBackupPreview.value = null
  }

  fun confirmBackupRestore() {
    val preview = _pendingBackupPreview.value ?: return
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        backupManager.restoreVerifiedBackup(preview)
          .onSuccess {
            _pendingBackupPreview.value = null
            _saleCart.value = emptyList()
            _purchaseCart.value = emptyList()
            notify("Copia de seguridad restaurada correctamente")
          }
          .onFailure {
            notify(it.message ?: "Fallo al restaurar. Datos originales intactos.")
          }
      } finally {
        _isBusy.value = false
      }
    }
  }

  // Audits & Payment Accounts
  fun computeCashAuditSnapshot(): CashAuditSnapshot {
    val st = appState.value
    return repository.computeCashAuditSnapshot(
      sales = st.sales,
      purchases = st.purchases,
      expenses = st.expenses,
      cashMovements = st.cashMovements,
    )
  }

  fun saveCashDenomination(
    existingId: Long?,
    currencyCode: String,
    valueCents: Long,
    label: String,
    isCoin: Boolean,
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.saveCashDenomination(existingId, currencyCode, valueCents, label, isCoin)
          .onSuccess {
            notify("Denominación guardada")
            onDone()
          }
          .onFailure { notify(it.message ?: "Error al guardar denominación") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun deleteCashDenomination(id: Long) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.deleteCashDenomination(id)
          .onSuccess { notify("Denominación eliminada") }
          .onFailure { notify(it.message ?: "Error al eliminar denominación") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun saveCashAudit(
    snapshot: CashAuditSnapshot,
    countedCashCents: Long,
    breakdownJson: String,
    notes: String,
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.saveCashAudit(snapshot, countedCashCents, breakdownJson, notes, user)
          .onSuccess {
            notify("Cuadre de caja guardado")
            onDone()
          }
          .onFailure { notify(it.message ?: "Error al guardar cuadre de caja") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun buildInventoryAuditDraft(
    products: List<ProductEntity> = appState.value.products,
    movements: List<InventoryMovementEntity> = appState.value.movements,
  ): List<InventoryAuditDraftLine> {
    return repository.buildInventoryAuditDraft(products, movements)
  }

  fun saveInventoryAudit(
    lines: List<InventoryAuditDraftLine>,
    applyAdjustments: Boolean,
    notes: String,
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    val user = (appState.value.authState as? AuthGateState.Authenticated)?.username ?: "admin"
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.saveInventoryAudit(lines, applyAdjustments, notes, user)
          .onSuccess {
            notify("Cuadre de inventario guardado")
            onDone()
          }
          .onFailure { notify(it.message ?: "Error al guardar cuadre de inventario") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun savePaymentAccount(
    existingId: Long?,
    holderName: String,
    bankName: String,
    accountOrCardNumber: String,
    phoneNumber: String,
    currencyCode: String,
    qrImagePath: String?,
    supportsTransfer: Boolean,
    supportsTransfermovil: Boolean,
    keepExistingQrWhenNull: Boolean,
    onDone: () -> Unit,
  ) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.savePaymentAccount(
          existingId = existingId,
          holderName = holderName,
          bankName = bankName,
          accountOrCardNumber = accountOrCardNumber,
          phoneNumber = phoneNumber,
          currencyCode = currencyCode,
          qrImagePath = qrImagePath,
          supportsTransfer = supportsTransfer,
          supportsTransfermovil = supportsTransfermovil,
          keepExistingQrWhenNull = keepExistingQrWhenNull,
        ).onSuccess {
          notify("Cuenta de cobro guardada")
          onDone()
        }.onFailure {
          notify(it.message ?: "Error al guardar cuenta")
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun deletePaymentAccount(id: Long) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        repository.deletePaymentAccount(id)
          .onSuccess { notify("Cuenta eliminada") }
          .onFailure { notify(it.message ?: "Error al eliminar cuenta") }
      } finally {
        _isBusy.value = false
      }
    }
  }

  private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
  private data class Penta<A, B, C, D, E>(val first: A, val second: B, val third: C, val fourth: D, val fifth: E)

  companion object {
    fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return NexoViewModel(
          repository = container.repository,
          backupManager = container.backupManager,
          pdfGenerator = container.pdfGenerator,
          imageStore = container.imageStore,
          licenseVault = container.licenseVault,
        ) as T
      }
    }
  }
}
