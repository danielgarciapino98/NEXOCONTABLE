package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.nexoDataStore by preferencesDataStore(name = "nexo_session_prefs")

class SessionPreferences(private val context: Context) {
  private val keyLoggedInUser = stringPreferencesKey("logged_in_username")
  private val keyInstallationId = stringPreferencesKey("installation_id")
  private val keyMaxObservedTimeMs = longPreferencesKey("max_observed_time_ms")
  private val keyPrinterMac = stringPreferencesKey("ticket_printer_mac")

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
