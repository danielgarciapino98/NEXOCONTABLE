package com.example.core

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.security.SecureRandom
import java.util.Calendar

private val Context.licenseDataStore by preferencesDataStore(name = "nexo_license_prefs")

/** Estado de la reserva de códigos. Nunca contiene códigos completos. */
data class LicenseReserveState(
  val imported: Boolean = false,
  val totalCodes: Int = 0,
  val usedCount: Int = 0,
  val availableCount: Int = 0,
  val requestedNumber: Int? = null,
  val activatedAt: Long? = null,
  val expiresAt: Long? = null,
  val trialStartedAt: Long = 0L,
  val maxSeenTimestampMs: Long = 0L,
) {
  val hasAvailableCodes: Boolean get() = imported && availableCount > 0
}

/**
 * Bóveda local de licencias.
 *
 * - Valida códigos mediante hashes SHA-256 irreversibles (EmbeddedLicenseCodes), sin almacenar códigos en claro
 *   ni claves de respaldo en memoria.
 * - Soporta activación secuencial de múltiples códigos manteniendo el día ancla del mes calendario
 *   (por ejemplo, 12 códigos consecutivos = 1 año calendario exacto).
 * - Los números usados persisten en DataStore, separados de la base de datos comercial.
 */
class LicenseCodeVault(private val context: Context) {

  companion object {
    const val EXPECTED_CODES = 300
    const val TRIAL_DURATION_MS = 7L * 24L * 60L * 60L * 1000L

    private val KEY_USED = stringPreferencesKey("used_code_numbers")
    private val KEY_REQUESTED = intPreferencesKey("requested_code_number")
    private val KEY_ACTIVATED = longPreferencesKey("license_activated_at")
    private val KEY_EXPIRES = longPreferencesKey("license_expires_at")
    private val KEY_ANCHOR_DAY = intPreferencesKey("license_anchor_day")
    private val KEY_MAX_SEEN = longPreferencesKey("license_max_seen_ms")
    private val KEY_TRIAL = longPreferencesKey("license_trial_started_at")
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val mutex = Mutex()
  private val secureRandom = SecureRandom()

  private var reserveReady: Boolean = false
  private var usedNumbers: Set<Int> = emptySet()

  private val _state = MutableStateFlow(LicenseReserveState())
  val state: StateFlow<LicenseReserveState> = _state.asStateFlow()

  init {
    scope.launch { runCatching { load() } }
  }

  private suspend fun load() = withContext(Dispatchers.IO) {
    mutex.withLock {
      loadLocked()
    }
  }

  private suspend fun loadLocked() {
    val prefs = context.licenseDataStore.data.first()
    reserveReady = EmbeddedLicenseCodes.count() == EXPECTED_CODES
    usedNumbers = parseNumbers(prefs[KEY_USED])
    var trialStart = prefs[KEY_TRIAL] ?: 0L
    if (trialStart <= 0L) {
      trialStart = System.currentTimeMillis()
      context.licenseDataStore.edit { it[KEY_TRIAL] = trialStart }
    }
    publishStateLocked(
      imported = reserveReady,
      requested = prefs[KEY_REQUESTED],
      activatedAt = prefs[KEY_ACTIVATED],
      expiresAt = prefs[KEY_EXPIRES],
      trialStartedAt = trialStart,
      maxSeen = prefs[KEY_MAX_SEEN] ?: 0L,
    )
  }

  private fun publishStateLocked(
    imported: Boolean,
    requested: Int?,
    activatedAt: Long?,
    expiresAt: Long?,
    trialStartedAt: Long,
    maxSeen: Long,
  ) {
    val used = usedNumbers.count { it in 1..EXPECTED_CODES }
    _state.value = LicenseReserveState(
      imported = imported,
      totalCodes = if (imported) EXPECTED_CODES else 0,
      usedCount = used,
      availableCount = if (imported) EXPECTED_CODES - used else 0,
      requestedNumber = requested?.takeIf { it in 1..EXPECTED_CODES && it !in usedNumbers },
      activatedAt = activatedAt,
      expiresAt = expiresAt,
      trialStartedAt = trialStartedAt,
      maxSeenTimestampMs = maxSeen,
    )
  }

  private suspend fun prefsValue(key: Preferences.Key<Long>): Long? =
    context.licenseDataStore.data.first()[key]

  private suspend fun prefsValueInt(key: Preferences.Key<Int>): Int? =
    context.licenseDataStore.data.first()[key]

  /** Elige un número de línea aleatorio nunca usado. Devuelve solo el número. */
  suspend fun requestNextCode(): Result<Int> = withContext(Dispatchers.IO) {
    runCatching {
      mutex.withLock {
        if (!reserveReady) loadLocked()
        if (!reserveReady) throw IllegalStateException("La reserva de códigos no está disponible.")
        val available = (1..EXPECTED_CODES).filterNot { it in usedNumbers }
        if (available.isEmpty()) throw IllegalStateException("No quedan códigos disponibles. Comunica al propietario para que renueve la reserva.")
        val number = available[secureRandom.nextInt(available.size)]
        context.licenseDataStore.edit { it[KEY_REQUESTED] = number }
        publishStateLocked(
          imported = true,
          requested = number,
          activatedAt = prefsValue(KEY_ACTIVATED),
          expiresAt = prefsValue(KEY_EXPIRES),
          trialStartedAt = prefsValue(KEY_TRIAL) ?: 0L,
          maxSeen = prefsValue(KEY_MAX_SEEN) ?: 0L,
        )
        number
      }
    }
  }

  /**
   * Valida el código pegado contra el hash SHA-256 del número solicitado y suma 1 mes calendario exacto.
   * Si ya existe una licencia vigente, suma desde la fecha de vencimiento preservando el día ancla.
   */
  suspend fun activatePastedCode(number: Int, pasted: String): Result<Long> = withContext(Dispatchers.IO) {
    runCatching {
      mutex.withLock {
        if (!reserveReady) loadLocked()
        val requested = prefsValueInt(KEY_REQUESTED)
        if (requested == null || requested != number) {
          throw IllegalStateException("Solicita un número de código antes de activar.")
        }
        if (number !in 1..EXPECTED_CODES || number in usedNumbers) {
          throw IllegalStateException("Ese número de código ya fue utilizado en esta instalación.")
        }
        if (!reserveReady) throw IllegalStateException("No hay una reserva de códigos válida.")
        if (!EmbeddedLicenseCodes.matches(number, pasted)) {
          throw IllegalStateException("El código no corresponde al número solicitado. Verifica la línea indicada.")
        }

        val prefsSnapshot = context.licenseDataStore.data.first()
        val now = System.currentTimeMillis()
        val maxSeen = maxOf(prefsSnapshot[KEY_MAX_SEEN] ?: 0L, now)
        val currentExpiry = prefsSnapshot[KEY_EXPIRES]
        val isExtendingActive = currentExpiry != null && currentExpiry > maxSeen
        val base = if (isExtendingActive) currentExpiry else now
        val anchorDay = if (isExtendingActive) {
          prefsSnapshot[KEY_ANCHOR_DAY]?.takeIf { it in 1..31 } ?: dayOfMonth(base)
        } else {
          dayOfMonth(base)
        }
        val newExpiry = Formatters.addCalendarMonthsWithAnchor(base, 1, anchorDay)

        context.licenseDataStore.edit { prefs ->
          val updated = parseNumbers(prefs[KEY_USED]).toMutableSet()
          updated += number
          val arr = JSONArray()
          updated.sorted().forEach { arr.put(it) }
          prefs[KEY_USED] = arr.toString()
          prefs.remove(KEY_REQUESTED)
          prefs[KEY_ACTIVATED] = now
          prefs[KEY_EXPIRES] = newExpiry
          prefs[KEY_ANCHOR_DAY] = anchorDay
          prefs[KEY_MAX_SEEN] = maxSeen
        }
        usedNumbers = parseNumbers(context.licenseDataStore.data.first()[KEY_USED])
        publishStateLocked(
          imported = true,
          requested = null,
          activatedAt = now,
          expiresAt = newExpiry,
          trialStartedAt = prefsValue(KEY_TRIAL) ?: now,
          maxSeen = maxSeen,
        )
        newExpiry
      }
    }
  }

  private fun dayOfMonth(timestampMs: Long): Int {
    val cal = Calendar.getInstance()
    cal.timeInMillis = timestampMs
    return cal.get(Calendar.DAY_OF_MONTH)
  }

  fun recordObservedTime(nowMs: Long = System.currentTimeMillis()) {
    scope.launch {
      mutex.withLock {
        if (!reserveReady) loadLocked()
        val prev = prefsValue(KEY_MAX_SEEN) ?: 0L
        if (nowMs > prev) {
          context.licenseDataStore.edit { it[KEY_MAX_SEEN] = nowMs }
          publishStateLocked(
            imported = reserveReady,
            requested = prefsValueInt(KEY_REQUESTED),
            activatedAt = prefsValue(KEY_ACTIVATED),
            expiresAt = prefsValue(KEY_EXPIRES),
            trialStartedAt = prefsValue(KEY_TRIAL) ?: 0L,
            maxSeen = nowMs,
          )
        }
      }
    }
  }

  /** Mapa a la licencia que consume la UI. No expone códigos. */
  fun asLicenseStatus(nowMs: Long, businessName: String, deviceId: String): LicenseStatus {
    val s = _state.value
    val effectiveNow = maxOf(nowMs, s.maxSeenTimestampMs)
    val expires = s.expiresAt
    if (expires != null && expires > 0L) {
      return if (effectiveNow <= expires) {
        LicenseStatus.Active(
          payload = LicensePayload(
            version = 1,
            licenseId = "LIC-${(s.requestedNumber ?: s.usedCount).toString().padStart(3, '0')}",
            businessName = businessName,
            deviceId = deviceId,
            plan = "MONTHLY",
            months = 1,
            isMigration = false,
            issuedAt = s.activatedAt ?: nowMs,
            expiresAt = expires,
          ),
          activatedAt = s.activatedAt ?: nowMs,
          daysRemaining = ceilDays(expires - effectiveNow),
        )
      } else {
        LicenseStatus.Expired(
          activatedAt = s.activatedAt,
          expiredAt = expires,
          licenseId = null,
          wasTrial = false,
        )
      }
    }
    val trialStart = s.trialStartedAt.takeIf { it > 0L } ?: nowMs
    val trialEnd = trialStart + TRIAL_DURATION_MS
    return if (effectiveNow <= trialEnd) {
      LicenseStatus.Trial(
        startedAt = trialStart,
        expiresAt = trialEnd,
        daysRemaining = ceilDays(trialEnd - effectiveNow),
      )
    } else {
      LicenseStatus.Expired(
        activatedAt = null,
        expiredAt = trialEnd,
        licenseId = null,
        wasTrial = true,
      )
    }
  }

  private fun ceilDays(deltaMs: Long): Int =
    kotlin.math.ceil(deltaMs.toDouble() / 86_400_000.0).toInt().coerceAtLeast(1)

  private fun parseNumbers(raw: String?): Set<Int> {
    if (raw.isNullOrBlank()) return emptySet()
    return try {
      val arr = JSONArray(raw)
      (0 until arr.length()).map { arr.getInt(it) }.filter { it in 1..EXPECTED_CODES }.toSet()
    } catch (_: Exception) {
      emptySet()
    }
  }
}
