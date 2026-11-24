package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.DashboardPeriod
import com.example.core.Formatters
import com.example.core.LicenseStatus
import com.example.core.TicketPrinter
import com.example.data.local.CashMovementType
import com.example.data.local.PaymentMethod
import com.example.data.local.WorkShiftEntity
import org.json.JSONArray
import org.json.JSONObject
import com.example.ui.AuthGateState
import com.example.ui.NexoAppState
import com.example.ui.components.BarChartDatum
import com.example.ui.components.DonutSegment
import com.example.ui.components.ClearTextButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiCard
import com.example.ui.components.LicenseStatusBanner
import com.example.ui.components.NativeBarChart
import com.example.ui.components.NativeDonutBreakdownCard
import com.example.ui.components.NexoLogoImage
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalNexoColors

private data class RecentOperationItem(
  val title: String,
  val subtitle: String,
  val amountFormatted: String,
  val color: Color,
  val timestamp: Long,
)

@Composable
fun DashboardScreen(
  state: NexoAppState,
  period: DashboardPeriod,
  activeShift: WorkShiftEntity?,
  workShifts: List<WorkShiftEntity>,
  onOpenShift: (openingCashCents: Long, notes: String, onDone: () -> Unit) -> Unit,
  onCloseShift: (shiftId: Long, countedCashCents: Long, breakdownJson: String, notes: String, onDone: () -> Unit) -> Unit,
  onPrintShiftTicket: (Long) -> Unit,
  onShareShiftPdf: (Long) -> Unit,
  onSelectPeriod: (DashboardPeriod) -> Unit,
  onNavigateToLowStock: () -> Unit,
  onNavigateToReports: () -> Unit,
  onNavigateToLicense: () -> Unit,
  onLogout: () -> Unit,
) {
  val nexo = LocalNexoColors.current
  val config = state.config ?: return
  val sym = config.currencySymbol
  val df = config.dateFormatPattern
  val activeUser = (state.authState as? AuthGateState.Authenticated)?.username ?: config.ownerName
  var showOpenShift by remember { mutableStateOf(false) }
  var showCloseShift by remember { mutableStateOf(false) }
  var showPrintAfterClose by remember { mutableStateOf(false) }
  var closedShiftId by remember { mutableStateOf<Long?>(null) }

  val (fromMs, toMs) = remember(period) { Formatters.rangeForPeriod(period) }

  val periodSales = remember(state.sales, fromMs, toMs) {
    state.sales.filter { it.sale.timestamp in fromMs..toMs }
  }
  val periodPurchases = remember(state.purchases, fromMs, toMs) {
    state.purchases.filter { it.purchase.purchaseDate in fromMs..toMs }
  }
  val periodExpenses = remember(state.expenses, fromMs, toMs) {
    state.expenses.filter { it.expenseDate in fromMs..toMs }
  }

  val salesTotal = periodSales.sumOf { it.sale.totalCents }
  val grossProfit = periodSales.sumOf { it.sale.grossProfitCents }
  val purchasesTotal = periodPurchases.sumOf { it.purchase.totalCents }
  val expensesTotal = periodExpenses.sumOf { it.amountCents }
  val estimatedProfit = grossProfit - expensesTotal
  val availableCash = state.cashSummary.availableBalanceCents
  val physicalCash = state.cashSummary.physicalCashBalanceCents
  val digitalAndBank = state.cashSummary.digitalAndBankBalanceCents
  val accountsPayableAll = remember(state.purchases) {
    state.purchases.filter { !it.purchase.isPaid }.sumOf { it.purchase.totalCents }
  }

  val lowStockProducts = remember(state.products) {
    state.products.filter { it.stock <= it.minStock }
  }
  val inventoryCostTotal = remember(state.products) {
    state.products.sumOf { (it.stock.coerceAtLeast(0.0) * it.costPriceCents.toDouble()).toLong() }
  }

  val expensePalette = listOf(
    nexo.loss,
    nexo.warning,
    nexo.mediumBlue,
    nexo.navy,
    Color(0xFF7C3AED),
    Color(0xFF0D9488),
    Color(0xFF64748B),
  )

  val expenseSegments = remember(periodExpenses, sym) {
    periodExpenses.groupBy { it.category }
      .entries
      .map { (cat, list) -> cat to list.sumOf { it.amountCents } }
      .sortedByDescending { it.second }
      .mapIndexed { idx, (cat, total) ->
        DonutSegment(
          label = cat,
          value = total,
          color = expensePalette[idx % expensePalette.size],
          formattedValue = Formatters.formatMoney(total, sym),
        )
      }
  }

  val recentOps = remember(state.sales, state.purchases, state.expenses, sym, df) {
    val ops = mutableListOf<RecentOperationItem>()
    state.sales.take(6).forEach { s ->
      ops.add(
        RecentOperationItem(
          title = "Venta ${s.sale.receiptNumber}",
          subtitle = "${s.items.size} prod. • ${s.sale.paymentMethod} • ${Formatters.formatDateTime(s.sale.timestamp, df)}",
          amountFormatted = Formatters.formatMoney(s.sale.totalCents, sym, includeSign = true),
          color = nexo.profit,
          timestamp = s.sale.timestamp,
        )
      )
    }
    state.purchases.take(5).forEach { p ->
      ops.add(
        RecentOperationItem(
          title = "Compra ${p.purchase.invoiceNumber}",
          subtitle = "${p.purchase.supplierName} • ${Formatters.formatDate(p.purchase.purchaseDate, df)}",
          amountFormatted = "-${Formatters.formatMoney(p.purchase.totalCents, sym)}",
          color = nexo.mediumBlue,
          timestamp = p.purchase.createdAt,
        )
      )
    }
    state.expenses.take(5).forEach { e ->
      ops.add(
        RecentOperationItem(
          title = "Gasto: ${e.concept}",
          subtitle = "${e.category} • ${Formatters.formatDate(e.expenseDate, df)}",
          amountFormatted = "-${Formatters.formatMoney(e.amountCents, sym)}",
          color = nexo.loss,
          timestamp = e.createdAt,
        )
      )
    }
    ops.sortedByDescending { it.timestamp }.take(10)
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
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
              text = "Efectivo inicial: ${Formatters.formatMoney(activeShift.openingCashCents, sym)}",
              style = MaterialTheme.typography.bodySmall,
            )
            if (state.licenseStatus.canWrite) {
              Button(
                onClick = { showCloseShift = true },
                modifier = Modifier.fillMaxWidth().height(46.dp).testTag("dashboard_close_shift_button"),
              ) { Text("Cerrar turno") }
            }
          } else {
            Text(
              text = "Abre un turno para poder registrar ventas, gastos y entradas.",
              style = MaterialTheme.typography.bodySmall,
            )
            if (state.licenseStatus.canWrite) {
              Button(
                onClick = { showOpenShift = true },
                modifier = Modifier.fillMaxWidth().height(46.dp).testTag("dashboard_open_shift_button"),
              ) { Text("Abrir turno") }
            }
          }
        }
      }
    }

    // Top Brand + Business Header
    item {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = nexo.navy,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          NexoLogoImage(size = 46.dp)
          Spacer(Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = config.businessName,
              style = MaterialTheme.typography.titleLarge,
              color = Color.White,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "Sesión: $activeUser • ${config.currencyCode}",
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFFCBD5E1),
            )
            Spacer(Modifier.height(4.dp))
            when (val lic = state.licenseStatus) {
              is LicenseStatus.Active -> StatusPill(
                text = "Licencia activa (${lic.daysRemaining}d)",
                color = Color(0xFF064E3B),
                containerColor = nexo.profitContainer,
              )
              is LicenseStatus.Trial -> StatusPill(
                text = "Evaluación (${lic.daysRemaining}d)",
                color = Color(0xFF0D253F),
                containerColor = Color(0xFFDBEAFE),
              )
              is LicenseStatus.Expired -> StatusPill(
                text = "Licencia vencida",
                color = nexo.loss,
                containerColor = nexo.lossContainer,
              )
            }
          }
          IconButton(
            onClick = onNavigateToReports,
            modifier = Modifier.testTag("dashboard_reports_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
              contentDescription = "Informes y PDF",
              tint = Color.White,
            )
          }
          IconButton(
            onClick = onLogout,
            modifier = Modifier.testTag("dashboard_logout_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.Logout,
              contentDescription = "Cerrar sesión",
              tint = Color.White,
            )
          }
        }
      }
    }

    item {
      LicenseStatusBanner(
        licenseStatus = state.licenseStatus,
        onNavigateToLicense = onNavigateToLicense,
      )
    }

    // Period Filter Chips
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Resumen:",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onBackground,
        )
        DashboardPeriod.entries.forEach { option ->
          FilterChip(
            selected = period == option,
            onClick = { onSelectPeriod(option) },
            label = { Text(option.label) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = nexo.mediumBlue,
              selectedLabelColor = Color.White,
            ),
            modifier = Modifier.testTag("period_chip_${option.name.lowercase()}"),
          )
        }
      }
    }

    // Main Financial KPIs
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          KpiCard(
            title = "Ventas (${period.label})",
            value = Formatters.formatMoney(salesTotal, sym),
            subtitle = "${periodSales.size} operaciones",
            icon = Icons.Outlined.PointOfSale,
            accentColor = nexo.mediumBlue,
            modifier = Modifier.weight(1f),
          )
          KpiCard(
            title = "Ganancia estimada",
            value = Formatters.formatMoney(estimatedProfit, sym),
            subtitle = "Bruta ${Formatters.formatMoney(grossProfit, sym)} - gastos",
            icon = Icons.AutoMirrored.Outlined.TrendingUp,
            accentColor = if (estimatedProfit >= 0L) nexo.profit else nexo.loss,
            modifier = Modifier.weight(1f),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          KpiCard(
            title = "Compras (${period.label})",
            value = Formatters.formatMoney(purchasesTotal, sym),
            subtitle = "${periodPurchases.size} registros",
            icon = Icons.Outlined.ShoppingBag,
            accentColor = nexo.navy,
            modifier = Modifier.weight(1f),
          )
          KpiCard(
            title = "Gastos (${period.label})",
            value = Formatters.formatMoney(expensesTotal, sym),
            subtitle = "${periodExpenses.size} egresos",
            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
            accentColor = nexo.loss,
            modifier = Modifier.weight(1f),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          KpiCard(
            title = "Dinero disponible",
            value = Formatters.formatMoney(availableCash, sym),
            subtitle = "Físico ${Formatters.formatMoney(physicalCash, sym)} • Bancos ${Formatters.formatMoney(digitalAndBank, sym)}",
            icon = Icons.Outlined.AccountBalanceWallet,
            accentColor = if (availableCash >= 0L) nexo.profit else nexo.loss,
            modifier = Modifier.weight(1f).testTag("dashboard_cash_kpi"),
          )
          KpiCard(
            title = "Productos (${state.products.size})",
            value = Formatters.formatMoney(inventoryCostTotal, sym),
            subtitle = "${lowStockProducts.size} con poco stock",
            icon = Icons.Outlined.Inventory2,
            accentColor = if (lowStockProducts.isNotEmpty()) nexo.warning else nexo.mediumBlue,
            modifier = Modifier.weight(1f).clickable { onNavigateToLowStock() },
          )
        }
        if (digitalAndBank != 0L || accountsPayableAll > 0L) {
          Card(
            shape = MaterialTheme.shapes.small,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, nexo.cardBorder),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Efectivo físico", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                  text = Formatters.formatMoney(physicalCash, sym),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = if (physicalCash >= 0L) nexo.profit else nexo.loss,
                )
              }
              Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Bancos / Transfermóvil", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                  text = Formatters.formatMoney(digitalAndBank, sym),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = nexo.mediumBlue,
                )
              }
              if (accountsPayableAll > 0L) {
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                  Text("Por pagar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Text(
                    text = Formatters.formatMoney(accountsPayableAll, sym),
                    style = MaterialTheme.typography.labelLarge,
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

    // Low Stock Alert Banner
    if (lowStockProducts.isNotEmpty()) {
      item {
        Card(
          onClick = onNavigateToLowStock,
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = nexo.warningContainer),
          border = BorderStroke(1.dp, nexo.warning.copy(alpha = 0.4f)),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = nexo.warning)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "${lowStockProducts.size} productos con poco inventario",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = lowStockProducts.take(3).joinToString(", ") { "${it.name} (${Formatters.formatQuantity(it.stock)})" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }

    // Native Canvas Charts
    item {
      NativeBarChart(
        title = "Balance Operativo (${period.label})",
        data = listOf(
          BarChartDatum("Ventas", salesTotal, nexo.mediumBlue, Formatters.formatMoney(salesTotal, sym)),
          BarChartDatum("Compras", purchasesTotal, nexo.navy, Formatters.formatMoney(purchasesTotal, sym)),
          BarChartDatum("Gastos", expensesTotal, nexo.loss, Formatters.formatMoney(expensesTotal, sym)),
          BarChartDatum(
            "Ganancia",
            estimatedProfit.coerceAtLeast(0L),
            nexo.profit,
            Formatters.formatMoney(estimatedProfit, sym),
          ),
        ),
      )
    }

    item {
      NativeDonutBreakdownCard(
        title = "Gastos por Categoría (${period.label})",
        segments = expenseSegments,
      )
    }

    // Recent Operations
    item {
      Text(
        text = "Últimas Operaciones",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
    }

    if (recentOps.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.AutoMirrored.Outlined.ReceiptLong,
          title = "Sin operaciones aún",
          description = "Agrega productos en Inventario y registra tu primera venta, compra o gasto.",
        )
      }
    } else {
      items(recentOps) { op ->
        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = op.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = op.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(Modifier.width(8.dp))
            Text(
              text = op.amountFormatted,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = op.color,
            )
          }
        }
      }
    }

    item {
      HorizontalDivider(modifier = Modifier.padding(top = 6.dp))
      Text(
        text = "Herramienta de control interno administrativo. No constituye un sistema de contabilidad fiscal oficial.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
      )
    }
  }

  if (showOpenShift) {
    var cashInput by remember { mutableStateOf("0") }
    var notesInput by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { showOpenShift = false },
      title = { Text("Abrir turno") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = cashInput,
            onValueChange = { cashInput = it; error = null },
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
          if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      },
      confirmButton = {
        Button(onClick = {
          val amount = Formatters.parseMoneyToCents(cashInput)
          if (amount == null || amount < 0L) error = "Monto inválido."
          else onOpenShift(amount, notesInput) { showOpenShift = false }
        }) { Text("Abrir turno") }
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
    val denoms = state.cashDenominations.filter { it.currencyCode.equals(config.currencyCode, ignoreCase = true) }.ifEmpty { state.cashDenominations }
    val counts = remember { mutableStateMapOf<Long, Int>() }
    var closeNotes by remember { mutableStateOf("") }
    var useBillCounter by remember { mutableStateOf(false) }
    var manualCashInput by remember { mutableStateOf("0") }
    var transferInput by remember { mutableStateOf("0") }
    var productSearch by remember { mutableStateOf("") }
    val countFocusRequester = remember { FocusRequester() }
    val physicalCounts = remember { mutableStateMapOf<Long, String>() }
    val manualCashCents = Formatters.parseMoneyToCents(manualCashInput) ?: 0L
    val transferDeclared = Formatters.parseMoneyToCents(transferInput) ?: 0L
    val counted = if (useBillCounter) {
      denoms.sumOf { it.valueCents * (counts[it.id] ?: 0).toLong() }
    } else {
      manualCashCents
    }
    val diff = (counted + transferDeclared) - expected
    val stockDiffs = state.products.mapNotNull { p ->
      val typed = physicalCounts[p.id] ?: Formatters.formatQuantity(p.stock)
      val real = Formatters.parseQuantity(typed) ?: return@mapNotNull null
      val delta = real - p.stock
      if (kotlin.math.abs(delta) < 0.0001) null else p to delta
    }
    val missingUnits = stockDiffs.filter { it.second < 0 }.sumOf { -it.second }
    val excessUnits = stockDiffs.filter { it.second > 0 }.sumOf { it.second }
    val stockDiffValueCents = stockDiffs.sumOf { (it.second * it.first.costPriceCents).toLong() }

    AlertDialog(
      onDismissRequest = { showCloseShift = false },
      title = { Text("Cerrar turno #${shift.id}") },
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
          val transferMovements = state.cashMovements
            .filter { it.shiftId == shift.id && it.paymentChannel != PaymentMethod.CASH.label }
            .sumOf { if (it.isIncome) it.amountCents else -it.amountCents }
          Text("Transferencias del turno: ${Formatters.formatMoney(salesTransfer + transferMovements, sym)}", style = MaterialTheme.typography.bodySmall)
          Text("Gastos del turno: ${Formatters.formatMoney(shiftExpenses.sumOf { it.amountCents }, sym)} • Efectivo: ${Formatters.formatMoney(expensesCash, sym)}", style = MaterialTheme.typography.bodySmall)
          Text(
            text = "DIFERENCIA EFECTIVO: ${if (diff == 0L) "Cuadrado" else if (diff > 0L) "Sobrante ${Formatters.formatMoney(diff, sym)}" else "Faltante ${Formatters.formatMoney(diff, sym)}"}",
            color = if (diff < 0L) nexo.loss else nexo.profit,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = if (missingUnits <= 0.0 && excessUnits <= 0.0) "MERCANCÍA: Cuadrada" else
              "MERCANCÍA: faltan ${Formatters.formatQuantity(missingUnits)} • sobran ${Formatters.formatQuantity(excessUnits)} • valor ${Formatters.formatMoney(stockDiffValueCents, sym)}",
            color = if (missingUnits > 0.0) nexo.loss else nexo.profit,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
          )
          HorizontalDivider()

          OutlinedTextField(
            value = manualCashInput,
            onValueChange = { manualCashInput = it },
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
            Text("Usar contador de billetes", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Switch(checked = useBillCounter, onCheckedChange = { useBillCounter = it })
          }
          if (useBillCounter) {
            denoms.forEach { d ->
              val q = counts[d.id] ?: 0
              Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(d.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { counts[d.id] = (q - 1).coerceAtLeast(0) }, modifier = Modifier.height(32.dp)) { Text("-") }
                Text("$q", style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = { counts[d.id] = q + 1 }, modifier = Modifier.height(32.dp)) { Text("+") }
              }
            }
          }

          HorizontalDivider()
          Box(modifier = Modifier.fillMaxWidth().height(200.dp).verticalScroll(rememberScrollState())) {
          Text("Conteo físico de mercancía", style = MaterialTheme.typography.titleSmall)
          OutlinedTextField(
            value = productSearch,
            onValueChange = { productSearch = it },
            label = { Text("Buscar producto (código o nombre)") },
            placeholder = { Text("Puedes usar la pistola o escribir el código") },
            trailingIcon = { ClearTextButton(value = productSearch, onClear = { productSearch = "" }) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().focusRequester(countFocusRequester),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { runCatching { countFocusRequester.requestFocus() } }) {
              Text("Buscar con pistola")
            }
            OutlinedButton(onClick = { productSearch = "" }) {
              Text("Ver todos")
            }
          }
          val qSearch = productSearch.trim().lowercase()
          val productsToCount = state.products.filter { p ->
            qSearch.isEmpty() || p.code.lowercase().contains(qSearch) || p.name.lowercase().contains(qSearch)
          }.take(10)
          productsToCount.forEach { p ->
            val typed = physicalCounts[p.id] ?: Formatters.formatQuantity(p.stock)
            val real = Formatters.parseQuantity(typed) ?: p.stock
            val diffStock = real - p.stock
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Column(modifier = Modifier.weight(1f)) {
                Text("${p.code} ${p.name}", style = MaterialTheme.typography.labelSmall)
                Text(
                  text = "Teórico: ${Formatters.formatQuantity(p.stock)} • Dif: ${Formatters.formatQuantity(diffStock)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (diffStock < 0) nexo.loss else if (diffStock > 0) nexo.mediumBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              OutlinedTextField(
                value = typed,
                onValueChange = { physicalCounts[p.id] = it },
                label = { Text("Físico") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.width(90.dp),
              )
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
            denoms.forEach { d ->
              val q = counts[d.id] ?: 0
              if (q > 0) put(JSONObject().apply {
                put("label", d.label)
                put("valueCents", d.valueCents)
                put("qty", q)
              })
            }
          }.toString()
          onCloseShift(shift.id, counted, breakdown, closeNotes) {
            showCloseShift = false
            counts.clear()
            closedShiftId = shift.id
            showPrintAfterClose = true
          }
        }) { Text("Confirmar cierre") }
      },
      dismissButton = { TextButton(onClick = { showCloseShift = false }) { Text("Cancelar") } },
    )
  }

  if (showPrintAfterClose && closedShiftId != null) {
    val id = closedShiftId!!
    val closedShift = workShifts.firstOrNull { it.id == id }
    AlertDialog(
      onDismissRequest = { showPrintAfterClose = false },
      title = { Text("Turno cerrado #$id") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = if (closedShift != null) {
              TicketPrinter.shiftPreview(closedShift, sym, df)
            } else {
              "Turno cerrado correctamente."
            },
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
          )
          Text("¿Quieres imprimir el ticket o compartir el PDF?")
        }
      },
      confirmButton = {
        TextButton(onClick = {
          onPrintShiftTicket(id)
          showPrintAfterClose = false
        }) { Text("Imprimir ticket") }
      },
      dismissButton = {
        TextButton(onClick = {
          onShareShiftPdf(id)
          showPrintAfterClose = false
        }) { Text("Compartir PDF") }
      },
    )
  }
}
