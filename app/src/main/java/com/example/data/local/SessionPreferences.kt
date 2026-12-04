package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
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

data class AlertPrefsState(
  val seenOutOfStockIds: Set<Long> = emptySet(),
  val dismissedOutOfStockIds: Set<Long> = emptySet(),
  val seenLowStockAlertIds: Set<Long> = emptySet(),
  val dismissedLowStockAlertIds: Set<Long> = emptySet(),
  val seenLicenseTier: String? = null,
  val dismissedLicenseTier: String? = null,
  val notifiedOutOfStockIds: Set<Long> = emptySet(),
  val notifiedLowStockIds: Set<Long> = emptySet(),
  val notifiedLicenseTier: String? = null,
)

data class UpdateCheckPrefs(
  val lastCheckAtMs: Long = 0L,
  val lastEtag: String? = null,
  val notifiedVersionCode: Int = 0,
  val postponedVersionCode: Int = 0,
)

class SessionPreferences(private val context: Context) {
  private val keyLoggedInUser = stringPreferencesKey("logged_in_username")
  private val keyInstallationId = stringPreferencesKey("installation_id")
  private val keyMaxObservedTimeMs = longPreferencesKey("max_observed_time_ms")
  private val keyPrinterMac = stringPreferencesKey("ticket_printer_mac")
  private val keyPrinterPaperWidthMm = intPreferencesKey("printer_paper_width_mm")
  private val keyPrinterEncoding = stringPreferencesKey("printer_text_encoding")
  private val keySavedCategories = stringSetPreferencesKey("saved_product_categories")
  private val keyAlertedLowStockIds = stringSetPreferencesKey("alerted_low_stock_product_ids")
  private val keySystemNotificationsEnabled = booleanPreferencesKey("system_notifications_enabled")
  private val keyNotificationPermRequested = booleanPreferencesKey("notification_permission_requested")
  private val keySeenOutIds = stringSetPreferencesKey("seen_out_of_stock_ids")
  private val keyDismissedOutIds = stringSetPreferencesKey("dismissed_out_of_stock_ids")
  private val keySeenLowIds = stringSetPreferencesKey("seen_low_stock_alert_ids")
  private val keyDismissedLowIds = stringSetPreferencesKey("dismissed_low_stock_alert_ids")
  private val keySeenLicTier = stringPreferencesKey("seen_license_alert_tier")
  private val keyDismissedLicTier = stringPreferencesKey("dismissed_license_alert_tier")
  private val keyNotifiedOutIds = stringSetPreferencesKey("notified_out_of_stock_ids")
  private val keyNotifiedLowIds = stringSetPreferencesKey("notified_low_stock_ids")
  private val keyNotifiedLicTier = stringPreferencesKey("notified_license_alert_tier")
  private val keyLastUpdateCheckAtMs = longPreferencesKey("last_update_check_at_ms")
  private val keyLastUpdateEtag = stringPreferencesKey("last_update_etag")
  private val keyNotifiedUpdateVersionCode = intPreferencesKey("notified_update_version_code")
  private val keyPostponedUpdateVersionCode = intPreferencesKey("postponed_update_version_code")

  val alertedLowStockProductIds: Flow<Set<Long>> = context.nexoDataStore.data.map { prefs ->
    prefs[keyAlertedLowStockIds].orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
  }

  val systemNotificationsEnabled: Flow<Boolean> = context.nexoDataStore.data.map { prefs ->
    prefs[keySystemNotificationsEnabled] ?: true
  }

  val notificationPermissionRequested: Flow<Boolean> = context.nexoDataStore.data.map { prefs ->
    prefs[keyNotificationPermRequested] ?: false
  }

  val alertPrefsState: Flow<AlertPrefsState> = context.nexoDataStore.data.map { prefs ->
    AlertPrefsState(
      seenOutOfStockIds = prefs[keySeenOutIds].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
      dismissedOutOfStockIds = prefs[keyDismissedOutIds].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
      seenLowStockAlertIds = prefs[keySeenLowIds].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
      dismissedLowStockAlertIds = prefs[keyDismissedLowIds].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
      seenLicenseTier = prefs[keySeenLicTier]?.takeIf { it.isNotBlank() },
      dismissedLicenseTier = prefs[keyDismissedLicTier]?.takeIf { it.isNotBlank() },
      notifiedOutOfStockIds = prefs[keyNotifiedOutIds].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
      notifiedLowStockIds = prefs[keyNotifiedLowIds].orEmpty().mapNotNull { it.toLongOrNull() }.toSet(),
      notifiedLicenseTier = prefs[keyNotifiedLicTier]?.takeIf { it.isNotBlank() },
    )
  }

  suspend fun setSystemNotificationsEnabled(enabled: Boolean) {
    context.nexoDataStore.edit { prefs ->
      prefs[keySystemNotificationsEnabled] = enabled
    }
  }

  suspend fun setNotificationPermissionRequested() {
    context.nexoDataStore.edit { prefs ->
      prefs[keyNotificationPermRequested] = true
    }
  }

  suspend fun markAlertsSeen(outIds: Set<Long>, lowIds: Set<Long>, licenseTier: String?) {
    context.nexoDataStore.edit { prefs ->
      prefs[keySeenOutIds] = (prefs[keySeenOutIds].orEmpty() + outIds.map { it.toString() }).toSet()
      prefs[keySeenLowIds] = (prefs[keySeenLowIds].orEmpty() + lowIds.map { it.toString() }).toSet()
      if (!licenseTier.isNullOrBlank()) {
        prefs[keySeenLicTier] = licenseTier
      }
    }
  }

  suspend fun dismissOutOfStockAlerts(outIds: Set<Long>) {
    context.nexoDataStore.edit { prefs ->
      val strs = outIds.map { it.toString() }.toSet()
      prefs[keySeenOutIds] = (prefs[keySeenOutIds].orEmpty() + strs).toSet()
      prefs[keyDismissedOutIds] = (prefs[keyDismissedOutIds].orEmpty() + strs).toSet()
    }
  }

  suspend fun dismissLowStockAlerts(lowIds: Set<Long>) {
    context.nexoDataStore.edit { prefs ->
      val strs = lowIds.map { it.toString() }.toSet()
      prefs[keySeenLowIds] = (prefs[keySeenLowIds].orEmpty() + strs).toSet()
      prefs[keyDismissedLowIds] = (prefs[keyDismissedLowIds].orEmpty() + strs).toSet()
    }
  }

  suspend fun dismissLicenseAlert(licenseTier: String) {
    context.nexoDataStore.edit { prefs ->
      prefs[keySeenLicTier] = licenseTier
      prefs[keyDismissedLicTier] = licenseTier
    }
  }

  suspend fun dismissAllAlerts(outIds: Set<Long>, lowIds: Set<Long>, licenseTier: String?) {
    context.nexoDataStore.edit { prefs ->
      val outStrs = outIds.map { it.toString() }.toSet()
      val lowStrs = lowIds.map { it.toString() }.toSet()
      prefs[keySeenOutIds] = (prefs[keySeenOutIds].orEmpty() + outStrs).toSet()
      prefs[keyDismissedOutIds] = (prefs[keyDismissedOutIds].orEmpty() + outStrs).toSet()
      prefs[keySeenLowIds] = (prefs[keySeenLowIds].orEmpty() + lowStrs).toSet()
      prefs[keyDismissedLowIds] = (prefs[keyDismissedLowIds].orEmpty() + lowStrs).toSet()
      if (!licenseTier.isNullOrBlank()) {
        prefs[keySeenLicTier] = licenseTier
        prefs[keyDismissedLicTier] = licenseTier
      }
    }
  }

  suspend fun updateNotifiedAlertSnapshot(outIds: Set<Long>, lowIds: Set<Long>, licenseTier: String?) {
    context.nexoDataStore.edit { prefs ->
      prefs[keyNotifiedOutIds] = outIds.map { it.toString() }.toSet()
      prefs[keyNotifiedLowIds] = lowIds.map { it.toString() }.toSet()
      if (licenseTier.isNullOrBlank()) {
        prefs.remove(keyNotifiedLicTier)
      } else {
        prefs[keyNotifiedLicTier] = licenseTier
      }
    }
  }

  suspend fun pruneRecoveredAlertStates(
    activeOutIds: Set<Long>,
    activeLowIds: Set<Long>,
    activeLicenseTier: String?,
  ) {
    val activeOutStr = activeOutIds.map { it.toString() }.toSet()
    val activeLowStr = activeLowIds.map { it.toString() }.toSet()
    context.nexoDataStore.edit { prefs ->
      prefs[keySeenOutIds] = prefs[keySeenOutIds].orEmpty().intersect(activeOutStr)
      prefs[keyDismissedOutIds] = prefs[keyDismissedOutIds].orEmpty().intersect(activeOutStr)
      prefs[keyNotifiedOutIds] = prefs[keyNotifiedOutIds].orEmpty().intersect(activeOutStr)
      prefs[keySeenLowIds] = prefs[keySeenLowIds].orEmpty().intersect(activeLowStr)
      prefs[keyDismissedLowIds] = prefs[keyDismissedLowIds].orEmpty().intersect(activeLowStr)
      prefs[keyNotifiedLowIds] = prefs[keyNotifiedLowIds].orEmpty().intersect(activeLowStr)
      if (activeLicenseTier == null) {
        prefs.remove(keySeenLicTier)
        prefs.remove(keyDismissedLicTier)
        prefs.remove(keyNotifiedLicTier)
      }
    }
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
    raw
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

  val updateCheckPrefsFlow: Flow<UpdateCheckPrefs> = context.nexoDataStore.data.map { prefs ->
    UpdateCheckPrefs(
      lastCheckAtMs = prefs[keyLastUpdateCheckAtMs] ?: 0L,
      lastEtag = prefs[keyLastUpdateEtag]?.takeIf { it.isNotBlank() },
      notifiedVersionCode = prefs[keyNotifiedUpdateVersionCode] ?: 0,
      postponedVersionCode = prefs[keyPostponedUpdateVersionCode] ?: 0,
    )
  }

  suspend fun getUpdateCheckPrefs(): UpdateCheckPrefs = updateCheckPrefsFlow.first()

  suspend fun recordSuccessfulUpdateCheck(timestampMs: Long, etag: String?) {
    context.nexoDataStore.edit { prefs ->
      prefs[keyLastUpdateCheckAtMs] = timestampMs
      if (!etag.isNullOrBlank()) {
        prefs[keyLastUpdateEtag] = etag
      }
    }
  }

  suspend fun markUpdateVersionNotified(versionCode: Int) {
    context.nexoDataStore.edit { prefs ->
      prefs[keyNotifiedUpdateVersionCode] = versionCode
    }
  }

  suspend fun markUpdateVersionPostponed(versionCode: Int) {
    context.nexoDataStore.edit { prefs ->
      prefs[keyPostponedUpdateVersionCode] = versionCode
    }
  }
}
