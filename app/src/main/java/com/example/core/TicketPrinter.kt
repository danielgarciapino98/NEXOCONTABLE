package com.example.core

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import com.example.data.local.BusinessConfigEntity
import com.example.data.local.SaleWithItems
import com.example.data.local.WorkShiftEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.OutputStream
import java.nio.charset.Charset
import java.util.UUID

/** Impresión ESC/POS sobre impresora Bluetooth SPP clásica (Mr Boss). */
class TicketPrinter(private val macAddress: String?) {

  companion object {
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun testPreview(config: BusinessConfigEntity): String = buildString {
      appendLine(config.businessName)
      appendLine("Prueba de impresion")
      appendLine("Nexo Contable")
      appendLine("------------------------")
    }

    fun shiftPreview(shift: WorkShiftEntity, symbol: String, dateFormat: String): String = buildString {
      appendLine("CIERRE DE TURNO #${shift.id}")
      appendLine("Usuario: ${shift.username}")
      appendLine("Abierto: ${Formatters.formatDateTime(shift.openedAt, dateFormat)}")
      shift.closedAt?.let { appendLine("Cerrado: ${Formatters.formatDateTime(it, dateFormat)}") }
      appendLine("Fondo: ${Formatters.formatMoney(shift.openingCashCents, symbol)}")
      val json = runCatching { org.json.JSONObject(shift.summaryJson) }.getOrNull()
      if (json != null) {
        val salesCash = json.optLong("salesCashCents", 0L)
        val salesTransfer = json.optLong("salesTransferCents", 0L) + json.optLong("salesTransfermovilCents", 0L)
        val expensesCash = json.optLong("expensesCashCents", json.optLong("expensesCents", 0L))
        val writeOffs = json.optLong("writeOffCents", 0L)
        appendLine("Ventas efect.: ${Formatters.formatMoney(salesCash, symbol)}")
        if (salesTransfer > 0L) appendLine("Ventas transf.: ${Formatters.formatMoney(salesTransfer, symbol)}")
        if (expensesCash > 0L) appendLine("Gastos efect.: ${Formatters.formatMoney(expensesCash, symbol)}")
        if (writeOffs > 0L) appendLine("Bajas/mermas: ${Formatters.formatMoney(writeOffs, symbol)}")
      }
      appendLine("Esperado efect.: ${Formatters.formatMoney(shift.expectedCashCents ?: 0L, symbol)}")
      appendLine("Contado efect.: ${Formatters.formatMoney(shift.countedCashCents ?: 0L, symbol)}")
      appendLine("Dif. efectivo: ${Formatters.formatMoney(shift.differenceCents ?: 0L, symbol)}")
      appendLine("------------------------")
    }

    fun salePreview(sale: SaleWithItems, config: BusinessConfigEntity): String = buildString {
      val s = sale.sale
      val sym = s.currencySymbol.ifBlank { config.currencySymbol }
      appendLine(config.businessName)
      appendLine("Comprobante ${s.receiptNumber}")
      appendLine(Formatters.formatDateTime(s.timestamp, config.dateFormatPattern))
      appendLine("--------------------------------")
      sale.items.forEach { item ->
        appendLine("${item.productCodeSnapshot} ${item.productNameSnapshot.take(18)}")
        appendLine("  ${Formatters.formatQuantity(item.quantity)} x ${Formatters.formatMoney(item.unitPriceCents, sym)} = ${Formatters.formatMoney(item.lineTotalCents, sym)}")
      }
      appendLine("--------------------------------")
      appendLine("Subtotal: ${Formatters.formatMoney(s.subtotalCents, sym)}")
      if (s.discountCents > 0L) appendLine("Descuento: -${Formatters.formatMoney(s.discountCents, sym)}")
      appendLine("TOTAL: ${Formatters.formatMoney(s.totalCents, sym)}")
      appendLine("Recibido: ${Formatters.formatMoney(s.amountPaidCents, sym)}")
      appendLine("Cambio: ${Formatters.formatMoney(s.changeCents, sym)}")
      appendLine(config.reportFooterNote)
    }
  }

  suspend fun printText(lines: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching { send(lines) }
  }

  suspend fun printTest(config: BusinessConfigEntity): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val lines = listOf(
        config.businessName,
        "Prueba de impresion",
        "Nexo Contable",
        "------------------------",
      )
      send(lines)
    }
  }

  suspend fun printSale(sale: SaleWithItems, config: BusinessConfigEntity): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val s = sale.sale
      val sym = s.currencySymbol.ifBlank { config.currencySymbol }
      val lines = mutableListOf<String>()
      lines += config.businessName
      lines += "Comprobante ${s.receiptNumber}"
      lines += Formatters.formatDateTime(s.timestamp, config.dateFormatPattern)
      lines += "--------------------------------"
      sale.items.forEach { item ->
        lines += "${item.productCodeSnapshot} ${item.productNameSnapshot.take(18)}"
        lines += "  ${Formatters.formatQuantity(item.quantity)} x ${Formatters.formatMoney(item.unitPriceCents, sym)} = ${Formatters.formatMoney(item.lineTotalCents, sym)}"
      }
      lines += "--------------------------------"
      lines += "Subtotal: ${Formatters.formatMoney(s.subtotalCents, sym)}"
      if (s.discountCents > 0L) lines += "Descuento: -${Formatters.formatMoney(s.discountCents, sym)}"
      lines += "TOTAL: ${Formatters.formatMoney(s.totalCents, sym)}"
      lines += "Recibido: ${Formatters.formatMoney(s.amountPaidCents, sym)}"
      lines += "Cambio: ${Formatters.formatMoney(s.changeCents, sym)}"
      lines += config.reportFooterNote
      lines += " "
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
      lines.forEach { line ->
        out.write(line.take(32).toByteArray(cp437))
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
