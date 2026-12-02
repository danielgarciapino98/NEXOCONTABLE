package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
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

  suspend fun decodeEditableBitmapFromUri(uri: Uri, maxDim: Int = 1440): Result<Bitmap> = withContext(Dispatchers.IO) {
    runCatching {
      val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: error("No se pudo leer la imagen seleccionada.")
      val exifRot = runCatching {
        context.contentResolver.openInputStream(uri)?.use { ExifInterface(it) }?.let { exif ->
          when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
          }
        } ?: 0f
      }.getOrDefault(0f)
      decodeAndOrientBitmap(bytes, exifRot, maxDim)
    }
  }

  suspend fun decodeEditableBitmapFromFile(tempFile: File, maxDim: Int = 1440): Result<Bitmap> = withContext(Dispatchers.IO) {
    runCatching {
      val bytes = tempFile.readBytes()
      val exifRot = runCatching {
        val exif = ExifInterface(tempFile.absolutePath)
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
          ExifInterface.ORIENTATION_ROTATE_90 -> 90f
          ExifInterface.ORIENTATION_ROTATE_180 -> 180f
          ExifInterface.ORIENTATION_ROTATE_270 -> 270f
          else -> 0f
        }
      }.getOrDefault(0f)
      tempFile.delete()
      decodeAndOrientBitmap(bytes, exifRot, maxDim)
    }
  }

  private fun decodeAndOrientBitmap(bytes: ByteArray, rotationDeg: Float, maxDim: Int): Bitmap {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    var sampleSize = 1
    while (opts.outWidth / sampleSize > maxDim * 2 || opts.outHeight / sampleSize > maxDim * 2) {
      sampleSize *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
      ?: error("Formato de imagen no compatible.")
    val oriented = if (rotationDeg != 0f) {
      val matrix = Matrix().apply { postRotate(rotationDeg) }
      Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
        if (it !== raw) raw.recycle()
      }
    } else {
      raw
    }
    return if (oriented.width > maxDim || oriented.height > maxDim) {
      val ratio = minOf(maxDim.toFloat() / oriented.width, maxDim.toFloat() / oriented.height)
      Bitmap.createScaledBitmap(
        oriented,
        (oriented.width * ratio).toInt().coerceAtLeast(1),
        (oriented.height * ratio).toInt().coerceAtLeast(1),
        true,
      ).also { if (it !== oriented) oriented.recycle() }
    } else {
      oriented
    }
  }

  suspend fun saveCroppedProductBitmap(bitmap: Bitmap): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val maxSide = 960
      val scaled = if (bitmap.width > maxSide || bitmap.height > maxSide) {
        val ratio = minOf(maxSide.toFloat() / bitmap.width, maxSide.toFloat() / bitmap.height)
        Bitmap.createScaledBitmap(
          bitmap,
          (bitmap.width * ratio).toInt().coerceAtLeast(1),
          (bitmap.height * ratio).toInt().coerceAtLeast(1),
          true,
        )
      } else {
        bitmap
      }
      val outFile = File(productDir, "prod_${UUID.randomUUID()}.jpg")
      FileOutputStream(outFile).use { fos ->
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, fos)
      }
      if (scaled !== bitmap) scaled.recycle()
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

  fun readFileBytes(path: String?): ByteArray? {
    if (path.isNullOrBlank()) return null
    val f = File(path)
    if (!f.exists() || !f.isFile) return null
    return runCatching { f.readBytes() }.getOrNull()
  }

  fun saveProductImageBytes(bytes: ByteArray): String? {
    if (bytes.isEmpty()) return null
    return runCatching {
      val outFile = File(productDir, "prod_${UUID.randomUUID()}.jpg")
      outFile.writeBytes(bytes)
      outFile.absolutePath
    }.getOrNull()
  }

  fun saveQrImageBytes(bytes: ByteArray): String? {
    if (bytes.isEmpty()) return null
    return runCatching {
      val outFile = File(qrDir, "qr_${UUID.randomUUID()}.img")
      outFile.writeBytes(bytes)
      outFile.absolutePath
    }.getOrNull()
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
