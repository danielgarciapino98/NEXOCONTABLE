package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.core.Formatters
import com.example.core.TicketPrinter
import com.example.data.local.CashMovementType
import com.example.data.local.ExpenseCategory
import com.example.data.local.PaymentMethod
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseEntity
import com.example.data.local.PurchaseWithItems
import com.example.data.local.WorkShiftEntity
import com.example.data.repository.NexoRepository
import com.example.ui.NexoAppState
import com.example.ui.PurchaseCartEntry
import com.example.ui.components.AdminAuthDialog
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.ClearTextButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalNexoColors
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToLong
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun FinanceScreen(
  state: NexoAppState,
  purchaseCart: List<PurchaseCartEntry>,
  activeShift: WorkShiftEntity? = null,
  isBusy: Boolean,
  lastCompletedPurchase: PurchaseWithItems? = null,
  printerPaperWidthMm: Int = 58,
  scannedProductCode: String? = null,
  onClearScannedProductCode: () -> Unit = {},
  onPurchaseDialogVisibilityChanged: (Boolean) -> Unit = {},
  onAddToPurchaseCart: (ProductEntity, Double, Long) -> Unit,
  onRemoveFromPurchaseCart: (Long) -> Unit,
  onConfirmPurchase: (supplier: String, dateMs: Long, method: PaymentMethod, notes: String, onDone: () -> Unit) -> Unit,
  onMarkPurchasePaid: (purchaseId: Long, method: PaymentMethod, onDone: () -> Unit) -> Unit,
  onDismissPurchaseReceipt: () -> Unit = {},
  onOpenPurchaseReceipt: (PurchaseWithItems) -> Unit = {},
  onSharePurchasePdf: (PurchaseWithItems) -> Unit = {},
  onSavePurchasePdfToUri: (Context, Uri, PurchaseWithItems) -> Unit = { _, _, _ -> },
  onPrintPurchasePdf: (Context, PurchaseWithItems) -> Unit = { _, _ -> },
  onPrintPurchaseTicket: (PurchaseWithItems) -> Unit = {},
  onCreateProduct: (
    code: String,
    name: String,
    description: String,
    category: String,
    costPriceCents: Long,
    salePriceCents: Long,
    initialStock: Double,
    minStock: Double,
    imagePath: String?,
    onCreated: (ProductEntity) -> Unit,
  ) -> Unit,
  onCreateTempCameraUri: () -> Pair<Uri, File>? = { null },
  onSaveProductImageUri: (Uri, (String) -> Unit) -> Unit = { _, _ -> },
  onSaveProductImageFile: (File, (String) -> Unit) -> Unit = { _, _ -> },
  onDecodeCropBitmapFromUri: (suspend (Uri) -> Result<Bitmap>)? = null,
  onDecodeCropBitmapFromFile: (suspend (File) -> Result<Bitmap>)? = null,
  onSaveCroppedBitmap: ((Bitmap, (String) -> Unit) -> Unit)? = null,
  onAddCategory: (String, () -> Unit) -> Unit = { _, cb -> cb() },
  onUpdateProductSalePrice: (productId: Long, newSalePriceCents: Long, onUpdated: (ProductEntity) -> Unit) -> Unit = { _, _, _ -> },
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
  onMessage: (String) -> Unit = {},
) {
  if (state.isSeller) {
    SellerShiftExpensesScreen(
      state = state,
      activeShift = activeShift,
      isBusy = isBusy,
      onRecordExpense = onRecordExpense,
    )
    return
  }
  UnifiedFinanceScreen(
    state = state,
    purchaseCart = purchaseCart,
    activeShift = activeShift,
    isBusy = isBusy,
    lastCompletedPurchase = lastCompletedPurchase,
    printerPaperWidthMm = printerPaperWidthMm,
    scannedProductCode = scannedProductCode,
    onClearScannedProductCode = onClearScannedProductCode,
    onPurchaseDialogVisibilityChanged = onPurchaseDialogVisibilityChanged,
    onAddToPurchaseCart = onAddToPurchaseCart,
    onRemoveFromPurchaseCart = onRemoveFromPurchaseCart,
    onConfirmPurchase = onConfirmPurchase,
    onDismissPurchaseReceipt = onDismissPurchaseReceipt,
    onOpenPurchaseReceipt = onOpenPurchaseReceipt,
    onSharePurchasePdf = onSharePurchasePdf,
    onSavePurchasePdfToUri = onSavePurchasePdfToUri,
    onPrintPurchasePdf = onPrintPurchasePdf,
    onPrintPurchaseTicket = onPrintPurchaseTicket,
    onCreateProduct = onCreateProduct,
    onCreateTempCameraUri = onCreateTempCameraUri,
    onSaveProductImageUri = onSaveProductImageUri,
    onSaveProductImageFile = onSaveProductImageFile,
    onDecodeCropBitmapFromUri = onDecodeCropBitmapFromUri,
    onDecodeCropBitmapFromFile = onDecodeCropBitmapFromFile,
    onSaveCroppedBitmap = onSaveCroppedBitmap,
    onAddCategory = onAddCategory,
    onUpdateProductSalePrice = onUpdateProductSalePrice,
    onRecordExpense = onRecordExpense,
    onOpenAudits = onOpenAudits,
    onMessage = onMessage,
  )
}

@Composable
private fun SellerShiftExpensesScreen(
  state: NexoAppState,
  activeShift: WorkShiftEntity?,
  isBusy: Boolean,
  onRecordExpense: (
    category: ExpenseCategory,
    concept: String,
    amountCents: Long,
    dateMs: Long,
    method: PaymentMethod,
    notes: String,
    onDone: () -> Unit,
  ) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val sym = state.config?.currencySymbol ?: "CUP "
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val canWrite = state.licenseStatus.canWrite
  var showNewExpense by remember { mutableStateOf(false) }
  var showExpenseHistory by remember { mutableStateOf(false) }

  val shiftExpenses = remember(state.expenses, activeShift?.id) {
    activeShift?.let { sh -> state.expenses.filter { it.shiftId == sh.id } }.orEmpty()
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("seller_expenses_list"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Gastos del turno", style = MaterialTheme.typography.titleMedium)
          Text(
            text = if (activeShift != null) {
              "Turno #${activeShift.id} • ${shiftExpenses.size} gastos registrados en este turno."
            } else {
              "Abre un turno en Inicio para poder registrar gastos."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (canWrite) {
              Button(
                onClick = { showNewExpense = true },
                enabled = !isBusy && activeShift != null,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("seller_new_expense_button"),
              ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Registrar gasto", maxLines = 1, softWrap = false)
              }
            }
            OutlinedButton(
              onClick = { showExpenseHistory = true },
              enabled = !isBusy,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("seller_expense_history_button"),
            ) {
              Icon(Icons.Outlined.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Ver todos (${shiftExpenses.size})", maxLines = 1, softWrap = false)
            }
          }
        }
      }
    }

    if (shiftExpenses.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.ReceiptLong,
          title = "Sin gastos en este turno",
          description = "Los gastos registrados durante el turno actual aparecerán aquí.",
        )
      }
    } else {
      items(shiftExpenses.distinctBy { it.id }, key = { it.id }) { exp ->
        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(exp.concept, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                text = "${exp.category} • ${exp.paymentMethod} • ${Formatters.formatDate(exp.expenseDate, df)}",
                style = MaterialTheme.typography.labelSmall,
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

  if (showNewExpense) {
    NewExpenseDialog(
      currencySymbol = sym,
      dateFormat = df,
      isBusy = isBusy,
      onDismiss = { showNewExpense = false },
      onConfirm = { category, concept, amount, dateMs, method, notes ->
        onRecordExpense(category, concept, amount, dateMs, method, notes) { showNewExpense = false }
      },
    )
  }

  if (showExpenseHistory) {
    ExpenseHistoryDialog(
      expenses = shiftExpenses,
      currencySymbol = sym,
      dateFormat = df,
      onDismiss = { showExpenseHistory = false },
    )
  }
}

@Composable
private fun UnifiedFinanceScreen(
  state: NexoAppState,
  purchaseCart: List<PurchaseCartEntry>,
  activeShift: WorkShiftEntity?,
  isBusy: Boolean,
  lastCompletedPurchase: PurchaseWithItems?,
  printerPaperWidthMm: Int,
  scannedProductCode: String?,
  onClearScannedProductCode: () -> Unit,
  onPurchaseDialogVisibilityChanged: (Boolean) -> Unit,
  onAddToPurchaseCart: (ProductEntity, Double, Long) -> Unit,
  onRemoveFromPurchaseCart: (Long) -> Unit,
  onConfirmPurchase: (String, Long, PaymentMethod, String, () -> Unit) -> Unit,
  onDismissPurchaseReceipt: () -> Unit,
  onOpenPurchaseReceipt: (PurchaseWithItems) -> Unit,
  onSharePurchasePdf: (PurchaseWithItems) -> Unit,
  onSavePurchasePdfToUri: (Context, Uri, PurchaseWithItems) -> Unit,
  onPrintPurchasePdf: (Context, PurchaseWithItems) -> Unit,
  onPrintPurchaseTicket: (PurchaseWithItems) -> Unit,
  onCreateProduct: (
    code: String, name: String, description: String, category: String,
    costPriceCents: Long, salePriceCents: Long, initialStock: Double, minStock: Double,
    imagePath: String?, onCreated: (ProductEntity) -> Unit,
  ) -> Unit,
  onCreateTempCameraUri: () -> Pair<Uri, File>?,
  onSaveProductImageUri: (Uri, (String) -> Unit) -> Unit,
  onSaveProductImageFile: (File, (String) -> Unit) -> Unit,
  onDecodeCropBitmapFromUri: (suspend (Uri) -> Result<Bitmap>)?,
  onDecodeCropBitmapFromFile: (suspend (File) -> Result<Bitmap>)?,
  onSaveCroppedBitmap: ((Bitmap, (String) -> Unit) -> Unit)?,
  onAddCategory: (String, () -> Unit) -> Unit,
  onUpdateProductSalePrice: (Long, Long, (ProductEntity) -> Unit) -> Unit,
  onRecordExpense: (
    category: ExpenseCategory, concept: String, amountCents: Long,
    dateMs: Long, method: PaymentMethod, notes: String, onDone: () -> Unit,
  ) -> Unit,
  onOpenAudits: (Int) -> Unit,
  onMessage: (String) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val sym = state.config?.currencySymbol ?: "CUP "
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val canWrite = state.licenseStatus.canWrite
  var showNewPurchase by remember { mutableStateOf(false) }
  var showPurchaseHistory by remember { mutableStateOf(false) }
  var showNewExpense by remember { mutableStateOf(false) }
  var showExpenseHistory by remember { mutableStateOf(false) }

  val availableCategories = remember(state.savedCategories, state.products) {
    (state.savedCategories + state.products.map { it.category })
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinctBy { it.lowercase() }
      .sortedBy { it.lowercase() }
      .ifEmpty { listOf("General") }
  }

  LaunchedEffect(showNewPurchase) {
    onPurchaseDialogVisibilityChanged(showNewPurchase)
  }
  DisposableEffect(Unit) {
    onDispose { onPurchaseDialogVisibilityChanged(false) }
  }

  val (shiftCashAvailableCents, shiftTransferAvailableCents) = remember(activeShift, state.cashMovements) {
    if (activeShift == null) {
      0L to 0L
    } else {
      var cashAvail = activeShift.openingCashCents
      var transferAvail = 0L
      for (m in state.cashMovements) {
        if (m.shiftId == activeShift.id) {
          val signed = if (m.isIncome) m.amountCents else -m.amountCents
          when (m.paymentChannel) {
            PaymentMethod.CASH.label -> cashAvail += signed
            PaymentMethod.TRANSFER.label, PaymentMethod.TRANSFERMOVIL.label -> transferAvail += signed
          }
        }
      }
      cashAvail.coerceAtLeast(0L) to transferAvail.coerceAtLeast(0L)
    }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("finance_unified_list"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = nexo.navy)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Resumen de caja", style = MaterialTheme.typography.titleMedium, color = Color.White)
          Text("Efectivo: ${Formatters.formatMoney(state.cashSummary.physicalCashBalanceCents, sym)}", style = MaterialTheme.typography.bodySmall, color = Color.White)
          Text("Bancos/Transfermóvil: ${Formatters.formatMoney(state.cashSummary.bankTransferBalanceCents, sym)}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
          Text("Total disponible: ${Formatters.formatMoney(state.cashSummary.availableBalanceCents, sym)}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
        }
      }
    }

    item {
      Card(shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, nexo.cardBorder)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Entrada de mercancías", style = MaterialTheme.typography.titleMedium)
          Text(
            text = if (state.purchases.isEmpty()) {
              "Sin entradas registradas."
            } else {
              val latest = state.purchases.first()
              "${state.purchases.size} entradas registradas • Última: ${latest.purchase.invoiceNumber} (${Formatters.formatMoney(latest.purchase.totalCents, sym)})"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (canWrite) {
              Button(
                onClick = { showNewPurchase = true },
                enabled = !isBusy,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("finance_new_purchase_button"),
              ) {
                Text("Nueva entrada", maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
              }
            }
            OutlinedButton(
              onClick = { showPurchaseHistory = true },
              enabled = !isBusy,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("finance_purchase_history_button"),
            ) {
              Icon(Icons.Outlined.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Historial (${state.purchases.size})", maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
            }
          }
        }
      }
    }

    item {
      Card(shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, nexo.cardBorder)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Gastos", style = MaterialTheme.typography.titleMedium)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (canWrite) {
              Button(
                onClick = { showNewExpense = true },
                enabled = !isBusy,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) {
                Text("Registrar gasto", maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
              }
            }
            OutlinedButton(
              onClick = { showExpenseHistory = true },
              enabled = !isBusy,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
              modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("finance_expense_history_button"),
            ) {
              Icon(Icons.Outlined.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Ver todos (${state.expenses.size})", maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
            }
          }
          if (state.expenses.isEmpty()) {
            Text(
              "Sin gastos registrados.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            state.expenses.take(3).forEach { e ->
              Text(
                "${Formatters.formatDate(e.expenseDate, df)} • ${e.concept} • ${Formatters.formatMoney(e.amountCents, sym)}",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }

    item {
      Card(shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, nexo.cardBorder)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Cuentas bancarias y QR", style = MaterialTheme.typography.titleMedium)
          OutlinedButton(
            onClick = { onOpenAudits(2) },
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("finance_open_audits_button"),
          ) { Text("Cuentas bancarias y QR", maxLines = 1) }
        }
      }
    }
  }

  if (showPurchaseHistory) {
    PurchaseHistoryDialog(
      purchases = state.purchases,
      currencySymbol = sym,
      dateFormat = df,
      onDismiss = { showPurchaseHistory = false },
      onSelectPurchase = { p ->
        showPurchaseHistory = false
        onOpenPurchaseReceipt(p)
      },
    )
  }

  if (showNewPurchase) {
    NewPurchaseDialog(
      products = state.products,
      cart = purchaseCart,
      currencySymbol = sym,
      dateFormat = df,
      isBusy = isBusy,
      isShiftOpen = activeShift != null,
      shiftCashAvailableCents = shiftCashAvailableCents,
      shiftTransferAvailableCents = shiftTransferAvailableCents,
      scannedProductCode = scannedProductCode,
      onClearScannedProductCode = onClearScannedProductCode,
      onAddLine = onAddToPurchaseCart,
      onRemoveLine = onRemoveFromPurchaseCart,
      onDismiss = { showNewPurchase = false },
      onCreateProduct = onCreateProduct,
      availableCategories = availableCategories,
      onAddCategory = onAddCategory,
      onCreateTempCameraUri = onCreateTempCameraUri,
      onSaveProductImageUri = onSaveProductImageUri,
      onSaveProductImageFile = onSaveProductImageFile,
      onDecodeCropBitmapFromUri = onDecodeCropBitmapFromUri,
      onDecodeCropBitmapFromFile = onDecodeCropBitmapFromFile,
      onSaveCroppedBitmap = onSaveCroppedBitmap,
      onUpdateProductSalePrice = onUpdateProductSalePrice,
      onConfirm = { supplier, dateMs, method, notes ->
        onConfirmPurchase(supplier, dateMs, method, notes) { showNewPurchase = false }
      },
    )
  }

  if (showNewExpense) {
    NewExpenseDialog(
      currencySymbol = sym,
      dateFormat = df,
      isBusy = isBusy,
      onDismiss = { showNewExpense = false },
      onConfirm = { category, concept, amount, dateMs, method, notes ->
        onRecordExpense(category, concept, amount, dateMs, method, notes) { showNewExpense = false }
      },
    )
  }

  if (showExpenseHistory) {
    ExpenseHistoryDialog(
      expenses = state.expenses,
      currencySymbol = sym,
      dateFormat = df,
      onDismiss = { showExpenseHistory = false },
    )
  }

  lastCompletedPurchase?.let { purchaseWithItems ->
    val config = state.config
    if (config != null) {
      PurchaseReceiptDialog(
        purchaseWithItems = purchaseWithItems,
        config = config,
        printerPaperWidthMm = printerPaperWidthMm,
        isBusy = isBusy,
        onDismiss = onDismissPurchaseReceipt,
        onPrintTicket = { onPrintPurchaseTicket(purchaseWithItems) },
        onSharePdf = { onSharePurchasePdf(purchaseWithItems) },
        onSavePdfToUri = { ctx, uri -> onSavePurchasePdfToUri(ctx, uri, purchaseWithItems) },
        onPrintPdf = { ctx -> onPrintPurchasePdf(ctx, purchaseWithItems) },
        onMessage = onMessage,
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
    imagePath: String?,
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
    val payOptions = listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER, PaymentMethod.OWNER)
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
  isShiftOpen: Boolean = true,
  shiftCashAvailableCents: Long = 0L,
  shiftTransferAvailableCents: Long = 0L,
  scannedProductCode: String? = null,
  onClearScannedProductCode: () -> Unit = {},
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
    imagePath: String?,
    onCreated: (ProductEntity) -> Unit,
  ) -> Unit,
  availableCategories: List<String> = listOf("General"),
  onAddCategory: (String, () -> Unit) -> Unit = { _, cb -> cb() },
  onCreateTempCameraUri: () -> Pair<Uri, File>? = { null },
  onSaveProductImageUri: (Uri, (String) -> Unit) -> Unit = { _, _ -> },
  onSaveProductImageFile: (File, (String) -> Unit) -> Unit = { _, _ -> },
  onDecodeCropBitmapFromUri: (suspend (Uri) -> Result<Bitmap>)? = null,
  onDecodeCropBitmapFromFile: (suspend (File) -> Result<Bitmap>)? = null,
  onSaveCroppedBitmap: ((Bitmap, (String) -> Unit) -> Unit)? = null,
  onUpdateProductSalePrice: (Long, Long, (ProductEntity) -> Unit) -> Unit = { _, _, _ -> },
  onConfirm: (supplier: String, dateMs: Long, method: PaymentMethod, notes: String) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val sortedProducts = remember(products) { products.sortedBy { it.name.lowercase() } }
  var supplier by remember { mutableStateOf("") }
  var purchaseDate by remember { mutableLongStateOf(System.currentTimeMillis()) }
  var showDatePicker by remember { mutableStateOf(false) }
  var selectedMethod by remember(isShiftOpen) {
    mutableStateOf(if (isShiftOpen) PaymentMethod.CASH else PaymentMethod.OWNER)
  }
  LaunchedEffect(isShiftOpen) {
    if (!isShiftOpen) {
      selectedMethod = PaymentMethod.OWNER
    }
  }
  var notes by remember { mutableStateOf("") }

  var productSearch by remember { mutableStateOf("") }
  var showCatalogPicker by remember { mutableStateOf(true) }
  var selectedProduct by remember { mutableStateOf(sortedProducts.firstOrNull()) }
  LaunchedEffect(sortedProducts) {
    val cur = selectedProduct
    if (cur == null) {
      selectedProduct = sortedProducts.firstOrNull()
    } else {
      val refreshed = sortedProducts.firstOrNull { it.id == cur.id }
      selectedProduct = refreshed ?: sortedProducts.firstOrNull()
    }
  }
  var qtyInput by remember { mutableStateOf("1") }
  var unitCostInput by remember(selectedProduct?.id) {
    mutableStateOf(selectedProduct?.let { Formatters.centsToInputString(it.costPriceCents) } ?: "")
  }
  var errorText by remember { mutableStateOf<String?>(null) }
  var infoBanner by remember { mutableStateOf<String?>(null) }
  var showCreateProduct by remember { mutableStateOf(false) }
  var showCameraScanner by remember { mutableStateOf(false) }
  var pendingMissingCode by remember { mutableStateOf<String?>(null) }
  var prefillCreateCode by remember { mutableStateOf<String?>(null) }
  var pendingCostChangeAdd by remember { mutableStateOf<Triple<ProductEntity, Double, Long>?>(null) }
  var pendingSalePriceEdit by remember { mutableStateOf<Triple<ProductEntity, Double, Long>?>(null) }

  // Support HID scanner while this dialog is open
  LaunchedEffect(scannedProductCode, sortedProducts) {
    val rawCode = scannedProductCode?.trim()
    if (!rawCode.isNullOrBlank() && !showCreateProduct) {
      val match = sortedProducts.firstOrNull { it.code.equals(rawCode, ignoreCase = true) }
      if (match != null) {
        selectedProduct = match
        qtyInput = "1"
        unitCostInput = Formatters.centsToInputString(match.costPriceCents)
        productSearch = ""
        showCatalogPicker = false
        infoBanner = "Producto detectado: ${match.name}"
        errorText = null
      } else {
        infoBanner = null
        pendingMissingCode = rawCode
      }
      onClearScannedProductCode()
    }
  }

  val filteredProducts = remember(sortedProducts, productSearch) {
    val q = productSearch.trim().lowercase()
    if (q.isEmpty()) sortedProducts else sortedProducts.filter {
      it.name.lowercase().contains(q) || it.code.lowercase().contains(q) || it.category.lowercase().contains(q)
    }
  }

  val totalCents = cart.sumOf { (it.unitCostCents.toDouble() * it.quantity).roundToLong() }
  val totalUnits = cart.sumOf { it.quantity }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.background,
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 10.dp, vertical = 14.dp),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        // Dialog Header
        Surface(color = nexo.navy) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Nueva Entrada de Inventario",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = "${products.size}/${NexoRepository.MAX_ACTIVE_PRODUCTS} productos en catálogo",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCBD5E1),
              )
            }
            IconButton(onClick = onDismiss) {
              Icon(Icons.Outlined.Close, contentDescription = "Cerrar", tint = Color.White)
            }
          }
        }

        // Scrollable LazyColumn Content (handles 500+ items effortlessly)
        LazyColumn(
          modifier = Modifier.weight(1f).testTag("purchase_entry_list"),
          contentPadding = PaddingValues(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = supplier,
                onValueChange = { supplier = it; errorText = null },
                label = { Text("Proveedor") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("purchase_supplier_input"),
              )

              Surface(
                onClick = { showDatePicker = true },
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, nexo.cardBorder),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 48.dp)
                  .testTag("purchase_date_button"),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                      imageVector = Icons.Outlined.DateRange,
                      contentDescription = null,
                      tint = nexo.mediumBlue,
                      modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                      Text(
                        text = "Fecha de entrada",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      Text(
                        text = Formatters.formatDate(purchaseDate, dateFormat),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                      )
                    }
                  }
                  Text(
                    text = "Cambiar",
                    style = MaterialTheme.typography.labelLarge,
                    color = nexo.mediumBlue,
                  )
                }
              }

              FilledTonalButton(
                onClick = {
                  prefillCreateCode = null
                  showCreateProduct = true
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 48.dp)
                  .testTag("purchase_create_product_button"),
              ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Nuevo producto", maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
              }
              if (products.size >= NexoRepository.MAX_ACTIVE_PRODUCTS) {
                Text(
                  text = "Límite de ${NexoRepository.MAX_ACTIVE_PRODUCTS} productos activos alcanzado. Archiva productos en Inventario o contacta soporte para versión Plus.",
                  style = MaterialTheme.typography.labelSmall,
                  color = nexo.warning,
                )
              }

              OutlinedTextField(
                value = productSearch,
                onValueChange = {
                  productSearch = it
                  showCatalogPicker = true
                },
                label = { Text("Buscar producto (nombre o código)") },
                placeholder = { Text("Escribe, escanea o usa pistola...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    ClearTextButton(value = productSearch, onClear = { productSearch = "" })
                    IconButton(
                      onClick = { showCameraScanner = true },
                      modifier = Modifier.testTag("purchase_scan_barcode_button"),
                    ) {
                      Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Escanear código con cámara")
                    }
                  }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("purchase_product_search"),
              )
            }
          }

          if (!infoBanner.isNullOrBlank()) {
            item {
              Surface(
                shape = MaterialTheme.shapes.small,
                color = nexo.profitContainer,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = infoBanner!!,
                  style = MaterialTheme.typography.labelMedium,
                  color = Color(0xFF064E3B),
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
              }
            }
          }

          if (products.isEmpty()) {
            item {
              Text(
                text = "Aún no hay productos creados. Usa 'Nuevo producto' o la pestaña Inventario.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
              )
            }
          } else {
            if (showCatalogPicker || productSearch.isNotBlank()) {
              item {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = if (productSearch.isBlank()) {
                      "Catálogo (${filteredProducts.size} de ${products.size})"
                    } else {
                      "Resultados (${filteredProducts.size})"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (selectedProduct != null) {
                    TextButton(onClick = { showCatalogPicker = false }) {
                      Text("Ocultar lista")
                    }
                  }
                }
              }
              items(filteredProducts, key = { "pick_${it.id}" }) { prod ->
                val isSelected = selectedProduct?.id == prod.id
                Card(
                  shape = MaterialTheme.shapes.small,
                  colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.surface,
                  ),
                  border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) nexo.mediumBlue else nexo.cardBorder,
                  ),
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                      selectedProduct = prod
                      qtyInput = "1"
                      unitCostInput = Formatters.centsToInputString(prod.costPriceCents)
                      productSearch = ""
                      showCatalogPicker = false
                      infoBanner = "Seleccionado: ${prod.name}"
                      errorText = null
                    },
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = prod.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = "${prod.code} • Stock: ${Formatters.formatQuantity(prod.stock)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                      text = Formatters.formatMoney(prod.costPriceCents, currencySymbol),
                      style = MaterialTheme.typography.labelMedium,
                      fontWeight = FontWeight.Bold,
                    )
                  }
                }
              }
            } else {
              selectedProduct?.let { prod ->
                item {
                  Card(
                    shape = MaterialTheme.shapes.small,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                    border = BorderStroke(1.dp, nexo.mediumBlue.copy(alpha = 0.45f)),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(10.dp),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(prod.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                          text = "${prod.code} • Stock actual: ${Formatters.formatQuantity(prod.stock)}",
                          style = MaterialTheme.typography.labelSmall,
                        )
                      }
                      TextButton(onClick = { showCatalogPicker = true }) {
                        Text("Cambiar")
                      }
                    }
                  }
                }
              }
            }

            item {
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
              }
            }

            item {
              Button(
                onClick = {
                  val p = selectedProduct
                  val q = Formatters.parseQuantity(qtyInput)
                  val c = Formatters.parseMoneyToCents(unitCostInput)
                  when {
                    p == null -> errorText = "Selecciona un producto."
                    q == null || q <= 0.0 || c == null || c < 0L -> errorText = "Cantidad o costo inválido."
                    c != p.costPriceCents -> {
                      errorText = null
                      pendingCostChangeAdd = Triple(p, q, c)
                    }
                    else -> {
                      errorText = null
                      onAddLine(p, q, c)
                      qtyInput = "1"
                      infoBanner = "Agregado: ${Formatters.formatQuantity(q)} x ${p.name}"
                    }
                  }
                },
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("purchase_add_line_button"),
              ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Agregar línea")
              }
            }
          }

          item {
            HorizontalDivider()
            Text(
              text = "Líneas en esta entrada: ${cart.size}",
              style = MaterialTheme.typography.titleSmall,
              color = if (cart.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
            )
          }

          items(cart, key = { "line_${it.product.id}" }) { line ->
            val lt = (line.unitCostCents.toDouble() * line.quantity).roundToLong()
            val curStock = line.product.stock.coerceAtLeast(0.0)
            val newWeightedCost = if (curStock + line.quantity > 0.0) {
              ((curStock * line.product.costPriceCents.toDouble() + line.quantity * line.unitCostCents.toDouble()) /
                (curStock + line.quantity)).roundToLong()
            } else {
              line.unitCostCents
            }
            Card(
              shape = MaterialTheme.shapes.small,
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, nexo.cardBorder),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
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
                IconButton(onClick = { onRemoveLine(line.product.id) }, modifier = Modifier.size(36.dp)) {
                  Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar", tint = nexo.loss)
                }
              }
            }
          }

          item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("Forma de pago:", style = MaterialTheme.typography.labelMedium)
              if (!isShiftOpen) {
                Surface(
                  shape = MaterialTheme.shapes.small,
                  color = nexo.warningContainer,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = nexo.warning, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                      text = "Turno cerrado: no se puede descontar efectivo ni transferencia. Las entradas se registran en Capital+.",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                  }
                }
              } else {
                Text(
                  text = "Saldo del turno — Efectivo: ${Formatters.formatMoney(shiftCashAvailableCents, currencySymbol)} • Transferencia: ${Formatters.formatMoney(shiftTransferAvailableCents, currencySymbol)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                listOf(
                  PaymentMethod.CASH to "Efectivo",
                  PaymentMethod.TRANSFER to "Transferencia",
                  PaymentMethod.OWNER to "Capital+",
                ).forEach { (method, label) ->
                  val methodEnabled = isShiftOpen || method == PaymentMethod.OWNER
                  FilterChip(
                    selected = selectedMethod == method,
                    enabled = methodEnabled,
                    onClick = { if (methodEnabled) selectedMethod = method },
                    label = { Text(label, maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("purchase_payment_chip_${method.name.lowercase()}"),
                  )
                }
              }

              if (isShiftOpen && totalCents > 0L && (selectedMethod == PaymentMethod.CASH || selectedMethod == PaymentMethod.TRANSFER)) {
                val availableChannel = if (selectedMethod == PaymentMethod.CASH) {
                  shiftCashAvailableCents
                } else {
                  shiftTransferAvailableCents
                }
                if (totalCents > availableChannel) {
                  val channelPart = availableChannel.coerceAtLeast(0L)
                  val ownerPart = (totalCents - channelPart).coerceAtLeast(0L)
                  Surface(
                    shape = MaterialTheme.shapes.small,
                    color = nexo.warningContainer,
                    modifier = Modifier.fillMaxWidth().testTag("purchase_split_banner"),
                  ) {
                    Text(
                      text = if (channelPart > 0L) {
                        "Saldo insuficiente en ${selectedMethod.label} del turno. Se descontarán ${Formatters.formatMoney(channelPart, currencySymbol)} de ${selectedMethod.label} y el resto (${Formatters.formatMoney(ownerPart, currencySymbol)}) pasará a Capital+."
                      } else {
                        "Sin saldo de ${selectedMethod.label} en el turno actual. El total (${Formatters.formatMoney(totalCents, currencySymbol)}) se registrará en Capital+ sin dejar saldo negativo."
                      },
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurface,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                  }
                }
              }
            }
          }

          item {
            OutlinedTextField(
              value = notes,
              onValueChange = { notes = it },
              label = { Text("Observaciones (opcional)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }

        // Sticky Bottom Summary + Confirm Footer (always reachable even with 500 items!)
        Surface(
          tonalElevation = 6.dp,
          shadowElevation = 6.dp,
          color = MaterialTheme.colorScheme.surface,
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (errorText != null) {
              Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "${cart.size} prod. • ${Formatters.formatQuantity(totalUnits)} u.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = "Total: ${Formatters.formatMoney(totalCents, currencySymbol)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = onDismiss,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
              ) { Text("Cancelar", maxLines = 1, softWrap = false) }
              Button(
                onClick = {
                  when {
                    supplier.isBlank() -> errorText = "Indica el proveedor."
                    cart.isEmpty() -> errorText = "Agrega al menos una línea con el botón 'Agregar línea'."
                    else -> onConfirm(supplier, purchaseDate, selectedMethod, notes)
                  }
                },
                enabled = !isBusy,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1.4f).heightIn(min = 48.dp).testTag("purchase_confirm_button"),
              ) {
                Text("Confirmar entrada", maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
              }
            }
          }
        }
      }
    }
  }

  if (showCameraScanner) {
    BarcodeScannerDialog(
      title = "Escanear producto para entrada",
      onDismiss = { showCameraScanner = false },
      onCodeScanned = { scannedCode ->
        showCameraScanner = false
        val clean = scannedCode.trim()
        val match = sortedProducts.firstOrNull { it.code.equals(clean, ignoreCase = true) }
        if (match != null) {
          selectedProduct = match
          qtyInput = "1"
          unitCostInput = Formatters.centsToInputString(match.costPriceCents)
          productSearch = ""
          showCatalogPicker = false
          infoBanner = "Producto escaneado: ${match.name}"
          errorText = null
        } else if (clean.isNotEmpty()) {
          infoBanner = null
          pendingMissingCode = clean
        }
      },
    )
  }

  pendingCostChangeAdd?.let { (prod, qty, newCostCents) ->
    AlertDialog(
      onDismissRequest = { pendingCostChangeAdd = null },
      title = { Text("El costo unitario cambió") },
      text = {
        Text(
          "El costo de ${prod.name} cambió de ${Formatters.formatMoney(prod.costPriceCents, currencySymbol)} " +
            "a ${Formatters.formatMoney(newCostCents, currencySymbol)}.\n\n" +
            "¿Deseas actualizar también el precio de venta (actual: ${Formatters.formatMoney(prod.salePriceCents, currencySymbol)}) " +
            "con sugerencia de +30% sobre el nuevo costo?",
        )
      },
      confirmButton = {
        Button(
          onClick = {
            pendingCostChangeAdd = null
            pendingSalePriceEdit = Triple(prod, qty, newCostCents)
          },
          modifier = Modifier.testTag("purchase_update_sale_price_yes"),
        ) { Text("Actualizar precio") }
      },
      dismissButton = {
        TextButton(
          onClick = {
            pendingCostChangeAdd = null
            onAddLine(prod, qty, newCostCents)
            qtyInput = "1"
            infoBanner = "Agregado: ${Formatters.formatQuantity(qty)} x ${prod.name}"
          },
          modifier = Modifier.testTag("purchase_update_sale_price_keep"),
        ) { Text("Mantener precio") }
      },
    )
  }

  pendingSalePriceEdit?.let { (prod, qty, newCostCents) ->
    NewSalePriceWithMarginDialog(
      productName = prod.name,
      newCostCents = newCostCents,
      currentSalePriceCents = prod.salePriceCents,
      currencySymbol = currencySymbol,
      isBusy = isBusy,
      confirmLabel = "Guardar y agregar",
      onDismiss = { pendingSalePriceEdit = null },
      onConfirmNewPrice = { newPrice ->
        onUpdateProductSalePrice(prod.id, newPrice) { updatedProduct ->
          pendingSalePriceEdit = null
          selectedProduct = updatedProduct
          onAddLine(updatedProduct, qty, newCostCents)
          qtyInput = "1"
          infoBanner = "Precio actualizado y agregado: ${Formatters.formatQuantity(qty)} x ${updatedProduct.name}"
        }
      },
    )
  }

  pendingMissingCode?.let { missing ->
    AlertDialog(
      onDismissRequest = { pendingMissingCode = null },
      title = { Text("Código no encontrado") },
      text = {
        Text("El código \"$missing\" no existe en tu inventario. ¿Deseas agregarlo como producto nuevo?")
      },
      confirmButton = {
        Button(
          onClick = {
            prefillCreateCode = missing
            pendingMissingCode = null
            showCreateProduct = true
          },
          modifier = Modifier.testTag("purchase_missing_code_confirm"),
        ) {
          Text("Sí, agregar producto")
        }
      },
      dismissButton = {
        TextButton(
          onClick = { pendingMissingCode = null },
          modifier = Modifier.testTag("purchase_missing_code_cancel"),
        ) {
          Text("Cancelar")
        }
      },
    )
  }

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
    val initialCode = prefillCreateCode ?: scannedProductCode.orEmpty()
    ProductFormDialog(
      existing = null,
      prefillCode = initialCode,
      existingProducts = sortedProducts,
      currencySymbol = currencySymbol,
      isBusy = isBusy,
      availableCategories = availableCategories,
      onCreateCategory = onAddCategory,
      onCreateTempCameraUri = onCreateTempCameraUri,
      onSaveProductImageUri = onSaveProductImageUri,
      onSaveProductImageFile = onSaveProductImageFile,
      onDecodeCropBitmapFromUri = onDecodeCropBitmapFromUri,
      onDecodeCropBitmapFromFile = onDecodeCropBitmapFromFile,
      onSaveCroppedBitmap = onSaveCroppedBitmap,
      titleOverride = "Nuevo producto para entrada",
      confirmButtonLabel = "Crear y agregar",
      activeProductsCount = products.size,
      onDismiss = {
        prefillCreateCode = null
        onClearScannedProductCode()
        showCreateProduct = false
      },
      onSave = { code, name, description, category, cost, price, stock, minStock, imagePath, _ ->
        onCreateProduct(code, name, description, category, cost, price, stock, minStock, imagePath) { product ->
          selectedProduct = product
          qtyInput = "1"
          unitCostInput = Formatters.centsToInputString(product.costPriceCents)
          productSearch = ""
          showCatalogPicker = false
          prefillCreateCode = null
          onClearScannedProductCode()
          infoBanner = "Producto creado: ${product.name}"
          showCreateProduct = false
        }
      },
    )
  }
}

@Composable
private fun PurchaseHistoryDialog(
  purchases: List<PurchaseWithItems>,
  currencySymbol: String,
  dateFormat: String,
  onDismiss: () -> Unit,
  onSelectPurchase: (PurchaseWithItems) -> Unit,
) {
  val nexo = LocalNexoColors.current
  var search by remember { mutableStateOf("") }
  val uniquePurchases = remember(purchases, search) {
    val distinct = purchases.distinctBy { it.purchase.id }
    val q = search.trim().lowercase()
    if (q.isEmpty()) distinct
    else distinct.filter { p ->
      p.purchase.invoiceNumber.lowercase().contains(q) ||
        p.purchase.supplierName.lowercase().contains(q) ||
        p.purchase.notes.lowercase().contains(q) ||
        p.items.any {
          it.productNameSnapshot.lowercase().contains(q) ||
            it.productCodeSnapshot.lowercase().contains(q)
        }
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.background,
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 12.dp, vertical = 18.dp),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = nexo.navy) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Historial de Entradas",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = "${purchases.size} entradas registradas • Toca una para ticket o PDF",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCBD5E1),
              )
            }
            IconButton(onClick = onDismiss) {
              Icon(Icons.Outlined.Close, contentDescription = "Cerrar", tint = Color.White)
            }
          }
        }

        Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Buscar por folio, proveedor o producto") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = { ClearTextButton(value = search, onClear = { search = "" }) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("purchase_history_search"),
          )

          if (uniquePurchases.isEmpty()) {
            EmptyStateCard(
              icon = Icons.Outlined.ReceiptLong,
              title = "Sin entradas encontradas",
              description = if (purchases.isEmpty()) {
                "Cuando confirmes una entrada de mercancía aparecerá aquí para reimprimir ticket o PDF."
              } else {
                "No hay entradas que coincidan con \"$search\"."
              },
            )
          } else {
            LazyColumn(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(uniquePurchases, key = { "hist_p_${it.purchase.id}" }) { p ->
                val totalUnits = p.items.sumOf { it.quantity }
                Card(
                  onClick = { onSelectPurchase(p) },
                  shape = MaterialTheme.shapes.small,
                  colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                  border = BorderStroke(1.dp, nexo.cardBorder),
                  modifier = Modifier.fillMaxWidth().testTag("purchase_history_item_${p.purchase.id}"),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                      Text(
                        text = "${p.purchase.invoiceNumber} • ${p.purchase.supplierName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = "${p.items.size} prod. (${Formatters.formatQuantity(totalUnits)} u.) • ${p.purchase.paymentMethod} • ${Formatters.formatDate(p.purchase.purchaseDate, dateFormat)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                      text = Formatters.formatMoney(p.purchase.totalCents, currencySymbol),
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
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
}

@Composable
private fun ExpenseHistoryDialog(
  expenses: List<com.example.data.local.ExpenseEntity>,
  currencySymbol: String,
  dateFormat: String,
  onDismiss: () -> Unit,
) {
  val nexo = LocalNexoColors.current
  var search by remember { mutableStateOf("") }
  var selectedCategory by remember { mutableStateOf("Todas") }

  val filteredExpenses = remember(expenses, search, selectedCategory) {
    val q = search.trim().lowercase()
    expenses.distinctBy { it.id }.filter { exp ->
      val matchCategory = selectedCategory == "Todas" || exp.category == selectedCategory
      val matchQuery = q.isEmpty() ||
        exp.concept.lowercase().contains(q) ||
        exp.category.lowercase().contains(q) ||
        exp.paymentMethod.lowercase().contains(q) ||
        exp.notes.lowercase().contains(q)
      matchCategory && matchQuery
    }
  }
  val filteredTotalCents = remember(filteredExpenses) { filteredExpenses.sumOf { it.amountCents } }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.background,
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 12.dp, vertical = 18.dp),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = nexo.navy) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Historial de Gastos",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = "${filteredExpenses.size} registros • Total: ${Formatters.formatMoney(filteredTotalCents, currencySymbol)}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCBD5E1),
              )
            }
            IconButton(onClick = onDismiss) {
              Icon(Icons.Outlined.Close, contentDescription = "Cerrar", tint = Color.White)
            }
          }
        }

        Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Buscar por concepto, categoría o método") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = { ClearTextButton(value = search, onClear = { search = "" }) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("expense_history_search"),
          )

          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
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

          if (filteredExpenses.isEmpty()) {
            EmptyStateCard(
              icon = Icons.Outlined.ReceiptLong,
              title = "Sin gastos encontrados",
              description = if (expenses.isEmpty()) {
                "Cuando registres un gasto aparecerá aquí su historial completo."
              } else {
                "No hay gastos que coincidan con el filtro actual."
              },
            )
          } else {
            LazyColumn(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(filteredExpenses, key = { "hist_e_${it.id}" }) { exp ->
                Card(
                  shape = MaterialTheme.shapes.small,
                  colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                  border = BorderStroke(1.dp, nexo.cardBorder),
                  modifier = Modifier.fillMaxWidth().testTag("expense_history_item_${exp.id}"),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                      Text(
                        text = exp.concept,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = "${exp.category} • ${exp.paymentMethod} • ${Formatters.formatDate(exp.expenseDate, dateFormat)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      if (exp.notes.isNotBlank()) {
                        Text(
                          text = exp.notes,
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 2,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                      text = "-${Formatters.formatMoney(exp.amountCents, currencySymbol)}",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                      color = nexo.loss,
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
}

@Composable
private fun PurchaseReceiptDialog(
  purchaseWithItems: PurchaseWithItems,
  config: com.example.data.local.BusinessConfigEntity,
  printerPaperWidthMm: Int,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onPrintTicket: () -> Unit,
  onSharePdf: () -> Unit,
  onSavePdfToUri: (Context, Uri) -> Unit,
  onPrintPdf: (Context) -> Unit,
  onMessage: (String) -> Unit,
) {
  val context = LocalContext.current
  val p = purchaseWithItems.purchase
  val sym = config.currencySymbol
  val totalUnits = purchaseWithItems.items.sumOf { it.quantity }
  val btPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) onPrintTicket() else onMessage("Permiso de Bluetooth no concedido. No se puede imprimir.")
  }
  val savePdfLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.CreateDocument("application/pdf"),
  ) { uri ->
    if (uri != null) onSavePdfToUri(context, uri)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Comprobante de Entrada ${p.invoiceNumber}") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Productos distintos: ${purchaseWithItems.items.size} • Unidades: ${Formatters.formatQuantity(totalUnits)}",
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "Costo total: ${Formatters.formatMoney(p.totalCents, sym)}",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
        HorizontalDivider()
        Text(
          text = TicketPrinter.purchasePreview(purchaseWithItems, config, printerPaperWidthMm),
          style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
        )
        HorizontalDivider()
        OutlinedButton(
          onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
              ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
            ) {
              btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
              onPrintTicket()
            }
          },
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth().testTag("purchase_receipt_print_ticket"),
        ) {
          Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Imprimir ticket ($printerPaperWidthMm mm)")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = { savePdfLauncher.launch("entrada_${p.invoiceNumber}.pdf") },
            enabled = !isBusy,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Guardar PDF", maxLines = 1, softWrap = false, fontSize = 13.sp)
          }
          OutlinedButton(
            onClick = onSharePdf,
            enabled = !isBusy,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Compartir", maxLines = 1, softWrap = false, fontSize = 13.sp)
          }
        }
        OutlinedButton(
          onClick = { onPrintPdf(context) },
          enabled = !isBusy,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
          Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Imprimir PDF", maxLines = 1, softWrap = false)
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss) { Text("Cerrar") }
    },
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
  var showOpeningEdit by remember { mutableStateOf(false) }
  var openingCandidateCents by remember { mutableStateOf<Long?>(null) }
  var adminError by remember { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("finance_cash_list"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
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