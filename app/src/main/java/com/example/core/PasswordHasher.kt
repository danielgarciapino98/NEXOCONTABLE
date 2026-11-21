package com.example.core

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object PasswordHasher {
  private const val ITERATIONS = 120_000
  private const val KEY_LENGTH_BITS = 256
  private const val SALT_BYTES = 16
  private val random = SecureRandom()

  data class HashedPassword(
    val hashBase64: String,
    val saltBase64: String,
  )

  fun hash(password: String): HashedPassword {
    val salt = ByteArray(SALT_BYTES)
    random.nextBytes(salt)
    val hash = pbkdf2(password.toCharArray(), salt)
    return HashedPassword(
      hashBase64 = Base64.encodeToString(hash, Base64.NO_WRAP),
      saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
    )
  }

  fun verify(password: String, expectedHashBase64: String, saltBase64: String): Boolean {
    return try {
      val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
      val expected = Base64.decode(expectedHashBase64, Base64.NO_WRAP)
      val actual = pbkdf2(password.toCharArray(), salt)
      MessageDigest.isEqual(expected, actual)
    } catch (_: Exception) {
      false
    }
  }

  private fun pbkdf2(password: CharArray, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_LENGTH_BITS)
    return try {
      val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
      factory.generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
    }
  }
}
