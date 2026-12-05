package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.Formatters
import com.example.core.ShiftCuadreStatus
import com.example.core.TicketPrinter
import com.example.core.evaluateShiftCuadre
import com.example.data.local.CashMovementType
import com.example.data.local.ExpenseCategory
import com.example.data.local.MovementType
import com.example.data.local.PaymentMethod
import com.example.data.local.ProductEntity
import com.example.data.local.WorkShiftEntity
import com.example.data.repository.ShiftStockAdjustment
import com.example.ui.NexoAppState
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.ClearTextButton
import com.example.ui.theme.LocalNexoColors
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToLong

private data class WriteOffReasonOption(val code: String, val label: String)

private val WRITE_OFF_REASONS = listOf(
  WriteOffReasonOption("MERMA", "Merma"),
  WriteOffReasonOption("DETERIORO", "Deterioro"),
  WriteOffReasonOption("RETIRO_DUENO", "Retiro dueño"),
  WriteOffReasonOption("CONSUMO_TRABAJADOR", "Consumo trabajador"),
  WriteOffReasonOption("ERROR_CONTEO", "Error conteo"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShiftCloseScreen(
  state: NexoAppState,
  isBusy: Boolean,
  activeShift: WorkShiftEntity?,
  workShifts: List<WorkShiftEntity>,
  printerPaperWidthMm: Int = 58,
  scannedProduct: ProductEntity? = null,
  onClearScannedProduct: () -> Unit = {},
  onScanResult: (String) -> Unit = {},
  onRecordExpense: (
    category: ExpenseCategory,
    concept: String,
    amountCents: Long,
    dateMs: Long,
    method: PaymentMethod,
    notes: String,
    onDone: () -> Unit,
  ) -> Unit = { _, _, _, _, _, _, _ -> },
  onAdjustStock: (Long, Double, String, String, () -> Unit) -> Unit = { _, _, _, _, _ -> },
  onRecordWriteOff: (Long, Long, Double, String, String, () -> Unit) -> Unit = { _, _, _, _, _, _ -> },
  onDownloadPdf: (Context, Uri, Long) -> Unit = { _, _, _ -> },
  onBack: () -> Unit,
  onCloseShift: (
    shiftId: Long,
    countedCashCents: Long,
    breakdownJson: String,
    notes: String,
    stockDifferenceCents: Long,
    reportedTransferCents: Long,
    stockAdjustments: List<ShiftStockAdjustment>,
    onDone: () -> Unit,
  ) -> Unit,
  onReopenShift: (shiftId: Long, onDone: () -> Unit) -> Unit = { _, _ -> },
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
  var applyInventoryAdjustments by remember { mutableStateOf(true) }
  var productSearch by remember { mutableStateOf("") }
  var showPreview by remember { mutableStateOf(false) }
  var showCameraScanner by remember { mutableStateOf(false) }
  var showExpenseDialog by remember { mutableStateOf(false) }
  var showAdjustDialog by remember { mutableStateOf(false) }
  var showAllProducts by remember { mutableStateOf(false) }
  var showDiscrepancyConfirm by remember { mutableStateOf(false) }
  var pendingReopenShiftId by remember { mutableStateOf<Long?>(null) }
  var closedShiftId by remember { mutableStateOf<Long?>(null) }
  var selectedCardProduct by remember { mutableStateOf<ProductEntity?>(null) }
  var selectedCardInitialMode by remember { mutableStateOf(0) }

  val sortedProducts = remember(state.products) {
    state.products.sortedBy { it.name.lowercase() }
  }

  val downloadLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.CreateDocument("application/pdf"),
  ) { uri ->
    val targetId = closedShiftId ?: workShifts.firstOrNull { it.closedAt != null }?.id
    if (uri != null && targetId != null) onDownloadPdf(context, uri, targetId)
  }

  val counts = remember { mutableStateMapOf<Long, Int>() }
  val physicalCounts = remember { mutableStateMapOf<Long, String>() }

  fun setFinalFromValue(p: ProductEntity, value: Double) {
    physicalCounts[p.id] = Formatters.formatQuantity(value)
  }

  val focusRequester = remember { FocusRequester() }

  if (showPreview && closedShiftId != null) {
    val id = closedShiftId!!
    val closed = workShifts.firstOrNull { it.id == id }
    AlertDialog(
      onDismissRequest = { showPreview = false },
      title = { Text("Turno cerrado #$id") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = if (closed != null) {
              TicketPrinter.shiftPreview(
                shift = closed,
                symbol = sym,
                dateFormat = df,
                paperWidthMm = printerPaperWidthMm,
                businessName = state.config?.businessName.orEmpty(),
                sales = state.sales,
                purchases = state.purchases,
                expenses = state.expenses,
                writeOffMovements = state.movements,
                lowStockProducts = if (closed.closedAt == null) {
                  sortedProducts.filter { it.isActive && it.stock <= it.minStock && it.id !in state.alertedLowStockIds }
                } else {
                  sortedProducts.filter { it.isActive && it.stock <= it.minStock }
                },
                cashMovements = state.cashMovements,
                valuationMethod = state.config?.inventoryValuationMethod ?: "SALE_PRICE",
                products = state.products,
              )
            } else {
              "Cierre guardado correctamente."
            },
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
          )
          Text("Elige qué hacer con el comprobante del cierre:")
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
              onClick = { onPrintTicket(id) },
              enabled = !isBusy,
              contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text("Imprimir", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            OutlinedButton(
              onClick = { downloadLauncher.launch("balance_turno_$id.pdf") },
              enabled = !isBusy,
              contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text("PDF", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            OutlinedButton(
              onClick = { onSharePdf(id) },
              enabled = !isBusy,
              contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text("Compartir", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
          }
        }
      },
      confirmButton = {
        Button(onClick = { showPreview = false }) { Text("Cerrar") }
      },
    )
  }

  pendingReopenShiftId?.let { reopenId ->
    AlertDialog(
      onDismissRequest = { pendingReopenShiftId = null },
      title = { Text("¿Reabrir turno #$reopenId?") },
      text = {
        Text(
          "El último turno cerrado volverá a estar activo para corregir ventas, gastos, conteos o bajas pendientes. " +
            "Si al cerrarlo se aplicaron ajustes de inventario, se revertirán automáticamente."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onReopenShift(reopenId) {
              pendingReopenShiftId = null
              showPreview = false
            }
          },
          enabled = !isBusy,
          modifier = Modifier.testTag("shift_reopen_confirm_button"),
        ) { Text("Sí, reabrir turno") }
      },
      dismissButton = {
        TextButton(onClick = { pendingReopenShiftId = null }) { Text("Cancelar") }
      },
    )
  }

  if (activeShift == null) {
    val recentClosed = remember(workShifts) {
      workShifts.filter { it.closedAt != null }
        .sortedByDescending { it.closedAt ?: it.openedAt }
        .take(10)
    }
    Scaffold(
      contentWindowInsets = WindowInsets(0),
      topBar = {
        TopAppBar(
          windowInsets = WindowInsets(0),
          title = { Text("Cerrar turno") },
          navigationIcon = {
            IconButton(onClick = onBack, modifier = Modifier.testTag("shift_close_back_button")) {
              Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver")
            }
          },
        )
      },
    ) { padding ->
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(padding)
          .padding(16.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text("No hay ningún turno abierto.", style = MaterialTheme.typography.titleMedium)
        Text(
          text = "Abre un turno desde Inicio para registrar ventas, gastos y generar su cierre.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth().height(48.dp)) {
          Text("Volver a Inicio")
        }

        if (recentClosed.isNotEmpty()) {
          HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
          Text("Últimos cierres de turno", style = MaterialTheme.typography.titleMedium)
          recentClosed.forEachIndexed { index, past ->
            Card(
              shape = MaterialTheme.shapes.small,
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, nexo.cardBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = "Turno #${past.id} • ${Formatters.formatDateTime(past.closedAt ?: past.openedAt, df)}",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "Esperado: ${Formatters.formatMoney(past.expectedCashCents ?: 0L, sym)} • Contado: ${Formatters.formatMoney(past.countedCashCents ?: 0L, sym)}",
                  style = MaterialTheme.typography.bodySmall,
                )
                val pastDiff = past.differenceCents ?: 0L
                val pastCompensated = remember(past.summaryJson) {
                  runCatching { JSONObject(past.summaryJson).optBoolean("isCompensated", false) }.getOrDefault(false)
                }
                Text(
                  text = if (pastCompensated) {
                    "Cuadre compensado (dinero cubre mercancía)"
                  } else {
                    "Diferencia efectivo: ${Formatters.formatMoney(pastDiff, sym, includeSign = true)}"
                  },
                  style = MaterialTheme.typography.labelMedium,
                  color = if (!pastCompensated && pastDiff < 0L) nexo.loss else nexo.profit,
                  fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  OutlinedButton(
                    onClick = { onPrintTicket(past.id) },
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  ) {
                    Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Imprimir", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                  }
                  OutlinedButton(
                    onClick = {
                      closedShiftId = past.id
                      downloadLauncher.launch("balance_turno_${past.id}.pdf")
                    },
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("PDF", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                  }
                  OutlinedButton(
                    onClick = { onSharePdf(past.id) },
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                  ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Compartir", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                  }
                }
                if (index == 0 && state.licenseStatus.canWrite) {
                  OutlinedButton(
                    onClick = { pendingReopenShiftId = past.id },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("shift_reopen_last_button"),
                  ) {
                    Text("Reabrir último turno", textAlign = TextAlign.Center)
                  }
                }
              }
            }
          }
        }
      }
    }
    return
  }

  val shift = activeShift
  val shiftSales = remember(state.sales, shift.id) { state.sales.filter { it.sale.shiftId == shift.id } }
  val shiftExpenses = remember(state.expenses, shift.id) { state.expenses.filter { it.shiftId == shift.id } }
  val shiftCash = remember(state.cashMovements, shift.id) { state.cashMovements.filter { it.shiftId == shift.id } }
  val shiftPurchases = remember(state.purchases, shift.id) { state.purchases.filter { it.purchase.shiftId == shift.id } }
  val shiftWriteOffMovements = remember(state.movements, shift.id, shift.openedAt) {
    state.movements.filter { mv ->
      mv.quantityDelta < 0.0 && (
        (mv.referenceType == "CUADRE_TURNO" && mv.referenceId == shift.id) ||
          ((mv.type == MovementType.LOSS || mv.type == MovementType.DAMAGED) && mv.timestamp >= shift.openedAt)
        )
    }
  }
  val useSaleValuation = (state.config?.inventoryValuationMethod ?: "SALE_PRICE") != "COST_PRICE"
  val valuationLabel = if (useSaleValuation) "a p. venta" else "al costo"
  val productMap = remember(state.products) { state.products.associateBy { it.id } }
  val shiftWriteOffUnits = shiftWriteOffMovements.sumOf { -it.quantityDelta }
  val shiftWriteOffValuedCents = shiftWriteOffMovements.sumOf { mv ->
    val unitVal = if (useSaleValuation) productMap[mv.productId]?.salePriceCents ?: mv.unitCostCents else mv.unitCostCents
    (-mv.quantityDelta * unitVal.toDouble()).roundToLong()
  }

  val salesCash = shiftSales.filter { it.sale.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.sale.totalCents }
  val salesTransfer = shiftSales.filter {
    it.sale.paymentMethod == PaymentMethod.TRANSFER.label ||
      it.sale.paymentMethod == PaymentMethod.TRANSFERMOVIL.label
  }.sumOf { it.sale.totalCents }
  val salesCard = shiftSales.filter { it.sale.paymentMethod == PaymentMethod.CARD.label }.sumOf { it.sale.totalCents }
  val expensesCash = shiftExpenses.filter { it.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.amountCents }
  val purchasePaymentsCash = shiftCash.filter {
    it.type == CashMovementType.PURCHASE_PAYMENT && it.paymentChannel == PaymentMethod.CASH.label
  }.sumOf { it.amountCents }
  val manualIn = shiftCash.filter {
    it.type == CashMovementType.MANUAL_IN && it.paymentChannel == PaymentMethod.CASH.label
  }.sumOf { it.amountCents }
  val manualOut = shiftCash.filter {
    it.type == CashMovementType.MANUAL_OUT && it.paymentChannel == PaymentMethod.CASH.label
  }.sumOf { it.amountCents }
  val returnsCash = shiftCash.filter {
    it.type == CashMovementType.SALE_RETURN && it.paymentChannel == PaymentMethod.CASH.label
  }.sumOf { it.amountCents }
  val returnsTransfer = shiftCash.filter {
    it.type == CashMovementType.SALE_RETURN && (
      it.paymentChannel == PaymentMethod.TRANSFER.label ||
        it.paymentChannel == PaymentMethod.TRANSFERMOVIL.label
      )
  }.sumOf { it.amountCents }
  val expectedCash = shift.openingCashCents + salesCash + manualIn - expensesCash - manualOut - purchasePaymentsCash - returnsCash
  val expectedTransfers = (shiftCash.filter {
    it.isIncome && (
      it.paymentChannel == PaymentMethod.TRANSFER.label ||
        it.paymentChannel == PaymentMethod.TRANSFERMOVIL.label
      )
  }.sumOf { it.amountCents } - returnsTransfer).coerceAtLeast(0L)

  val denoms = remember(state.cashDenominations, state.config?.currencyCode) {
    state.cashDenominations
      .filter { it.currencyCode.equals(state.config?.currencyCode, ignoreCase = true) }
      .ifEmpty { state.cashDenominations }
      .distinctBy { it.id }
  }
  val cashCents = Formatters.parseMoneyToCents(cashInput) ?: 0L
  val transferCents = Formatters.parseMoneyToCents(transferInput) ?: 0L
  val counted = if (useBillCounter) {
    denoms.sumOf { it.valueCents * (counts[it.id] ?: 0).toLong() }
  } else {
    cashCents
  }

  val stockDiffs by remember(productMap) {
    derivedStateOf {
      physicalCounts.entries.mapNotNull { (productId, typed) ->
        val p = productMap[productId] ?: return@mapNotNull null
        val real = Formatters.parseQuantity(typed) ?: return@mapNotNull null
        val delta = real - p.stock
        if (abs(delta) < 0.0001) null else Triple(p, real, delta)
      }
    }
  }
  val missingUnits = remember(stockDiffs) { stockDiffs.filter { it.third < 0.0 }.sumOf { -it.third } }
  val excessUnits = remember(stockDiffs) { stockDiffs.filter { it.third > 0.0 }.sumOf { it.third } }
  val stockValueCents = remember(stockDiffs, useSaleValuation) {
    stockDiffs.sumOf { (p, _, delta) ->
      val unitVal = if (useSaleValuation) p.salePriceCents else p.costPriceCents
      (delta * unitVal.toDouble()).roundToLong()
    }
  }

  // Diferencia de efectivo pura (sin sumar transferencias ni mercancía).
  val cashDiff = counted - expectedCash
  val transferDiff = transferCents - expectedTransfers
  val valuationMethod = state.config?.inventoryValuationMethod ?: "SALE_PRICE"
  val cuadreEval = remember(cashDiff, transferDiff, stockValueCents, valuationMethod, excessUnits) {
    evaluateShiftCuadre(
      cashDiffCents = cashDiff,
      transferDiffCents = transferDiff,
      stockValueCents = stockValueCents,
      valuationMethod = valuationMethod,
      excessUnits = excessUnits,
    )
  }

  val filteredProducts = remember(sortedProducts, productSearch, showAllProducts) {
    val q = productSearch.trim().lowercase()
    val matches = if (q.isEmpty()) {
      sortedProducts
    } else {
      sortedProducts.filter { p -> p.code.lowercase().contains(q) || p.name.lowercase().contains(q) }
    }
    if (showAllProducts || q.isNotEmpty()) matches else matches.take(10)
  }

  fun submitCloseShift() {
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
    val adjustmentsToApply = if (applyInventoryAdjustments) {
      stockDiffs.map { (p, realStock, _) -> ShiftStockAdjustment(productId = p.id, realStock = realStock) }
    } else {
      emptyList()
    }
    onCloseShift(
      shift.id,
      counted,
      breakdown,
      notes,
      stockValueCents,
      transferCents,
      adjustmentsToApply,
    ) {
      closedShiftId = shift.id
      showPreview = true
    }
  }

  val discrepancyLines = remember(cashDiff, expectedTransfers, transferCents, transferDiff, missingUnits, excessUnits, sym) {
    buildList {
      if (cashDiff < 0L) add("• Efectivo: Faltante de ${Formatters.formatMoney(abs(cashDiff), sym)}")
      if (cashDiff > 0L) add("• Efectivo: Sobrante de ${Formatters.formatMoney(cashDiff, sym)}")
      if ((expectedTransfers > 0L || transferCents > 0L) && transferDiff != 0L) {
        val lbl = if (transferDiff < 0L) "Faltante" else "Sobrante"
        add("• Transferencias: $lbl de ${Formatters.formatMoney(abs(transferDiff), sym)}")
      }
      if (missingUnits > 0.0001) add("• Mercancía: Faltante de ${Formatters.formatQuantity(missingUnits)} unidades")
      if (excessUnits > 0.0001) add("• Mercancía: Sobrante de ${Formatters.formatQuantity(excessUnits)} unidades")
    }
  }

  Scaffold(
    contentWindowInsets = WindowInsets(0),
    topBar = {
      TopAppBar(
        windowInsets = WindowInsets(0),
        title = { Text("Cerrar turno #${shift.id}") },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("shift_close_back_button")) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver")
          }
        },
      )
    },
    bottomBar = {
      Surface(
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surface,
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = when {
                cuadreEval.isCompensated -> "Cuadre: Compensado (posible venta sin registrar)"
                cashDiff == 0L -> "Dif. efectivo: Cuadrado"
                else -> "Dif. efectivo: ${Formatters.formatMoney(cashDiff, sym, includeSign = true)}"
              },
              style = MaterialTheme.typography.labelMedium,
              color = if (!cuadreEval.isCompensated && cashDiff < 0L) nexo.loss else nexo.profit,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = if (stockDiffs.isEmpty()) "Conteo: sin cambios" else "${stockDiffs.size} dif. stock",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Button(
            onClick = {
              if (discrepancyLines.isNotEmpty()) {
                showDiscrepancyConfirm = true
              } else {
                submitCloseShift()
              }
            },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("shift_confirm_close_button"),
          ) { Text("Confirmar cierre") }
        }
      }
    },
  ) { padding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(padding)
        .testTag("shift_close_list"),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "shift_summary_card") {
        Card(
          colors = CardDefaults.cardColors(containerColor = nexo.navy),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("RESUMEN DEL TURNO", color = Color.White, fontWeight = FontWeight.Bold)
            Text("Fondo inicial: ${Formatters.formatMoney(shift.openingCashCents, sym)}", color = Color.White, style = MaterialTheme.typography.bodySmall)
            Text("Ventas efectivo: ${Formatters.formatMoney(salesCash, sym)}", color = Color.White, style = MaterialTheme.typography.bodySmall)
            if (manualIn > 0L) {
              Text("Entradas caja: ${Formatters.formatMoney(manualIn, sym)}", color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            Text("Gastos del turno: ${Formatters.formatMoney(shiftExpenses.sumOf { it.amountCents }, sym)} (efectivo ${Formatters.formatMoney(expensesCash, sym)})", color = Color.White, style = MaterialTheme.typography.bodySmall)
            if (purchasePaymentsCash > 0L) {
              Text("Compras en efectivo: ${Formatters.formatMoney(purchasePaymentsCash, sym)}", color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            if (returnsCash > 0L) {
              Text("Devoluciones en efectivo: -${Formatters.formatMoney(returnsCash, sym)}", color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall)
            }
            if (manualOut > 0L) {
              Text("Salidas caja: ${Formatters.formatMoney(manualOut, sym)}", color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
            Text("Efectivo esperado en caja: ${Formatters.formatMoney(expectedCash, sym)}", color = Color.White, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            Text(
              text = "DIFERENCIA EFECTIVO: ${if (cashDiff == 0L) "Cuadrado" else if (cashDiff > 0L) "Sobrante ${Formatters.formatMoney(cashDiff, sym)}" else "Faltante ${Formatters.formatMoney(cashDiff, sym)}"}",
              color = if (cashDiff < 0L) Color(0xFFFCA5A5) else nexo.profitContainer,
              fontWeight = FontWeight.Bold,
            )
            HorizontalDivider(color = Color.White.copy(alpha = 0.18f), modifier = Modifier.padding(vertical = 4.dp))
            Text("Ventas Transferencia / Transfermóvil: ${Formatters.formatMoney(salesTransfer, sym)}", color = Color(0xFFBFDBFE), style = MaterialTheme.typography.bodySmall)
            if (returnsTransfer > 0L) {
              Text("Devoluciones por transferencia: -${Formatters.formatMoney(returnsTransfer, sym)}", color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall)
            }
            if (salesCard > 0L) {
              Text("Ventas Tarjeta: ${Formatters.formatMoney(salesCard, sym)}", color = Color(0xFFBFDBFE), style = MaterialTheme.typography.bodySmall)
            }
            if (expectedTransfers > 0L || transferCents > 0L) {
              Text(
                text = "DIF. TRANSFERENCIAS: ${if (transferDiff == 0L) "Cuadrado" else Formatters.formatMoney(transferDiff, sym, includeSign = true)}",
                color = if (transferDiff < 0L) Color(0xFFFCA5A5) else Color(0xFFBFDBFE),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Text("Entradas de mercancía: ${shiftPurchases.size} (${Formatters.formatMoney(shiftPurchases.sumOf { it.purchase.totalCents }, sym)})", color = Color.White, style = MaterialTheme.typography.bodySmall)
            if (shiftWriteOffUnits > 0.0) {
              Text(
                text = "Bajas / mermas / consumos ($valuationLabel): -${Formatters.formatQuantity(shiftWriteOffUnits)} u. (-${Formatters.formatMoney(shiftWriteOffValuedCents, sym)})",
                color = Color(0xFFFCA5A5),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Text(
              text = when {
                missingUnits > 0.0 || excessUnits > 0.0 ->
                  "MERCANCÍA ($valuationLabel): faltan ${Formatters.formatQuantity(missingUnits)} • sobran ${Formatters.formatQuantity(excessUnits)} • impacto ${Formatters.formatMoney(stockValueCents, sym, includeSign = true)}"
                shiftWriteOffUnits > 0.0 ->
                  "MERCANCÍA ($valuationLabel): ${Formatters.formatQuantity(shiftWriteOffUnits)} bajas/consumos (-${Formatters.formatMoney(shiftWriteOffValuedCents, sym)})"
                else -> "MERCANCÍA: Cuadrada"
              },
              color = if (cuadreEval.isCompensated) nexo.profitContainer else if (missingUnits > 0.0 || shiftWriteOffUnits > 0.0) Color(0xFFFCA5A5) else nexo.profitContainer,
              fontWeight = FontWeight.Bold,
              style = MaterialTheme.typography.labelMedium,
            )
            if (cuadreEval.isCompensated) {
              Text(
                text = "BALANCE NETO: Cuadrado por compensación (dinero extra cubre mercancía faltante a p. venta)",
                color = nexo.profitContainer,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelSmall,
              )
            } else if (cashDiff != 0L || transferDiff != 0L || stockValueCents != 0L) {
              Text(
                text = "BALANCE NETO ($valuationLabel): ${Formatters.formatMoney(cuadreEval.netBalanceCents, sym, includeSign = true)}",
                color = if (cuadreEval.netBalanceCents < 0L) Color(0xFFFCA5A5) else nexo.profitContainer,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelSmall,
              )
            }
          }
        }
      }

      if (shiftExpenses.isNotEmpty() || shiftWriteOffMovements.isNotEmpty() || returnsCash > 0L || returnsTransfer > 0L) {
        item(key = "shift_details_card") {
          Card(
            modifier = Modifier.fillMaxWidth().testTag("shift_expenses_writeoffs_detail_card"),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, nexo.cardBorder),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("Detalle de gastos, devoluciones y bajas del turno", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              if (shiftExpenses.isNotEmpty()) {
                Text("Gastos (${shiftExpenses.size}):", style = MaterialTheme.typography.labelMedium, color = nexo.loss, fontWeight = FontWeight.SemiBold)
                shiftExpenses.forEach { exp ->
                  Text(
                    text = "• ${exp.concept} (${exp.category} • ${exp.paymentMethod}): -${Formatters.formatMoney(exp.amountCents, sym)}",
                    style = MaterialTheme.typography.bodySmall,
                  )
                }
              }
              if (returnsCash > 0L || returnsTransfer > 0L) {
                Text(
                  text = "Devoluciones en turno: Efectivo -${Formatters.formatMoney(returnsCash, sym)} • Transf. -${Formatters.formatMoney(returnsTransfer, sym)}",
                  style = MaterialTheme.typography.bodySmall,
                  color = nexo.loss,
                )
              }
              if (shiftWriteOffMovements.isNotEmpty()) {
                Text("Bajas, mermas y consumos (${shiftWriteOffMovements.size} • $valuationLabel):", style = MaterialTheme.typography.labelMedium, color = nexo.loss, fontWeight = FontWeight.SemiBold)
                val productNameMap = remember(sortedProducts) { sortedProducts.associate { it.id to it.name } }
                shiftWriteOffMovements.forEach { mv ->
                  val pName = productNameMap[mv.productId] ?: "#${mv.productId}"
                  val unitVal = if (useSaleValuation) productMap[mv.productId]?.salePriceCents ?: mv.unitCostCents else mv.unitCostCents
                  val valuedImpact = (-mv.quantityDelta * unitVal.toDouble()).roundToLong()
                  Text(
                    text = "• $pName: -${Formatters.formatQuantity(-mv.quantityDelta)} u. (${mv.reason}) • -${Formatters.formatMoney(valuedImpact, sym)}",
                    style = MaterialTheme.typography.bodySmall,
                  )
                }
              }
            }
          }
        }
      }

      item(key = "shift_quick_actions") {
        Card(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Movimientos rápidos del turno", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { showExpenseDialog = true },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("shift_expense_button"),
              ) { Text("Registrar gasto", fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
              OutlinedButton(
                onClick = { showAdjustDialog = true },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("shift_writeoff_dialog_button"),
              ) { Text("Baja / ajuste", fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            }
          }
        }
      }

      item(key = "shift_cash_transfers") {
        Card(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Efectivo y transferencias", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
              value = if (useBillCounter) Formatters.centsToInputString(counted) else cashInput,
              onValueChange = { if (!useBillCounter) cashInput = it },
              enabled = !useBillCounter,
              label = { Text(if (useBillCounter) "Efectivo contado (desde billetes)" else "Efectivo contado en caja") },
              prefix = { Text(sym) },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("shift_cash_counted_input"),
            )
            OutlinedTextField(
              value = transferInput,
              onValueChange = { transferInput = it },
              label = { Text("Transferencias recibidas (verificadas)") },
              supportingText = { Text("Sistema: ${Formatters.formatMoney(expectedTransfers, sym)}") },
              prefix = { Text(sym) },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("shift_transfer_input"),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("Usar contador de billetes", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
              Switch(checked = useBillCounter, onCheckedChange = { useBillCounter = it })
            }
            if (useBillCounter) {
              denoms.forEach { d ->
                val q = counts[d.id] ?: 0
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(d.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                      text = Formatters.formatMoney(d.valueCents * q.toLong(), sym),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(
                    onClick = { counts[d.id] = (q - 1).coerceAtLeast(0) },
                    modifier = Modifier.size(40.dp),
                  ) { Icon(Icons.Outlined.Remove, contentDescription = "Restar") }
                  OutlinedTextField(
                    value = if (q == 0) "" else q.toString(),
                    onValueChange = { raw ->
                      counts[d.id] = (raw.filter { it.isDigit() }.toIntOrNull() ?: 0).coerceIn(0, 99_999)
                    },
                    placeholder = { Text("0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.width(68.dp),
                  )
                  IconButton(
                    onClick = { counts[d.id] = q + 1 },
                    modifier = Modifier.size(40.dp),
                  ) { Icon(Icons.Outlined.Add, contentDescription = "Sumar") }
                }
              }
            }
          }
        }
      }

      item(key = "shift_inventory_controls") {
        Card(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Conteo físico de mercancía y bajas", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
              value = productSearch,
              onValueChange = { productSearch = it },
              label = { Text("Buscar producto") },
              placeholder = { Text("Pistola, cámara o código manual") },
              trailingIcon = { ClearTextButton(value = productSearch, onClear = { productSearch = "" }) },
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
              keyboardActions = KeyboardActions(
                onSearch = {
                  val query = productSearch.trim()
                  if (query.isNotEmpty()) {
                    val exact = sortedProducts.firstOrNull { it.code.equals(query, ignoreCase = true) }
                    if (exact != null) onScanResult(exact.code)
                  }
                }
              ),
              singleLine = true,
              modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { showCameraScanner = true },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) {
                Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Escanear", fontSize = 13.sp, maxLines = 1, softWrap = false)
              }
              OutlinedButton(
                onClick = { showAllProducts = !showAllProducts },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("shift_toggle_all_products_button"),
              ) {
                Text(
                  text = if (showAllProducts) "Ver menos (10)" else "Ver todos (${sortedProducts.size})",
                  fontSize = 13.sp,
                  textAlign = TextAlign.Center,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            Text(
              text = "Toca cualquier producto para registrar una baja, merma o consumo (dueño/trabajador), o escribe directo lo que hay en existencia. La pistola lectora también abre el conteo.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Ajustar diferencias de conteo al cerrar", style = MaterialTheme.typography.bodyMedium)
                Text(
                  text = if (stockDiffs.isEmpty()) "Sin diferencias pendientes." else "${stockDiffs.size} producto(s) se actualizarán en inventario.",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = applyInventoryAdjustments,
                onCheckedChange = { applyInventoryAdjustments = it },
                modifier = Modifier.testTag("shift_apply_adjustments_switch"),
              )
            }
          }
        }
      }

      items(filteredProducts, key = { "shift_p_${it.id}" }) { p ->
        val finalText = physicalCounts[p.id] ?: Formatters.formatQuantity(p.stock)
        val real = Formatters.parseQuantity(finalText) ?: p.stock
        val d = real - p.stock

        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
          modifier = Modifier
            .fillMaxWidth()
            .clickable {
              selectedCardInitialMode = 1
              selectedCardProduct = p
            }
            .testTag("shift_product_card_${p.id}"),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "${p.name} • ${p.code}",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "Sistema: ${Formatters.formatQuantity(p.stock)} • Dif: ${Formatters.formatQuantity(d)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (d < -0.0001) nexo.loss else if (d > 0.0001) nexo.mediumBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              TextButton(
                onClick = {
                  selectedCardInitialMode = 1
                  selectedCardProduct = p
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
              ) {
                Text("Baja / consumo", fontSize = 12.sp)
              }
            }
            OutlinedTextField(
              value = finalText,
              onValueChange = { raw ->
                physicalCounts[p.id] = raw
              },
              label = { Text("En existencia (conteo físico)") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("shift_final_stock_${p.id}"),
            )
          }
        }
      }

      if (!showAllProducts && productSearch.isBlank() && sortedProducts.size > filteredProducts.size) {
        item(key = "shift_show_all_hint") {
          OutlinedButton(
            onClick = { showAllProducts = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) {
            Text("Mostrar todos los productos (${sortedProducts.size})")
          }
        }
      }

      item(key = "shift_notes_field") {
        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it },
          label = { Text("Observaciones del cierre (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }

      item(key = "shift_bottom_spacer") {
        Spacer(Modifier.height(8.dp))
      }
    }
  }

  if (showDiscrepancyConfirm) {
    if (cuadreEval.status == ShiftCuadreStatus.COMPENSATED) {
      AlertDialog(
        onDismissRequest = { showDiscrepancyConfirm = false },
        title = { Text("Cuadre compensado") },
        text = {
          Text(
            "El dinero sobrante (${Formatters.formatMoney(cuadreEval.moneyDiffCents, sym, includeSign = true)}) " +
              "cubre la mercancía faltante valorada a precio de venta " +
              "(${Formatters.formatMoney(cuadreEval.stockValueCents, sym, includeSign = true)}), " +
              "posiblemente por una venta sin registrar.\n\n" +
              "El turno queda cuadrado${if (applyInventoryAdjustments) " y se ajustará el inventario al conteo físico" else ""}."
          )
        },
        confirmButton = {
          Button(
            onClick = {
              showDiscrepancyConfirm = false
              submitCloseShift()
            },
            enabled = !isBusy,
            modifier = Modifier.testTag("shift_discrepancy_confirm_button"),
          ) { Text("Confirmar cierre") }
        },
        dismissButton = {
          TextButton(onClick = { showDiscrepancyConfirm = false }) { Text("Revisar") }
        },
      )
    } else {
      AlertDialog(
        onDismissRequest = { showDiscrepancyConfirm = false },
        title = { Text("¿Estás seguro que deseas cerrar?") },
        text = {
          Text(
            "Hay un faltante o un sobrante en el cuadre:\n\n" +
              discrepancyLines.joinToString("\n") +
              "\n\n¿Deseas confirmar el cierre de turno de todas formas?"
          )
        },
        confirmButton = {
          Button(
            onClick = {
              showDiscrepancyConfirm = false
              submitCloseShift()
            },
            enabled = !isBusy,
            modifier = Modifier.testTag("shift_discrepancy_confirm_button"),
          ) { Text("Sí, cerrar turno") }
        },
        dismissButton = {
          TextButton(onClick = { showDiscrepancyConfirm = false }) { Text("Revisar") }
        },
      )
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
    val existingTyped = physicalCounts[scanned.id] ?: Formatters.formatQuantity(scanned.stock)
    var qtyInput by remember(scanned.id) { mutableStateOf(existingTyped) }
    var scanError by remember(scanned.id) { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = onClearScannedProduct,
      title = { Text("Producto leído") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("${scanned.code} • ${scanned.name}", style = MaterialTheme.typography.titleSmall)
          Text("Existencia teórica: ${Formatters.formatQuantity(scanned.stock)}", style = MaterialTheme.typography.bodySmall)
          OutlinedTextField(
            value = qtyInput,
            onValueChange = { qtyInput = it; scanError = null },
            label = { Text("Cantidad física contada") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (scanError != null) {
            Text(scanError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          val qty = Formatters.parseQuantity(qtyInput)
          if (qty == null || qty < 0.0) {
            scanError = "Ingresa una cantidad válida."
          } else {
            setFinalFromValue(scanned, qty)
            onClearScannedProduct()
          }
        }) { Text("Guardar conteo") }
      },
      dismissButton = { TextButton(onClick = onClearScannedProduct) { Text("Cancelar") } },
    )
  }

  if (showExpenseDialog) {
    var concept by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var expenseError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { showExpenseDialog = false },
      title = { Text("Gasto del turno") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = concept,
            onValueChange = { concept = it; expenseError = null },
            label = { Text("Concepto") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = amountInput,
            onValueChange = { amountInput = it; expenseError = null },
            label = { Text("Importe") },
            prefix = { Text(sym) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER).forEach { m ->
              FilterChip(
                selected = method == m,
                onClick = { method = m },
                label = { Text(m.label) },
              )
            }
          }
          if (expenseError != null) {
            Text(expenseError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            val amount = Formatters.parseMoneyToCents(amountInput)
            if (concept.isBlank() || amount == null || amount <= 0L) {
              expenseError = "Ingresa un concepto e importe válidos."
            } else {
              onRecordExpense(ExpenseCategory.OTHER, concept, amount, System.currentTimeMillis(), method, "") {
                showExpenseDialog = false
              }
            }
          },
          enabled = !isBusy,
        ) { Text("Guardar") }
      },
      dismissButton = { TextButton(onClick = { showExpenseDialog = false }) { Text("Cancelar") } },
    )
  }

  selectedCardProduct?.let { prod ->
    var mode by remember(prod.id, selectedCardInitialMode) { mutableStateOf(selectedCardInitialMode) }
    val existingTyped = physicalCounts[prod.id] ?: Formatters.formatQuantity(prod.stock)
    var countInput by remember(prod.id) { mutableStateOf(existingTyped) }
    var writeOffQtyInput by remember(prod.id) { mutableStateOf("") }
    var reason by remember(prod.id) { mutableStateOf(WRITE_OFF_REASONS.first().code) }
    var writeOffNote by remember(prod.id) { mutableStateOf("") }
    var dialogError by remember(prod.id) { mutableStateOf<String?>(null) }

    AlertDialog(
      onDismissRequest = { selectedCardProduct = null },
      title = { Text(prod.name) },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "${prod.code} • Stock en sistema: ${Formatters.formatQuantity(prod.stock)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = mode == 0,
              onClick = { mode = 0; dialogError = null },
              label = { Text("Conteo físico") },
              modifier = Modifier.testTag("shift_product_mode_count"),
            )
            FilterChip(
              selected = mode == 1,
              onClick = { mode = 1; dialogError = null },
              label = { Text("Baja / consumo") },
              modifier = Modifier.testTag("shift_product_mode_writeoff"),
            )
          }
          if (mode == 0) {
            OutlinedTextField(
              value = countInput,
              onValueChange = { countInput = it; dialogError = null },
              label = { Text("En existencia (conteo físico)") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("shift_product_modal_count_input"),
            )
          } else {
            OutlinedTextField(
              value = writeOffQtyInput,
              onValueChange = { writeOffQtyInput = it; dialogError = null },
              label = { Text("Cantidad a dar de baja") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("shift_product_modal_writeoff_qty"),
            )
            Text("Motivo:", style = MaterialTheme.typography.labelLarge)
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              WRITE_OFF_REASONS.forEach { opt ->
                FilterChip(
                  selected = reason == opt.code,
                  onClick = { reason = opt.code },
                  label = { Text(opt.label) },
                )
              }
            }
            OutlinedTextField(
              value = writeOffNote,
              onValueChange = { writeOffNote = it },
              label = { Text("Detalle / quién consume (opcional)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
          if (dialogError != null) {
            Text(dialogError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (mode == 0) {
              val qty = Formatters.parseQuantity(countInput)
              if (qty == null || qty < 0.0) {
                dialogError = "Ingresa una cantidad válida."
              } else {
                setFinalFromValue(prod, qty)
                selectedCardProduct = null
              }
            } else {
              val qty = Formatters.parseQuantity(writeOffQtyInput)
              when {
                qty == null || qty <= 0.0 -> dialogError = "Ingresa una cantidad mayor a cero."
                qty > prod.stock + 0.0001 -> dialogError = "La baja no puede superar el stock actual (${Formatters.formatQuantity(prod.stock)})."
                else -> {
                  onRecordWriteOff(shift.id, prod.id, qty, reason, writeOffNote) {
                    physicalCounts.remove(prod.id)
                    selectedCardProduct = null
                  }
                }
              }
            }
          },
          enabled = !isBusy,
          modifier = Modifier.testTag("shift_product_modal_save"),
        ) {
          Text(if (mode == 0) "Guardar conteo" else "Registrar baja")
        }
      },
      dismissButton = {
        TextButton(onClick = { selectedCardProduct = null }) { Text("Cancelar") }
      },
    )
  }

  if (showAdjustDialog) {
    var selectedProduct by remember { mutableStateOf(sortedProducts.firstOrNull { it.stock > 0.0 } ?: sortedProducts.firstOrNull()) }
    var productPickerOpen by remember { mutableStateOf(false) }
    var pickerSearch by remember { mutableStateOf("") }
    var qtyInput by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf(WRITE_OFF_REASONS.first().code) }
    var note by remember { mutableStateOf("") }
    var writeOffError by remember { mutableStateOf<String?>(null) }
    val pickerMatches = remember(sortedProducts, pickerSearch) {
      val q = pickerSearch.trim().lowercase()
      if (q.isEmpty()) sortedProducts else sortedProducts.filter {
        it.name.lowercase().contains(q) || it.code.lowercase().contains(q)
      }
    }

    AlertDialog(
      onDismissRequest = { showAdjustDialog = false },
      title = { Text("Baja, merma o consumo") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedTextField(
            value = selectedProduct?.let { "${it.name} • ${it.code} (Stock: ${Formatters.formatQuantity(it.stock)})" } ?: "Seleccionar producto",
            onValueChange = {},
            readOnly = true,
            label = { Text("Producto") },
            trailingIcon = {
              TextButton(onClick = { productPickerOpen = !productPickerOpen }) {
                Text(if (productPickerOpen) "Listo" else "Cambiar")
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .clickable { productPickerOpen = !productPickerOpen }
              .testTag("shift_writeoff_product_dropdown"),
          )

          if (productPickerOpen) {
            OutlinedTextField(
              value = pickerSearch,
              onValueChange = { pickerSearch = it },
              placeholder = { Text("Filtrar producto por nombre o código...") },
              leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
              trailingIcon = { ClearTextButton(value = pickerSearch, onClear = { pickerSearch = "" }) },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 180.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              items(pickerMatches, key = { "pick_wo_${it.id}" }) { prod ->
                Card(
                  onClick = {
                    selectedProduct = prod
                    productPickerOpen = false
                    pickerSearch = ""
                    writeOffError = null
                  },
                  colors = CardDefaults.cardColors(
                    containerColor = if (selectedProduct?.id == prod.id) {
                      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    } else {
                      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    },
                  ),
                ) {
                  Text(
                    text = "${prod.name} • ${prod.code} (${Formatters.formatQuantity(prod.stock)})",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                  )
                }
              }
            }
          }

          OutlinedTextField(
            value = qtyInput,
            onValueChange = { qtyInput = it; writeOffError = null },
            label = { Text("Cantidad a dar de baja") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("shift_writeoff_dialog_qty"),
          )

          Text("Motivo:", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            WRITE_OFF_REASONS.forEach { opt ->
              FilterChip(
                selected = reason == opt.code,
                onClick = { reason = opt.code },
                label = { Text(opt.label) },
              )
            }
          }

          OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Observación / quién consume (opcional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )

          if (writeOffError != null) {
            Text(writeOffError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            val p = selectedProduct
            val qty = Formatters.parseQuantity(qtyInput)
            when {
              p == null -> writeOffError = "Selecciona un producto."
              qty == null || qty <= 0.0 -> writeOffError = "Ingresa una cantidad mayor a cero."
              qty > p.stock + 0.0001 -> writeOffError = "La baja no puede superar el stock actual (${Formatters.formatQuantity(p.stock)})."
              else -> {
                onRecordWriteOff(shift.id, p.id, qty, reason, note) {
                  physicalCounts.remove(p.id)
                  showAdjustDialog = false
                }
              }
            }
          },
          enabled = !isBusy,
          modifier = Modifier.testTag("shift_writeoff_dialog_save"),
        ) { Text("Guardar baja") }
      },
      dismissButton = { TextButton(onClick = { showAdjustDialog = false }) { Text("Cancelar") } },
    )
  }
}
