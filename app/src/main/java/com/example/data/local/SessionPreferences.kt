package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.nexoDataStore by preferencesDataStore(name = "nexo_session_prefs")

enum class PrinterTextEncoding(val key: String, val label: String, val escTCode: Int) {
  PC858("PC858", "PC858 (Rec.)", 19),
  PC850("PC850", "PC850 (Esp.)", 2),
  WPC1252("WPC1252", "Windows-1252", 16),
  UTF8("UTF8", "UTF-8", -1),
  ASCII("ASCII", "ASCII sin tildes", 0);

  companion object {
    fun fromKey(raw: String?): PrinterTextEncoding {
      return entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: PC858
    }
  }
}

class SessionPreferences(private val context: Context) {
  private val keyLoggedInUser = stringPreferencesKey("logged_in_username")
  private val keyInstallationId = stringPreferencesKey("installation_id")
  private val keyMaxObservedTimeMs = longPreferencesKey("max_observed_time_ms")
  private val keyPrinterMac = stringPreferencesKey("ticket_printer_mac")
  private val keyPrinterPaperWidthMm = intPreferencesKey("printer_paper_width_mm")
  private val keyPrinterEncoding = stringPreferencesKey("printer_text_encoding")
  private val keySavedCategories = stringSetPreferencesKey("saved_product_categories")
  private val keyAlertedLowStockIds = stringSetPreferencesKey("alerted_low_stock_product_ids")

  val alertedLowStockProductIds: Flow<Set<Long>> = context.nexoDataStore.data.map { prefs ->
    prefs[keyAlertedLowStockIds].orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
  }

  suspend fun getAlertedLowStockProductIds(): Set<Long> = alertedLowStockProductIds.first()

  suspend fun setAlertedLowStockProductIds(ids: Set<Long>) {
    context.nexoDataStore.edit { prefs ->
      prefs[keyAlertedLowStockIds] = ids.map { it.toString() }.toSet()
    }
  }

  suspend fun clearAlertedLowStockProductIds(ids: Collection<Long>) {
    if (ids.isEmpty()) return
    val toRemove = ids.map { it.toString() }.toSet()
    context.nexoDataStore.edit { prefs ->
      val current = prefs[keyAlertedLowStockIds].orEmpty()
      val next = current - toRemove
      if (next != current) {
        prefs[keyAlertedLowStockIds] = next
      }
    }
  }

  val savedCategories: Flow<List<String>> = context.nexoDataStore.data.map { prefs ->
    val raw = prefs[keySavedCategories].orEmpty()
    (raw + "General")
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinctBy { it.lowercase() }
      .sortedBy { it.lowercase() }
  }

  suspend fun addSavedCategory(name: String) {
    val clean = name.trim()
    if (clean.isEmpty()) return
    context.nexoDataStore.edit { prefs ->
      val current = prefs[keySavedCategories].orEmpty()
      if (current.none { it.equals(clean, ignoreCase = true) }) {
        prefs[keySavedCategories] = current + clean
      }
    }
  }

  suspend fun renameSavedCategory(oldName: String, newName: String) {
    val cleanOld = oldName.trim()
    val cleanNew = newName.trim()
    if (cleanOld.isEmpty() || cleanNew.isEmpty()) return
    context.nexoDataStore.edit { prefs ->
      val current = prefs[keySavedCategories].orEmpty()
      val updated = current.filterNot { it.equals(cleanOld, ignoreCase = true) }.toMutableSet()
      if (updated.none { it.equals(cleanNew, ignoreCase = true) }) {
        updated.add(cleanNew)
      }
      prefs[keySavedCategories] = updated
    }
  }

  suspend fun removeSavedCategory(name: String) {
    val clean = name.trim()
    if (clean.isEmpty() || clean.equals("General", ignoreCase = true)) return
    context.nexoDataStore.edit { prefs ->
      val current = prefs[keySavedCategories].orEmpty()
      prefs[keySavedCategories] = current.filterNot { it.equals(clean, ignoreCase = true) }.toSet()
    }
  }

  val loggedInUsername: Flow<String?> = context.nexoDataStore.data.map { prefs ->
    prefs[keyLoggedInUser]?.takeIf { it.isNotBlank() }
  }

  val maxObservedTimeMs: Flow<Long> = context.nexoDataStore.data.map { prefs ->
    prefs[keyMaxObservedTimeMs] ?: 0L
  }

  suspend fun getMaxObservedTimestamp(): Long = maxObservedTimeMs.first()

  val ticketPrinterMac: Flow<String?> = context.nexoDataStore.data.map { prefs ->
    prefs[keyPrinterMac]?.takeIf { it.isNotBlank() }
  }

  suspend fun setTicketPrinterMac(mac: String?) {
    context.nexoDataStore.edit { prefs ->
      if (mac.isNullOrBlank()) {
        prefs.remove(keyPrinterMac)
      } else {
        prefs[keyPrinterMac] = mac
      }
    }
  }

  val printerPaperWidthMm: Flow<Int> = context.nexoDataStore.data.map { prefs ->
    val w = prefs[keyPrinterPaperWidthMm] ?: 58
    if (w >= 80) 80 else 58
  }

  suspend fun setPrinterPaperWidthMm(widthMm: Int) {
    val sanitized = if (widthMm >= 80) 80 else 58
    context.nexoDataStore.edit { prefs ->
      prefs[keyPrinterPaperWidthMm] = sanitized
    }
  }

  val printerEncoding: Flow<PrinterTextEncoding> = context.nexoDataStore.data.map { prefs ->
    PrinterTextEncoding.fromKey(prefs[keyPrinterEncoding])
  }

  suspend fun setPrinterEncoding(encoding: PrinterTextEncoding) {
    context.nexoDataStore.edit { prefs ->
      prefs[keyPrinterEncoding] = encoding.key
    }
  }

  suspend fun setLoggedInUser(username: String?) {
    context.nexoDataStore.edit { prefs ->
      if (username.isNullOrBlank()) {
        prefs.remove(keyLoggedInUser)
      } else {
        prefs[keyLoggedInUser] = username
      }
    }
  }

  suspend fun getOrCreateInstallationId(): String {
    val existing = context.nexoDataStore.data.first()[keyInstallationId]
    if (!existing.isNullOrBlank()) return existing
    val generated = "NX-" + UUID.randomUUID().toString().replace("-", "").take(10).uppercase()
    context.nexoDataStore.edit { prefs ->
      prefs[keyInstallationId] = generated
    }
    return generated
  }

  suspend fun recordObservedTimestamp(nowMs: Long = System.currentTimeMillis()): Long {
    var effective = nowMs
    context.nexoDataStore.edit { prefs ->
      val prev = prefs[keyMaxObservedTimeMs] ?: 0L
      effective = maxOf(prev, nowMs)
      if (effective > prev) {
        prefs[keyMaxObservedTimeMs] = effective
      }
    }
    return effective
  }
}
