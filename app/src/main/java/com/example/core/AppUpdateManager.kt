package com.example.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class RemoteApkRelease(
  val versionCode: Int,
  val versionName: String,
  val tagName: String,
  val releaseTitle: String,
  val releaseNotes: String,
  val apkUrl: String,
  val apkName: String,
  val expectedSizeBytes: Long,
  val expectedSha256: String?,
  val htmlUrl: String,
)

sealed interface UpdateFeedFetchResult {
  data class Found(val release: RemoteApkRelease, val etag: String?) : UpdateFeedFetchResult
  data class NotModified(val etag: String?) : UpdateFeedFetchResult
  data object NoPublishedRelease : UpdateFeedFetchResult
  data object RateLimited : UpdateFeedFetchResult
  data class NetworkError(val reason: String) : UpdateFeedFetchResult
}

sealed interface AppUpdateUiState {
  data object Idle : AppUpdateUiState
  data class Available(val release: RemoteApkRelease) : AppUpdateUiState
  data class Downloading(
    val release: RemoteApkRelease,
    val bytesDownloaded: Long,
    val totalBytes: Long,
  ) : AppUpdateUiState
  data class NeedsInstallPermission(
    val release: RemoteApkRelease,
    val apkFilePath: String,
  ) : AppUpdateUiState
  data class ReadyToInstall(
    val release: RemoteApkRelease,
    val apkFilePath: String,
  ) : AppUpdateUiState
  data class Error(
    val release: RemoteApkRelease,
    val message: String,
  ) : AppUpdateUiState
}

interface UpdateFeedClient {
  suspend fun fetchLatestRelease(etag: String?): UpdateFeedFetchResult
  suspend fun downloadFile(
    url: String,
    destinationFile: File,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
  ): DownloadStreamResult
}

data class DownloadStreamResult(
  val bytesDownloaded: Long,
  val totalExpectedBytes: Long,
  val sha256Hex: String,
)

class GitHubReleaseFeedClient : UpdateFeedClient {
  override suspend fun fetchLatestRelease(etag: String?): UpdateFeedFetchResult = withContext(Dispatchers.IO) {
    val apiResult = fetchFromGitHubApi(etag)
    when (apiResult) {
      is UpdateFeedFetchResult.Found,
      is UpdateFeedFetchResult.NotModified,
      is UpdateFeedFetchResult.NoPublishedRelease -> apiResult
      is UpdateFeedFetchResult.RateLimited,
      is UpdateFeedFetchResult.NetworkError -> {
        // Fallback a ruta web publica (sin limite de 60 req/h de api.github.com en IPs compartidas)
        fetchFromGitHubWebFallback() ?: apiResult
      }
    }
  }

  private fun fetchFromGitHubApi(etag: String?): UpdateFeedFetchResult {
    var conn: HttpURLConnection? = null
    return try {
      conn = (URL(AppUpdateManager.API_LATEST_URL).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 5_000
        readTimeout = 8_000
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "NexoContable-Android/${BuildConfig.VERSION_NAME}")
        if (!etag.isNullOrBlank()) {
          setRequestProperty("If-None-Match", etag)
        }
      }
      val code = conn.responseCode
      val newEtag = conn.getHeaderField("ETag")
      when (code) {
        HttpURLConnection.HTTP_OK -> {
          val body = conn.inputStream.bufferedReader().use { it.readText() }
          val parsed = AppUpdateManager.parseLatestReleaseJson(body)
          if (parsed != null) {
            UpdateFeedFetchResult.Found(parsed, newEtag)
          } else {
            UpdateFeedFetchResult.NoPublishedRelease
          }
        }
        HttpURLConnection.HTTP_NOT_MODIFIED -> UpdateFeedFetchResult.NotModified(newEtag ?: etag)
        HttpURLConnection.HTTP_NOT_FOUND -> UpdateFeedFetchResult.NoPublishedRelease
        HttpURLConnection.HTTP_FORBIDDEN, 429 -> UpdateFeedFetchResult.RateLimited
        else -> UpdateFeedFetchResult.NetworkError("HTTP $code")
      }
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      UpdateFeedFetchResult.NetworkError(e.message ?: "Error de red")
    } finally {
      conn?.disconnect()
    }
  }

  private fun fetchFromGitHubWebFallback(): UpdateFeedFetchResult? {
    var conn: HttpURLConnection? = null
    return try {
      // Sigue la redireccion HTTP 302 de /releases/latest hacia /releases/tag/<TAG>
      conn = (URL(AppUpdateManager.WEB_LATEST_URL).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        instanceFollowRedirects = false
        connectTimeout = 5_000
        readTimeout = 8_000
        setRequestProperty("User-Agent", "NexoContable-Android/${BuildConfig.VERSION_NAME}")
      }
      val code = conn.responseCode
      val location = conn.getHeaderField("Location").orEmpty()
      if (code !in 300..399 || !location.contains("/releases/tag/")) {
        return if (code == HttpURLConnection.HTTP_NOT_FOUND) UpdateFeedFetchResult.NoPublishedRelease else null
      }
      val tag = location.substringAfter("/releases/tag/").substringBefore("?").substringBefore("#").trim()
      if (tag.isBlank()) return null

      val releasePageUrl = "https://github.com/${AppUpdateManager.GITHUB_OWNER}/${AppUpdateManager.GITHUB_REPO}/releases/tag/$tag"
      val expandedAssetsUrl = "https://github.com/${AppUpdateManager.GITHUB_OWNER}/${AppUpdateManager.GITHUB_REPO}/releases/expanded_assets/$tag"

      val expandedHtml = fetchSmallText(expandedAssetsUrl) ?: return null
      val releaseHtml = fetchSmallText(releasePageUrl).orEmpty()
      val parsed = AppUpdateManager.parseWebReleaseHtml(tag, releaseHtml, expandedHtml, releasePageUrl)
        ?: return UpdateFeedFetchResult.NoPublishedRelease
      UpdateFeedFetchResult.Found(parsed, etag = null)
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      null
    } finally {
      conn?.disconnect()
    }
  }

  private fun fetchSmallText(urlStr: String): String? {
    var conn: HttpURLConnection? = null
    return try {
      conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        instanceFollowRedirects = true
        connectTimeout = 5_000
        readTimeout = 8_000
        setRequestProperty("User-Agent", "NexoContable-Android/${BuildConfig.VERSION_NAME}")
      }
      if (conn.responseCode == HttpURLConnection.HTTP_OK) {
        conn.inputStream.bufferedReader().use { it.readText() }
      } else {
        null
      }
    } finally {
      conn?.disconnect()
    }
  }

  override suspend fun downloadFile(
    url: String,
    destinationFile: File,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
  ): DownloadStreamResult = withContext(Dispatchers.IO) {
    var currentUrl = url
    var redirects = 0
    var conn: HttpURLConnection? = null
    try {
      while (true) {
        currentCoroutineContext().ensureActive()
        conn?.disconnect()
        conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          instanceFollowRedirects = false
          connectTimeout = 10_000
          readTimeout = 30_000
          setRequestProperty("User-Agent", "NexoContable-Android/${BuildConfig.VERSION_NAME}")
        }
        val code = conn.responseCode
        if (code in 300..399) {
          val location = conn.getHeaderField("Location")
            ?: throw IllegalStateException("Redirección de descarga vacía")
          currentUrl = URL(URL(currentUrl), location).toString()
          redirects++
          if (redirects > 6) throw IllegalStateException("Demasiadas redirecciones al descargar")
          continue
        }
        if (code != HttpURLConnection.HTTP_OK) {
          throw IllegalStateException("Error HTTP $code al descargar actualización")
        }
        break
      }

      val totalBytes = conn.contentLengthLong
      val digest = MessageDigest.getInstance("SHA-256")
      val buffer = ByteArray(16 * 1024)
      var downloaded = 0L

      conn.inputStream.use { input ->
        FileOutputStream(destinationFile).use { output ->
          while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            downloaded += read
            onProgress(downloaded, totalBytes)
          }
          output.fd.sync()
        }
      }

      val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
      DownloadStreamResult(
        bytesDownloaded = downloaded,
        totalExpectedBytes = totalBytes,
        sha256Hex = shaHex,
      )
    } finally {
      conn?.disconnect()
    }
  }
}

class AppUpdateManager(
  private val feedClient: UpdateFeedClient = GitHubReleaseFeedClient(),
  private val apkPackageValidator: (Context, File, String, Long) -> Unit = Companion::verifyDownloadedApkPackage,
  private val networkChecker: (Context) -> Boolean = Companion::isNetworkAvailable,
) {
  fun hasNetwork(context: Context): Boolean = networkChecker(context)

  suspend fun checkForUpdate(
    currentVersionCode: Int,
    lastCheckAtMs: Long,
    lastEtag: String?,
    nowMs: Long = System.currentTimeMillis(),
    forceCheck: Boolean = false,
    checkIntervalMs: Long = RECHECK_INTERVAL_MS,
  ): CheckOutcome {
    if (!forceCheck && lastCheckAtMs > 0L && (nowMs - lastCheckAtMs) < checkIntervalMs) {
      return CheckOutcome.SkippedCooldown
    }
    return when (val result = feedClient.fetchLatestRelease(if (forceCheck) null else lastEtag)) {
      is UpdateFeedFetchResult.Found -> {
        val release = result.release
        if (release.versionCode > currentVersionCode) {
          CheckOutcome.UpdateAvailable(release, result.etag, nowMs)
        } else {
          CheckOutcome.UpToDate(result.etag, nowMs)
        }
      }
      is UpdateFeedFetchResult.NotModified -> CheckOutcome.UpToDate(result.etag ?: lastEtag, nowMs)
      is UpdateFeedFetchResult.NoPublishedRelease -> CheckOutcome.UpToDate(lastEtag, nowMs)
      is UpdateFeedFetchResult.RateLimited -> CheckOutcome.FailedSilently("Límite temporal de GitHub")
      is UpdateFeedFetchResult.NetworkError -> CheckOutcome.FailedSilently(result.reason)
    }
  }

  sealed interface CheckOutcome {
    data object SkippedCooldown : CheckOutcome
    data class UpToDate(val etag: String?, val checkedAtMs: Long) : CheckOutcome
    data class UpdateAvailable(val release: RemoteApkRelease, val etag: String?, val checkedAtMs: Long) : CheckOutcome
    data class FailedSilently(val reason: String) : CheckOutcome
  }

  suspend fun downloadAndVerifyApk(
    context: Context,
    release: RemoteApkRelease,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      val updatesDir = File(context.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }
      updatesDir.listFiles()?.forEach { old ->
        if (old.isFile) runCatching { old.delete() }
      }
      val tempFile = File(updatesDir, "nexocontable-update-v${release.versionCode}.apk.tmp")
      val finalFile = File(updatesDir, "nexocontable-update-v${release.versionCode}.apk")

      val streamResult = try {
        feedClient.downloadFile(release.apkUrl, tempFile, onProgress)
      } catch (e: Exception) {
        runCatching { tempFile.delete() }
        throw e
      }

      if (!tempFile.exists() || streamResult.bytesDownloaded <= 0L) {
        runCatching { tempFile.delete() }
        throw IllegalStateException("El archivo descargado está vacío.")
      }
      if (release.expectedSizeBytes > 0L && tempFile.length() != release.expectedSizeBytes) {
        runCatching { tempFile.delete() }
        throw IllegalStateException("La descarga quedó incompleta (${tempFile.length()} de ${release.expectedSizeBytes} bytes).")
      }
      if (streamResult.totalExpectedBytes > 0L && tempFile.length() != streamResult.totalExpectedBytes) {
        runCatching { tempFile.delete() }
        throw IllegalStateException("La descarga no coincide con el tamaño enviado por el servidor.")
      }
      if (!hasZipApkMagicHeader(tempFile)) {
        runCatching { tempFile.delete() }
        throw IllegalStateException("El archivo descargado no es un APK válido.")
      }
      val expectedHash = release.expectedSha256?.trim()?.lowercase()?.takeIf { it.length == 64 }
      if (expectedHash != null && streamResult.sha256Hex.lowercase() != expectedHash) {
        runCatching { tempFile.delete() }
        throw IllegalStateException("Error de verificación SHA-256 del APK descargado.")
      }

      if (finalFile.exists()) finalFile.delete()
      if (!tempFile.renameTo(finalFile)) {
        tempFile.copyTo(finalFile, overwrite = true)
        tempFile.delete()
      }

      apkPackageValidator(
        context,
        finalFile,
        context.packageName,
        release.versionCode.toLong(),
      )
      finalFile
    }
  }

  companion object {
    const val GITHUB_OWNER = "danielgarciapino98"
    const val GITHUB_REPO = "Nexocontable_descargas"
    const val API_LATEST_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val WEB_LATEST_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val RECHECK_INTERVAL_MS = 30L * 60L * 1000L
    const val UPDATES_SUBDIR = "updates"

    fun isNetworkAvailable(context: Context): Boolean {
      return runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
          ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
          (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
      }.getOrDefault(false)
    }

    fun canInstallUnknownApps(context: Context): Boolean {
      return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
      } else {
        true
      }
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent {
      return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(
          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
          Uri.parse("package:${context.packageName}"),
        ).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      } else {
        Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      }
    }

    fun createInstallApkIntent(context: Context, apkFile: File): Intent {
      val contentUri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        apkFile,
      )
      return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(contentUri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }

    fun hasZipApkMagicHeader(file: File): Boolean {
      return runCatching {
        file.inputStream().use { input ->
          val header = ByteArray(4)
          val read = input.read(header)
          read == 4 &&
            header[0] == 0x50.toByte() && // 'P'
            header[1] == 0x4B.toByte() && // 'K'
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
        }
      }.getOrDefault(false)
    }

    fun verifyDownloadedApkPackage(
      context: Context,
      apkFile: File,
      expectedPackageName: String,
      minVersionCode: Long,
    ) {
      val pm = context.packageManager
      val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0L))
      } else {
        @Suppress("DEPRECATION")
        pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
      } ?: run {
        runCatching { apkFile.delete() }
        throw IllegalStateException("No se pudo leer el paquete APK descargado.")
      }

      if (pkgInfo.packageName != expectedPackageName) {
        runCatching { apkFile.delete() }
        throw IllegalStateException("El APK descargado pertenece a otro paquete (${pkgInfo.packageName}).")
      }
      val apkVersionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
      if (apkVersionCode < minVersionCode) {
        runCatching { apkFile.delete() }
        throw IllegalStateException("La versión del APK ($apkVersionCode) es inferior a la anunciada ($minVersionCode).")
      }
    }

    fun parseVersionCode(tagName: String, releaseName: String, body: String): Int? {
      val bodyRegex = Regex("""(?i)(?:versionCode|version_code|c[oó]digo\s+de\s+versi[oó]n)\s*[:=]\s*(\d+)""")
      bodyRegex.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }

      val tagRegex = Regex("""(?:^|[^0-9])v?(\d+)(?:[.\-_a-zA-Z]|$)""")
      tagRegex.find(tagName.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
      tagRegex.find(releaseName.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
      return null
    }

    fun parseLatestReleaseJson(jsonText: String): RemoteApkRelease? {
      return runCatching {
        val obj = JSONObject(jsonText)
        if (obj.optBoolean("draft", false)) return null
        val tagName = obj.optString("tag_name").trim()
        val title = obj.optString("name").trim().ifBlank { tagName }
        val body = obj.optString("body").trim()
        val htmlUrl = obj.optString("html_url").trim().ifBlank { WEB_LATEST_URL }
        val versionCode = parseVersionCode(tagName, title, body) ?: return null

        val assets = obj.optJSONArray("assets") ?: return null
        var chosenApkUrl = ""
        var chosenApkName = ""
        var chosenSize = -1L
        var chosenSha256: String? = null

        for (i in 0 until assets.length()) {
          val asset = assets.optJSONObject(i) ?: continue
          val name = asset.optString("name").trim()
          if (!name.endsWith(".apk", ignoreCase = true)) continue
          val url = asset.optString("browser_download_url").trim()
          if (url.isBlank()) continue
          val size = asset.optLong("size", -1L)
          val rawDigest = asset.optString("digest").trim()
          val sha256 = rawDigest.removePrefix("sha256:").takeIf {
            rawDigest.startsWith("sha256:", ignoreCase = true) && it.length == 64
          }
          val isPreferredDebug = name.contains("debug", ignoreCase = true) || chosenApkUrl.isBlank()
          if (isPreferredDebug) {
            chosenApkUrl = url
            chosenApkName = name
            chosenSize = size
            chosenSha256 = sha256
            if (name.contains("debug", ignoreCase = true)) break
          }
        }
        if (chosenApkUrl.isBlank()) return null

        RemoteApkRelease(
          versionCode = versionCode,
          versionName = tagName.ifBlank { "v$versionCode" },
          tagName = tagName.ifBlank { "v$versionCode" },
          releaseTitle = title.ifBlank { "NEXOCONTABLE v$versionCode" },
          releaseNotes = body,
          apkUrl = chosenApkUrl,
          apkName = chosenApkName,
          expectedSizeBytes = chosenSize,
          expectedSha256 = chosenSha256,
          htmlUrl = htmlUrl,
        )
      }.getOrNull()
    }

    fun parseWebReleaseHtml(
      tagName: String,
      releaseHtml: String,
      expandedAssetsHtml: String,
      releaseUrl: String,
    ): RemoteApkRelease? {
      val hrefRegex = Regex("""href="(/$GITHUB_OWNER/$GITHUB_REPO/releases/download/[^"]+?\.apk)"""", RegexOption.IGNORE_CASE)
      val matches = hrefRegex.findAll(expandedAssetsHtml).map { it.groupValues[1] }.toList()
      val chosenPath = matches.firstOrNull { it.contains("debug", ignoreCase = true) }
        ?: matches.firstOrNull()
        ?: return null
      val apkUrl = "https://github.com$chosenPath"
      val apkName = chosenPath.substringAfterLast('/')
      val shaMatch = Regex("""sha256:([a-fA-F0-9]{64})""").find(expandedAssetsHtml)
      val expectedSha256 = shaMatch?.groupValues?.getOrNull(1)?.lowercase()
      val titleMatch = Regex("""<h1[^>]*>(.*?)</h1>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        .find(releaseHtml)
      val title = titleMatch?.groupValues?.getOrNull(1)
        ?.replace(Regex("<[^>]+>"), "")
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?: "NEXOCONTABLE $tagName"
      val cleanedBodyText = releaseHtml
        .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
        .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
        .replace(Regex("<[^>]+>"), " ")
      val versionCode = parseVersionCode(tagName, title, cleanedBodyText) ?: return null

      return RemoteApkRelease(
        versionCode = versionCode,
        versionName = tagName,
        tagName = tagName,
        releaseTitle = title,
        releaseNotes = "",
        apkUrl = apkUrl,
        apkName = apkName,
        expectedSizeBytes = -1L,
        expectedSha256 = expectedSha256,
        htmlUrl = releaseUrl,
      )
    }
  }
}
