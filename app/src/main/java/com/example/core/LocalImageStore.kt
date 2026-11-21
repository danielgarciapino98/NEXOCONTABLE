package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class LocalImageStore(private val context: Context) {

  private val productDir: File
    get() = File(context.filesDir, "product_images").apply { mkdirs() }

  private val qrDir: File
    get() = File(context.filesDir, "qr_images").apply { mkdirs() }

  private val cameraTempDir: File
    get() = File(context.cacheDir, "camera_temp").apply { mkdirs() }

  fun createTempCameraUri(): Pair<Uri, File> {
    val tempFile = File(cameraTempDir, "cap_${UUID.randomUUID()}.jpg")
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempFile)
    return uri to tempFile
  }

  /**
   * Copies and optimizes a product photo locally into app internal filesDir.
   */
  suspend fun saveProductImageFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: error("No se pudo leer la imagen seleccionada.")
      val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        ?: error("Formato de imagen no compatible.")

      val maxSide = 960
      val scaled = if (decoded.width > maxSide || decoded.height > maxSide) {
        val ratio = minOf(maxSide.toFloat() / decoded.width, maxSide.toFloat() / decoded.height)
        Bitmap.createScaledBitmap(
          decoded,
          (decoded.width * ratio).toInt().coerceAtLeast(1),
          (decoded.height * ratio).toInt().coerceAtLeast(1),
          true,
        )
      } else {
        decoded
      }

      val outFile = File(productDir, "prod_${UUID.randomUUID()}.jpg")
      FileOutputStream(outFile).use { fos ->
        scaled.compress(Bitmap.CompressFormat.JPEG, 84, fos)
      }
      if (scaled !== decoded) scaled.recycle()
      decoded.recycle()
      outFile.absolutePath
    }
  }

  suspend fun saveProductImageFromFile(tempFile: File): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val bytes = tempFile.readBytes()
      val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        ?: error("No se pudo procesar la fotografía tomada.")
      val maxSide = 960
      val scaled = if (decoded.width > maxSide || decoded.height > maxSide) {
        val ratio = minOf(maxSide.toFloat() / decoded.width, maxSide.toFloat() / decoded.height)
        Bitmap.createScaledBitmap(
          decoded,
          (decoded.width * ratio).toInt().coerceAtLeast(1),
          (decoded.height * ratio).toInt().coerceAtLeast(1),
          true,
        )
      } else {
        decoded
      }
      val outFile = File(productDir, "prod_${UUID.randomUUID()}.jpg")
      FileOutputStream(outFile).use { fos ->
        scaled.compress(Bitmap.CompressFormat.JPEG, 84, fos)
      }
      if (scaled !== decoded) scaled.recycle()
      decoded.recycle()
      tempFile.delete()
      outFile.absolutePath
    }
  }

  /**
   * Saves the original Transfermovil QR image verbatim without altering or regenerating QR data.
   */
  suspend fun saveOriginalQrImageFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: error("No se pudo leer la imagen del código QR.")
      val checkBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        ?: error("El archivo seleccionado no es una imagen válida.")
      checkBitmap.recycle()

      val outFile = File(qrDir, "qr_${UUID.randomUUID()}.img")
      FileOutputStream(outFile).use { fos ->
        fos.write(bytes)
      }
      outFile.absolutePath
    }
  }

  fun encodeFileToBase64(path: String?): String? {
    if (path.isNullOrBlank()) return null
    val f = File(path)
    if (!f.exists() || !f.isFile) return null
    return try {
      val bytes = f.readBytes()
      Base64.encodeToString(bytes, Base64.NO_WRAP)
    } catch (_: Exception) {
      null
    }
  }

  fun restoreProductImageFromBase64(base64: String?): String? {
    if (base64.isNullOrBlank()) return null
    return try {
      val bytes = Base64.decode(base64, Base64.NO_WRAP)
      val outFile = File(productDir, "prod_${UUID.randomUUID()}.jpg")
      outFile.writeBytes(bytes)
      outFile.absolutePath
    } catch (_: Exception) {
      null
    }
  }

  fun restoreQrImageFromBase64(base64: String?): String? {
    if (base64.isNullOrBlank()) return null
    return try {
      val bytes = Base64.decode(base64, Base64.NO_WRAP)
      val outFile = File(qrDir, "qr_${UUID.randomUUID()}.img")
      outFile.writeBytes(bytes)
      outFile.absolutePath
    } catch (_: Exception) {
      null
    }
  }

  fun decodeBitmap(path: String?): Bitmap? {
    if (path.isNullOrBlank()) return null
    val f = File(path)
    if (!f.exists()) return null
    return BitmapFactory.decodeFile(f.absolutePath)
  }

  fun bitmapToJpegBytes(bitmap: Bitmap): ByteArray {
    val bos = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, bos)
    return bos.toByteArray()
  }
}
