package com.example.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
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
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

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

data class ImportSummary(
  val linesRead: Int,
  val validCodes: Int,
  val invalidLines: Int,
  val duplicateNumbers: Int,
  val duplicateValues: Int,
)

class LicenseImportException(message: String, val summary: ImportSummary) : IllegalStateException(message)

/**
 * Bóveda local de licencias.
 *
 * - El archivo privado del propietario se importa una vez y se valida (300 líneas, 1..300, 16 caracteres alfanuméricos).
 * - Los códigos se guardan cifrados (AES/GCM con clave de Android Keystore cuando está disponible).
 * - La UI solo ve números de línea; nunca códigos completos.
 * - Los números usados persisten en DataStore, separados de la base de datos comercial.
 */
class LicenseCodeVault(private val context: Context) {

  companion object {
    const val EXPECTED_CODES = 300
    const val TRIAL_DURATION_MS = 7L * 24L * 60L * 60L * 1000L
    private const val KEY_ALIAS = "nexo_license_reserve_key_v1"
    private const val KEYSTORE = "AndroidKeyStore"
    private val LINE_REGEX = Regex("^\\s*(\\d{1,3})\\.\\s+([A-Za-z0-9]{16})\\s*$")

    private val KEY_ENCRYPTED = stringPreferencesKey("encrypted_reserve")
    private val KEY_USED = stringPreferencesKey("used_code_numbers")
    private val KEY_REQUESTED = intPreferencesKey("requested_code_number")
    private val KEY_ACTIVATED = longPreferencesKey("license_activated_at")
    private val KEY_EXPIRES = longPreferencesKey("license_expires_at")
    private val KEY_MAX_SEEN = longPreferencesKey("license_max_seen_ms")
    private val KEY_TRIAL = longPreferencesKey("license_trial_started_at")
    private val KEY_IMPORTED_AT = longPreferencesKey("license_imported_at")
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val mutex = Mutex()
  private val secureRandom = SecureRandom()

  private var codes: List<String> = emptyList()
  private var usedNumbers: Set<Int> = emptySet()
  private var encryptionKey: SecretKey? = null

  private val _state = MutableStateFlow(LicenseReserveState())
  val state: StateFlow<LicenseReserveState> = _state.asStateFlow()

  init {
    scope.launch { runCatching { load() } }
  }

  private suspend fun load() = withContext(Dispatchers.IO) {
    mutex.withLock {
      val prefs = context.licenseDataStore.data.first()
      val encrypted = prefs[KEY_ENCRYPTED]
      if (!encrypted.isNullOrBlank()) {
        try {
          codes = decrypt(encrypted).let { json ->
            val arr = JSONArray(json)
            List(arr.length()) { i -> arr.getString(i) }
          }
        } catch (_: Exception) {
          codes = emptyList()
        }
      }
      usedNumbers = parseNumbers(prefs[KEY_USED])
      if (codes.size != EXPECTED_CODES) {
        codes = emptyList()
        usedNumbers = emptySet()
      }
      var trialStart = prefs[KEY_TRIAL] ?: 0L
      if (trialStart <= 0L) {
        trialStart = System.currentTimeMillis()
        context.licenseDataStore.edit { it[KEY_TRIAL] = trialStart }
      }
      publishStateLocked(
        imported = codes.size == EXPECTED_CODES,
        requested = prefs[KEY_REQUESTED],
        activatedAt = prefs[KEY_ACTIVATED],
        expiresAt = prefs[KEY_EXPIRES],
        trialStartedAt = trialStart,
        maxSeen = prefs[KEY_MAX_SEEN] ?: 0L,
      )
    }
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

  /** Importa y valida el archivo privado. Devuelve solo contadores, nunca los códigos. */
  suspend fun importCodes(rawText: String): Result<ImportSummary> = withContext(Dispatchers.IO) {
    runCatching {
      val lines = rawText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
      val parsed = mutableListOf<Pair<Int, String>>()
      var invalid = 0
      lines.forEach { line ->
        val match = LINE_REGEX.matchEntire(line)
        if (match == null) {
          invalid++
        } else {
          parsed += match.groupValues[1].toInt() to match.groupValues[2].uppercase()
        }
      }

      val dupNumbers = parsed.groupingBy { it.first }.eachCount().count { it.value > 1 }
      val dupValues = parsed.groupingBy { it.second }.eachCount().count { it.value > 1 }
      val expectedNumbers = (1..EXPECTED_CODES).toSet()
      val actualNumbers = parsed.map { it.first }.toSet()
      val missing = expectedNumbers - actualNumbers
      val invalidNumbers = actualNumbers - expectedNumbers

      val summary = ImportSummary(
        linesRead = lines.size,
        validCodes = parsed.size - dupNumbers,
        invalidLines = invalid + invalidNumbers.size + missing.size,
        duplicateNumbers = dupNumbers,
        duplicateValues = dupValues,
      )

      if (lines.size != EXPECTED_CODES || parsed.size != EXPECTED_CODES ||
        invalid > 0 || dupNumbers > 0 || dupValues > 0 ||
        missing.isNotEmpty() || invalidNumbers.isNotEmpty()
      ) {
        throw LicenseImportException(buildImportErrorMessage(summary), summary)
      }

      val ordered = parsed.sortedBy { it.first }.map { it.second }
      val arr = JSONArray()
      ordered.forEach { arr.put(it) }
      val encrypted = encrypt(arr.toString())
      val now = System.currentTimeMillis()

      mutex.withLock {
        context.licenseDataStore.edit { prefs ->
          prefs[KEY_ENCRYPTED] = encrypted
          prefs[KEY_IMPORTED_AT] = now
          if (prefs[KEY_TRIAL] == null || prefs[KEY_TRIAL] == 0L) prefs[KEY_TRIAL] = now
          prefs.remove(KEY_REQUESTED)
          // Los números ya usados se conservan: reimportar no permite reutilizar códigos.
        }
        codes = ordered
        publishStateLocked(
          imported = true,
          requested = null,
          activatedAt = readPref(KEY_ACTIVATED),
          expiresAt = readPref(KEY_EXPIRES),
          trialStartedAt = prefsValue(KEY_TRIAL) ?: now,
          maxSeen = prefsValue(KEY_MAX_SEEN) ?: now,
        )
      }
      summary
    }
  }

  private suspend fun readPref(key: androidx.datastore.preferences.core.Preferences.Key<Long>): Long? =
    context.licenseDataStore.data.first()[key]

  private suspend fun prefsValue(key: androidx.datastore.preferences.core.Preferences.Key<Long>): Long? =
    context.licenseDataStore.data.first()[key]

  private fun buildImportErrorMessage(s: ImportSummary): String = when {
    s.linesRead != EXPECTED_CODES -> "El archivo debe contener exactamente $EXPECTED_CODES líneas (tiene ${s.linesRead})."
    s.invalidLines > 0 -> "El archivo tiene ${s.invalidLines} línea(s) inválida(s). Deben tener formato 'n. código' con 16 caracteres."
    s.duplicateNumbers > 0 -> "El archivo tiene números de línea repetidos."
    s.duplicateValues > 0 -> "El archivo tiene códigos repetidos."
    else -> "El archivo no es una reserva de códigos válida."
  }

  /** Elige un número de línea aleatorio nunca usado. Devuelve solo el número. */
  suspend fun requestNextCode(): Result<Int> = withContext(Dispatchers.IO) {
    runCatching {
      mutex.withLock {
        if (codes.size != EXPECTED_CODES) throw IllegalStateException("Primero importa el archivo de códigos.")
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

  /** Valida el código pegado contra la línea solicitada y activa un mes calendario. */
  suspend fun activatePastedCode(number: Int, pasted: String): Result<Long> = withContext(Dispatchers.IO) {
    runCatching {
      mutex.withLock {
        val requested = prefsValueInt(KEY_REQUESTED)
        if (requested == null || requested != number) {
          throw IllegalStateException("Solicita un número de código antes de activar.")
        }
        if (number !in 1..EXPECTED_CODES || number in usedNumbers) {
          throw IllegalStateException("Ese número de código ya fue utilizado en esta instalación.")
        }
        if (codes.size != EXPECTED_CODES) throw IllegalStateException("No hay una reserva de códigos válida.")
        val expected = codes[number - 1]
        val pastedHash = sha256(pasted.trim().uppercase())
        val expectedHash = sha256(expected)
        if (!MessageDigest.isEqual(pastedHash, expectedHash)) {
          throw IllegalStateException("El código no corresponde al número solicitado. Verifica la línea indicada.")
        }

        val now = System.currentTimeMillis()
        val currentExpiry = prefsValue(KEY_EXPIRES)
        val base = if (currentExpiry != null && currentExpiry > now) currentExpiry else now
        val newExpiry = Formatters.addCalendarMonths(base, 1)

        context.licenseDataStore.edit { prefs ->
          val updated = parseNumbers(prefs[KEY_USED]).toMutableSet()
          updated += number
          val arr = JSONArray()
          updated.sorted().forEach { arr.put(it) }
          prefs[KEY_USED] = arr.toString()
          prefs.remove(KEY_REQUESTED)
          prefs[KEY_ACTIVATED] = now
          prefs[KEY_EXPIRES] = newExpiry
          prefs[KEY_MAX_SEEN] = maxOf(prefs[KEY_MAX_SEEN] ?: 0L, now)
        }
        usedNumbers = parseNumbers(context.licenseDataStore.data.first()[KEY_USED])
        publishStateLocked(
          imported = true,
          requested = null,
          activatedAt = now,
          expiresAt = newExpiry,
          trialStartedAt = prefsValue(KEY_TRIAL) ?: now,
          maxSeen = now,
        )
        newExpiry
      }
    }
  }

  private suspend fun prefsValueInt(key: androidx.datastore.preferences.core.Preferences.Key<Int>): Int? =
    context.licenseDataStore.data.first()[key]

  fun recordObservedTime(nowMs: Long = System.currentTimeMillis()) {
    scope.launch {
      mutex.withLock {
        val prev = prefsValue(KEY_MAX_SEEN) ?: 0L
        if (nowMs > prev) {
          context.licenseDataStore.edit { it[KEY_MAX_SEEN] = nowMs }
          publishStateLocked(
            imported = codes.size == EXPECTED_CODES,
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

  private fun sha256(value: String): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(StandardCharsets.UTF_8))

  private fun getKey(): SecretKey {
    encryptionKey?.let { return it }
    val key = try {
      val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
      val existing = ks.getEntry(KEY_ALIAS, null)
      if (existing is KeyStore.SecretKeyEntry) {
        existing.secretKey
      } else {
        val spec = KeyGenParameterSpec.Builder(
          KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setKeySize(256)
          .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(spec)
        generator.generateKey()
      }
    } catch (_: Exception) {
      // Entornos sin AndroidKeyStore (tests JVM): clave solo en memoria.
      // En un dispositivo real siempre se usa Android Keystore.
      val bytes = ByteArray(32).also { secureRandom.nextBytes(it) }
      SecretKeySpec(bytes, "AES")
    }
    encryptionKey = key
    return key
  }

  private fun encrypt(plain: String): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, getKey())
    val iv = cipher.iv
    val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
    val combined = ByteArray(iv.size + encrypted.size)
    System.arraycopy(iv, 0, combined, 0, iv.size)
    System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
  }

  private fun decrypt(encoded: String): String {
    val combined = Base64.decode(encoded, Base64.NO_WRAP)
    val iv = combined.copyOfRange(0, 12)
    val encrypted = combined.copyOfRange(12, combined.size)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(128, iv))
    return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
  }
}
