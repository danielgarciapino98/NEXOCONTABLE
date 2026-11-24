package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.core.TicketPrinter
import com.example.data.local.CashMovementType
import com.example.data.local.ExpenseCategory
import com.example.data.local.PaymentMethod
import com.example.data.local.ProductEntity
import com.example.data.local.WorkShiftEntity
import com.example.ui.NexoAppState
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.ClearTextButton
import com.example.ui.theme.LocalNexoColors
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShiftCloseScreen(
  state: NexoAppState,
  isBusy: Boolean,
  activeShift: WorkShiftEntity?,
  workShifts: List<WorkShiftEntity>,
  scannedProduct: ProductEntity? = null,
  onClearScannedProduct: () -> Unit = {},
  onScanResult: (String) -> Unit = {},
  onRecordExpense: (
    category: ExpenseCategory, concept: String, amountCents: Long,
    dateMs: Long, method: PaymentMethod, notes: String, onDone: () -> Unit,
  ) -> Unit = { _, _, _, _, _, _, _ -> },
  onAdjustStock: (Long, Double, String, String, () -> Unit) -> Unit = { _, _, _, _, _ -> },
  onRecordWriteOff: (Long, Long, Double, String, String, () -> Unit) -> Unit = { _, _, _, _, _, _ -> },
  onDownloadPdf: (Context, Uri, Long) -> Unit = { _, _, _ -> },
  onBack: () -> Unit,
  onCloseShift: (Long, Long, String, String, Long, () -> Unit) -> Unit,
  onPrintTicket: (Long) -> Unit,
  onSharePdf: (Long) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val context = androidx.compose.ui.platform.LocalContext.current
  val sym = state.config?.currencySymbol ?: "CUP "
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"

  var cashInput by remember { mutableStateOf("0") }
  var transferInput by remember { mutableStateOf("0") }
  var notes by remember { mutableStateOf("") }
  var useBillCounter by remember { mutableStateOf(false) }
  var productSearch by remember { mutableStateOf("") }
  var showPreview by remember { mutableStateOf(false) }
  var showCameraScanner by remember { mutableStateOf(false) }
  var showExpenseDialog by remember { mutableStateOf(false) }
  var showAdjustDialog by remember { mutableStateOf(false) }
  var showAllProducts by remember { mutableStateOf(false) }
  var closedShiftId by remember { mutableStateOf<Long?>(null) }
  val downloadLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.CreateDocument("application/pdf"),
  ) { uri ->
    if (uri != null && closedShiftId != null) onDownloadPdf(context, uri, closedShiftId!!)
  }
  val counts = remember { mutableStateMapOf<Long, Int>() }
  val physicalCounts = remember { mutableStateMapOf<Long, String>() }
  val writeOffCounts = remember { mutableStateMapOf<Long, String>() }

  fun setFinal(p: ProductEntity, value: Double) {
    physicalCounts[p.id] = value.toString()
    writeOffCounts[p.id] = (p.stock - value).coerceAtLeast(0.0).toString()
  }

  fun setWriteOff(p: ProductEntity, value: Double) {
    writeOffCounts[p.id] = value.toString()
    physicalCounts[p.id] = (p.stock - value).coerceAtLeast(0.0).toString()
  }
  val focusRequester = remember { FocusRequester() }

  if (showPreview && closedShiftId != null) {
    val id = closedShiftId!!
    val closed = workShifts.firstOrNull { it.id == id }
    AlertDialog(
      onDismissRequest = { showPreview = false },
      title = { Text("Turno cerrado #$id") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = if (closed != null) TicketPrinter.shiftPreview(closed, sym, df) else "Cierre guardado correctamente.",
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
          )
          Text("Elige qué hacer con el cierre del turno.")
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { onPrintTicket(id); showPreview = false }, modifier = Modifier.weight(1f)) { Text("Imprimir") }
            OutlinedButton(onClick = { downloadLauncher.launch("turno_$id.pdf"); showPreview = false }, modifier = Modifier.weight(1f)) { Text("Descargar") }
            OutlinedButton(onClick = { onSharePdf(id); showPreview = false }, modifier = Modifier.weight(1f)) { Text("Compartir") }
          }
        }
      },
      confirmButton = {},
      dismissButton = {},
    )
  }

  if (activeShift == null) {
    Scaffold(topBar = {
      TopAppBar(title = { Text("Cerrar turno") }, navigationIcon = {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver") }
      })
    }) { padding ->
      Column(
        modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text("No hay ningún turno abierto.", style = MaterialTheme.typography.bodyMedium)
        Text("Abre un turno desde Inicio para poder cerrarlo.", style = MaterialTheme.typography.bodySmall)
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Volver a Inicio") }
      }
    }
    return
  }

  val shift = activeShift
  val shiftSales = state.sales.filter { it.sale.shiftId == shift.id }
  val shiftExpenses = state.expenses.filter { it.shiftId == shift.id }
  val shiftCash = state.cashMovements.filter { it.shiftId == shift.id }
  val shiftPurchases = state.purchases.filter { it.purchase.shiftId == shift.id }
  val salesCash = shiftSales.filter { it.sale.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.sale.totalCents }
  val salesTransfer = shiftSales.filter { it.sale.paymentMethod == PaymentMethod.TRANSFER.label }.sumOf { it.sale.totalCents }
  val expensesCash = shiftExpenses.filter { it.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.amountCents }
  val manualIn = shiftCash.filter { it.type == CashMovementType.MANUAL_IN && it.paymentChannel == PaymentMethod.CASH.label }.sumOf { it.amountCents }
  val manualOut = shiftCash.filter { it.type == CashMovementType.MANUAL_OUT && it.paymentChannel == PaymentMethod.CASH.label }.sumOf { it.amountCents }
  val expected = shift.openingCashCents + salesCash + manualIn - expensesCash - manualOut

  val denoms = state.cashDenominations
    .filter { it.currencyCode.equals(state.config?.currencyCode, ignoreCase = true) }
    .ifEmpty { state.cashDenominations }
  val cashCents = Formatters.parseMoneyToCents(cashInput) ?: 0L
  val transferCents = Formatters.parseMoneyToCents(transferInput) ?: 0L
  val counted = if (useBillCounter) {
    denoms.sumOf { it.valueCents * (counts[it.id] ?: 0).toLong() }
  } else {
    cashCents
  }
  val stockDiffs = state.products.mapNotNull { p ->
    val typed = physicalCounts[p.id] ?: Formatters.formatQuantity(p.stock)
    val real = Formatters.parseQuantity(typed) ?: return@mapNotNull null
    val delta = real - p.stock
    if (kotlin.math.abs(delta) < 0.0001) null else p to delta
  }
  val missingUnits = stockDiffs.filter { it.second < 0 }.sumOf { -it.second }
  val excessUnits = stockDiffs.filter { it.second > 0 }.sumOf { it.second }
  val stockValueCents = stockDiffs.sumOf { (it.second * it.first.costPriceCents.toDouble()).toLong() }
  val diff = (counted + transferCents) - expected + stockValueCents

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Cerrar turno #${shift.id}") },
        navigationIcon = {
          IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver") }
        },
      )
    },
  ) { padding ->
    Column(
      modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Card(
        colors = CardDefaults.cardColors(containerColor = nexo.navy),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("RESUMEN DEL TURNO", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
          Text("Ventas efectivo: ${Formatters.formatMoney(salesCash, sym)}", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.bodySmall)
          Text("Ventas transferencia: ${Formatters.formatMoney(salesTransfer, sym)}", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.bodySmall)
          Text("Entradas de mercancía: ${shiftPurchases.size} (${Formatters.formatMoney(shiftPurchases.sumOf { it.purchase.totalCents }, sym)})", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.bodySmall)
          Text("Gastos del turno: ${Formatters.formatMoney(shiftExpenses.sumOf { it.amountCents }, sym)} (efectivo ${Formatters.formatMoney(expensesCash, sym)})", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.bodySmall)
          Text("Efectivo esperado: ${Formatters.formatMoney(expected, sym)}", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.bodySmall)
          Text(
            text = "DIFERENCIA EFECTIVO: ${if (diff == 0L) "Cuadrado" else if (diff > 0L) "Sobrante ${Formatters.formatMoney(diff, sym)}" else "Faltante ${Formatters.formatMoney(diff, sym)}"}",
            color = if (diff < 0L) nexo.loss else nexo.profit,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = if (missingUnits <= 0.0 && excessUnits <= 0.0) "MERCANCÍA: Cuadrada" else
              "MERCANCÍA: faltan ${Formatters.formatQuantity(missingUnits)} • sobran ${Formatters.formatQuantity(excessUnits)} • valor ${Formatters.formatMoney(stockValueCents, sym)}",
            color = if (missingUnits > 0.0) nexo.loss else nexo.profit,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Movimientos del turno", style = MaterialTheme.typography.titleMedium)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showExpenseDialog = true }, modifier = Modifier.weight(1f)) {
              Text("Registrar gasto")
            }
            OutlinedButton(onClick = { showAdjustDialog = true }, modifier = Modifier.weight(1f)) {
              Text("Baja / ajuste")
            }
          }
        }
      }

      Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Efectivo y transferencias", style = MaterialTheme.typography.titleMedium)
          OutlinedTextField(
            value = cashInput,
            onValueChange = { cashInput = it },
            label = { Text("Efectivo contado") },
            prefix = { Text(sym) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = transferInput,
            onValueChange = { transferInput = it },
            label = { Text("Transferencias recibidas") },
            prefix = { Text(sym) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Contador de billetes", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Switch(checked = useBillCounter, onCheckedChange = { useBillCounter = it })
          }
          if (useBillCounter) {
            denoms.forEach { d ->
              val q = counts[d.id] ?: 0
              Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(d.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = { counts[d.id] = (q - 1).coerceAtLeast(0) }) { Text("-") }
                Text("$q", style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = { counts[d.id] = q + 1 }) { Text("+") }
              }
            }
          }
        }
      }

      Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Conteo físico de mercancía", style = MaterialTheme.typography.titleMedium)
          OutlinedTextField(
            value = productSearch,
            onValueChange = { productSearch = it },
            label = { Text("Buscar producto") },
            placeholder = { Text("Pistola, cámara o código manual") },
            trailingIcon = { ClearTextButton(value = productSearch, onClear = { productSearch = "" }) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showCameraScanner = true }) { Text("Escanear con cámara") }
            OutlinedButton(onClick = { showAllProducts = !showAllProducts }) {
              Text(if (showAllProducts) "Ver menos" else "Ver todos")
            }
          }
          Text(
            text = "La pistola lectora funciona directamente: al leer un código se muestra el producto.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val q = productSearch.trim().lowercase()
          state.products.filter { p ->
            q.isEmpty() || p.code.lowercase().contains(q) || p.name.lowercase().contains(q)
          }.take(if (showAllProducts) 500 else 10).forEach { p ->
            val finalText = physicalCounts[p.id] ?: Formatters.formatQuantity(p.stock)
            val bajasText = writeOffCounts[p.id] ?: "0"
            val real = Formatters.parseQuantity(finalText) ?: p.stock
            val d = real - p.stock
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Column(modifier = Modifier.weight(1f)) {
                Text("${p.code} ${p.name}", style = MaterialTheme.typography.labelSmall)
                Text(
                  text = "Esperado: ${Formatters.formatQuantity(p.stock)} • Dif: ${Formatters.formatQuantity(d)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (d < 0) nexo.loss else if (d > 0) nexo.mediumBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              OutlinedTextField(
                value = bajasText,
                onValueChange = { raw ->
                  val v = Formatters.parseQuantity(raw)
                  if (v != null && v >= 0.0) setWriteOff(p, v)
                },
                label = { Text("Bajas") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.width(78.dp),
              )
              OutlinedTextField(
                value = finalText,
                onValueChange = { raw ->
                  val v = Formatters.parseQuantity(raw)
                  if (v != null && v >= 0.0) setFinal(p, v)
                },
                label = { Text("Final") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.width(78.dp),
              )
            }
          }
        }
      }

      OutlinedTextField(
        value = notes,
        onValueChange = { notes = it },
        label = { Text("Observaciones del cierre (opcional)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      Button(
        onClick = {
          val breakdown = JSONArray().apply {
            denoms.forEach { d ->
              val n = counts[d.id] ?: 0
              if (n > 0) {
                put(JSONObject().apply {
                  put("label", d.label)
                  put("valueCents", d.valueCents)
                  put("qty", n)
                })
              }
            }
          }.toString()
          onCloseShift(shift.id, counted, breakdown, notes, stockValueCents) {
            closedShiftId = shift.id
            showPreview = true
          }
        },
        enabled = !isBusy,
        modifier = Modifier.fillMaxWidth().height(52.dp),
      ) { Text("Confirmar cierre") }

      Spacer(Modifier.height(16.dp))
    }
  }

  if (showCameraScanner) {
    BarcodeScannerDialog(
      title = "Escanear producto para contar",
      onDismiss = { showCameraScanner = false },
      onCodeScanned = { code ->
        showCameraScanner = false
        onScanResult(code)
      },
    )
  }

  val scanned = scannedProduct
  if (scanned != null) {
    var qtyInput by remember(scanned.id) { mutableStateOf(Formatters.formatQuantity(scanned.stock)) }
    AlertDialog(
      onDismissRequest = onClearScannedProduct,
      title = { Text("Producto leído") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("${scanned.code} • ${scanned.name}", style = MaterialTheme.typography.titleSmall)
          Text("Existencia teórica: ${Formatters.formatQuantity(scanned.stock)}", style = MaterialTheme.typography.bodySmall)
          OutlinedTextField(
            value = qtyInput,
            onValueChange = { qtyInput = it },
            label = { Text("Cantidad física contada") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        TextButton(onClick = {
          val qty = Formatters.parseQuantity(qtyInput)
          if (qty != null && qty >= 0.0) {
            physicalCounts[scanned.id] = qty.toString()
            onClearScannedProduct()
          }
        }) { Text("Guardar conteo") }
      },
      dismissButton = { TextButton(onClick = onClearScannedProduct) { Text("Cancelar") } },
    )
  }

  if (showExpenseDialog) {
    var concept by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("0") }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var expenseError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { showExpenseDialog = false },
      title = { Text("Gasto del turno") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = concept, onValueChange = { concept = it }, label = { Text("Concepto") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = amountInput, onValueChange = { amountInput = it }, label = { Text("Importe") }, prefix = { Text(sym) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER).forEach { m ->
              OutlinedButton(onClick = { method = m }) { Text(m.label) }
            }
          }
          if (expenseError != null) Text(expenseError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      },
      confirmButton = {
        TextButton(onClick = {
          val amount = Formatters.parseMoneyToCents(amountInput)
          if (concept.isBlank() || amount == null || amount <= 0L) {
            expenseError = "Concepto e importe válidos."
          } else {
            onRecordExpense(ExpenseCategory.OTHER, concept, amount, System.currentTimeMillis(), method, "") {
              showExpenseDialog = false
            }
          }
        }) { Text("Guardar") }
      },
      dismissButton = { TextButton(onClick = { showExpenseDialog = false }) { Text("Cancelar") } },
    )
  }

  if (showAdjustDialog) {
    var selectedProduct by remember { mutableStateOf(state.products.firstOrNull()) }
    var qtyInput by remember { mutableStateOf("0") }
    var reason by remember { mutableStateOf("MERMA") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showAdjustDialog = false },
      title = { Text("Baja o ajuste de inventario") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Producto: ${selectedProduct?.name ?: "—"}", style = MaterialTheme.typography.bodySmall)
          OutlinedTextField(value = qtyInput, onValueChange = { qtyInput = it }, label = { Text("Cantidad a quitar") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("MERMA", "DETERIORO", "RETIRO_DUENO", "ERROR_CONTEO").forEach { r ->
              OutlinedButton(onClick = { reason = r }) { Text(r) }
            }
          }
          OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Observación") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
      },
      confirmButton = {
        TextButton(onClick = {
          val p = selectedProduct
          val qty = Formatters.parseQuantity(qtyInput)
          if (p != null && qty != null && qty > 0.0 && qty <= p.stock + 0.0001) {
            onRecordWriteOff(shift.id, p.id, qty, reason, note) { showAdjustDialog = false }
          }
        }) { Text("Guardar baja") }
      },
      dismissButton = { TextButton(onClick = { showAdjustDialog = false }) { Text("Cancelar") } },
    )
  }
}
