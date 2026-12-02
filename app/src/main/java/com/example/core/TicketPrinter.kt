package com.example.core

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import com.example.data.local.BusinessConfigEntity
import com.example.data.local.CashMovementEntity
import com.example.data.local.CashMovementType
import com.example.data.local.ExpenseEntity
import com.example.data.local.InventoryMovementEntity
import com.example.data.local.MovementType
import com.example.data.local.PaymentMethod
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseWithItems
import com.example.data.local.SaleWithItems
import com.example.data.local.WorkShiftEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.nio.charset.Charset
import java.util.UUID

/** Impresión ESC/POS sobre impresora Bluetooth SPP clásica (58 mm / 80 mm). */
class TicketPrinter(
  private val macAddress: String?,
  private val paperWidthMm: Int = 58,
) {

  private val columns: Int = columnsForWidth(paperWidthMm)

  companion object {
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun columnsForWidth(paperWidthMm: Int): Int = if (paperWidthMm >= 80) 48 else 32

    fun separator(cols: Int = 32): String = "-".repeat(cols.coerceAtLeast(16))

    /**
     * Formatea una fila etiqueta-valor adaptada al ancho de papel sin truncar cifras grandes.
     * Si cabe en una línea, alinea el valor a la derecha; si no, envuelve la etiqueta y coloca el monto completo debajo.
     */
    fun formatRow(left: String, right: String, cols: Int = 32): List<String> {
      val cleanLeft = left.trim()
      val cleanRight = right.trim()
      if (cleanRight.isEmpty()) return wrapLine(cleanLeft, cols)
      if (cleanLeft.length + 1 + cleanRight.length <= cols) {
        val spaces = (cols - cleanLeft.length - cleanRight.length).coerceAtLeast(1)
        return listOf(cleanLeft + " ".repeat(spaces) + cleanRight)
      }
      val wrapped = wrapLine(cleanLeft, cols).toMutableList()
      if (cleanRight.length <= cols) {
        wrapped += " ".repeat(cols - cleanRight.length) + cleanRight
      } else {
        wrapped += wrapLine(cleanRight, cols)
      }
      return wrapped
    }

    fun wrapLine(text: String, cols: Int = 32): List<String> {
      val width = cols.coerceAtLeast(16)
      if (text.isEmpty()) return listOf("")
      if (text.length <= width) return listOf(text)
      val out = mutableListOf<String>()
      var remaining = text
      while (remaining.length > width) {
        val slice = remaining.substring(0, width)
        val breakAt = slice.lastIndexOf(' ').takeIf { it > width / 3 } ?: width
        out += remaining.substring(0, breakAt).trimEnd()
        remaining = remaining.substring(breakAt).trimStart()
      }
      if (remaining.isNotEmpty()) out += remaining
      return out
    }

    fun testPreview(config: BusinessConfigEntity, paperWidthMm: Int = 58): String {
      val cols = columnsForWidth(paperWidthMm)
      return buildString {
        wrapLine(config.businessName, cols).forEach { appendLine(it) }
        appendLine("Prueba de impresion (${if (paperWidthMm >= 80) "80 mm" else "58 mm"})")
        appendLine("Nexo Contable • $cols columnas")
        appendLine(separator(cols))
        formatRow("Ejemplo monto:", Formatters.formatMoney(123456789L, config.currencySymbol), cols).forEach { appendLine(it) }
        appendLine(separator(cols))
      }
    }

    fun shiftPreview(
      shift: WorkShiftEntity,
      symbol: String,
      dateFormat: String,
      paperWidthMm: Int = 58,
      businessName: String = "",
      sales: List<SaleWithItems> = emptyList(),
      purchases: List<PurchaseWithItems> = emptyList(),
      expenses: List<ExpenseEntity> = emptyList(),
      writeOffMovements: List<InventoryMovementEntity> = emptyList(),
      lowStockProducts: List<ProductEntity> = emptyList(),
      cashMovements: List<CashMovementEntity> = emptyList(),
    ): String {
      val cols = columnsForWidth(paperWidthMm)
      val lines = mutableListOf<String>()
      if (businessName.isNotBlank()) lines += wrapLine(businessName, cols)
      lines += "CIERRE DE TURNO #${shift.id}"
      lines += wrapLine("Usuario: ${shift.username}", cols)
      lines += wrapLine("Abierto: ${Formatters.formatDateTime(shift.openedAt, dateFormat)}", cols)
      shift.closedAt?.let { lines += wrapLine("Cerrado: ${Formatters.formatDateTime(it, dateFormat)}", cols) }
      lines += separator(cols)

      val json = runCatching { JSONObject(shift.summaryJson) }.getOrNull()
      val shiftSales = sales.filter { it.sale.shiftId == shift.id }
      val shiftPurchases = purchases.filter { it.purchase.shiftId == shift.id }
      val shiftExpenses = expenses.filter { it.shiftId == shift.id }
      val shiftCash = cashMovements.filter { it.shiftId == shift.id }

      val salesCash = json?.optLong("salesCashCents", -1L)?.takeIf { it >= 0L }
        ?: shiftSales.filter { it.sale.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.sale.totalCents }
      val salesTransfer = json?.optLong("salesTransferCents", -1L)?.takeIf { it >= 0L }
        ?: shiftSales.filter { it.sale.paymentMethod == PaymentMethod.TRANSFER.label }.sumOf { it.sale.totalCents }
      val salesTm = json?.optLong("salesTransfermovilCents", -1L)?.takeIf { it >= 0L }
        ?: shiftSales.filter { it.sale.paymentMethod == PaymentMethod.TRANSFERMOVIL.label }.sumOf { it.sale.totalCents }
      val salesCard = json?.optLong("salesCardCents", -1L)?.takeIf { it >= 0L }
        ?: shiftSales.filter { it.sale.paymentMethod == PaymentMethod.CARD.label }.sumOf { it.sale.totalCents }
      val totalDigital = salesTransfer + salesTm
      val totalSalesAll = salesCash + totalDigital + salesCard
      val salesCount = json?.optInt("salesCount", -1)?.takeIf { it >= 0 } ?: shiftSales.size

      val expensesTotal = json?.optLong("expensesCents", -1L)?.takeIf { it >= 0L }
        ?: shiftExpenses.sumOf { it.amountCents }
      val expensesCash = json?.optLong("expensesCashCents", -1L)?.takeIf { it >= 0L }
        ?: shiftExpenses.filter { it.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.amountCents }
      val expensesCount = json?.optInt("expensesCount", -1)?.takeIf { it >= 0 } ?: shiftExpenses.size

      val entriesCount = json?.optInt("entriesCount", -1)?.takeIf { it >= 0 } ?: shiftPurchases.size
      val entriesTotal = json?.optLong("entriesTotalCents", -1L)?.takeIf { it >= 0L }
        ?: shiftPurchases.sumOf { it.purchase.totalCents }
      val purchaseCash = json?.optLong("purchasePaymentsCents", 0L) ?: 0L
      val returnsCash = json?.optLong("returnsCashCents", -1L)?.takeIf { it >= 0L }
        ?: shiftCash.filter {
          it.type == CashMovementType.SALE_RETURN && it.paymentChannel == PaymentMethod.CASH.label
        }.sumOf { it.amountCents }
      val returnsTransfer = json?.optLong("returnsTransferCents", -1L)?.takeIf { it >= 0L }
        ?: shiftCash.filter {
          it.type == CashMovementType.SALE_RETURN && (
            it.paymentChannel == PaymentMethod.TRANSFER.label ||
              it.paymentChannel == PaymentMethod.TRANSFERMOVIL.label
            )
        }.sumOf { it.amountCents }
      val manualIn = json?.optLong("manualInCents", 0L) ?: 0L
      val manualOut = json?.optLong("manualOutCents", 0L) ?: 0L

      val expectedTransf = json?.optLong("transfersCents", totalDigital - returnsTransfer)
        ?: (totalDigital - returnsTransfer)
      val reportedTransf = json?.optLong("reportedTransferCents", 0L) ?: 0L
      val transferDiff = json?.optLong("transferDifferenceCents", reportedTransf - expectedTransf)
        ?: (reportedTransf - expectedTransf)

      val expectedCash = shift.expectedCashCents ?: 0L
      val countedCash = shift.countedCashCents ?: 0L
      val cashDiff = shift.differenceCents ?: (countedCash - expectedCash)
      val writeOffCents = json?.optLong("writeOffCents", 0L) ?: 0L
      val stockDiffCents = json?.optLong("stockDifferenceCents", 0L) ?: 0L

      lines += formatRow("Fondo inicial:", Formatters.formatMoney(shift.openingCashCents, symbol), cols)
      lines += formatRow("Total ventas ($salesCount):", Formatters.formatMoney(totalSalesAll, symbol), cols)
      lines += formatRow("  Efectivo:", Formatters.formatMoney(salesCash, symbol), cols)
      if (totalDigital > 0L || reportedTransf > 0L) {
        lines += formatRow("  Transf./TM sist.:", Formatters.formatMoney(expectedTransf, symbol), cols)
        lines += formatRow("  Transf. report.:", Formatters.formatMoney(reportedTransf, symbol), cols)
      }
      if (salesCard > 0L) {
        lines += formatRow("  Tarjeta:", Formatters.formatMoney(salesCard, symbol), cols)
      }
      if (returnsCash > 0L) {
        lines += formatRow("Devoluciones ef.:", "-${Formatters.formatMoney(returnsCash, symbol)}", cols)
      }
      if (returnsTransfer > 0L) {
        lines += formatRow("Devol. transf.:", "-${Formatters.formatMoney(returnsTransfer, symbol)}", cols)
      }
      lines += formatRow("Entradas turno ($entriesCount):", Formatters.formatMoney(entriesTotal, symbol), cols)
      if (purchaseCash > 0L) {
        lines += formatRow("  Pagos efect.:", Formatters.formatMoney(purchaseCash, symbol), cols)
      }
      lines += formatRow("Gastos turno ($expensesCount):", Formatters.formatMoney(expensesTotal, symbol), cols)
      if (expensesCash != expensesTotal) {
        lines += formatRow("  Gastos efect.:", Formatters.formatMoney(expensesCash, symbol), cols)
      }
      shiftExpenses.forEach { exp ->
        lines += formatRow("  • ${exp.concept}", Formatters.formatMoney(exp.amountCents, symbol), cols)
        lines += wrapLine("    ${exp.category} • ${exp.paymentMethod}", cols)
      }
      if (manualIn > 0L) lines += formatRow("Entradas caja:", Formatters.formatMoney(manualIn, symbol), cols)
      if (manualOut > 0L) lines += formatRow("Salidas caja:", Formatters.formatMoney(manualOut, symbol), cols)

      lines += separator(cols)
      val writeOffDetailsJson = json?.optJSONArray("writeOffDetails")
      val liveWriteOffs = writeOffMovements.filter { mv ->
        mv.quantityDelta < 0.0 && (
          (mv.referenceType == "CUADRE_TURNO" && mv.referenceId == shift.id) ||
            ((mv.type == MovementType.LOSS || mv.type == MovementType.DAMAGED) &&
              mv.timestamp >= shift.openedAt && (shift.closedAt == null || mv.timestamp <= shift.closedAt))
          )
      }
      if (writeOffDetailsJson != null && writeOffDetailsJson.length() > 0) {
        lines += formatRow("Bajas / Mermas:", "-${Formatters.formatMoney(writeOffCents, symbol)}", cols)
        for (i in 0 until writeOffDetailsJson.length()) {
          val o = writeOffDetailsJson.optJSONObject(i) ?: continue
          val name = o.optString("name", o.optString("code", ""))
          val qty = Formatters.formatQuantity(o.optDouble("qty", 0.0))
          val reason = o.optString("reason", "")
          val cost = Formatters.formatMoney(o.optLong("costCents", 0L), symbol)
          lines += formatRow("  -$qty $name", cost, cols)
          if (reason.isNotBlank()) lines += wrapLine("    Motivo: $reason", cols)
        }
      } else if (liveWriteOffs.isNotEmpty() || writeOffCents > 0L) {
        val computedWriteOffCents = if (writeOffCents > 0L) writeOffCents else {
          liveWriteOffs.sumOf { (-it.quantityDelta * it.unitCostCents.toDouble()).toLong() }
        }
        lines += formatRow("Bajas / Mermas:", "-${Formatters.formatMoney(computedWriteOffCents, symbol)}", cols)
        liveWriteOffs.forEach { mv ->
          val qty = Formatters.formatQuantity(-mv.quantityDelta)
          val cost = Formatters.formatMoney((-mv.quantityDelta * mv.unitCostCents.toDouble()).toLong(), symbol)
          lines += formatRow("  -$qty ${mv.productNameSnapshot}", cost, cols)
          if (mv.reason.isNotBlank()) lines += wrapLine("    Motivo: ${mv.reason}", cols)
        }
      } else {
        lines += formatRow("Bajas / Mermas:", "Sin registros", cols)
      }

      if (stockDiffCents != 0L) {
        lines += formatRow("Dif. conteo fisico:", Formatters.formatMoney(stockDiffCents, symbol, includeSign = true), cols)
      }

      val lowStockJson: JSONArray? = json?.optJSONArray("lowStockProducts")
      if (lowStockJson != null && lowStockJson.length() > 0) {
        lines += "Stock bajo al cierre (${lowStockJson.length()}):"
        for (i in 0 until lowStockJson.length()) {
          val o = lowStockJson.optJSONObject(i) ?: continue
          val name = o.optString("name", o.optString("code", ""))
          val st = Formatters.formatQuantity(o.optDouble("stock", 0.0))
          val min = Formatters.formatQuantity(o.optDouble("minStock", 0.0))
          lines += formatRow("  $name", "$st/$min", cols)
        }
      } else if (lowStockProducts.isNotEmpty()) {
        lines += "Stock bajo al cierre (${lowStockProducts.size}):"
        lowStockProducts.forEach { p ->
          lines += formatRow("  ${p.name}", "${Formatters.formatQuantity(p.stock)}/${Formatters.formatQuantity(p.minStock)}", cols)
        }
      } else {
        lines += "Stock bajo al cierre: Ninguno"
      }

      lines += separator(cols)
      lines += formatRow("Efectivo esperado:", Formatters.formatMoney(expectedCash, symbol), cols)
      lines += formatRow("Efectivo recogido:", Formatters.formatMoney(countedCash, symbol), cols)
      lines += formatRow("Dif. efectivo:", Formatters.formatMoney(cashDiff, symbol, includeSign = true), cols)
      if (totalDigital > 0L || reportedTransf > 0L) {
        lines += formatRow("Dif. transfer.:", Formatters.formatMoney(transferDiff, symbol, includeSign = true), cols)
      }

      val statusSummary = buildList {
        when {
          cashDiff == 0L -> add("Efectivo CUADRADO")
          cashDiff < 0L -> add("FALTANTE EFECT.: ${Formatters.formatMoney(-cashDiff, symbol)}")
          else -> add("SOBRANTE EFECT.: +${Formatters.formatMoney(cashDiff, symbol)}")
        }
        if (transferDiff < 0L) add("FALTANTE TRANSF.: ${Formatters.formatMoney(-transferDiff, symbol)}")
        else if (transferDiff > 0L) add("SOBRANTE TRANSF.: +${Formatters.formatMoney(transferDiff, symbol)}")
        if (stockDiffCents < 0L) add("FALTANTE MERC.: ${Formatters.formatMoney(-stockDiffCents, symbol)}")
        else if (stockDiffCents > 0L) add("SOBRANTE MERC.: +${Formatters.formatMoney(stockDiffCents, symbol)}")
      }
      lines += separator(cols)
      if (cashDiff == 0L && transferDiff == 0L && stockDiffCents == 0L && writeOffCents == 0L) {
        lines += "RESULTADO: TURNO CUADRADO"
      } else {
        lines += "RESULTADO DEL CUADRE:"
        statusSummary.forEach { lines += wrapLine(it, cols) }
      }
      if (shift.notes.isNotBlank()) lines += wrapLine("Notas: ${shift.notes}", cols)
      lines += separator(cols)
      return lines.joinToString("\n")
    }

    fun salePreview(
      sale: SaleWithItems,
      config: BusinessConfigEntity,
      paperWidthMm: Int = 58,
    ): String {
      val cols = columnsForWidth(paperWidthMm)
      val s = sale.sale
      val sym = s.currencySymbol.ifBlank { config.currencySymbol }
      val lines = mutableListOf<String>()
      lines += wrapLine(config.businessName, cols)
      lines += wrapLine("Comprobante ${s.receiptNumber}", cols)
      lines += wrapLine(Formatters.formatDateTime(s.timestamp, config.dateFormatPattern), cols)
      if (s.customerName.isNotBlank()) lines += wrapLine("Cliente: ${s.customerName}", cols)
      lines += separator(cols)
      sale.items.forEach { item ->
        lines += wrapLine("${item.productCodeSnapshot} ${item.productNameSnapshot}", cols)
        lines += formatRow(
          "  ${Formatters.formatQuantity(item.quantity)} x ${Formatters.formatMoney(item.unitPriceCents, sym)}",
          Formatters.formatMoney(item.lineTotalCents, sym),
          cols,
        )
        if (item.returnedQuantity > 0.0001) {
          lines += wrapLine("  (Devuelto: ${Formatters.formatQuantity(item.returnedQuantity)} u.)", cols)
        }
      }
      lines += separator(cols)
      lines += formatRow("Subtotal:", Formatters.formatMoney(s.subtotalCents, sym), cols)
      if (s.discountCents > 0L) lines += formatRow("Descuento:", "-${Formatters.formatMoney(s.discountCents, sym)}", cols)
      lines += formatRow("TOTAL:", Formatters.formatMoney(s.totalCents, sym), cols)
      if (s.hasReturns) {
        lines += formatRow("Devuelto:", "-${Formatters.formatMoney(s.returnedCents, sym)}", cols)
        lines += formatRow("TOTAL NETO:", Formatters.formatMoney(s.netTotalCents, sym), cols)
      }
      lines += formatRow("Recibido:", Formatters.formatMoney(s.amountPaidCents, sym), cols)
      lines += formatRow("Cambio:", Formatters.formatMoney(s.changeCents, sym), cols)
      if (s.returnNotes.isNotBlank()) {
        lines += separator(cols)
        lines += "Devoluciones:"
        s.returnNotes.lines().forEach { note ->
          if (note.isNotBlank()) lines += wrapLine("  $note", cols)
        }
      }
      if (config.reportFooterNote.isNotBlank()) lines += wrapLine(config.reportFooterNote, cols)
      return lines.joinToString("\n")
    }

    fun purchasePreview(
      purchase: PurchaseWithItems,
      config: BusinessConfigEntity,
      paperWidthMm: Int = 58,
    ): String {
      val cols = columnsForWidth(paperWidthMm)
      val p = purchase.purchase
      val sym = config.currencySymbol
      val totalUnits = purchase.items.sumOf { it.quantity }
      val lines = mutableListOf<String>()
      lines += wrapLine(config.businessName, cols)
      lines += "ENTRADA DE INVENTARIO"
      lines += wrapLine("Folio: ${p.invoiceNumber}", cols)
      lines += wrapLine("Fecha: ${Formatters.formatDateTime(p.purchaseDate, config.dateFormatPattern)}", cols)
      lines += wrapLine("Proveedor: ${p.supplierName}", cols)
      lines += wrapLine("Pago: ${p.paymentMethod}", cols)
      lines += separator(cols)
      purchase.items.forEach { item ->
        lines += wrapLine("${item.productCodeSnapshot} ${item.productNameSnapshot}", cols)
        lines += formatRow(
          "  ${Formatters.formatQuantity(item.quantity)} x ${Formatters.formatMoney(item.unitCostCents, sym)}",
          Formatters.formatMoney(item.lineTotalCents, sym),
          cols,
        )
      }
      lines += separator(cols)
      lines += formatRow("Productos distintos:", "${purchase.items.size}", cols)
      lines += formatRow("Unidades totales:", Formatters.formatQuantity(totalUnits), cols)
      lines += formatRow("COSTO TOTAL:", Formatters.formatMoney(p.totalCents, sym), cols)
      if (p.notes.isNotBlank()) lines += wrapLine("Notas: ${p.notes}", cols)
      lines += separator(cols)
      return lines.joinToString("\n")
    }
  }

  suspend fun printText(lines: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching { send(lines) }
  }

  suspend fun printTest(config: BusinessConfigEntity): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      send(testPreview(config, paperWidthMm).lines())
    }
  }

  suspend fun printSale(sale: SaleWithItems, config: BusinessConfigEntity): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val lines = salePreview(sale, config, paperWidthMm).lines() + " "
      send(lines)
    }
  }

  suspend fun printPurchase(purchase: PurchaseWithItems, config: BusinessConfigEntity): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val lines = purchasePreview(purchase, config, paperWidthMm).lines() + " "
      send(lines)
    }
  }

  private suspend fun send(lines: List<String>) {
    val address = macAddress?.takeIf { it.isNotBlank() }
      ?: throw IllegalStateException("Configura una impresora en Ajustes.")
    val adapter = BluetoothAdapter.getDefaultAdapter()
      ?: throw IllegalStateException("Este dispositivo no tiene Bluetooth.")
    val device: BluetoothDevice = adapter.getRemoteDevice(address)
    val socket: BluetoothSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
    try {
      adapter.cancelDiscovery()
      withTimeout(5_000L) { socket.connect() }
      val out: OutputStream = socket.outputStream
      out.write(byteArrayOf(0x1B, 0x40)) // ESC @ init
      out.write(byteArrayOf(0x1B, 0x4D, 0x00)) // ESC M 0 - fuente A
      out.write(byteArrayOf(0x1D, 0x21, 0x00)) // GS ! 0 - tamaño normal
      out.write(byteArrayOf(0x1B, 0x61, 0x00)) // ESC a 0 - alinear izquierda
      val cp437 = runCatching { Charset.forName("CP437") }.getOrDefault(Charsets.ISO_8859_1)
      lines.flatMap { wrapLine(it, columns) }.forEach { line ->
        out.write(line.toByteArray(cp437))
        out.write(0x0A)
        out.flush()
        Thread.sleep(20L)
      }
      out.write(byteArrayOf(0x1B, 0x64, 0x02)) // ESC d 2 - avanzar 2 líneas
      out.write(byteArrayOf(0x1D, 0x56, 0x42, 0x00)) // GS V B - corte parcial
      out.flush()
    } finally {
      runCatching { socket.close() }
    }
  }
}
