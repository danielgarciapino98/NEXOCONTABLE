package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.DashboardPeriod
import com.example.core.Formatters
import com.example.data.local.PaymentMethod
import com.example.data.pdf.ReportKpi
import com.example.data.pdf.ReportPayload
import com.example.data.pdf.ReportType
import com.example.ui.NexoAppState
import com.example.ui.components.BarChartDatum
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.NativeBarChart
import com.example.ui.theme.LocalNexoColors

private data class KpiDrillDownRow(
  val title: String,
  val subtitle: String,
  val value: String,
  val isNegative: Boolean = false,
)

private data class KpiDrillDownDetail(
  val title: String,
  val summaryValue: String,
  val subtitle: String,
  val rows: List<KpiDrillDownRow>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
  state: NexoAppState,
  isBusy: Boolean,
  buildPayload: (ReportType, Long, Long) -> ReportPayload?,
  onSharePdf: (ReportPayload) -> Unit,
  onSavePdfToUri: (Context, Uri, ReportPayload) -> Unit,
  onPrintPdf: (Context, ReportPayload) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val context = LocalContext.current
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val sym = state.config?.currencySymbol ?: "$"

  var selectedType by remember { mutableStateOf(ReportType.FINANCIAL_SUMMARY) }
  var fromMs by remember { mutableLongStateOf(Formatters.rangeForPeriod(DashboardPeriod.MONTH).first) }
  var toMs by remember { mutableLongStateOf(Formatters.rangeForPeriod(DashboardPeriod.MONTH).second) }
  var pickingStart by remember { mutableStateOf(false) }
  var pickingEnd by remember { mutableStateOf(false) }
  var activeDrillDown by remember { mutableStateOf<KpiDrillDownDetail?>(null) }
  val tableScrollState = rememberScrollState()

  val payload = remember(
    selectedType,
    fromMs,
    toMs,
    state.config,
    state.products,
    state.sales,
    state.purchases,
    state.expenses,
    state.movements,
    state.cashMovements,
  ) {
    buildPayload(selectedType, fromMs, toMs)
  }

  val savePdfLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/pdf"),
  ) { uri ->
    if (uri != null && payload != null) {
      onSavePdfToUri(context, uri, payload)
    }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("reports_list"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Text(
        text = "Informes y Exportación PDF",
        style = MaterialTheme.typography.headlineSmall,
      )
      Text(
        text = "Selecciona el tipo de informe y el rango de fechas para visualizar o generar PDF profesional.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    // Report Type Selector
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ReportType.entries.forEach { type ->
          FilterChip(
            selected = selectedType == type,
            onClick = { selectedType = type },
            label = { Text(type.title.removePrefix("Informe de ")) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = nexo.mediumBlue,
              selectedLabelColor = Color.White,
            ),
            modifier = Modifier.testTag("report_chip_${type.name.lowercase()}"),
          )
        }
      }
    }

    // Date Range Presets + Custom Pickers
    item {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DashboardPeriod.entries.forEach { period ->
            OutlinedButton(
              onClick = {
                val (s, e) = Formatters.rangeForPeriod(period)
                fromMs = s
                toMs = e
              },
              contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
              modifier = Modifier.weight(1f).heightIn(min = 44.dp),
            ) {
              Text(
                text = period.label,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
              )
            }
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = { pickingStart = true },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Icon(Icons.Outlined.DateRange, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Column {
              Text(
                text = "Desde",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = Formatters.formatDate(fromMs, df),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
              )
            }
          }
          OutlinedButton(
            onClick = { pickingEnd = true },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Icon(Icons.Outlined.DateRange, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Column {
              Text(
                text = "Hasta",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = Formatters.formatDate(toMs, df),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
              )
            }
          }
        }
      }
    }

    if (payload != null) {
      // Export PDF Actions
      item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = { onSharePdf(payload) },
            enabled = !isBusy,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("report_share_pdf_button"),
          ) {
            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Compartir", fontSize = 12.sp, maxLines = 1, softWrap = false)
          }
          OutlinedButton(
            onClick = {
              val fileName = "Nexo_${payload.type.name.lowercase()}_${Formatters.formatDate(System.currentTimeMillis(), "yyyy-MM-dd")}.pdf"
              savePdfLauncher.launch(fileName)
            },
            enabled = !isBusy,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("report_save_pdf_button"),
          ) {
            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Guardar", fontSize = 12.sp, maxLines = 1, softWrap = false)
          }
          OutlinedButton(
            onClick = { onPrintPdf(context, payload) },
            enabled = !isBusy,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("report_print_pdf_button"),
          ) {
            Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Imprimir", fontSize = 12.sp, maxLines = 1, softWrap = false)
          }
        }
      }

      // Summary KPIs (tappable for drill-down)
      item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          val kpiRows = payload.kpis.withIndex().toList().chunked(2)
          kpiRows.forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              pair.forEach { (kpiIdx, kpi) ->
                Card(
                  onClick = {
                    activeDrillDown = buildKpiDrillDown(
                      kpi = kpi,
                      type = selectedType,
                      state = state,
                      fromMs = fromMs,
                      toMs = toMs,
                    )
                  },
                  modifier = Modifier
                    .weight(1f)
                    .testTag("report_kpi_card_$kpiIdx"),
                  shape = MaterialTheme.shapes.small,
                  colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                  border = BorderStroke(1.dp, nexo.cardBorder),
                ) {
                  Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                      text = kpi.label,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                      text = kpi.value,
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.Bold,
                      color = Color(kpi.colorHex),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                      text = "Toca para detalle ›",
                      style = MaterialTheme.typography.labelSmall,
                      color = nexo.mediumBlue,
                    )
                  }
                }
              }
              if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
          }
        }
      }

      // Embedded Chart Preview
      if (payload.chartBars.isNotEmpty() && payload.chartTitle != null) {
        item {
          NativeBarChart(
            title = payload.chartTitle,
            data = payload.chartBars.map { bar ->
              BarChartDatum(
                label = bar.label,
                value = bar.amountCents,
                color = Color(bar.colorHex),
                formattedValue = Formatters.formatMoney(bar.amountCents, sym),
              )
            },
          )
        }
      }

      // Data Table Preview
      item {
        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = nexo.navy),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(tableScrollState).padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            payload.columns.forEach { col ->
              Text(
                text = col,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(110.dp),
              )
            }
          }
        }
      }

      if (payload.rows.isEmpty()) {
        item {
          EmptyStateCard(
            icon = Icons.Outlined.Assessment,
            title = "Sin registros en el período",
            description = "Amplía el rango de fechas para incluir más movimientos en este informe.",
          )
        }
      } else {
        itemsIndexed(payload.rows) { rowIdx, row ->
          Card(
            shape = MaterialTheme.shapes.extraSmall,
            colors = CardDefaults.cardColors(
              containerColor = if (rowIdx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            ),
            border = BorderStroke(1.dp, nexo.cardBorder),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(tableScrollState).padding(horizontal = 12.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              row.forEach { cell ->
                Text(
                  text = cell,
                  style = MaterialTheme.typography.bodySmall,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.width(110.dp),
                )
              }
            }
          }
        }
      }

      item {
        HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
        Text(
          text = "Herramienta de control interno administrativo. No constituye un sistema de contabilidad fiscal oficial.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 6.dp, bottom = 16.dp),
        )
      }
    }
  }

  if (pickingStart) {
    val dpState = rememberDatePickerState(initialSelectedDateMillis = fromMs)
    DatePickerDialog(
      onDismissRequest = { pickingStart = false },
      confirmButton = {
        TextButton(onClick = {
          dpState.selectedDateMillis?.let { fromMs = Formatters.startOfDay(it) }
          pickingStart = false
        }) { Text("Aceptar") }
      },
      dismissButton = { TextButton(onClick = { pickingStart = false }) { Text("Cancelar") } },
    ) { DatePicker(state = dpState) }
  }

  if (pickingEnd) {
    val dpState = rememberDatePickerState(initialSelectedDateMillis = toMs)
    DatePickerDialog(
      onDismissRequest = { pickingEnd = false },
      confirmButton = {
        TextButton(onClick = {
          dpState.selectedDateMillis?.let { toMs = Formatters.endOfDay(it) }
          pickingEnd = false
        }) { Text("Aceptar") }
      },
      dismissButton = { TextButton(onClick = { pickingEnd = false }) { Text("Cancelar") } },
    ) { DatePicker(state = dpState) }
  }

  activeDrillDown?.let { detail ->
    AlertDialog(
      onDismissRequest = { activeDrillDown = null },
      title = {
        Column {
          Text(detail.title, style = MaterialTheme.typography.titleMedium)
          Text(
            text = "${detail.summaryValue} • ${detail.subtitle}",
            style = MaterialTheme.typography.bodySmall,
            color = nexo.mediumBlue,
            fontWeight = FontWeight.SemiBold,
          )
        }
      },
      text = {
        if (detail.rows.isEmpty()) {
          Text(
            text = "No hay movimientos individuales para este indicador en el período.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .height(320.dp)
              .testTag("report_kpi_drilldown_list"),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            itemsIndexed(detail.rows.take(80)) { _, row ->
              Card(
                shape = MaterialTheme.shapes.extraSmall,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                      text = row.title,
                      style = MaterialTheme.typography.labelLarge,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = row.subtitle,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Text(
                    text = row.value,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (row.isNegative) nexo.loss else nexo.profit,
                  )
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = { activeDrillDown = null },
          modifier = Modifier.testTag("report_kpi_drilldown_close"),
        ) {
          Text("Cerrar")
        }
      },
    )
  }
}

private fun buildKpiDrillDown(
  kpi: ReportKpi,
  type: ReportType,
  state: NexoAppState,
  fromMs: Long,
  toMs: Long,
): KpiDrillDownDetail {
  val sym = state.config?.currencySymbol ?: "$"
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val salesInRange = state.sales.filter { it.sale.timestamp in fromMs..toMs }
  val purchasesInRange = state.purchases.filter { it.purchase.purchaseDate in fromMs..toMs }
  val expensesInRange = state.expenses.filter { it.expenseDate in fromMs..toMs }
  val movementsInRange = state.movements.filter { it.timestamp in fromMs..toMs }
  val cashInRange = state.cashMovements.filter { it.timestamp in fromMs..toMs }

  fun salesRows(showProfit: Boolean = false): List<KpiDrillDownRow> = salesInRange.map { s ->
    val sSym = s.sale.currencySymbol.ifBlank { sym }
    KpiDrillDownRow(
      title = "Venta ${s.sale.receiptNumber}",
      subtitle = "${s.sale.paymentMethod} • ${Formatters.formatDateTime(s.sale.timestamp, df)}",
      value = Formatters.formatMoney(if (showProfit) s.sale.grossProfitCents else s.sale.totalCents, sSym),
      isNegative = showProfit && s.sale.grossProfitCents < 0L,
    )
  }

  fun purchaseRows(onlyPaid: Boolean? = null): List<KpiDrillDownRow> =
    purchasesInRange
      .filter { onlyPaid == null || it.purchase.isPaid == onlyPaid }
      .map { p ->
        KpiDrillDownRow(
          title = "${p.purchase.invoiceNumber} • ${p.purchase.supplierName}",
          subtitle = "${p.purchase.paymentMethod} • ${if (p.purchase.isPaid) "Pagada" else "Por pagar"} • ${Formatters.formatDate(p.purchase.purchaseDate, df)}",
          value = Formatters.formatMoney(p.purchase.totalCents, sym),
          isNegative = !p.purchase.isPaid,
        )
      }

  fun expenseRows(): List<KpiDrillDownRow> = expensesInRange.map { e ->
    KpiDrillDownRow(
      title = e.concept,
      subtitle = "${e.category} • ${e.paymentMethod} • ${Formatters.formatDate(e.expenseDate, df)}",
      value = Formatters.formatMoney(e.amountCents, sym),
      isNegative = true,
    )
  }

  fun cashRows(items: List<com.example.data.local.CashMovementEntity>): List<KpiDrillDownRow> =
    items.map { c ->
      val signed = if (c.isIncome) c.amountCents else -c.amountCents
      KpiDrillDownRow(
        title = "${c.type.label} (${c.paymentChannel})",
        subtitle = "${c.description} • ${Formatters.formatDateTime(c.timestamp, df)}",
        value = Formatters.formatMoney(signed, sym, includeSign = true),
        isNegative = !c.isIncome,
      )
    }

  val lbl = kpi.label
  val rows: List<KpiDrillDownRow>
  val subtitle: String

  when (type) {
    ReportType.SALES -> {
      val showProfit = lbl.contains("Ganancia", ignoreCase = true)
      rows = if (lbl.contains("Costo", ignoreCase = true)) {
        salesInRange.map { s ->
          val sSym = s.sale.currencySymbol.ifBlank { sym }
          KpiDrillDownRow(
            title = "Venta ${s.sale.receiptNumber}",
            subtitle = "${s.items.size} prod. • ${Formatters.formatDateTime(s.sale.timestamp, df)}",
            value = Formatters.formatMoney(s.sale.totalCostCents, sSym),
            isNegative = true,
          )
        }
      } else {
        salesRows(showProfit = showProfit)
      }
      subtitle = "${rows.size} comprobantes en el período"
    }

    ReportType.PURCHASES -> {
      rows = when {
        lbl.contains("Pagadas", ignoreCase = true) -> purchaseRows(onlyPaid = true)
        lbl.contains("Por Pagar", ignoreCase = true) -> purchaseRows(onlyPaid = false)
        else -> purchaseRows(onlyPaid = null)
      }
      subtitle = "${rows.size} registros de compra"
    }

    ReportType.EXPENSES -> {
      rows = expenseRows()
      subtitle = "${rows.size} gastos operativos"
    }

    ReportType.PROFIT -> {
      rows = when {
        lbl.contains("Gastos", ignoreCase = true) -> expenseRows()
        lbl.contains("Costo", ignoreCase = true) -> salesInRange.map { s ->
          KpiDrillDownRow(
            title = "Costo ${s.sale.receiptNumber}",
            subtitle = "${s.items.size} productos • ${Formatters.formatDateTime(s.sale.timestamp, df)}",
            value = Formatters.formatMoney(s.sale.totalCostCents, sym),
            isNegative = true,
          )
        }
        lbl.contains("Ganancia", ignoreCase = true) -> {
          val sRows = salesRows(showProfit = true)
          val eRows = expenseRows().map { it.copy(value = "-${it.value}") }
          sRows + eRows
        }
        else -> salesRows()
      }
      subtitle = "Desglose del período"
    }

    ReportType.INVENTORY -> {
      val list = if (lbl.contains("Bajo", ignoreCase = true)) {
        state.products.filter { it.stock <= it.minStock }
      } else {
        state.products.sortedByDescending { it.stock.coerceAtLeast(0.0) * it.costPriceCents }
      }
      rows = list.map { p ->
        val valCents = (p.stock.coerceAtLeast(0.0) * p.costPriceCents.toDouble()).toLong()
        KpiDrillDownRow(
          title = p.name,
          subtitle = "${p.code} • Stock: ${Formatters.formatQuantity(p.stock)} (Mín: ${Formatters.formatQuantity(p.minStock)})",
          value = if (lbl.contains("Venta", ignoreCase = true)) {
            Formatters.formatMoney((p.stock.coerceAtLeast(0.0) * p.salePriceCents.toDouble()).toLong(), sym)
          } else {
            Formatters.formatMoney(valCents, sym)
          },
          isNegative = p.stock <= p.minStock,
        )
      }
      subtitle = "${rows.size} productos"
    }

    ReportType.MOVEMENTS -> {
      val filtered = when {
        lbl.contains("Entradas", ignoreCase = true) -> movementsInRange.filter { it.quantityDelta > 0 }
        lbl.contains("Salidas", ignoreCase = true) -> movementsInRange.filter { it.quantityDelta < 0 }
        else -> movementsInRange
      }
      rows = filtered.map { m ->
        val sign = if (m.quantityDelta > 0) "+" else ""
        KpiDrillDownRow(
          title = "${m.productNameSnapshot} (${m.type.label})",
          subtitle = "${m.reason} • ${Formatters.formatDateTime(m.timestamp, df)}",
          value = "$sign${Formatters.formatQuantity(m.quantityDelta)}",
          isNegative = m.quantityDelta < 0,
        )
      }
      subtitle = "${rows.size} movimientos de inventario"
    }

    ReportType.CASH -> {
      val filtered = when {
        lbl.contains("Efectivo Físico", ignoreCase = true) ->
          state.cashMovements.filter { it.paymentChannel == PaymentMethod.CASH.label }
        lbl.contains("Bancos", ignoreCase = true) || lbl.contains("Transfermóvil", ignoreCase = true) ->
          state.cashMovements.filter { it.paymentChannel == PaymentMethod.TRANSFERMOVIL.label || it.paymentChannel == PaymentMethod.TRANSFER.label }
        lbl.contains("Tarjeta", ignoreCase = true) ->
          state.cashMovements.filter { it.paymentChannel == PaymentMethod.CARD.label }
        lbl.contains("Entradas", ignoreCase = true) ->
          cashInRange.filter { it.isIncome }
        lbl.contains("Salidas", ignoreCase = true) ->
          cashInRange.filter { !it.isIncome }
        else -> state.cashMovements
      }
      rows = cashRows(filtered)
      subtitle = "${rows.size} movimientos en el canal"
    }

    ReportType.FINANCIAL_SUMMARY -> {
      rows = when {
        lbl.contains("Ventas", ignoreCase = true) -> salesRows()
        lbl.contains("Compras", ignoreCase = true) -> purchaseRows()
        lbl.contains("Gastos", ignoreCase = true) -> expenseRows()
        lbl.contains("Efectivo Físico", ignoreCase = true) ->
          cashRows(state.cashMovements.filter { it.paymentChannel == PaymentMethod.CASH.label })
        lbl.contains("Bancos", ignoreCase = true) ->
          cashRows(state.cashMovements.filter { it.paymentChannel == PaymentMethod.TRANSFERMOVIL.label || it.paymentChannel == PaymentMethod.TRANSFER.label })
        lbl.contains("Saldo Total", ignoreCase = true) -> cashRows(state.cashMovements)
        lbl.contains("Cuentas por Pagar", ignoreCase = true) ->
          state.purchases.filter { !it.purchase.isPaid }.map { p ->
            KpiDrillDownRow(
              title = "${p.purchase.invoiceNumber} • ${p.purchase.supplierName}",
              subtitle = Formatters.formatDate(p.purchase.purchaseDate, df),
              value = Formatters.formatMoney(p.purchase.totalCents, sym),
              isNegative = true,
            )
          }
        else -> salesRows(showProfit = true) + expenseRows()
      }
      subtitle = "${rows.size} registros asociados"
    }
  }

  return KpiDrillDownDetail(
    title = kpi.label,
    summaryValue = kpi.value,
    subtitle = subtitle,
    rows = rows,
  )
}
