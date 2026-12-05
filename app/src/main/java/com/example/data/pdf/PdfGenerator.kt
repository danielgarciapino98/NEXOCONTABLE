package com.example.data.pdf

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.R
import com.example.core.Formatters
import com.example.data.local.BusinessConfigEntity
import com.example.data.local.CashMovementEntity
import com.example.data.local.CashMovementType
import com.example.data.local.ExpenseEntity
import com.example.data.local.InventoryMovementEntity
import com.example.data.local.PaymentMethod
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseWithItems
import com.example.data.local.SaleWithItems
import com.example.data.local.WorkShiftEntity
import com.example.data.repository.CashSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class ReportType(val title: String, val subtitle: String) {
  SALES("Informe de Ventas", "Detalle de comprobantes, cobros y margen bruto"),
  PURCHASES("Informe de Compras", "Registro de adquisiciones a proveedores y pagos"),
  EXPENSES("Informe de Gastos", "Desglose de egresos operativos por categoría"),
  PROFIT("Informe de Ganancias", "Ventas netas, costo de ventas, gastos y resultado operativo"),
  INVENTORY("Informe de Inventario", "Existencias actuales, alertas y valoración al costo"),
  MOVEMENTS("Movimientos de Productos", "Auditoría cronológica de entradas, salidas y ajustes"),
  CASH("Informe de Caja", "Flujo de efectivo, canales de cobro y saldo disponible"),
  FINANCIAL_SUMMARY("Resumen Financiero", "Consolidado integral de ventas, compras, gastos, caja y utilidad"),
}

data class ReportKpi(
  val label: String,
  val value: String,
  val colorHex: Int = 0xFF0D253F.toInt(),
)

data class ReportChartBar(
  val label: String,
  val amountCents: Long,
  val colorHex: Int,
)

data class ReportPayload(
  val type: ReportType,
  val config: BusinessConfigEntity,
  val fromMs: Long,
  val toMs: Long,
  val kpis: List<ReportKpi>,
  val chartTitle: String?,
  val chartBars: List<ReportChartBar>,
  val columns: List<String>,
  val columnWeights: List<Float>,
  val rows: List<List<String>>,
  val footnote: String = "",
)

class PdfGenerator(private val context: Context) {

  private val pageWidth = 595 // A4 pt
  private val pageHeight = 842
  private val margin = 36f
  private val contentWidth = pageWidth - margin * 2

  private val navyColor = Color.rgb(13, 37, 63)
  private val blueColor = Color.rgb(30, 91, 184)
  private val greenColor = Color.rgb(5, 150, 105)
  private val redColor = Color.rgb(220, 38, 38)
  private val slateColor = Color.rgb(71, 85, 105)
  private val lightBgColor = Color.rgb(244, 247, 251)
  private val borderColor = Color.rgb(218, 226, 236)

  private fun decodeBrandLogo(): Bitmap? {
    return runCatching {
      BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher_logo)
        ?: BitmapFactory.decodeResource(context.resources, R.drawable.img_nexo_logo)
    }.getOrNull()
  }

  suspend fun generateReceiptPdf(
    saleWithItems: SaleWithItems,
    config: BusinessConfigEntity,
  ): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
    val outFile = File(dir, "Comprobante_${saleWithItems.sale.receiptNumber}.pdf")

    val sale = saleWithItems.sale
    val sym = sale.currencySymbol.ifBlank { config.currencySymbol }
    val curCode = sale.currencyCode.ifBlank { config.currencyCode }

    val doc = PdfDocument()
    var pageNum = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
    var canvas = page.canvas

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textSize = 18f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val whiteSmallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(210, 225, 245)
      textSize = 9.5f
    }
    val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = navyColor
      textSize = 13f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(15, 23, 42)
      textSize = 9.5f
    }
    val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(15, 23, 42)
      textSize = 9.5f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = slateColor
      textSize = 8.5f
    }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val linePaint = Paint().apply {
      color = borderColor
      strokeWidth = 1f
    }

    val logoBitmap = decodeBrandLogo()

    fun drawReceiptHeader(c: Canvas, pNum: Int) {
      bgPaint.color = navyColor
      c.drawRect(0f, 0f, pageWidth.toFloat(), 108f, bgPaint)

      var textLeft = margin
      if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
        val logoSize = 54f
        val destRect = RectF(margin, 24f, margin + logoSize, 24f + logoSize)
        c.drawBitmap(logoBitmap, null, destRect, null)
        textLeft = margin + logoSize + 14f
      }

      c.drawText(config.businessName.take(40), textLeft, 36f, titlePaint)
      if (config.reportHeaderInfo.isNotBlank()) {
        c.drawText(config.reportHeaderInfo.take(72), textLeft, 53f, whiteSmallPaint)
      } else {
        c.drawText("Propietario: ${config.ownerName}".take(72), textLeft, 53f, whiteSmallPaint)
      }
      c.drawText(
        "COMPROBANTE DE VENTA  •  N.° ${sale.receiptNumber}  •  Moneda: $curCode",
        textLeft,
        71f,
        whiteSmallPaint,
      )
      c.drawText(
        "Fecha y hora: ${Formatters.formatDateTime(sale.timestamp, config.dateFormatPattern)}   |   Pág. $pNum",
        textLeft,
        88f,
        whiteSmallPaint,
      )
    }

    fun drawItemsTableHeader(c: Canvas, startY: Float): Float {
      bgPaint.color = lightBgColor
      c.drawRect(margin, startY - 14f, pageWidth - margin, startY + 8f, bgPaint)
      c.drawText("CÓD.", margin + 6f, startY, boldBodyPaint)
      c.drawText("DESCRIPCIÓN", margin + 76f, startY, boldBodyPaint)
      c.drawText("CANT.", margin + 290f, startY, boldBodyPaint)
      c.drawText("P. UNIT.", margin + 352f, startY, boldBodyPaint)
      c.drawText("SUBTOTAL", margin + 440f, startY, boldBodyPaint)
      return startY + 22f
    }

    drawReceiptHeader(canvas, pageNum)
    var y = 128f

    // Customer & Payment metadata box
    val metaBoxHeight = if (sale.paymentAccountLabel.isNotBlank() || sale.customerName.isNotBlank()) 56f else 38f
    bgPaint.color = lightBgColor
    canvas.drawRoundRect(RectF(margin, y - 14f, pageWidth - margin, y - 14f + metaBoxHeight), 6f, 6f, bgPaint)

    val customerText = if (sale.customerName.isNotBlank()) sale.customerName else "Público general"
    canvas.drawText("Cliente: ${customerText.take(36)}", margin + 10f, y + 2f, boldBodyPaint)
    canvas.drawText("Atendido por: ${sale.performedBy.take(28)}", margin + 270f, y + 2f, bodyPaint)
    y += 17f
    canvas.drawText("Forma de pago: ${sale.paymentMethod}", margin + 10f, y + 2f, bodyPaint)
    if (sale.paymentAccountLabel.isNotBlank()) {
      canvas.drawText("Cuenta destino: ${sale.paymentAccountLabel.take(44)}", margin + 210f, y + 2f, bodyPaint)
    }
    y += 28f

    y = drawItemsTableHeader(canvas, y)

    for (item in saleWithItems.items) {
      if (y > pageHeight - 175f) {
        doc.finishPage(page)
        pageNum++
        page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        canvas = page.canvas
        drawReceiptHeader(canvas, pageNum)
        y = drawItemsTableHeader(canvas, 130f)
      }
      val devSuffix = if (item.returnedQuantity > 0.0001) " (Dev: ${Formatters.formatQuantity(item.returnedQuantity)})" else ""
      canvas.drawText(item.productCodeSnapshot.take(11), margin + 6f, y, bodyPaint)
      canvas.drawText((item.productNameSnapshot + devSuffix).take(34), margin + 76f, y, bodyPaint)
      canvas.drawText(Formatters.formatQuantity(item.quantity), margin + 290f, y, bodyPaint)
      canvas.drawText(Formatters.formatMoney(item.unitPriceCents, sym), margin + 352f, y, bodyPaint)
      canvas.drawText(Formatters.formatMoney(item.lineTotalCents, sym), margin + 440f, y, boldBodyPaint)
      y += 10f
      canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
      y += 16f
    }

    y += 10f
    if (y > pageHeight - 185f) {
      doc.finishPage(page)
      pageNum++
      page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
      canvas = page.canvas
      drawReceiptHeader(canvas, pageNum)
      y = 130f
    }

    // Totals box
    val boxLeft = pageWidth - margin - 255f
    val extraRowsHeight = (if (sale.discountCents > 0L) 18f else 0f) + (if (sale.hasReturns) 38f else 0f)
    val boxHeight = 106f + extraRowsHeight
    bgPaint.color = lightBgColor
    canvas.drawRoundRect(RectF(boxLeft, y, pageWidth - margin, y + boxHeight), 8f, 8f, bgPaint)

    var ty = y + 20f
    canvas.drawText("Subtotal:", boxLeft + 14f, ty, bodyPaint)
    canvas.drawText(Formatters.formatMoney(sale.subtotalCents, sym), boxLeft + 132f, ty, boldBodyPaint)
    ty += 18f
    if (sale.discountCents > 0L) {
      canvas.drawText("Descuento:", boxLeft + 14f, ty, bodyPaint)
      canvas.drawText("-${Formatters.formatMoney(sale.discountCents, sym)}", boxLeft + 132f, ty, bodyPaint)
      ty += 18f
    }
    headingPaint.color = navyColor
    canvas.drawText("TOTAL ($curCode):", boxLeft + 14f, ty, headingPaint)
    canvas.drawText(Formatters.formatMoney(sale.totalCents, sym), boxLeft + 132f, ty, headingPaint)
    ty += 20f
    if (sale.hasReturns) {
      val redTextPaint = Paint(boldBodyPaint).apply { color = redColor }
      canvas.drawText("Devuelto:", boxLeft + 14f, ty, redTextPaint)
      canvas.drawText("-${Formatters.formatMoney(sale.returnedCents, sym)}", boxLeft + 132f, ty, redTextPaint)
      ty += 18f
      headingPaint.color = greenColor
      canvas.drawText("TOTAL NETO:", boxLeft + 14f, ty, headingPaint)
      canvas.drawText(Formatters.formatMoney(sale.netTotalCents, sym), boxLeft + 132f, ty, headingPaint)
      ty += 20f
      headingPaint.color = navyColor
    }
    canvas.drawText("Recibido:", boxLeft + 14f, ty, mutedPaint)
    canvas.drawText(Formatters.formatMoney(sale.amountPaidCents, sym), boxLeft + 132f, ty, mutedPaint)
    ty += 16f
    canvas.drawText("Cambio:", boxLeft + 14f, ty, mutedPaint)
    canvas.drawText(Formatters.formatMoney(sale.changeCents, sym), boxLeft + 132f, ty, mutedPaint)

    var leftInfoY = y + 18f
    if (sale.notes.isNotBlank()) {
      canvas.drawText("Observaciones:", margin, leftInfoY, boldBodyPaint)
      leftInfoY += 15f
      canvas.drawText(sale.notes.take(44), margin, leftInfoY, mutedPaint)
      leftInfoY += 18f
    }
    if (sale.returnNotes.isNotBlank()) {
      canvas.drawText("Historial de devoluciones:", margin, leftInfoY, boldBodyPaint)
      leftInfoY += 14f
      sale.returnNotes.lines().take(5).forEach { noteLine ->
        if (noteLine.isNotBlank()) {
          canvas.drawText(noteLine.take(48), margin, leftInfoY, mutedPaint)
          leftInfoY += 12f
        }
      }
    }

    val footerY = pageHeight - 48f
    if (config.reportFooterNote.isNotBlank()) {
      canvas.drawText(config.reportFooterNote.take(88), margin, footerY - 14f, boldBodyPaint)
    }
    canvas.drawText(
      "Nexo Contable • Control interno administrativo ($curCode). No constituye comprobante fiscal oficial.",
      margin,
      footerY,
      mutedPaint,
    )

    logoBitmap?.recycle()
    doc.finishPage(page)
    FileOutputStream(outFile).use { doc.writeTo(it) }
    doc.close()
    outFile
  }

  suspend fun generatePurchaseReceiptPdf(
    purchaseWithItems: PurchaseWithItems,
    config: BusinessConfigEntity,
  ): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
    val outFile = File(dir, "Entrada_${purchaseWithItems.purchase.invoiceNumber}.pdf")

    val purchase = purchaseWithItems.purchase
    val sym = config.currencySymbol
    val curCode = config.currencyCode
    val totalUnits = purchaseWithItems.items.sumOf { it.quantity }

    val doc = PdfDocument()
    var pageNum = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
    var canvas = page.canvas

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textSize = 18f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val whiteSmallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(210, 225, 245)
      textSize = 9.5f
    }
    val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = navyColor
      textSize = 13f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(15, 23, 42)
      textSize = 9.5f
    }
    val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(15, 23, 42)
      textSize = 9.5f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = slateColor
      textSize = 8.5f
    }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val linePaint = Paint().apply {
      color = borderColor
      strokeWidth = 1f
    }
    val logoBitmap = decodeBrandLogo()

    fun drawHeader(c: Canvas, pNum: Int) {
      bgPaint.color = navyColor
      c.drawRect(0f, 0f, pageWidth.toFloat(), 108f, bgPaint)
      var textLeft = margin
      if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
        val logoSize = 54f
        c.drawBitmap(logoBitmap, null, RectF(margin, 24f, margin + logoSize, 24f + logoSize), null)
        textLeft = margin + logoSize + 14f
      }
      c.drawText(config.businessName.take(40), textLeft, 36f, titlePaint)
      c.drawText(
        "COMPROBANTE DE ENTRADA  •  N.° ${purchase.invoiceNumber}  •  Moneda: $curCode",
        textLeft,
        58f,
        whiteSmallPaint,
      )
      c.drawText(
        "Fecha: ${Formatters.formatDateTime(purchase.purchaseDate, config.dateFormatPattern)}   |   Pág. $pNum",
        textLeft,
        80f,
        whiteSmallPaint,
      )
    }

    fun drawTableHeader(c: Canvas, startY: Float): Float {
      bgPaint.color = lightBgColor
      c.drawRect(margin, startY - 14f, pageWidth - margin, startY + 8f, bgPaint)
      c.drawText("CÓD.", margin + 6f, startY, boldBodyPaint)
      c.drawText("PRODUCTO", margin + 76f, startY, boldBodyPaint)
      c.drawText("CANT.", margin + 290f, startY, boldBodyPaint)
      c.drawText("COSTO U.", margin + 352f, startY, boldBodyPaint)
      c.drawText("SUBTOTAL", margin + 440f, startY, boldBodyPaint)
      return startY + 22f
    }

    drawHeader(canvas, pageNum)
    var y = 128f

    bgPaint.color = lightBgColor
    canvas.drawRoundRect(RectF(margin, y - 14f, pageWidth - margin, y + 42f), 6f, 6f, bgPaint)
    canvas.drawText("Proveedor: ${purchase.supplierName.take(36)}", margin + 10f, y + 2f, boldBodyPaint)
    canvas.drawText("Registrado por: ${purchase.performedBy.take(28)}", margin + 270f, y + 2f, bodyPaint)
    y += 17f
    canvas.drawText("Forma de pago: ${purchase.paymentMethod}", margin + 10f, y + 2f, bodyPaint)
    canvas.drawText(
      "Productos: ${purchaseWithItems.items.size}  |  Unidades: ${Formatters.formatQuantity(totalUnits)}",
      margin + 270f,
      y + 2f,
      boldBodyPaint,
    )
    y += 28f

    y = drawTableHeader(canvas, y)
    for (item in purchaseWithItems.items) {
      if (y > pageHeight - 150f) {
        doc.finishPage(page)
        pageNum++
        page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        canvas = page.canvas
        drawHeader(canvas, pageNum)
        y = drawTableHeader(canvas, 130f)
      }
      canvas.drawText(item.productCodeSnapshot.take(11), margin + 6f, y, bodyPaint)
      canvas.drawText(item.productNameSnapshot.take(32), margin + 76f, y, bodyPaint)
      canvas.drawText(Formatters.formatQuantity(item.quantity), margin + 290f, y, bodyPaint)
      canvas.drawText(Formatters.formatMoney(item.unitCostCents, sym), margin + 352f, y, bodyPaint)
      canvas.drawText(Formatters.formatMoney(item.lineTotalCents, sym), margin + 440f, y, boldBodyPaint)
      y += 10f
      canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
      y += 16f
    }

    y += 12f
    if (y > pageHeight - 130f) {
      doc.finishPage(page)
      pageNum++
      page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
      canvas = page.canvas
      drawHeader(canvas, pageNum)
      y = 130f
    }

    val boxLeft = pageWidth - margin - 255f
    bgPaint.color = lightBgColor
    canvas.drawRoundRect(RectF(boxLeft, y, pageWidth - margin, y + 86f), 8f, 8f, bgPaint)
    canvas.drawText("Productos distintos:", boxLeft + 14f, y + 22f, bodyPaint)
    canvas.drawText("${purchaseWithItems.items.size}", boxLeft + 150f, y + 22f, boldBodyPaint)
    canvas.drawText("Unidades totales:", boxLeft + 14f, y + 40f, bodyPaint)
    canvas.drawText(Formatters.formatQuantity(totalUnits), boxLeft + 150f, y + 40f, boldBodyPaint)
    headingPaint.color = navyColor
    canvas.drawText("COSTO TOTAL ($curCode):", boxLeft + 14f, y + 66f, headingPaint)
    canvas.drawText(Formatters.formatMoney(purchase.totalCents, sym), boxLeft + 150f, y + 66f, headingPaint)

    if (purchase.notes.isNotBlank()) {
      canvas.drawText("Observaciones:", margin, y + 18f, boldBodyPaint)
      canvas.drawText(purchase.notes.take(44), margin, y + 34f, mutedPaint)
    }

    canvas.drawText(
      "Nexo Contable • Comprobante interno de entrada de inventario ($curCode).",
      margin,
      pageHeight - 40f,
      mutedPaint,
    )

    logoBitmap?.recycle()
    doc.finishPage(page)
    FileOutputStream(outFile).use { doc.writeTo(it) }
    doc.close()
    outFile
  }

  suspend fun generateReportPdf(payload: ReportPayload): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "pdfs").apply { mkdirs() }
    val safeName = payload.type.name.lowercase()
    val outFile = File(dir, "Nexo_${safeName}_${System.currentTimeMillis()}.pdf")

    val doc = PdfDocument()
    var pageNumber = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var canvas = page.canvas

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textSize = 17f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val subWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(214, 228, 245)
      textSize = 9.5f
    }
    val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = navyColor
      textSize = 12f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = slateColor
      textSize = 8.5f
    }
    val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      textSize = 13f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(15, 23, 42)
      textSize = 8.5f
    }
    val headerCellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textSize = 8.5f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = slateColor
      textSize = 8f
    }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val linePaint = Paint().apply {
      color = borderColor
      strokeWidth = 0.8f
    }
    val logoBitmap = decodeBrandLogo()

    fun drawPageHeader(pCanvas: Canvas, pNum: Int) {
      bgPaint.color = navyColor
      pCanvas.drawRect(0f, 0f, pageWidth.toFloat(), 94f, bgPaint)
      var textLeft = margin
      if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
        val logoSize = 52f
        pCanvas.drawBitmap(logoBitmap, null, RectF(margin, 20f, margin + logoSize, 20f + logoSize), null)
        textLeft = margin + logoSize + 12f
      }
      pCanvas.drawText("${payload.config.businessName.take(36)} (${payload.config.currencyCode})", textLeft, 33f, titlePaint)
      pCanvas.drawText("${payload.type.title}  •  ${payload.type.subtitle}", textLeft, 52f, subWhitePaint)
      val periodStr = "Período: ${Formatters.formatDate(payload.fromMs, payload.config.dateFormatPattern)} al ${Formatters.formatDate(payload.toMs, payload.config.dateFormatPattern)}"
      val metaStr = "$periodStr   |   Generado: ${Formatters.formatDateTime(System.currentTimeMillis(), payload.config.dateFormatPattern)}"
      pCanvas.drawText(metaStr, textLeft, 70f, subWhitePaint)

      pCanvas.drawText(
        "Nexo Contable • Herramienta de control interno administrativo (no fiscal) • Pág. $pNum",
        margin,
        pageHeight - 24f,
        mutedPaint,
      )
    }

    drawPageHeader(canvas, pageNumber)
    var y = 112f

    if (payload.kpis.isNotEmpty()) {
      val colGap = 10f
      val cardW = (contentWidth - colGap) / 2f
      val cardH = 44f
      payload.kpis.chunked(2).forEach { pair ->
        pair.forEachIndexed { idx, kpi ->
          val left = margin + idx * (cardW + colGap)
          bgPaint.color = lightBgColor
          canvas.drawRoundRect(RectF(left, y, left + cardW, y + cardH), 6f, 6f, bgPaint)
          canvas.drawText(kpi.label, left + 10f, y + 15f, kpiLabelPaint)
          kpiValuePaint.color = kpi.colorHex
          canvas.drawText(kpi.value, left + 10f, y + 34f, kpiValuePaint)
        }
        y += cardH + 8f
      }
      y += 8f
    }

    if (payload.chartBars.isNotEmpty() && payload.chartTitle != null) {
      canvas.drawText(payload.chartTitle, margin, y + 8f, sectionPaint)
      y += 18f
      val chartH = 110f
      bgPaint.color = Color.rgb(249, 251, 254)
      canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + chartH), 8f, 8f, bgPaint)
      val maxVal = payload.chartBars.maxOf { kotlin.math.abs(it.amountCents) }.coerceAtLeast(1L)
      val barCount = payload.chartBars.size
      val slotW = (contentWidth - 24f) / barCount
      val barW = (slotW * 0.55f).coerceAtMost(42f)
      val baseLineY = y + chartH - 26f
      val usableH = chartH - 44f

      payload.chartBars.forEachIndexed { index, bar ->
        val cx = margin + 12f + slotW * index + slotW / 2f
        val ratio = kotlin.math.abs(bar.amountCents).toFloat() / maxVal.toFloat()
        val h = (ratio * usableH).coerceAtLeast(4f)
        bgPaint.color = bar.colorHex
        canvas.drawRoundRect(RectF(cx - barW / 2f, baseLineY - h, cx + barW / 2f, baseLineY), 4f, 4f, bgPaint)
        val lbl = bar.label.take(11)
        canvas.drawText(lbl, cx - (lbl.length * 2.1f), baseLineY + 13f, mutedPaint)
      }
      y += chartH + 16f
    }

    fun drawTableHeader() {
      bgPaint.color = blueColor
      canvas.drawRect(margin, y, pageWidth - margin, y + 22f, bgPaint)
      val totalWeight = payload.columnWeights.sum().coerceAtLeast(1f)
      var x = margin + 6f
      payload.columns.forEachIndexed { i, col ->
        val w = (payload.columnWeights.getOrElse(i) { 1f } / totalWeight) * (contentWidth - 12f)
        canvas.drawText(col.take(24), x, y + 14f, headerCellPaint)
        x += w
      }
      y += 24f
    }

    if (payload.columns.isNotEmpty()) {
      drawTableHeader()
      val totalWeight = payload.columnWeights.sum().coerceAtLeast(1f)
      payload.rows.forEachIndexed { rowIndex, row ->
        if (y > pageHeight - 60f) {
          doc.finishPage(page)
          pageNumber++
          page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
          canvas = page.canvas
          drawPageHeader(canvas, pageNumber)
          y = 112f
          drawTableHeader()
        }
        if (rowIndex % 2 == 1) {
          bgPaint.color = lightBgColor
          canvas.drawRect(margin, y - 2f, pageWidth - margin, y + 16f, bgPaint)
        }
        var x = margin + 6f
        row.forEachIndexed { colIndex, cell ->
          val w = (payload.columnWeights.getOrElse(colIndex) { 1f } / totalWeight) * (contentWidth - 12f)
          val maxChars = ((w / 4.8f).toInt()).coerceAtLeast(6)
          canvas.drawText(cell.take(maxChars), x, y + 10f, cellPaint)
          x += w
        }
        canvas.drawLine(margin, y + 16f, pageWidth - margin, y + 16f, linePaint)
        y += 18f
      }
    }

    if (payload.footnote.isNotBlank()) {
      y += 12f
      if (y > pageHeight - 50f) {
        doc.finishPage(page)
        pageNumber++
        page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        canvas = page.canvas
        drawPageHeader(canvas, pageNumber)
        y = 112f
      }
      canvas.drawText(payload.footnote.take(105), margin, y, mutedPaint)
    }

    doc.finishPage(page)
    FileOutputStream(outFile).use { doc.writeTo(it) }
    doc.close()
    logoBitmap?.recycle()
    outFile
  }

  fun sharePdf(file: File, chooserTitle: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = "application/pdf"
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val chooser = Intent.createChooser(intent, chooserTitle).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
  }

  fun printPdf(activityContext: Context, file: File, jobName: String) {
    val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val adapter = object : PrintDocumentAdapter() {
      override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
      ) {
        if (cancellationSignal?.isCanceled == true) {
          callback.onLayoutCancelled()
          return
        }
        val info = PrintDocumentInfo.Builder(file.name)
          .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
          .build()
        callback.onLayoutFinished(info, true)
      }

      override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
      ) {
        try {
          FileInputStream(file).use { input ->
            FileOutputStream(destination.fileDescriptor).use { output ->
              input.copyTo(output)
            }
          }
          callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
          callback.onWriteFailed(e.message)
        }
      }
    }
    printManager.print(jobName, adapter, null)
  }

  fun buildReportPayload(
    type: ReportType,
    config: BusinessConfigEntity,
    fromMs: Long,
    toMs: Long,
    products: List<ProductEntity>,
    sales: List<SaleWithItems>,
    purchases: List<PurchaseWithItems>,
    expenses: List<ExpenseEntity>,
    movements: List<InventoryMovementEntity>,
    cashMovements: List<CashMovementEntity>,
    cashSummaryAllTime: CashSummary,
  ): ReportPayload {
    val sym = config.currencySymbol
    val df = config.dateFormatPattern
    val useCostValuation = config.inventoryValuationMethod == "COST_PRICE"
    fun unitValue(p: ProductEntity): Long = if (useCostValuation) p.costPriceCents else p.salePriceCents
    val salesInRange = sales.filter { it.sale.timestamp in fromMs..toMs }
    val purchasesInRange = purchases.filter { it.purchase.purchaseDate in fromMs..toMs }
    val expensesInRange = expenses.filter { it.expenseDate in fromMs..toMs }
    val movementsInRange = movements.filter { it.timestamp in fromMs..toMs }
    val cashInRange = cashMovements.filter { it.timestamp in fromMs..toMs }

    val totalSales = salesInRange.sumOf { it.sale.netTotalCents }
    val totalCogs = salesInRange.sumOf { it.sale.netCostCents }
    val grossProfit = salesInRange.sumOf { it.sale.netGrossProfitCents }
    val totalPurchases = purchasesInRange.sumOf { it.purchase.totalCents }
    val accountsPayableAll = purchases.filter { !it.purchase.isPaid }.sumOf { it.purchase.totalCents }
    val totalExpenses = expensesInRange.sumOf { it.amountCents }
    val netOperatingProfit = grossProfit - totalExpenses
    val hasReturnedSalesInRange = salesInRange.any { it.sale.hasReturns }

    val cashSalesInRange = salesInRange.filter { it.sale.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.sale.netTotalCents }
    val transferSalesInRange = salesInRange.filter { it.sale.paymentMethod == PaymentMethod.TRANSFER.label }.sumOf { it.sale.netTotalCents }
    val transfermovilSalesInRange = salesInRange.filter { it.sale.paymentMethod == PaymentMethod.TRANSFERMOVIL.label }.sumOf { it.sale.netTotalCents }

    return when (type) {
      ReportType.SALES -> ReportPayload(
        type = type,
        config = config,
        fromMs = fromMs,
        toMs = toMs,
        kpis = listOf(
          ReportKpi("Ventas Netas", Formatters.formatMoney(totalSales, sym), blueColor),
          ReportKpi("Costo de Mercancía", Formatters.formatMoney(totalCogs, sym), slateColor),
          ReportKpi("Ganancia Bruta", Formatters.formatMoney(grossProfit, sym), if (grossProfit >= 0) greenColor else redColor),
          ReportKpi("Comprobantes", "${salesInRange.size}", navyColor),
        ),
        chartTitle = "Composición de Ventas del Período",
        chartBars = listOf(
          ReportChartBar("Ventas", totalSales, blueColor),
          ReportChartBar("Costo", totalCogs, slateColor),
          ReportChartBar("Gan. Bruta", grossProfit.coerceAtLeast(0L), greenColor),
        ),
        columns = listOf("Folio", "Fecha", "Pago", "Total Neto", "Ganancia"),
        columnWeights = listOf(1.1f, 1.3f, 1.1f, 1.0f, 1.0f),
        rows = salesInRange.map {
          val sSym = it.sale.currencySymbol.ifBlank { sym }
          val folio = if (it.sale.hasReturns) "${it.sale.receiptNumber}*" else it.sale.receiptNumber
          listOf(
            folio,
            Formatters.formatDateTime(it.sale.timestamp, df),
            it.sale.paymentMethod,
            Formatters.formatMoney(it.sale.netTotalCents, sSym),
            Formatters.formatMoney(it.sale.netGrossProfitCents, sSym),
          )
        },
        footnote = if (hasReturnedSalesInRange) "* Ventas con devolución parcial o total descontada en el total neto." else "",
      )

      ReportType.PURCHASES -> ReportPayload(
        type = type,
        config = config,
        fromMs = fromMs,
        toMs = toMs,
        kpis = listOf(
          ReportKpi("Total Compras", Formatters.formatMoney(totalPurchases, sym), blueColor),
          ReportKpi("Compras Pagadas", Formatters.formatMoney(purchasesInRange.filter { it.purchase.isPaid }.sumOf { it.purchase.totalCents }, sym), greenColor),
          ReportKpi("Por Pagar (Crédito)", Formatters.formatMoney(purchasesInRange.filter { !it.purchase.isPaid }.sumOf { it.purchase.totalCents }, sym), redColor),
          ReportKpi("Registros", "${purchasesInRange.size}", navyColor),
        ),
        chartTitle = null,
        chartBars = emptyList(),
        columns = listOf("Folio", "Fecha", "Proveedor", "Estado", "Total"),
        columnWeights = listOf(1.0f, 1.1f, 1.8f, 0.9f, 1.1f),
        rows = purchasesInRange.map {
          listOf(
            it.purchase.invoiceNumber,
            Formatters.formatDate(it.purchase.purchaseDate, df),
            it.purchase.supplierName,
            if (it.purchase.isPaid) "Pagada" else "Por pagar",
            Formatters.formatMoney(it.purchase.totalCents, sym),
          )
        },
      )

      ReportType.EXPENSES -> {
        val byCat = expensesInRange.groupBy { it.category }
          .mapValues { entry -> entry.value.sumOf { it.amountCents } }
          .entries.sortedByDescending { it.value }
        ReportPayload(
          type = type,
          config = config,
          fromMs = fromMs,
          toMs = toMs,
          kpis = listOf(
            ReportKpi("Total Gastos", Formatters.formatMoney(totalExpenses, sym), redColor),
            ReportKpi("Registros", "${expensesInRange.size}", navyColor),
          ),
          chartTitle = "Gastos por Categoría",
          chartBars = byCat.take(6).map { (cat, sum) ->
            ReportChartBar(cat, sum, redColor)
          },
          columns = listOf("Fecha", "Categoría", "Concepto", "Pago", "Importe"),
          columnWeights = listOf(1.0f, 1.1f, 1.8f, 0.9f, 1.0f),
          rows = expensesInRange.map {
            listOf(
              Formatters.formatDate(it.expenseDate, df),
              it.category,
              it.concept,
              it.paymentMethod,
              Formatters.formatMoney(it.amountCents, sym),
            )
          },
        )
      }

      ReportType.PROFIT -> ReportPayload(
        type = type,
        config = config,
        fromMs = fromMs,
        toMs = toMs,
        kpis = listOf(
          ReportKpi("Ventas Netas", Formatters.formatMoney(totalSales, sym), blueColor),
          ReportKpi("Costo Mercancía", Formatters.formatMoney(totalCogs, sym), slateColor),
          ReportKpi("Gastos Operativos", Formatters.formatMoney(totalExpenses, sym), redColor),
          ReportKpi("Ganancia Estimada", Formatters.formatMoney(netOperatingProfit, sym), if (netOperatingProfit >= 0) greenColor else redColor),
        ),
        chartTitle = "Cascada de Rentabilidad",
        chartBars = listOf(
          ReportChartBar("Ventas", totalSales, blueColor),
          ReportChartBar("Costo", totalCogs, slateColor),
          ReportChartBar("Gastos", totalExpenses, redColor),
          ReportChartBar("Ganancia", netOperatingProfit.coerceAtLeast(0L), greenColor),
        ),
        columns = listOf("Concepto", "Detalle", "Monto"),
        columnWeights = listOf(1.6f, 2.2f, 1.2f),
        rows = listOf(
          listOf("Ventas Netas", "${salesInRange.size} operaciones confirmadas", Formatters.formatMoney(totalSales, sym)),
          listOf("(-) Costo de Ventas", "Costo promedio ponderado al vender", Formatters.formatMoney(totalCogs, sym)),
          listOf("(=) Ganancia Bruta", "Margen comercial antes de gastos", Formatters.formatMoney(grossProfit, sym)),
          listOf("(-) Gastos Operativos", "${expensesInRange.size} egresos registrados", Formatters.formatMoney(totalExpenses, sym)),
          listOf("(=) Ganancia Estimada", "Resultado operativo del período", Formatters.formatMoney(netOperatingProfit, sym)),
        ),
        footnote = "Nota: Las compras de inventario no se descuentan dos veces como gasto; entran al costo al venderse.",
      )

      ReportType.INVENTORY -> {
        val totalVal = products.sumOf { (it.stock.coerceAtLeast(0.0) * unitValue(it).toDouble()).toLong() }
        val lowCount = products.count { it.stock <= it.minStock }
        val valueLabel = if (useCostValuation) "Valor al Costo" else "Valor a Precio de Venta"
        ReportPayload(
          type = type,
          config = config,
          fromMs = fromMs,
          toMs = toMs,
          kpis = listOf(
            ReportKpi("Total Productos", "${products.size}", navyColor),
            ReportKpi("Stock Bajo", "$lowCount", if (lowCount > 0) redColor else greenColor),
            ReportKpi(valueLabel, Formatters.formatMoney(totalVal, sym), blueColor),
          ),
          chartTitle = null,
          chartBars = emptyList(),
          columns = listOf("Código", "Producto", "Categoría", "Stock", valueLabel),
          columnWeights = listOf(0.9f, 1.8f, 1.1f, 0.8f, 1.1f),
          rows = products.map { p ->
            val v = (p.stock.coerceAtLeast(0.0) * unitValue(p).toDouble()).toLong()
            listOf(
              p.code,
              p.name,
              p.category,
              Formatters.formatQuantity(p.stock),
              Formatters.formatMoney(v, sym),
            )
          },
        )
      }

      ReportType.MOVEMENTS -> ReportPayload(
        type = type,
        config = config,
        fromMs = fromMs,
        toMs = toMs,
        kpis = listOf(
          ReportKpi("Total Movimientos", "${movementsInRange.size}", navyColor),
          ReportKpi("Entradas", "${movementsInRange.count { it.quantityDelta > 0 }}", greenColor),
          ReportKpi("Salidas", "${movementsInRange.count { it.quantityDelta < 0 }}", redColor),
        ),
        chartTitle = null,
        chartBars = emptyList(),
        columns = listOf("Fecha", "Producto", "Tipo", "Delta", "Motivo"),
        columnWeights = listOf(1.1f, 1.4f, 1.1f, 0.7f, 1.7f),
        rows = movementsInRange.map { m ->
          val sign = if (m.quantityDelta > 0) "+" else ""
          listOf(
            Formatters.formatDateTime(m.timestamp, df),
            m.productNameSnapshot,
            m.type.label,
            "$sign${Formatters.formatQuantity(m.quantityDelta)}",
            m.reason,
          )
        },
      )

      ReportType.CASH -> {
        val periodIn = cashInRange.filter { it.isIncome }.sumOf { it.amountCents }
        val periodOut = cashInRange.filter { !it.isIncome }.sumOf { it.amountCents }
        ReportPayload(
          type = type,
          config = config,
          fromMs = fromMs,
          toMs = toMs,
          kpis = listOf(
            ReportKpi("Efectivo Físico Actual", Formatters.formatMoney(cashSummaryAllTime.physicalCashBalanceCents, sym), if (cashSummaryAllTime.physicalCashBalanceCents >= 0L) greenColor else redColor),
            ReportKpi("Bancos / Transfermóvil", Formatters.formatMoney(cashSummaryAllTime.bankTransferBalanceCents, sym), blueColor),
            ReportKpi("Cobros Tarjeta (Actual)", Formatters.formatMoney(cashSummaryAllTime.cardBalanceCents, sym), navyColor),
            ReportKpi("Saldo Total Disponible", Formatters.formatMoney(cashSummaryAllTime.availableBalanceCents, sym), if (cashSummaryAllTime.availableBalanceCents >= 0L) greenColor else redColor),
            ReportKpi("Entradas Período", Formatters.formatMoney(periodIn, sym), greenColor),
            ReportKpi("Salidas Período", Formatters.formatMoney(periodOut, sym), redColor),
          ),
          chartTitle = "Saldo por Canal y Flujo del Período",
          chartBars = listOf(
            ReportChartBar("Efectivo Fís.", cashSummaryAllTime.physicalCashBalanceCents.coerceAtLeast(0L), greenColor),
            ReportChartBar("Bancos/TM", cashSummaryAllTime.bankTransferBalanceCents.coerceAtLeast(0L), blueColor),
            ReportChartBar("Entradas Per.", periodIn, navyColor),
            ReportChartBar("Salidas Per.", periodOut, redColor),
          ),
          columns = listOf("Fecha", "Tipo", "Canal", "Descripción", "Monto"),
          columnWeights = listOf(1.1f, 1.0f, 0.9f, 1.9f, 1.0f),
          rows = cashInRange.map { c ->
            val signed = if (c.isIncome) c.amountCents else -c.amountCents
            listOf(
              Formatters.formatDateTime(c.timestamp, df),
              c.type.label,
              c.paymentChannel,
              c.description,
              Formatters.formatMoney(signed, sym, includeSign = true),
            )
          },
          footnote = "Ventas del período: Efectivo ${Formatters.formatMoney(cashSalesInRange, sym)} | Transfermóvil ${Formatters.formatMoney(transfermovilSalesInRange, sym)} | Transferencia ${Formatters.formatMoney(transferSalesInRange, sym)}",
        )
      }

      ReportType.FINANCIAL_SUMMARY -> {
        val invVal = products.sumOf { (it.stock.coerceAtLeast(0.0) * unitValue(it).toDouble()).toLong() }
        ReportPayload(
          type = type,
          config = config,
          fromMs = fromMs,
          toMs = toMs,
          kpis = listOf(
            ReportKpi("Ventas del Período", Formatters.formatMoney(totalSales, sym), blueColor),
            ReportKpi("Compras del Período", Formatters.formatMoney(totalPurchases, sym), navyColor),
            ReportKpi("Gastos del Período", Formatters.formatMoney(totalExpenses, sym), redColor),
            ReportKpi("Ganancia Estimada", Formatters.formatMoney(netOperatingProfit, sym), if (netOperatingProfit >= 0) greenColor else redColor),
            ReportKpi("Efectivo Físico Caja", Formatters.formatMoney(cashSummaryAllTime.physicalCashBalanceCents, sym), if (cashSummaryAllTime.physicalCashBalanceCents >= 0L) greenColor else redColor),
            ReportKpi("Bancos / Transfermóvil", Formatters.formatMoney(cashSummaryAllTime.bankTransferBalanceCents, sym), blueColor),
            ReportKpi("Saldo Total Fondos", Formatters.formatMoney(cashSummaryAllTime.availableBalanceCents, sym), navyColor),
            ReportKpi("Cuentas por Pagar", Formatters.formatMoney(accountsPayableAll, sym), if (accountsPayableAll > 0L) redColor else greenColor),
          ),
          chartTitle = "Resumen Comparativo del Período",
          chartBars = listOf(
            ReportChartBar("Ventas", totalSales, blueColor),
            ReportChartBar("Compras", totalPurchases, navyColor),
            ReportChartBar("Gastos", totalExpenses, redColor),
            ReportChartBar("Ganancia", netOperatingProfit.coerceAtLeast(0L), greenColor),
          ),
          columns = listOf("Indicador", "Descripción", "Valor"),
          columnWeights = listOf(1.5f, 2.3f, 1.2f),
          rows = listOf(
            listOf("Ventas Facturadas", "${salesInRange.size} comprobantes emitidos", Formatters.formatMoney(totalSales, sym)),
            listOf("Costo de Ventas", "Costo de productos vendidos", Formatters.formatMoney(totalCogs, sym)),
            listOf("Ganancia Bruta", "Ventas - Costo de ventas", Formatters.formatMoney(grossProfit, sym)),
            listOf("Gastos Operativos", "${expensesInRange.size} egresos del período", Formatters.formatMoney(totalExpenses, sym)),
            listOf("Ganancia Estimada", "Ganancia bruta - Gastos operativos", Formatters.formatMoney(netOperatingProfit, sym)),
            listOf("Compras Registradas", "${purchasesInRange.size} compras a proveedores", Formatters.formatMoney(totalPurchases, sym)),
            listOf("Cuentas por Pagar", "Compras a crédito pendientes de liquidar", Formatters.formatMoney(accountsPayableAll, sym)),
            listOf("Efectivo Físico en Caja", "Saldo físico acumulado disponible en caja", Formatters.formatMoney(cashSummaryAllTime.physicalCashBalanceCents, sym)),
            listOf("Bancos / Transfermóvil", "Saldo acumulado en cuentas y Transfermóvil", Formatters.formatMoney(cashSummaryAllTime.bankTransferBalanceCents, sym)),
            listOf("Cobros con Tarjeta", "Saldo acumulado en canal tarjeta", Formatters.formatMoney(cashSummaryAllTime.cardBalanceCents, sym)),
            listOf("Total Fondos Disponibles", "Efectivo físico + bancos/Transfermóvil + tarjeta", Formatters.formatMoney(cashSummaryAllTime.availableBalanceCents, sym)),
            listOf(
              "Valor de Inventario",
              "${products.size} productos " + if (useCostValuation) "al costo promedio" else "a precio de venta",
              Formatters.formatMoney(invVal, sym),
            ),
          ),
        )
      }
    }
  }

  /** Informe PDF profesional de cierre de turno con estética de balances (KPIs, gráfico y tablas). */
  suspend fun generateShiftReportPdf(
    shift: WorkShiftEntity,
    config: BusinessConfigEntity,
    sales: List<SaleWithItems>,
    purchases: List<PurchaseWithItems>,
    expenses: List<ExpenseEntity>,
    cashMovements: List<CashMovementEntity>,
    inventoryMovements: List<InventoryMovementEntity>,
    products: List<ProductEntity> = emptyList(),
  ): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "pdfs").apply { mkdirs() }
    val outFile = File(dir, "Nexo_Balance_Turno_${shift.id}_${System.currentTimeMillis()}.pdf")

    val sym = config.currencySymbol
    val df = config.dateFormatPattern
    val json = runCatching { JSONObject(shift.summaryJson) }.getOrNull()
    val effectiveValuation = json?.optString("valuationMethod")?.takeIf { it.isNotBlank() }
      ?: config.inventoryValuationMethod
    val useSaleValuation = effectiveValuation != "COST_PRICE"
    val valuationDesc = if (useSaleValuation) "Impacto a precio de venta" else "Impacto al costo promedio"
    val productMap = products.associateBy { it.id }

    val shiftSales = sales.filter { it.sale.shiftId == shift.id }
    val shiftPurchases = purchases.filter { it.purchase.shiftId == shift.id }
    val shiftExpenses = expenses.filter { it.shiftId == shift.id }
    val shiftCash = cashMovements.filter { it.shiftId == shift.id }
    val shiftWriteOffs = inventoryMovements.filter { mv ->
      mv.quantityDelta < 0.0 && (
        (mv.referenceType == "CUADRE_TURNO" && mv.referenceId == shift.id) ||
          ((mv.type == com.example.data.local.MovementType.LOSS || mv.type == com.example.data.local.MovementType.DAMAGED) &&
            mv.timestamp >= shift.openedAt && (shift.closedAt == null || mv.timestamp <= shift.closedAt))
        )
    }

    val salesCash = json?.optLong("salesCashCents", -1L)?.takeIf { it >= 0L }
      ?: shiftSales.filter { it.sale.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.sale.totalCents }
    val salesTransfer = json?.optLong("salesTransferCents", -1L)?.takeIf { it >= 0L }
      ?: shiftSales.filter { it.sale.paymentMethod == PaymentMethod.TRANSFER.label }.sumOf { it.sale.totalCents }
    val salesTransfermovil = json?.optLong("salesTransfermovilCents", -1L)?.takeIf { it >= 0L }
      ?: shiftSales.filter { it.sale.paymentMethod == PaymentMethod.TRANSFERMOVIL.label }.sumOf { it.sale.totalCents }
    val salesCard = json?.optLong("salesCardCents", -1L)?.takeIf { it >= 0L }
      ?: shiftSales.filter { it.sale.paymentMethod == PaymentMethod.CARD.label }.sumOf { it.sale.totalCents }
    val manualIn = json?.optLong("manualInCents", -1L)?.takeIf { it >= 0L }
      ?: shiftCash.filter { it.type == CashMovementType.MANUAL_IN && it.paymentChannel == PaymentMethod.CASH.label }.sumOf { it.amountCents }
    val manualOut = json?.optLong("manualOutCents", -1L)?.takeIf { it >= 0L }
      ?: shiftCash.filter { it.type == CashMovementType.MANUAL_OUT && it.paymentChannel == PaymentMethod.CASH.label }.sumOf { it.amountCents }
    val expensesCash = json?.optLong("expensesCashCents", -1L)?.takeIf { it >= 0L }
      ?: shiftExpenses.filter { it.paymentMethod == PaymentMethod.CASH.label }.sumOf { it.amountCents }
    val expensesTotal = json?.optLong("expensesCents", -1L)?.takeIf { it >= 0L }
      ?: shiftExpenses.sumOf { it.amountCents }
    val purchaseCash = json?.optLong("purchasePaymentsCents", -1L)?.takeIf { it >= 0L }
      ?: shiftCash.filter { it.type == CashMovementType.PURCHASE_PAYMENT && it.paymentChannel == PaymentMethod.CASH.label }.sumOf { it.amountCents }
    val returnsCash = json?.optLong("returnsCashCents", -1L)?.takeIf { it >= 0L }
      ?: shiftCash.filter { it.type == CashMovementType.SALE_RETURN && it.paymentChannel == PaymentMethod.CASH.label }.sumOf { it.amountCents }
    val returnsTransfer = json?.optLong("returnsTransferCents", -1L)?.takeIf { it >= 0L }
      ?: shiftCash.filter {
        it.type == CashMovementType.SALE_RETURN && (
          it.paymentChannel == PaymentMethod.TRANSFER.label ||
            it.paymentChannel == PaymentMethod.TRANSFERMOVIL.label
          )
      }.sumOf { it.amountCents }
    val expectedCash = shift.expectedCashCents
      ?: (shift.openingCashCents + salesCash + manualIn - expensesCash - manualOut - purchaseCash - returnsCash)
    val countedCash = shift.countedCashCents ?: 0L
    val cashDiff = shift.differenceCents ?: (countedCash - expectedCash)

    val expectedTransfers = json?.optLong("transfersCents", salesTransfer + salesTransfermovil - returnsTransfer)
      ?: (salesTransfer + salesTransfermovil - returnsTransfer)
    val reportedTransfers = json?.optLong("reportedTransferCents", 0L) ?: 0L
    val transferDiff = json?.optLong("transferDifferenceCents", reportedTransfers - expectedTransfers)
      ?: (reportedTransfers - expectedTransfers)
    val computedWriteOffCents = shiftWriteOffs.sumOf { mv ->
      val unitVal = if (useSaleValuation) productMap[mv.productId]?.salePriceCents ?: mv.unitCostCents else mv.unitCostCents
      (-mv.quantityDelta * unitVal.toDouble()).toLong()
    }
    val writeOffCents = json?.optLong("writeOffCents", -1L)?.takeIf { it >= 0L } ?: computedWriteOffCents
    val stockDiffCents = json?.optLong("stockDifferenceCents", 0L) ?: 0L
    val totalDigital = salesTransfer + salesTransfermovil
    val totalCashOutflows = expensesCash + purchaseCash + manualOut + returnsCash
    val totalSalesAll = salesCash + totalDigital + salesCard

    val kpis = mutableListOf(
      ReportKpi("Fondo Inicial", Formatters.formatMoney(shift.openingCashCents, sym), navyColor),
      ReportKpi("Ventas Totales (${shiftSales.size})", Formatters.formatMoney(totalSalesAll, sym), blueColor),
      ReportKpi("Ventas en Efectivo", Formatters.formatMoney(salesCash, sym), greenColor),
      ReportKpi("Transf. / Transfermóvil", Formatters.formatMoney(totalDigital, sym), blueColor),
      ReportKpi("Salidas Efectivo (Gastos/Compras)", Formatters.formatMoney(totalCashOutflows, sym), redColor),
      ReportKpi("Efectivo Esperado", Formatters.formatMoney(expectedCash, sym), navyColor),
      ReportKpi("Efectivo Contado", Formatters.formatMoney(countedCash, sym), blueColor),
      ReportKpi(
        "Diferencia de Efectivo",
        Formatters.formatMoney(cashDiff, sym, includeSign = true),
        if (cashDiff < 0L) redColor else greenColor,
      ),
    )
    val excessUnitsStored = json?.optDouble("excessUnits", 0.0) ?: 0.0
    val cuadreEval = com.example.core.evaluateShiftCuadre(
      cashDiffCents = cashDiff,
      transferDiffCents = transferDiff,
      stockValueCents = stockDiffCents,
      valuationMethod = effectiveValuation,
      excessUnits = excessUnitsStored,
    )
    val isCompensated = (json?.optBoolean("isCompensated", false) == true) || cuadreEval.isCompensated
    if (writeOffCents != 0L || stockDiffCents != 0L) {
      val labelSuffix = if (useSaleValuation) "(P. venta)" else "(Costo)"
      kpis += ReportKpi(
        "Impacto Bajas / Inv. $labelSuffix",
        Formatters.formatMoney(if (stockDiffCents != 0L) stockDiffCents else -writeOffCents, sym, includeSign = true),
        if (isCompensated) greenColor else if (writeOffCents > 0L || stockDiffCents < 0L) redColor else greenColor,
      )
    }
    if (isCompensated || cashDiff != 0L || transferDiff != 0L || stockDiffCents != 0L) {
      kpis += ReportKpi(
        if (isCompensated) "Cuadre Compensado" else "Balance Neto Cuadre",
        if (isCompensated) "Cuadrado (${Formatters.formatMoney(cuadreEval.netBalanceCents, sym)})"
        else Formatters.formatMoney(cuadreEval.netBalanceCents, sym, includeSign = true),
        if (isCompensated || cuadreEval.netBalanceCents >= 0L) greenColor else redColor,
      )
    }

    val chartBars = listOf(
      ReportChartBar("V. Efectivo", salesCash, greenColor),
      ReportChartBar("Transf./TM", totalDigital, blueColor),
      ReportChartBar("Salidas Ef.", totalCashOutflows, redColor),
      ReportChartBar("Ef. Esperado", expectedCash.coerceAtLeast(0L), navyColor),
      ReportChartBar("Ef. Contado", countedCash.coerceAtLeast(0L), blueColor),
    )

    val doc = PdfDocument()
    var pageNumber = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var canvas = page.canvas

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textSize = 17f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val subWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(214, 228, 245)
      textSize = 9.5f
    }
    val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = navyColor
      textSize = 11.5f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = slateColor
      textSize = 8.5f
    }
    val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      textSize = 12.5f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(15, 23, 42)
      textSize = 8.5f
    }
    val boldCellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.rgb(15, 23, 42)
      textSize = 8.5f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val headerCellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textSize = 8.5f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = slateColor
      textSize = 8f
    }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val linePaint = Paint().apply {
      color = borderColor
      strokeWidth = 0.8f
    }
    val logoBitmap = decodeBrandLogo()

    fun drawShiftPageHeader(pCanvas: Canvas, pNum: Int) {
      bgPaint.color = navyColor
      pCanvas.drawRect(0f, 0f, pageWidth.toFloat(), 94f, bgPaint)
      var textLeft = margin
      if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
        val logoSize = 48f
        pCanvas.drawBitmap(logoBitmap, null, RectF(margin, 20f, margin + logoSize, 20f + logoSize), null)
        textLeft = margin + logoSize + 12f
      }
      pCanvas.drawText("${config.businessName.take(36)} (${config.currencyCode})", textLeft, 30f, titlePaint)
      pCanvas.drawText("Balance y Cierre de Turno #${shift.id}  •  Responsable: ${shift.username}", textLeft, 48f, subWhitePaint)
      val closedStr = shift.closedAt?.let { Formatters.formatDateTime(it, df) } ?: "En curso"
      pCanvas.drawText("Apertura: ${Formatters.formatDateTime(shift.openedAt, df)}   |   Cierre: $closedStr", textLeft, 65f, subWhitePaint)
      pCanvas.drawText("Generado: ${Formatters.formatDateTime(System.currentTimeMillis(), df)}", textLeft, 80f, subWhitePaint)

      pCanvas.drawText(
        "Nexo Contable • Balance interno de turno (no fiscal) • Pág. $pNum",
        margin,
        pageHeight - 24f,
        mutedPaint,
      )
    }

    var y = 112f
    fun ensureSpace(neededHeight: Float) {
      if (y + neededHeight > pageHeight - 48f) {
        doc.finishPage(page)
        pageNumber++
        page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        canvas = page.canvas
        drawShiftPageHeader(canvas, pageNumber)
        y = 112f
      }
    }

    fun drawStyledTable(
      sectionTitle: String,
      columns: List<String>,
      weights: List<Float>,
      rows: List<List<String>>,
      highlightLastRow: Boolean = false,
    ) {
      if (rows.isEmpty()) return
      ensureSpace(64f)
      canvas.drawText(sectionTitle, margin, y, sectionPaint)
      y += 10f

      val totalWeight = weights.sum().coerceAtLeast(1f)
      fun drawHdr() {
        bgPaint.color = blueColor
        canvas.drawRect(margin, y, pageWidth - margin, y + 22f, bgPaint)
        var x = margin + 6f
        columns.forEachIndexed { i, col ->
          val w = (weights.getOrElse(i) { 1f } / totalWeight) * (contentWidth - 12f)
          canvas.drawText(col.take(26), x, y + 14f, headerCellPaint)
          x += w
        }
        y += 24f
      }

      drawHdr()
      rows.forEachIndexed { idx, row ->
        if (y > pageHeight - 54f) {
          doc.finishPage(page)
          pageNumber++
          page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
          canvas = page.canvas
          drawShiftPageHeader(canvas, pageNumber)
          y = 112f
          canvas.drawText("$sectionTitle (cont.)", margin, y, sectionPaint)
          y += 10f
          drawHdr()
        }
        val isLast = highlightLastRow && idx == rows.lastIndex
        if (isLast) {
          bgPaint.color = Color.rgb(226, 236, 249)
          canvas.drawRect(margin, y - 2f, pageWidth - margin, y + 16f, bgPaint)
        } else if (idx % 2 == 1) {
          bgPaint.color = lightBgColor
          canvas.drawRect(margin, y - 2f, pageWidth - margin, y + 16f, bgPaint)
        }
        var x = margin + 6f
        val pToUse = if (isLast) boldCellPaint else cellPaint
        row.forEachIndexed { colIdx, cell ->
          val w = (weights.getOrElse(colIdx) { 1f } / totalWeight) * (contentWidth - 12f)
          val maxChars = ((w / 4.8f).toInt()).coerceAtLeast(6)
          canvas.drawText(cell.take(maxChars), x, y + 10f, pToUse)
          x += w
        }
        canvas.drawLine(margin, y + 16f, pageWidth - margin, y + 16f, linePaint)
        y += 18f
      }
      y += 14f
    }

    drawShiftPageHeader(canvas, pageNumber)

    // KPI Grid (2 columns)
    val colGap = 10f
    val cardW = (contentWidth - colGap) / 2f
    val cardH = 42f
    kpis.chunked(2).forEach { pair ->
      ensureSpace(cardH + 10f)
      pair.forEachIndexed { idx, kpi ->
        val left = margin + idx * (cardW + colGap)
        bgPaint.color = lightBgColor
        canvas.drawRoundRect(RectF(left, y, left + cardW, y + cardH), 6f, 6f, bgPaint)
        canvas.drawText(kpi.label, left + 10f, y + 14f, kpiLabelPaint)
        kpiValuePaint.color = kpi.colorHex
        canvas.drawText(kpi.value, left + 10f, y + 32f, kpiValuePaint)
      }
      y += cardH + 8f
    }
    y += 8f

    // Comparative Chart
    ensureSpace(138f)
    canvas.drawText("Comparativa Financiera del Turno", margin, y + 6f, sectionPaint)
    y += 16f
    val chartH = 108f
    bgPaint.color = Color.rgb(249, 251, 254)
    canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + chartH), 8f, 8f, bgPaint)
    val maxVal = chartBars.maxOf { kotlin.math.abs(it.amountCents) }.coerceAtLeast(1L)
    val slotW = (contentWidth - 24f) / chartBars.size
    val barW = (slotW * 0.52f).coerceAtMost(42f)
    val baseLineY = y + chartH - 24f
    val usableH = chartH - 42f
    chartBars.forEachIndexed { index, bar ->
      val cx = margin + 12f + slotW * index + slotW / 2f
      val ratio = kotlin.math.abs(bar.amountCents).toFloat() / maxVal.toFloat()
      val h = (ratio * usableH).coerceAtLeast(4f)
      bgPaint.color = bar.colorHex
      canvas.drawRoundRect(RectF(cx - barW / 2f, baseLineY - h, cx + barW / 2f, baseLineY), 4f, 4f, bgPaint)
      val lbl = bar.label.take(12)
      canvas.drawText(lbl, cx - (lbl.length * 2.1f), baseLineY + 13f, mutedPaint)
    }
    y += chartH + 18f

    // 1. Accounting Summary Table
    val summaryRows = mutableListOf(
      listOf("Fondo inicial de caja", "Efectivo asignado al abrir", Formatters.formatMoney(shift.openingCashCents, sym)),
      listOf("(+) Ventas en efectivo", "${shiftSales.count { it.sale.paymentMethod == PaymentMethod.CASH.label }} operaciones", Formatters.formatMoney(salesCash, sym)),
      listOf("(+) Entradas manuales caja", "Ingresos manuales en efectivo", Formatters.formatMoney(manualIn, sym)),
      listOf("(-) Gastos en efectivo", "Total gastos turno: ${Formatters.formatMoney(expensesTotal, sym)}", Formatters.formatMoney(expensesCash, sym)),
      listOf("(-) Compras en efectivo", "Pagos de mercancía en efectivo", Formatters.formatMoney(purchaseCash, sym)),
      listOf("(-) Salidas manuales caja", "Retiros manuales en efectivo", Formatters.formatMoney(manualOut, sym)),
    )
    if (returnsCash > 0L) {
      summaryRows += listOf("(-) Devoluciones en efectivo", "Reembolsos a clientes en efectivo", Formatters.formatMoney(returnsCash, sym))
    }
    summaryRows += listOf(
      listOf("(=) Efectivo esperado", "Saldo teórico en caja", Formatters.formatMoney(expectedCash, sym)),
      listOf("(=) Efectivo contado", "Conteo físico reportado", Formatters.formatMoney(countedCash, sym)),
      listOf(
        "(=) Diferencia efectivo",
        when {
          cashDiff == 0L -> "Cuadrado sin diferencia"
          cashDiff > 0L -> "Sobrante en caja"
          else -> "Faltante en caja"
        },
        Formatters.formatMoney(cashDiff, sym, includeSign = true),
      ),
    )
    if (totalDigital > 0L || reportedTransfers > 0L || returnsTransfer > 0L) {
      val devolSuffix = if (returnsTransfer > 0L) " | Devol. ${Formatters.formatMoney(returnsTransfer, sym)}" else ""
      summaryRows += listOf(
        "Transferencias / Transfermóvil",
        "Sistema ${Formatters.formatMoney(expectedTransfers, sym)} | Rep. ${Formatters.formatMoney(reportedTransfers, sym)}$devolSuffix",
        "Dif. ${Formatters.formatMoney(transferDiff, sym, includeSign = true)}",
      )
    }
    if (salesCard > 0L) {
      summaryRows += listOf("Ventas con Tarjeta", "Cobros registrados por tarjeta", Formatters.formatMoney(salesCard, sym))
    }
    if (writeOffCents != 0L || stockDiffCents != 0L) {
      summaryRows += listOf(
        "Bajas y ajuste inventario",
        valuationDesc,
        Formatters.formatMoney(if (stockDiffCents != 0L) stockDiffCents else -writeOffCents, sym, includeSign = true),
      )
    }
    if (isCompensated || cashDiff != 0L || transferDiff != 0L || stockDiffCents != 0L) {
      summaryRows += listOf(
        "(=) Balance neto del cuadre",
        if (isCompensated) "Cuadrado por compensación (dinero extra cubre faltante a p. venta)"
        else "Efectivo + transferencias + diferencia de inventario",
        Formatters.formatMoney(cuadreEval.netBalanceCents, sym, includeSign = true),
      )
    }
    drawStyledTable(
      sectionTitle = "Resumen Contable del Turno",
      columns = listOf("Concepto", "Detalle", "Monto"),
      weights = listOf(1.6f, 2.2f, 1.2f),
      rows = summaryRows,
      highlightLastRow = false,
    )

    // 2. Denominations Breakdown Table (if bill counter used)
    val denomArray = runCatching { JSONArray(shift.denominationBreakdownJson) }.getOrNull()
    if (denomArray != null && denomArray.length() > 0) {
      val denomRows = (0 until denomArray.length()).mapNotNull { idx ->
        val o = denomArray.optJSONObject(idx) ?: return@mapNotNull null
        val qty = o.optInt("qty", 0)
        if (qty <= 0) return@mapNotNull null
        val label = o.optString("label", "")
        val valCents = o.optLong("valueCents", 0L)
        listOf(label, "$qty", Formatters.formatMoney(valCents * qty.toLong(), sym))
      }
      if (denomRows.isNotEmpty()) {
        drawStyledTable(
          sectionTitle = "Arqueo de Billetes y Monedas",
          columns = listOf("Denominación", "Cantidad", "Subtotal"),
          weights = listOf(2.0f, 1.0f, 1.3f),
          rows = denomRows,
        )
      }
    }

    // 3. Detailed Operations Table (Sales, Expenses, Purchases, Write-offs)
    val opRows = mutableListOf<List<String>>()
    shiftSales.forEach { s ->
      opRows += listOf(
        Formatters.formatDateTime(s.sale.timestamp, df),
        "Venta ${s.sale.receiptNumber}",
        s.sale.paymentMethod,
        Formatters.formatMoney(s.sale.totalCents, sym, includeSign = true),
      )
    }
    shiftCash.filter { it.type == CashMovementType.SALE_RETURN }.forEach { ret ->
      opRows += listOf(
        Formatters.formatDateTime(ret.timestamp, df),
        ret.description,
        ret.paymentChannel,
        Formatters.formatMoney(-ret.amountCents, sym, includeSign = true),
      )
    }
    shiftExpenses.forEach { e ->
      opRows += listOf(
        Formatters.formatDate(e.expenseDate, df),
        "Gasto: ${e.concept}",
        e.paymentMethod,
        Formatters.formatMoney(-e.amountCents, sym, includeSign = true),
      )
    }
    shiftPurchases.forEach { p ->
      opRows += listOf(
        Formatters.formatDate(p.purchase.purchaseDate, df),
        "Compra ${p.purchase.invoiceNumber} (${p.purchase.supplierName})",
        p.purchase.paymentMethod,
        Formatters.formatMoney(-p.purchase.totalCents, sym, includeSign = true),
      )
    }
    shiftWriteOffs.forEach { m ->
      val unitVal = if (useSaleValuation) productMap[m.productId]?.salePriceCents ?: m.unitCostCents else m.unitCostCents
      val impact = (m.quantityDelta * unitVal.toDouble()).toLong()
      opRows += listOf(
        Formatters.formatDateTime(m.timestamp, df),
        "${m.productNameSnapshot} (${Formatters.formatQuantity(m.quantityDelta)})",
        m.reason,
        Formatters.formatMoney(impact, sym, includeSign = true),
      )
    }
    if (opRows.isNotEmpty()) {
      drawStyledTable(
        sectionTitle = "Movimientos y Operaciones del Turno",
        columns = listOf("Fecha", "Operación / Concepto", "Canal / Motivo", "Monto"),
        weights = listOf(1.1f, 1.9f, 1.2f, 1.0f),
        rows = opRows,
      )
    }

    val lowStockJson = json?.optJSONArray("lowStockProducts")
    if (lowStockJson != null && lowStockJson.length() > 0) {
      val lowRows = (0 until lowStockJson.length()).mapNotNull { idx ->
        val o = lowStockJson.optJSONObject(idx) ?: return@mapNotNull null
        val st = o.optDouble("stock", 0.0)
        listOf(
          o.optString("code", ""),
          o.optString("name", "") + if (st <= 0.0) " (Agotado)" else "",
          Formatters.formatQuantity(st),
          Formatters.formatQuantity(o.optDouble("minStock", 0.0)),
        )
      }
      if (lowRows.isNotEmpty()) {
        drawStyledTable(
          sectionTitle = "Productos con Stock Bajo Nuevo al Cierre",
          columns = listOf("Código", "Producto", "Stock", "Mínimo"),
          weights = listOf(1.0f, 2.2f, 0.9f, 0.9f),
          rows = lowRows,
        )
      }
    }

    if (shift.notes.isNotBlank()) {
      ensureSpace(32f)
      canvas.drawText("Observaciones del turno: ${shift.notes.take(92)}", margin, y, mutedPaint)
    }

    logoBitmap?.recycle()
    doc.finishPage(page)
    FileOutputStream(outFile).use { doc.writeTo(it) }
    doc.close()
    outFile
  }

  /** PDF sencillo de respaldo con soporte multipagina seguro. */
  suspend fun generateSimplePdf(title: String, lines: List<String>): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "pdfs").apply { mkdirs() }
    val out = File(dir, "Nexo_${title.lowercase().replace(' ', '_')}_${System.currentTimeMillis()}.pdf")
    val doc = PdfDocument()
    var pageNumber = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
    var canvas = page.canvas
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 16f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 23, 42); textSize = 11f }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = navyColor }
    val logoBitmap = decodeBrandLogo()
    canvas.drawRect(0f, 0f, pageWidth.toFloat(), 76f, bgPaint)
    var titleX = margin
    if (logoBitmap != null && logoBitmap.width > 0 && logoBitmap.height > 0) {
      val logoSize = 44f
      canvas.drawBitmap(logoBitmap, null, RectF(margin, 16f, margin + logoSize, 16f + logoSize), null)
      titleX = margin + logoSize + 12f
    }
    canvas.drawText(title, titleX, 44f, paint)
    var y = 100f
    lines.forEach { line ->
      if (y > pageHeight - 60f) {
        doc.finishPage(page)
        pageNumber += 1
        page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        canvas = page.canvas
        y = 60f
      }
      canvas.drawText(line.take(95), margin, y, body)
      y += 18f
    }
    doc.finishPage(page)
    FileOutputStream(out).use { doc.writeTo(it) }
    doc.close()
    logoBitmap?.recycle()
    out
  }

  /** Exporta un informe PDF con los productos activos con stock > 0 ordenados alfabéticamente. */
  suspend fun generateAvailableInventoryPdf(
    products: List<ProductEntity>,
    config: BusinessConfigEntity,
  ): File = withContext(Dispatchers.IO) {
    val sym = config.currencySymbol
    val useCost = config.inventoryValuationMethod == "COST_PRICE"
    val valuationLabel = if (useCost) "Costo promedio" else "Precio de venta"
    val available = products
      .filter { it.isActive && it.stock > 0.0 }
      .sortedBy { it.name.lowercase() }

    val totalUnits = available.sumOf { it.stock }
    val totalValCents = available.sumOf { p ->
      val unitVal = if (useCost) p.costPriceCents else p.salePriceCents
      (p.stock * unitVal.toDouble()).toLong()
    }

    val now = System.currentTimeMillis()
    val payload = ReportPayload(
      type = ReportType.INVENTORY,
      config = config,
      fromMs = now,
      toMs = now,
      kpis = listOf(
        ReportKpi("Productos Disponibles", "${available.size}", navyColor),
        ReportKpi("Unidades Totales", Formatters.formatQuantity(totalUnits), blueColor),
        ReportKpi("Valor Total ($valuationLabel)", Formatters.formatMoney(totalValCents, sym), greenColor),
      ),
      chartTitle = "Top Productos por Valor Disponible ($valuationLabel)",
      chartBars = available
        .sortedByDescending { p ->
          val unitVal = if (useCost) p.costPriceCents else p.salePriceCents
          (p.stock * unitVal.toDouble()).toLong()
        }
        .take(6)
        .map { p ->
          val unitVal = if (useCost) p.costPriceCents else p.salePriceCents
          ReportChartBar(p.name.take(12), (p.stock * unitVal.toDouble()).toLong(), blueColor)
        },
      columns = listOf("Código", "Producto", "Stock", "P. Unit.", "Total ($valuationLabel)"),
      columnWeights = listOf(1.0f, 2.2f, 0.9f, 1.1f, 1.2f),
      rows = available.map { p ->
        val unitVal = if (useCost) p.costPriceCents else p.salePriceCents
        val lineVal = (p.stock * unitVal.toDouble()).toLong()
        listOf(
          p.code,
          p.name,
          Formatters.formatQuantity(p.stock),
          Formatters.formatMoney(unitVal, sym),
          Formatters.formatMoney(lineVal, sym),
        )
      },
      footnote = "Solo productos activos con stock > 0 ordenados alfabéticamente • Criterio: $valuationLabel",
    )
    generateReportPdf(payload)
  }
}
