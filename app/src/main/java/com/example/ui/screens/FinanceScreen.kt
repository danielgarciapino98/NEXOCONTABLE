package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.data.local.CashMovementType
import com.example.data.local.ExpenseCategory
import com.example.data.local.PaymentMethod
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseEntity
import com.example.data.local.WorkShiftEntity
import com.example.ui.NexoAppState
import com.example.ui.PurchaseCartEntry
import com.example.ui.components.AdminAuthDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalNexoColors
import kotlinx.coroutines.launch
import kotlin.math.roundToLong
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun FinanceScreen(
  state: NexoAppState,
  purchaseCart: List<PurchaseCartEntry>,
  isBusy: Boolean,
  activeShift: WorkShiftEntity?,
  workShifts: List<WorkShiftEntity>,
  onOpenShift: (openingCashCents: Long, notes: String, onDone: () -> Unit) -> Unit,
  onCloseShift: (shiftId: Long, countedCashCents: Long, breakdownJson: String, notes: String, onDone: () -> Unit) -> Unit,
  onAddToPurchaseCart: (ProductEntity, Double, Long) -> Unit,
  onRemoveFromPurchaseCart: (Long) -> Unit,
  onConfirmPurchase: (supplier: String, dateMs: Long, method: PaymentMethod, notes: String, onDone: () -> Unit) -> Unit,
  onMarkPurchasePaid: (purchaseId: Long, method: PaymentMethod, onDone: () -> Unit) -> Unit,
  onCreateProduct: (
    code: String,
    name: String,
    description: String,
    category: String,
    costPriceCents: Long,
    salePriceCents: Long,
    initialStock: Double,
    minStock: Double,
    onCreated: (ProductEntity) -> Unit,
  ) -> Unit,
  onRecordExpense: (
    category: ExpenseCategory,
    concept: String,
    amountCents: Long,
    dateMs: Long,
    method: PaymentMethod,
    notes: String,
    onDone: () -> Unit,
  ) -> Unit,
  onRecordManualCash: (isIncome: Boolean, amountCents: Long, description: String, paymentMethod: PaymentMethod, onDone: () -> Unit) -> Unit,
  onUpdateOpeningCash: (newBalanceCents: Long, onDone: () -> Unit) -> Unit,
  onVerifyAdminPassword: suspend (String) -> Boolean,
  onOpenAudits: (initialTab: Int) -> Unit = {},
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  Column(modifier = Modifier.fillMaxSize()) {
    TabRow(selectedTabIndex = selectedTab) {
      Tab(
        selected = selectedTab == 0,
        onClick = { selectedTab = 0 },
        text = { Text("Entrada de inventario") },
        modifier = Modifier.testTag("finance_tab_purchases"),
      )
      Tab(
        selected = selectedTab == 1,
        onClick = { selectedTab = 1 },
        text = { Text("Gastos") },
        modifier = Modifier.testTag("finance_tab_expenses"),
      )
      Tab(
        selected = selectedTab == 2,
        onClick = { selectedTab = 2 },
        text = { Text("Caja") },
        modifier = Modifier.testTag("finance_tab_cash"),
      )
    }

    when (selectedTab) {
      0 -> PurchasesTab(
        state = state,
        purchaseCart = purchaseCart,
        isBusy = isBusy,
        onAddToPurchaseCart = onAddToPurchaseCart,
        onRemoveFromPurchaseCart = onRemoveFromPurchaseCart,
        onConfirmPurchase = onConfirmPurchase,
        onMarkPurchasePaid = onMarkPurchasePaid,
        onCreateProduct = onCreateProduct,
      )
      1 -> ExpensesTab(
        state = state,
        isBusy = isBusy,
        onRecordExpense = onRecordExpense,
      )
      2 -> CashTab(
        state = state,
        isBusy = isBusy,
        activeShift = activeShift,
        workShifts = workShifts,
        onOpenShift = onOpenShift,
        onCloseShift = onCloseShift,
        onRecordManualCash = onRecordManualCash,
        onUpdateOpeningCash = onUpdateOpeningCash,
        onVerifyAdminPassword = onVerifyAdminPassword,
        onOpenAudits = onOpenAudits,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PurchasesTab(
  state: NexoAppState,
  purchaseCart: List<PurchaseCartEntry>,
  isBusy: Boolean,
  onAddToPurchaseCart: (ProductEntity, Double, Long) -> Unit,
  onRemoveFromPurchaseCart: (Long) -> Unit,
  onConfirmPurchase: (String, Long, PaymentMethod, String, () -> Unit) -> Unit,
  onMarkPurchasePaid: (Long, PaymentMethod, () -> Unit) -> Unit,
  onCreateProduct: (
    code: String,
    name: String,
    description: String,
    category: String,
    costPriceCents: Long,
    salePriceCents: Long,
    initialStock: Double,
    minStock: Double,
    onCreated: (ProductEntity) -> Unit,
  ) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val sym = state.config?.currencySymbol ?: "$"
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val canWrite = state.licenseStatus.canWrite

  var showNewPurchaseDialog by remember { mutableStateOf(false) }
  var pendingPayPurchase by remember { mutableStateOf<PurchaseEntity?>(null) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (canWrite) {
      item {
        Button(
          onClick = { showNewPurchaseDialog = true },
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("new_purchase_button"),
        ) {
          Icon(Icons.Outlined.Add, contentDescription = null)
          Spacer(Modifier.width(6.dp))
          Text("Registrar entrada de mercancía")
        }
      }
    }

    if (state.purchases.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.ShoppingBag,
          title = "Sin entradas registradas",
          description = "Registra entradas de mercancía: el inventario aumenta automáticamente y el costo se recalcula con promedio ponderado.",
        )
      }
    } else {
      val uniquePurchases = state.purchases.distinctBy { it.purchase.id }
      items(uniquePurchases, key = { it.purchase.id }) { pWithItems ->
        val p = pWithItems.purchase
        Card(
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${p.invoiceNumber} • ${p.supplierName}",
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              StatusPill(
                text = if (p.isPaid) "Pagada" else "Por pagar",
                color = if (p.isPaid) nexo.profit else nexo.warning,
                containerColor = if (p.isPaid) nexo.profitContainer else nexo.warningContainer,
              )
            }
            Text(
              text = "${pWithItems.items.size} productos • ${p.paymentMethod} • ${Formatters.formatDate(p.purchaseDate, df)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (p.notes.isNotBlank()) {
              Text(
                text = "Obs.: ${p.notes}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = Formatters.formatMoney(p.totalCents, sym),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              if (!p.isPaid && canWrite) {
                OutlinedButton(onClick = { pendingPayPurchase = p }) {
                  Text("Marcar pagada")
                }
              }
            }
          }
        }
      }
    }
  }

  pendingPayPurchase?.let { target ->
    var selectedPayMethod by remember(target.id) { mutableStateOf(PaymentMethod.CASH) }
    val payOptions = listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER)
    AlertDialog(
      onDismissRequest = { pendingPayPurchase = null },
      title = { Text("Liquidar Entrada ${target.invoiceNumber}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Proveedor: ${target.supplierName}\nMonto: ${Formatters.formatMoney(target.totalCents, sym)}",
            style = MaterialTheme.typography.bodySmall,
          )
          Text("Selecciona el canal de pago:", style = MaterialTheme.typography.labelMedium)
          payOptions.chunked(2).forEach { rowOpts ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              rowOpts.forEach { method ->
                FilterChip(
                  selected = selectedPayMethod == method,
                  onClick = { selectedPayMethod = method },
                  label = { Text(method.label) },
                )
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onMarkPurchasePaid(target.id, selectedPayMethod) {
              pendingPayPurchase = null
            }
          },
          enabled = !isBusy,
        ) {
          Text("Confirmar pago")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingPayPurchase = null }) { Text("Cancelar") }
      },
    )
  }

  if (showNewPurchaseDialog) {
    NewPurchaseDialog(
      products = state.products,
      cart = purchaseCart,
      currencySymbol = sym,
      dateFormat = df,
      isBusy = isBusy,
      onAddLine = onAddToPurchaseCart,
      onRemoveLine = onRemoveFromPurchaseCart,
      onDismiss = { showNewPurchaseDialog = false },
      onCreateProduct = onCreateProduct,
      onConfirm = { supplier, dateMs, method, notes ->
        onConfirmPurchase(supplier, dateMs, method, notes) {
          showNewPurchaseDialog = false
        }
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewPurchaseDialog(
  products: List<ProductEntity>,
  cart: List<PurchaseCartEntry>,
  currencySymbol: String,
  dateFormat: String,
  isBusy: Boolean,
  onAddLine: (ProductEntity, Double, Long) -> Unit,
  onRemoveLine: (Long) -> Unit,
  onDismiss: () -> Unit,
  onCreateProduct: (
    code: String,
    name: String,
    description: String,
    category: String,
    costPriceCents: Long,
    salePriceCents: Long,
    initialStock: Double,
    minStock: Double,
    onCreated: (ProductEntity) -> Unit,
  ) -> Unit,
  onConfirm: (supplier: String, dateMs: Long, method: PaymentMethod, notes: String) -> Unit,
) {
  var supplier by remember { mutableStateOf("") }
  var purchaseDate by remember { mutableLongStateOf(System.currentTimeMillis()) }
  var showDatePicker by remember { mutableStateOf(false) }
  var selectedMethod by remember { mutableStateOf(PaymentMethod.CASH) }
  var notes by remember { mutableStateOf("") }

  var productExpanded by remember { mutableStateOf(false) }
  var selectedProduct by remember { mutableStateOf(products.firstOrNull()) }
  LaunchedEffect(products) {
    if (selectedProduct == null || products.none { it.id == selectedProduct?.id }) {
      selectedProduct = products.firstOrNull()
    }
  }
  var qtyInput by remember { mutableStateOf("1") }
  var unitCostInput by remember(selectedProduct) {
    mutableStateOf(selectedProduct?.let { Formatters.centsToInputString(it.costPriceCents) } ?: "")
  }
  var errorText by remember { mutableStateOf<String?>(null) }
  var showCreateProduct by remember { mutableStateOf(false) }

  val totalCents = cart.sumOf { (it.unitCostCents.toDouble() * it.quantity).roundToLong() }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Nueva Entrada de Inventario") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = supplier,
          onValueChange = { supplier = it; errorText = null },
          label = { Text("Proveedor") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("purchase_supplier_input"),
        )

        OutlinedButton(
          onClick = { showDatePicker = true },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Fecha: ${Formatters.formatDate(purchaseDate, dateFormat)}")
        }

        if (products.isEmpty()) {
          Text(
            text = "Primero crea productos en la pestaña Inventario.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        } else {
          ExposedDropdownMenuBox(
            expanded = productExpanded,
            onExpandedChange = { productExpanded = !productExpanded },
          ) {
            OutlinedTextField(
              value = selectedProduct?.let { "${it.code} - ${it.name}" } ?: "",
              onValueChange = {},
              readOnly = true,
              label = { Text("Agregar producto") },
              trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = productExpanded) },
              modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            )
            ExposedDropdownMenu(
              expanded = productExpanded,
              onDismissRequest = { productExpanded = false },
            ) {
              products.forEach { prod ->
                DropdownMenuItem(
                  text = { Text("${prod.code} - ${prod.name}") },
                  onClick = {
                    selectedProduct = prod
                    unitCostInput = Formatters.centsToInputString(prod.costPriceCents)
                    productExpanded = false
                  },
                )
              }
            }
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
              value = qtyInput,
              onValueChange = { qtyInput = it },
              label = { Text("Cant.") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.weight(0.9f),
            )
            OutlinedTextField(
              value = unitCostInput,
              onValueChange = { unitCostInput = it },
              label = { Text("Costo u.") },
              prefix = { Text(currencySymbol) },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.weight(1.1f),
            )
            IconButton(
              onClick = {
                val p = selectedProduct ?: return@IconButton
                val q = Formatters.parseQuantity(qtyInput)
                val c = Formatters.parseMoneyToCents(unitCostInput)
                if (q == null || q <= 0.0 || c == null || c < 0L) {
                  errorText = "Cantidad o costo inválido."
                } else {
                  errorText = null
                  onAddLine(p, q, c)
                }
              },
            ) {
              Icon(Icons.Outlined.Add, contentDescription = "Añadir línea")
            }
          }
        }

        OutlinedButton(
          onClick = { showCreateProduct = true },
          modifier = Modifier.fillMaxWidth().testTag("purchase_create_product_button"),
        ) {
          Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Crear producto nuevo sin salir")
        }

        if (cart.isNotEmpty()) {
          HorizontalDivider()
          cart.forEach { line ->
            val lt = (line.unitCostCents.toDouble() * line.quantity).roundToLong()
            val curStock = line.product.stock.coerceAtLeast(0.0)
            val newWeightedCost = if (curStock + line.quantity > 0.0) {
              ((curStock * line.product.costPriceCents.toDouble() + line.quantity * line.unitCostCents.toDouble()) /
                (curStock + line.quantity)).roundToLong()
            } else {
              line.unitCostCents
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(line.product.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                Text(
                  "${Formatters.formatQuantity(line.quantity)} x ${Formatters.formatMoney(line.unitCostCents, currencySymbol)} = ${Formatters.formatMoney(lt, currencySymbol)}",
                  style = MaterialTheme.typography.labelSmall,
                )
                Text(
                  "Nuevo costo prom.: ${Formatters.formatMoney(newWeightedCost, currencySymbol)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              IconButton(onClick = { onRemoveLine(line.product.id) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar")
              }
            }
          }
          Text(
            text = "Total entrada: ${Formatters.formatMoney(totalCents, currencySymbol)}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
        }

        Text("Forma de pago:", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER).forEach { m ->
            FilterChip(selected = selectedMethod == m, onClick = { selectedMethod = m }, label = { Text(m.label) })
          }
        }

        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it },
          label = { Text("Observaciones (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        if (errorText != null) {
          Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          when {
            supplier.isBlank() -> errorText = "Indica el proveedor."
            cart.isEmpty() -> errorText = "Agrega al menos un producto."
            else -> onConfirm(supplier, purchaseDate, selectedMethod, notes)
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("purchase_confirm_button"),
      ) {
        Text("Confirmar entrada")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
  )

  if (showDatePicker) {
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = purchaseDate)
    DatePickerDialog(
      onDismissRequest = { showDatePicker = false },
      confirmButton = {
        TextButton(onClick = {
          datePickerState.selectedDateMillis?.let { purchaseDate = it }
          showDatePicker = false
        }) { Text("Aceptar") }
      },
      dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancelar") } },
    ) {
      DatePicker(state = datePickerState)
    }
  }

  if (showCreateProduct) {
    CreateProductForEntryDialog(
      currencySymbol = currencySymbol,
      isBusy = isBusy,
      onDismiss = { showCreateProduct = false },
      onCreate = { code, name, unit, cost, price, stock, minStock ->
        onCreateProduct(code, name, "Unidad: $unit", "General", cost, price, stock, minStock) { product ->
          selectedProduct = product
          unitCostInput = Formatters.centsToInputString(product.costPriceCents)
          showCreateProduct = false
        }
      },
    )
  }
}

@Composable
private fun CreateProductForEntryDialog(
  currencySymbol: String,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onCreate: (
    code: String,
    name: String,
    unit: String,
    costPriceCents: Long,
    salePriceCents: Long,
    initialStock: Double,
    minStock: Double,
  ) -> Unit,
) {
  var code by remember { mutableStateOf("") }
  var name by remember { mutableStateOf("") }
  var unit by remember { mutableStateOf("Unidad") }
  var costInput by remember { mutableStateOf("0") }
  var priceInput by remember { mutableStateOf("0") }
  var stockInput by remember { mutableStateOf("0") }
  var minInput by remember { mutableStateOf("0") }
  var error by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Crear producto para esta entrada") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(value = name, onValueChange = { name = it; error = null }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = code, onValueChange = { code = it; error = null }, label = { Text("Código de barras o manual") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unidad de medida") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = costInput, onValueChange = { costInput = it; error = null }, label = { Text("Costo de compra") }, prefix = { Text(currencySymbol) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = priceInput, onValueChange = { priceInput = it; error = null }, label = { Text("Precio de venta") }, prefix = { Text(currencySymbol) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = stockInput, onValueChange = { stockInput = it; error = null }, label = { Text("Existencia inicial") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
          OutlinedTextField(value = minInput, onValueChange = { minInput = it; error = null }, label = { Text("Stock mínimo") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
        }
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cost = Formatters.parseMoneyToCents(costInput)
          val price = Formatters.parseMoneyToCents(priceInput)
          val stock = Formatters.parseQuantity(stockInput)
          val min = Formatters.parseQuantity(minInput)
          when {
            name.isBlank() || code.isBlank() -> error = "Ingresa nombre y código."
            cost == null || cost < 0L || price == null || price < 0L -> error = "Precios inválidos."
            stock == null || stock < 0.0 || min == null || min < 0.0 -> error = "Cantidades inválidas."
            else -> onCreate(code.trim().uppercase(), name.trim(), unit.trim(), cost, price, stock, min)
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("create_product_for_entry_button"),
      ) { Text("Crear y agregar") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
  )
}

@Composable
private fun ExpensesTab(
  state: NexoAppState,
  isBusy: Boolean,
  onRecordExpense: (
    ExpenseCategory,
    String,
    Long,
    Long,
    PaymentMethod,
    String,
    () -> Unit,
  ) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val sym = state.config?.currencySymbol ?: "$"
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val canWrite = state.licenseStatus.canWrite
  var showExpenseDialog by remember { mutableStateOf(false) }
  var selectedCategory by remember { mutableStateOf("Todas") }

  val filteredExpenses = remember(state.expenses, selectedCategory) {
    if (selectedCategory == "Todas") state.expenses
    else state.expenses.filter { it.category == selectedCategory }
  }
  val filteredTotal = remember(filteredExpenses) {
    filteredExpenses.sumOf { it.amountCents }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = nexo.lossContainer),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column {
            Text("Total Gastos ($selectedCategory)", style = MaterialTheme.typography.labelSmall, color = nexo.loss)
            Text(
              text = Formatters.formatMoney(filteredTotal, sym),
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = nexo.loss,
            )
          }
          Text(
            text = "${filteredExpenses.size} registros",
            style = MaterialTheme.typography.labelMedium,
            color = nexo.loss,
          )
        }
      }
    }

    if (canWrite) {
      item {
        Button(
          onClick = { showExpenseDialog = true },
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("new_expense_button"),
        ) {
          Icon(Icons.Outlined.Add, contentDescription = null)
          Spacer(Modifier.width(6.dp))
          Text("Registrar Gasto Operativo")
        }
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilterChip(
          selected = selectedCategory == "Todas",
          onClick = { selectedCategory = "Todas" },
          label = { Text("Todas") },
        )
        ExpenseCategory.entries.forEach { cat ->
          FilterChip(
            selected = selectedCategory == cat.label,
            onClick = { selectedCategory = cat.label },
            label = { Text(cat.label) },
          )
        }
      }
    }

    if (filteredExpenses.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.ReceiptLong,
          title = "Sin gastos registrados",
          description = "Registra electricidad, alquiler, transporte, salarios, reparaciones, servicios u otros egresos.",
        )
      }
    } else {
      val uniqueExpenses = filteredExpenses.distinctBy { it.id }
      items(uniqueExpenses, key = { it.id }) { exp ->
        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(exp.concept, style = MaterialTheme.typography.titleSmall)
              Text(
                text = "${exp.category} • ${exp.paymentMethod} • ${Formatters.formatDate(exp.expenseDate, df)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(Modifier.width(8.dp))
            Text(
              text = "-${Formatters.formatMoney(exp.amountCents, sym)}",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = nexo.loss,
            )
          }
        }
      }
    }
  }

  if (showExpenseDialog) {
    NewExpenseDialog(
      currencySymbol = sym,
      dateFormat = df,
      isBusy = isBusy,
      onDismiss = { showExpenseDialog = false },
      onConfirm = { cat, concept, amount, dateMs, method, notes ->
        onRecordExpense(cat, concept, amount, dateMs, method, notes) {
          showExpenseDialog = false
        }
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewExpenseDialog(
  currencySymbol: String,
  dateFormat: String,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (ExpenseCategory, String, Long, Long, PaymentMethod, String) -> Unit,
) {
  var selectedCategory by remember { mutableStateOf(ExpenseCategory.ELECTRICITY) }
  var catExpanded by remember { mutableStateOf(false) }
  var concept by remember { mutableStateOf("") }
  var amountInput by remember { mutableStateOf("") }
  var expenseDate by remember { mutableLongStateOf(System.currentTimeMillis()) }
  var showDatePicker by remember { mutableStateOf(false) }
  var selectedMethod by remember { mutableStateOf(PaymentMethod.CASH) }
  var notes by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Registrar Gasto") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ExposedDropdownMenuBox(
          expanded = catExpanded,
          onExpandedChange = { catExpanded = !catExpanded },
        ) {
          OutlinedTextField(
            value = selectedCategory.label,
            onValueChange = {},
            readOnly = true,
            label = { Text("Categoría") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
            modifier = Modifier
              .menuAnchor(MenuAnchorType.PrimaryNotEditable)
              .fillMaxWidth(),
          )
          ExposedDropdownMenu(
            expanded = catExpanded,
            onDismissRequest = { catExpanded = false },
          ) {
            ExpenseCategory.entries.forEach { cat ->
              DropdownMenuItem(
                text = { Text(cat.label) },
                onClick = {
                  selectedCategory = cat
                  catExpanded = false
                },
              )
            }
          }
        }

        OutlinedTextField(
          value = concept,
          onValueChange = { concept = it; errorText = null },
          label = { Text("Concepto") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("expense_concept_input"),
        )
        OutlinedTextField(
          value = amountInput,
          onValueChange = { amountInput = it; errorText = null },
          label = { Text("Importe") },
          prefix = { Text(currencySymbol) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("expense_amount_input"),
        )
        OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
          Text("Fecha: ${Formatters.formatDate(expenseDate, dateFormat)}")
        }

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER).forEach { m ->
            FilterChip(selected = selectedMethod == m, onClick = { selectedMethod = m }, label = { Text(m.label) })
          }
        }

        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it },
          label = { Text("Notas (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        if (errorText != null) {
          Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cents = Formatters.parseMoneyToCents(amountInput)
          when {
            concept.isBlank() -> errorText = "Ingresa el concepto del gasto."
            cents == null || cents <= 0L -> errorText = "Importe inválido."
            else -> onConfirm(selectedCategory, concept, cents, expenseDate, selectedMethod, notes)
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("expense_confirm_button"),
      ) {
        Text("Guardar gasto")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
  )

  if (showDatePicker) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = expenseDate)
    DatePickerDialog(
      onDismissRequest = { showDatePicker = false },
      confirmButton = {
        TextButton(onClick = {
          pickerState.selectedDateMillis?.let { expenseDate = it }
          showDatePicker = false
        }) { Text("Aceptar") }
      },
      dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancelar") } },
    ) {
      DatePicker(state = pickerState)
    }
  }
}

@Composable
private fun CashTab(
  state: NexoAppState,
  isBusy: Boolean,
  activeShift: WorkShiftEntity?,
  workShifts: List<WorkShiftEntity>,
  onOpenShift: (openingCashCents: Long, notes: String, onDone: () -> Unit) -> Unit,
  onCloseShift: (shiftId: Long, countedCashCents: Long, breakdownJson: String, notes: String, onDone: () -> Unit) -> Unit,
  onRecordManualCash: (isIncome: Boolean, amountCents: Long, description: String, paymentMethod: PaymentMethod, onDone: () -> Unit) -> Unit,
  onUpdateOpeningCash: (newBalanceCents: Long, onDone: () -> Unit) -> Unit,
  onVerifyAdminPassword: suspend (String) -> Boolean,
  onOpenAudits: (Int) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val sym = state.config?.currencySymbol ?: "CUP "
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val canWrite = state.licenseStatus.canWrite
  val summary = state.cashSummary

  var manualMovementIsIncome by remember { mutableStateOf<Boolean?>(null) }
  var showOpenShift by remember { mutableStateOf(false) }
  var showCloseShift by remember { mutableStateOf(false) }
  var showOpeningEdit by remember { mutableStateOf(false) }
  var openingCandidateCents by remember { mutableStateOf<Long?>(null) }
  var adminError by remember { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("finance_cash_list"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Turno de trabajo", style = MaterialTheme.typography.titleMedium)
            StatusPill(
              text = if (activeShift != null) "Abierto" else "Cerrado",
              color = if (activeShift != null) nexo.profit else MaterialTheme.colorScheme.onSurfaceVariant,
              containerColor = if (activeShift != null) nexo.profitContainer else MaterialTheme.colorScheme.surface,
            )
          }
          if (activeShift != null) {
            Text(
              text = "Turno #${activeShift.id} • ${Formatters.formatDateTime(activeShift.openedAt, df)}",
              style = MaterialTheme.typography.bodySmall,
            )
            Text(
              text = "Efectivo inicial: ${Formatters.formatMoney(activeShift.openingCashCents, sym)} • Usuario: ${activeShift.username}",
              style = MaterialTheme.typography.bodySmall,
            )
            if (canWrite) {
              Button(
                onClick = { showCloseShift = true },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth().height(46.dp).testTag("close_shift_button"),
              ) { Text("Cerrar turno y hacer arqueo") }
            }
          } else if (canWrite) {
            Button(
              onClick = { showOpenShift = true },
              enabled = !isBusy,
              modifier = Modifier.fillMaxWidth().height(46.dp).testTag("open_shift_button"),
            ) { Text("Abrir turno") }
          }
          if (workShifts.isNotEmpty()) {
            Text("Historial de turnos", style = MaterialTheme.typography.titleSmall)
            workShifts.take(5).forEach { shift ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "#${shift.id} ${Formatters.formatDateTime(shift.openedAt, df)}",
                  style = MaterialTheme.typography.labelSmall,
                )
                Text(
                  text = if (shift.closedAt == null) "Abierto" else
                    "Dif: ${Formatters.formatMoney(shift.differenceCents ?: 0L, sym, includeSign = true)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = if ((shift.differenceCents ?: 0L) < 0L) nexo.loss else nexo.profit,
                )
              }
            }
          }
        }
      }
    }

    // Main Cash Balance Card (Physical Cash vs Bank/Transfers)
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = nexo.navy),
      ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Saldo Total Disponible (Efectivo + Bancos)",
              style = MaterialTheme.typography.titleSmall,
              color = Color(0xFFCBD5E1),
            )
            if (canWrite) {
              IconButton(onClick = { showOpeningEdit = true }) {
                Icon(Icons.Outlined.Edit, contentDescription = "Ajustar saldo inicial", tint = Color.White)
              }
            }
          }
          Text(
            text = Formatters.formatMoney(summary.availableBalanceCents, sym),
            style = MaterialTheme.typography.displaySmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
          )
          HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
          CashBreakdownRow("Efectivo físico en caja", Formatters.formatMoney(summary.physicalCashBalanceCents, sym), nexo.profitContainer)
          CashBreakdownRow("Cuentas / Transfermóvil / Bancos", Formatters.formatMoney(summary.bankTransferBalanceCents, sym), Color(0xFFBFDBFE))
          if (summary.cardBalanceCents != 0L) {
            CashBreakdownRow("Tarjeta / POS", Formatters.formatMoney(summary.cardBalanceCents, sym), Color(0xFFBFDBFE))
          }
          HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
          CashBreakdownRow("Saldo inicial", Formatters.formatMoney(summary.initialBalanceCents, sym), Color.White)
          CashBreakdownRow("(+) Ventas cobradas", Formatters.formatMoney(summary.collectedSalesCents, sym), nexo.profitContainer)
          CashBreakdownRow("(+) Otras entradas", Formatters.formatMoney(summary.manualInflowsCents, sym), nexo.profitContainer)
          CashBreakdownRow("(-) Pagos de compras", Formatters.formatMoney(summary.purchasePaymentsCents, sym), Color(0xFFFCA5A5))
          CashBreakdownRow("(-) Gastos operativos", Formatters.formatMoney(summary.expensesCents, sym), Color(0xFFFCA5A5))
          CashBreakdownRow("(-) Otras salidas", Formatters.formatMoney(summary.manualOutflowsCents, sym), Color(0xFFFCA5A5))
        }
      }
    }

    // Clear Financial Distinction Note
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
      ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
          Icon(Icons.Outlined.Info, contentDescription = null, tint = nexo.mediumBlue, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text(
            text = "Claridad financiera: Las Ventas son el total facturado; los Ingresos son el dinero cobrado que entra a caja; el Dinero Disponible es tu efectivo actual tras salidas; y la Ganancia es el margen sobre el costo menos gastos.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }

    if (canWrite) {
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Button(
            onClick = { manualMovementIsIncome = true },
            modifier = Modifier.weight(1f).height(48.dp).testTag("cash_manual_in_button"),
          ) {
            Text("+ Entrada")
          }
          OutlinedButton(
            onClick = { manualMovementIsIncome = false },
            modifier = Modifier.weight(1f).height(48.dp).testTag("cash_manual_out_button"),
          ) {
            Text("- Salida")
          }
        }
      }
    }

    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Arqueos, Cuadres y Cuentas QR", style = MaterialTheme.typography.titleSmall)
          Button(
            onClick = { onOpenAudits(0) },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("finance_open_cash_audit"),
          ) {
            Text("Cuadre de Caja / Arqueo de Billetes")
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { onOpenAudits(1) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("finance_open_inv_audit"),
            ) {
              Text("Cuadre Inventario")
            }
            OutlinedButton(
              onClick = { onOpenAudits(2) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("finance_open_accounts"),
            ) {
              Text("Cuentas y QR")
            }
          }
        }
      }
    }

    item {
      Text(
        text = "Movimientos de Caja",
        style = MaterialTheme.typography.titleMedium,
      )
    }

    if (state.cashMovements.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.AccountBalanceWallet,
          title = "Sin movimientos en caja",
          description = "Las ventas cobradas, pagos de compras, gastos y ajustes de caja aparecerán aquí.",
        )
      }
    } else {
      val uniqueCashMovements = state.cashMovements.distinctBy { it.id }
      items(uniqueCashMovements, key = { it.id }) { cm ->
        val signed = if (cm.isIncome) cm.amountCents else -cm.amountCents
        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(cm.description, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                text = "${cm.type.label} • ${cm.paymentChannel} • ${Formatters.formatDateTime(cm.timestamp, df)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(Modifier.width(8.dp))
            Text(
              text = Formatters.formatMoney(signed, sym, includeSign = true),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = if (cm.isIncome) nexo.profit else nexo.loss,
            )
          }
        }
      }
    }
  }

  manualMovementIsIncome?.let { isIncome ->
    ManualCashDialog(
      isIncome = isIncome,
      currencySymbol = sym,
      isBusy = isBusy,
      onDismiss = { manualMovementIsIncome = null },
      onConfirm = { amount, desc, method ->
        onRecordManualCash(isIncome, amount, desc, method) { manualMovementIsIncome = null }
      },
    )
  }

  if (showOpeningEdit) {
    var openingInput by remember(showOpeningEdit) {
      mutableStateOf(Formatters.centsToInputString(state.config?.initialCashBalanceCents ?: 0L))
    }
    var err by remember(showOpeningEdit) { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { showOpeningEdit = false },
      title = { Text("Ajustar Saldo Inicial") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            "Esta operación administrativa ajusta el saldo inicial de caja.",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = openingInput,
            onValueChange = { openingInput = it; err = null },
            label = { Text("Nuevo saldo inicial") },
            prefix = { Text(sym) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      },
      confirmButton = {
        Button(onClick = {
          val cents = Formatters.parseMoneyToCents(openingInput)
          if (cents == null || cents < 0L) {
            err = "Monto inválido."
          } else {
            showOpeningEdit = false
            adminError = null
            openingCandidateCents = cents
          }
        }) { Text("Continuar") }
      },
      dismissButton = { TextButton(onClick = { showOpeningEdit = false }) { Text("Cancelar") } },
    )
  }

  openingCandidateCents?.let { newBal ->
    AdminAuthDialog(
      title = "Confirmar Ajuste de Saldo Inicial",
      description = "Ingresa la contraseña o PIN del administrador para registrar el cambio.",
      errorText = adminError,
      onDismiss = { openingCandidateCents = null },
      onConfirmPassword = { pwd ->
        scope.launch {
          val ok = runCatching { onVerifyAdminPassword(pwd) }.getOrDefault(false)
          if (ok) {
            onUpdateOpeningCash(newBal) { openingCandidateCents = null }
          } else {
            adminError = "Contraseña o PIN incorrecto."
          }
        }
      },
    )
  }

  if (showOpenShift) {
    var cashInput by remember { mutableStateOf("0") }
    var notesInput by remember { mutableStateOf("") }
    var openError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { showOpenShift = false },
      title = { Text("Abrir turno") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = cashInput,
            onValueChange = { cashInput = it; openError = null },
            label = { Text("Efectivo inicial (opcional)") },
            prefix = { Text(sym) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = notesInput,
            onValueChange = { notesInput = it },
            label = { Text("Observaciones (opcional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (openError != null) Text(openError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      },
      confirmButton = {
        Button(onClick = {
          val amount = Formatters.parseMoneyToCents(cashInput)
          if (amount == null || amount < 0L) {
            openError = "Monto inválido."
          } else {
            onOpenShift(amount, notesInput) { showOpenShift = false }
          }
        }, enabled = !isBusy) { Text("Abrir turno") }
      },
      dismissButton = { TextButton(onClick = { showOpenShift = false }) { Text("Cancelar") } },
    )
  }

  if (showCloseShift && activeShift != null) {
    val shift = activeShift
    val shiftSales = state.sales.filter { it.sale.shiftId == shift.id }
    val shiftExpenses = state.expenses.filter { it.shiftId == shift.id }
    val shiftCash = state.cashMovements.filter { it.shiftId == shift.id }
    val salesCash = shiftSales.filter { it.sale.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.sale.totalCents }
    val salesTransfer = shiftSales.filter { it.sale.paymentMethod == PaymentMethod.TRANSFER.label }.sumOf { it.sale.totalCents }
    val expensesCash = shiftExpenses.filter { it.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.amountCents }
    val manualIn = shiftCash.filter { it.type == CashMovementType.MANUAL_IN && it.paymentChannel == PaymentMethod.CASH.label }.sumOf { it.amountCents }
    val manualOut = shiftCash.filter { it.type == CashMovementType.MANUAL_OUT && it.paymentChannel == PaymentMethod.CASH.label }.sumOf { it.amountCents }
    val expected = shift.openingCashCents + salesCash + manualIn - expensesCash - manualOut

    val activeDenoms = state.cashDenominations
      .filter { it.currencyCode.equals(state.config?.currencyCode, ignoreCase = true) }
      .ifEmpty { state.cashDenominations }
    val counts = remember { mutableStateMapOf<Long, Int>() }
    val counted = activeDenoms.sumOf { it.valueCents * (counts[it.id] ?: 0).toLong() }
    val diff = counted - expected
    var closeNotes by remember { mutableStateOf("") }

    AlertDialog(
      onDismissRequest = { showCloseShift = false },
      title = { Text("Cierre de turno #${shift.id}") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text("Ventas efectivo: ${Formatters.formatMoney(salesCash, sym)}", style = MaterialTheme.typography.bodySmall)
          Text("Ventas transferencia: ${Formatters.formatMoney(salesTransfer, sym)}", style = MaterialTheme.typography.bodySmall)
          Text("Gastos efectivo: ${Formatters.formatMoney(expensesCash, sym)}", style = MaterialTheme.typography.bodySmall)
          Text("Entradas: ${Formatters.formatMoney(manualIn, sym)} • Salidas: ${Formatters.formatMoney(manualOut, sym)}", style = MaterialTheme.typography.bodySmall)
          Text("Efectivo esperado: ${Formatters.formatMoney(expected, sym)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
          HorizontalDivider()
          Text("Conteo por denominaciones", style = MaterialTheme.typography.titleSmall)
          activeDenoms.forEach { denom ->
            val qty = counts[denom.id] ?: 0
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Text(denom.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
              IconButton(onClick = { counts[denom.id] = (qty - 1).coerceAtLeast(0) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.Remove, contentDescription = "Restar")
              }
              Text("$qty", style = MaterialTheme.typography.bodySmall)
              IconButton(onClick = { counts[denom.id] = qty + 1 }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.Add, contentDescription = "Sumar")
              }
            }
          }
          HorizontalDivider()
          Text("Total contado: ${Formatters.formatMoney(counted, sym)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
          Text(
            text = if (diff == 0L) "Cuadrado" else if (diff > 0L) "Sobrante ${Formatters.formatMoney(diff, sym)}" else "Faltante ${Formatters.formatMoney(diff, sym)}",
            color = if (diff < 0L) nexo.loss else nexo.profit,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
          )
          OutlinedTextField(
            value = closeNotes,
            onValueChange = { closeNotes = it },
            label = { Text("Observaciones del cierre (opcional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(onClick = {
          val breakdown = JSONArray().apply {
            activeDenoms.forEach { d ->
              val q = counts[d.id] ?: 0
              if (q > 0) {
                put(JSONObject().apply {
                  put("label", d.label)
                  put("valueCents", d.valueCents)
                  put("qty", q)
                })
              }
            }
          }.toString()
          onCloseShift(shift.id, counted, breakdown, closeNotes) {
            showCloseShift = false
            counts.clear()
          }
        }, enabled = !isBusy) { Text("Confirmar cierre") }
      },
      dismissButton = { TextButton(onClick = { showCloseShift = false }) { Text("Cancelar") } },
    )
  }
}

@Composable
private fun CashBreakdownRow(label: String, value: String, valueColor: Color) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
    Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = valueColor)
  }
}

@Composable
private fun ManualCashDialog(
  isIncome: Boolean,
  currencySymbol: String,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (amountCents: Long, description: String, paymentMethod: PaymentMethod) -> Unit,
) {
  var amountInput by remember(isIncome) { mutableStateOf("") }
  var description by remember(isIncome) { mutableStateOf("") }
  var selectedChannel by remember(isIncome) { mutableStateOf(PaymentMethod.CASH) }
  var errorText by remember(isIncome) { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (isIncome) "Registrar Entrada de Dinero" else "Registrar Salida de Dinero") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = amountInput,
          onValueChange = { amountInput = it; errorText = null },
          label = { Text("Monto") },
          prefix = { Text(currencySymbol) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("manual_cash_amount_input"),
        )
        OutlinedTextField(
          value = description,
          onValueChange = { description = it; errorText = null },
          label = { Text("Motivo o descripción") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("manual_cash_description_input"),
        )
        Text("Canal del movimiento:", style = MaterialTheme.typography.labelMedium)
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          val allowedChannels = if (isIncome) {
            listOf(PaymentMethod.CASH, PaymentMethod.TRANSFERMOVIL, PaymentMethod.TRANSFER)
          } else {
            listOf(PaymentMethod.CASH, PaymentMethod.TRANSFERMOVIL, PaymentMethod.TRANSFER, PaymentMethod.CARD)
          }
          allowedChannels.forEach { m ->
            FilterChip(
              selected = selectedChannel == m,
              onClick = { selectedChannel = m },
              label = { Text(m.label) },
            )
          }
        }
        if (errorText != null) Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cents = Formatters.parseMoneyToCents(amountInput)
          when {
            cents == null || cents <= 0L -> errorText = "Monto inválido."
            description.isBlank() -> errorText = "Indica el motivo."
            else -> onConfirm(cents, description, selectedChannel)
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("manual_cash_save_button"),
      ) {
        Text("Guardar")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
  )
}
