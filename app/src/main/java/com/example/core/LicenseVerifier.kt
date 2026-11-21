package com.example.core

import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import kotlin.math.ceil

/**
 * Offline Asymmetric License Verification Contract for Nexo Contable.
 *
 * SECURITY ARCHITECTURE (NO PRIVATE KEY IN APK):
 * - This APK embeds ONLY the X.509 ECDSA P-256 (secp256r1) Public Key.
 * - The Windows/Desktop License Administration Tool holds the corresponding ECDSA Private Key.
 * - Token Format: NEXO1.<base64UrlPayload>.<base64UrlDerSignature>
 * - Payload JSON schema:
 *   {
 *     "v": 1,
 *     "licenseId": "NX-2026-0001",
 *     "business": "Nombre del Negocio",
 *     "deviceId": "<installationId>",
 *     "plan": "MONTHLY",
 *     "months": 1,
 *     "migration": false,
 *     "issuedAt": 1760000000000,
 *     "expiresAt": 1762592000000
 *   }
 */
object LicenseContract {
  const val TOKEN_PREFIX = "NEXO1"
  const val TRIAL_DURATION_DAYS = 14L
  const val TRIAL_DURATION_MS = TRIAL_DURATION_DAYS * 24L * 60L * 60L * 1000L

  /**
   * Embedded ECDSA P-256 X.509 SubjectPublicKeyInfo (DER Base64).
   * NEVER store the private key inside this Android project or APK.
   */
  const val DEFAULT_PUBLIC_KEY_SPKI_BASE64 =
    "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEA5TTINO98AlHcMf5kxBCJJloMG9M1GrkIzlrRFvZ48u1H/AYcppg5hbq7dNABdGTYSibDtd9oFbpBFvJlLjaMw=="

  fun sha256Token(rawToken: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
      .digest(rawToken.trim().toByteArray(StandardCharsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }
}

data class LicensePayload(
  val version: Int,
  val licenseId: String,
  val businessName: String,
  val deviceId: String,
  val plan: String,
  val months: Int = 1,
  val isMigration: Boolean,
  val issuedAt: Long,
  val expiresAt: Long,
)

sealed interface LicenseStatus {
  val canWrite: Boolean
  val canReadAndExport: Boolean get() = true
  val renewalStatusLabel: String

  data class Trial(
    val startedAt: Long,
    val expiresAt: Long,
    val daysRemaining: Int,
  ) : LicenseStatus {
    override val canWrite: Boolean get() = true
    override val renewalStatusLabel: String
      get() = if (daysRemaining <= 5) "Próxima a vencer (evaluación)" else "Período de evaluación activo"
  }

  data class Active(
    val payload: LicensePayload,
    val activatedAt: Long,
    val daysRemaining: Int,
  ) : LicenseStatus {
    override val canWrite: Boolean get() = true
    override val renewalStatusLabel: String
      get() = if (daysRemaining <= 5) "Renovación recomendada pronto" else "Al día"
  }

  data class Expired(
    val activatedAt: Long?,
    val expiredAt: Long,
    val licenseId: String?,
    val wasTrial: Boolean,
  ) : LicenseStatus {
    override val canWrite: Boolean get() = false
    override val renewalStatusLabel: String get() = "Requiere renovación mensual"
  }
}

sealed interface LicenseValidationResult {
  data class Valid(val payload: LicensePayload) : LicenseValidationResult
  data class Invalid(val reason: String) : LicenseValidationResult
}

class LicenseVerifier(
  private val publicKeySpkiBase64: String = LicenseContract.DEFAULT_PUBLIC_KEY_SPKI_BASE64,
) {
  private fun loadPublicKey(): PublicKey {
    val decoded = Base64.decode(publicKeySpkiBase64, Base64.DEFAULT)
    val spec = X509EncodedKeySpec(decoded)
    return KeyFactory.getInstance("EC").generatePublic(spec)
  }

  fun verifyToken(
    rawToken: String,
    currentDeviceId: String,
    nowMs: Long = System.currentTimeMillis(),
  ): LicenseValidationResult {
    val parsed = verifySignatureAndDeviceOnly(rawToken, currentDeviceId)
    if (parsed is LicenseValidationResult.Invalid) return parsed
    val payload = (parsed as LicenseValidationResult.Valid).payload
    if (nowMs > payload.expiresAt) {
      return LicenseValidationResult.Invalid("Este código de licencia ya está vencido.")
    }
    return LicenseValidationResult.Valid(payload)
  }

  fun verifySignatureAndDeviceOnly(
    rawToken: String,
    currentDeviceId: String,
  ): LicenseValidationResult {
    val trimmed = rawToken.trim()
    val parts = trimmed.split(".")
    if (parts.size != 3 || parts[0] != LicenseContract.TOKEN_PREFIX) {
      return LicenseValidationResult.Invalid("Formato inválido. Debe comenzar con ${LicenseContract.TOKEN_PREFIX}.")
    }

    val payloadBytes: ByteArray
    val sigBytes: ByteArray
    try {
      payloadBytes = Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
      sigBytes = Base64.decode(parts[2], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    } catch (_: IllegalArgumentException) {
      return LicenseValidationResult.Invalid("El código contiene caracteres Base64URL inválidos.")
    }

    val signatureValid = try {
      val publicKey = loadPublicKey()
      val verifier = Signature.getInstance("SHA256withECDSA")
      verifier.initVerify(publicKey)
      verifier.update(payloadBytes)
      verifier.verify(sigBytes)
    } catch (_: Exception) {
      false
    }

    if (!signatureValid) {
      return LicenseValidationResult.Invalid("Firma digital inválida. Código no autorizado o alterado.")
    }

    val payload = try {
      val json = JSONObject(String(payloadBytes, StandardCharsets.UTF_8))
      val plan = json.optString("plan", "MONTHLY")
      val parsedMonths = if (json.has("months")) json.optInt("months", 0) else 0
      LicensePayload(
        version = json.optInt("v", 0),
        licenseId = json.getString("licenseId"),
        businessName = json.optString("business", ""),
        deviceId = json.getString("deviceId"),
        plan = plan,
        months = parsedMonths,
        isMigration = json.optBoolean("migration", false),
        issuedAt = json.getLong("issuedAt"),
        expiresAt = json.getLong("expiresAt"),
      )
    } catch (_: Exception) {
      return LicenseValidationResult.Invalid("El contenido de la licencia está dañado o incompleto.")
    }

    if (payload.version != 1 || payload.licenseId.isBlank()) {
      return LicenseValidationResult.Invalid("Versión o identificador de licencia incompatible.")
    }

    if (payload.deviceId != "*" && !payload.deviceId.equals(currentDeviceId, ignoreCase = true)) {
      return LicenseValidationResult.Invalid("Este código pertenece a otra instalación (${payload.deviceId}).")
    }

    if (payload.expiresAt <= payload.issuedAt) {
      return LicenseValidationResult.Invalid("Fechas de vigencia inconsistentes en la licencia.")
    }

    return LicenseValidationResult.Valid(payload)
  }

  /**
   * Computes exact calendar-month expiration upon activation:
   * - If renewing early while an active period is still valid (currentActiveExpiresAt > nowMs),
   *   extends from currentActiveExpiresAt so no paid time is lost.
   * - Otherwise (new activation or renewal after expiration), starts from nowMs.
   * - Uses exact calendar months when `payload.months > 0` or `MONTHLY` plan without custom day count.
   */
  fun computeActivationExpiration(
    payload: LicensePayload,
    nowMs: Long,
    currentActiveExpiresAt: Long?,
  ): Long {
    val baseStart = if (currentActiveExpiresAt != null && currentActiveExpiresAt > nowMs) {
      currentActiveExpiresAt
    } else {
      nowMs
    }
    return when {
      payload.months > 0 -> Formatters.addCalendarMonths(baseStart, payload.months)
      payload.plan.equals("MONTHLY", ignoreCase = true) -> {
        val rawSpanDays = ((payload.expiresAt - payload.issuedAt) / 86_400_000L)
        if (rawSpanDays in 28L..31L) {
          Formatters.addCalendarMonths(baseStart, 1)
        } else {
          baseStart + (payload.expiresAt - payload.issuedAt)
        }
      }
      else -> baseStart + (payload.expiresAt - payload.issuedAt)
    }
  }

  fun evaluateCurrentStatus(
    activeToken: String?,
    licenseActivatedAt: Long?,
    trialStartedAt: Long,
    currentDeviceId: String,
    nowMs: Long = System.currentTimeMillis(),
    licenseEffectiveExpiresAt: Long? = null,
    maxSeenTimestampMs: Long = 0L,
  ): LicenseStatus {
    val effectiveNow = maxOf(nowMs, maxSeenTimestampMs)

    if (!activeToken.isNullOrBlank()) {
      val verified = verifySignatureAndDeviceOnly(activeToken, currentDeviceId)
      if (verified is LicenseValidationResult.Valid) {
        val payload = verified.payload
        val resolvedExpiresAt = licenseEffectiveExpiresAt?.takeIf { it > 0L } ?: payload.expiresAt
        val resolvedPayload = if (resolvedExpiresAt != payload.expiresAt) {
          payload.copy(expiresAt = resolvedExpiresAt)
        } else {
          payload
        }
        return if (effectiveNow <= resolvedExpiresAt) {
          val remainingDays = ceil((resolvedExpiresAt - effectiveNow).toDouble() / 86_400_000.0).toInt().coerceAtLeast(1)
          LicenseStatus.Active(
            payload = resolvedPayload,
            activatedAt = licenseActivatedAt ?: payload.issuedAt,
            daysRemaining = remainingDays,
          )
        } else {
          LicenseStatus.Expired(
            activatedAt = licenseActivatedAt ?: payload.issuedAt,
            expiredAt = resolvedExpiresAt,
            licenseId = payload.licenseId,
            wasTrial = false,
          )
        }
      }
    }

    val trialEnd = trialStartedAt + LicenseContract.TRIAL_DURATION_MS
    return if (effectiveNow <= trialEnd) {
      val remainingDays = ceil((trialEnd - effectiveNow).toDouble() / 86_400_000.0).toInt().coerceAtLeast(1)
      LicenseStatus.Trial(
        startedAt = trialStartedAt,
        expiresAt = trialEnd,
        daysRemaining = remainingDays,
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
}
