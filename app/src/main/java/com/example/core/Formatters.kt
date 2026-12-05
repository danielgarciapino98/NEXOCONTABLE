package com.example.core

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

enum class DashboardPeriod(val label: String) {
  DAY("Hoy"),
  WEEK("Semana"),
  MONTH("Mes"),
}

enum class ShiftCuadreStatus {
  EXACT,
  COMPENSATED,
  DISCREPANCY,
}

data class ShiftBalanceEvaluation(
  val cashDiffCents: Long,
  val transferDiffCents: Long,
  val moneyDiffCents: Long,
  val stockValueCents: Long,
  val netBalanceCents: Long,
  val status: ShiftCuadreStatus,
  val isBalanced: Boolean,
  val isCompensated: Boolean,
  val isStockEvaluatedAtSalePrice: Boolean,
)

fun evaluateShiftCuadre(
  cashDiffCents: Long,
  transferDiffCents: Long,
  stockValueCents: Long,
  valuationMethod: String,
  excessUnits: Double = 0.0,
): ShiftBalanceEvaluation {
  val moneyDiff = cashDiffCents + transferDiffCents
  val netBalance = moneyDiff + stockValueCents
  val atSalePrice = valuationMethod != "COST_PRICE"
  val hasMoneyDiff = cashDiffCents != 0L || transferDiffCents != 0L
  val isExact = !hasMoneyDiff && stockValueCents == 0L && abs(excessUnits) <= 0.0001
  val isCompensated = !isExact &&
    atSalePrice &&
    moneyDiff > 0L &&
    stockValueCents < 0L &&
    abs(netBalance) <= 1L &&
    excessUnits <= 0.0001
  val status = when {
    isExact -> ShiftCuadreStatus.EXACT
    isCompensated -> ShiftCuadreStatus.COMPENSATED
    else -> ShiftCuadreStatus.DISCREPANCY
  }
  return ShiftBalanceEvaluation(
    cashDiffCents = cashDiffCents,
    transferDiffCents = transferDiffCents,
    moneyDiffCents = moneyDiff,
    stockValueCents = stockValueCents,
    netBalanceCents = netBalance,
    status = status,
    isBalanced = isExact || isCompensated,
    isCompensated = isCompensated,
    isStockEvaluatedAtSalePrice = atSalePrice,
  )
}

data class CurrencyOption(
  val code: String,
  val symbol: String,
  val label: String,
)

val SUPPORTED_CURRENCIES = listOf(
  CurrencyOption("CUP", "CUP ", "Peso Cubano (CUP)"),
  CurrencyOption("USD", "$", "Dólar (USD $)"),
  CurrencyOption("EUR", "€", "Euro (EUR €)"),
  CurrencyOption("MXN", "$", "Peso Mexicano (MXN $)"),
  CurrencyOption("COP", "$", "Peso Colombiano (COP $)"),
  CurrencyOption("PEN", "S/", "Sol Peruano (PEN S/)"),
  CurrencyOption("ARS", "$", "Peso Argentino (ARS $)"),
  CurrencyOption("CLP", "$", "Peso Chileno (CLP $)"),
  CurrencyOption("GTQ", "Q", "Quetzal (GTQ Q)"),
  CurrencyOption("HNL", "L", "Lempira (HNL L)"),
  CurrencyOption("DOP", "RD$", "Peso Dominicano (DOP RD$)"),
  CurrencyOption("BOB", "Bs", "Boliviano (BOB Bs)"),
)

val DEFAULT_CUP_DENOMINATIONS: List<Long> = listOf(
  100L,       // 1
  300L,       // 3
  500L,       // 5
  1_000L,     // 10
  2_000L,     // 20
  5_000L,     // 50
  10_000L,    // 100
  20_000L,    // 200
  50_000L,    // 500
  100_000L,   // 1000
  200_000L,   // 2000
  500_000L,   // 5000
  1_000_000L, // 10000
  2_000_000L, // 20000
)

val SUPPORTED_DATE_FORMATS = listOf(
  "dd/MM/yyyy",
  "MM/dd/yyyy",
  "yyyy-MM-dd",
)

object Formatters {
  private const val MAX_MONEY_UNITS = 100_000_000_000.0

  private val moneyFormatSymbols = DecimalFormatSymbols(Locale.US).apply {
    groupingSeparator = ','
    decimalSeparator = '.'
  }

  fun formatMoney(cents: Long, symbol: String = "$", includeSign: Boolean = false): String {
    val negative = cents < 0
    val absUnits = if (cents == Long.MIN_VALUE) Long.MAX_VALUE / 100.0 else abs(cents) / 100.0
    val formatter = DecimalFormat("#,##0.00", moneyFormatSymbols)
    val formatted = formatter.format(absUnits)
    return when {
      negative -> "-$symbol$formatted"
      includeSign && cents > 0 -> "+$symbol$formatted"
      else -> "$symbol$formatted"
    }
  }

  fun parseMoneyToCents(input: String): Long? {
    val cleaned = input.trim().replace(",", ".")
    if (cleaned.isEmpty()) return null
    val parsed = cleaned.toDoubleOrNull() ?: return null
    if (!parsed.isFinite() || abs(parsed) > MAX_MONEY_UNITS) return null
    val centsDouble = parsed * 100.0
    if (!centsDouble.isFinite()) return null
    return centsDouble.roundToLong()
  }

  fun parseQuantity(input: String): Double? {
    val cleaned = input.trim().replace(",", ".")
    if (cleaned.isEmpty()) return null
    val parsed = cleaned.toDoubleOrNull() ?: return null
    if (!parsed.isFinite() || abs(parsed) > MAX_MONEY_UNITS) return null
    return parsed
  }

  fun centsToInputString(cents: Long): String {
    val units = cents / 100.0
    return String.format(Locale.US, "%.2f", units)
  }

  fun formatQuantity(qty: Double): String {
    if (!qty.isFinite()) return "0"
    val clamped = qty.coerceIn(-MAX_MONEY_UNITS, MAX_MONEY_UNITS)
    val rounded = clamped.roundToLong()
    return if (abs(clamped - rounded.toDouble()) < 0.0001) {
      rounded.toString()
    } else {
      String.format(Locale.US, "%.2f", clamped).trimEnd('0').trimEnd('.')
    }
  }

  fun formatDate(timestamp: Long, pattern: String = "dd/MM/yyyy"): String {
    val safePattern = if (pattern in SUPPORTED_DATE_FORMATS) pattern else "dd/MM/yyyy"
    return SimpleDateFormat(safePattern, Locale.getDefault()).format(Date(timestamp))
  }

  fun formatDateTime(timestamp: Long, pattern: String = "dd/MM/yyyy"): String {
    val safePattern = if (pattern in SUPPORTED_DATE_FORMATS) pattern else "dd/MM/yyyy"
    return SimpleDateFormat("$safePattern HH:mm", Locale.getDefault()).format(Date(timestamp))
  }

  /**
   * Adds exact calendar months (e.g. Nov 20 -> Dec 20; Jan 31 -> Feb 28/29 leap-year aware).
   */
  fun addCalendarMonths(timestampMs: Long, months: Int): Long {
    val cal = Calendar.getInstance()
    cal.timeInMillis = timestampMs
    cal.add(Calendar.MONTH, months)
    return cal.timeInMillis
  }

  /**
   * Adds calendar months while preserving the original anchor day of month (e.g. Jan 31 + 1m -> Feb 28/29,
   * +1m -> Mar 31 instead of drifting to Mar 28) across sequential multi-code renewals.
   */
  fun addCalendarMonthsWithAnchor(timestampMs: Long, months: Int, anchorDay: Int): Long {
    val cal = Calendar.getInstance()
    cal.timeInMillis = timestampMs
    cal.add(Calendar.MONTH, months)
    val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    cal.set(Calendar.DAY_OF_MONTH, anchorDay.coerceIn(1, maxDay))
    return cal.timeInMillis
  }

  fun startOfDay(timestamp: Long = System.currentTimeMillis()): Long {
    val cal = Calendar.getInstance()
    cal.timeInMillis = timestamp
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
  }

  fun endOfDay(timestamp: Long = System.currentTimeMillis()): Long {
    val cal = Calendar.getInstance()
    cal.timeInMillis = timestamp
    cal.set(Calendar.HOUR_OF_DAY, 23)
    cal.set(Calendar.MINUTE, 59)
    cal.set(Calendar.SECOND, 59)
    cal.set(Calendar.MILLISECOND, 999)
    return cal.timeInMillis
  }

  fun rangeForPeriod(period: DashboardPeriod, now: Long = System.currentTimeMillis()): Pair<Long, Long> {
    val cal = Calendar.getInstance()
    cal.timeInMillis = now
    val end = endOfDay(now)
    when (period) {
      DashboardPeriod.DAY -> {
        return startOfDay(now) to end
      }
      DashboardPeriod.WEEK -> {
        cal.set(Calendar.DAY_OF_WEEK, cal.firstDayOfWeek)
        return startOfDay(cal.timeInMillis) to end
      }
      DashboardPeriod.MONTH -> {
        cal.set(Calendar.DAY_OF_MONTH, 1)
        return startOfDay(cal.timeInMillis) to end
      }
    }
  }
}

object ProductMetadataCodec {
  val DEFAULT_UNITS = listOf("Unidad", "Kg", "Litro", "Caja", "Paquete", "Metro", "Docena")

  fun extractUnitAndDescription(rawDescription: String): Pair<String, String> {
    val trimmed = rawDescription.trim()
    if (!trimmed.startsWith("Unidad:", ignoreCase = true)) {
      return "Unidad" to trimmed
    }
    val afterPrefix = trimmed.substringAfter(":").trim()
    val sepIndex = afterPrefix.indexOf(" | ")
    return if (sepIndex >= 0) {
      val unit = afterPrefix.substring(0, sepIndex).trim().ifEmpty { "Unidad" }
      val notes = afterPrefix.substring(sepIndex + 3).trim()
      unit to notes
    } else {
      afterPrefix.ifEmpty { "Unidad" } to ""
    }
  }

  fun composeDescription(unit: String, notes: String): String {
    val cleanUnit = unit.trim().ifEmpty { "Unidad" }
    val cleanNotes = notes.trim()
    return when {
      cleanNotes.isEmpty() && cleanUnit.equals("Unidad", ignoreCase = true) -> ""
      cleanNotes.isEmpty() -> "Unidad: $cleanUnit"
      cleanUnit.equals("Unidad", ignoreCase = true) -> cleanNotes
      else -> "Unidad: $cleanUnit | $cleanNotes"
    }
  }
}
