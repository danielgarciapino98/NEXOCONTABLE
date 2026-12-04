package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.AppUpdateManager
import com.example.core.AppUpdateUiState
import com.example.core.DownloadStreamResult
import com.example.core.LicenseVerifier
import com.example.core.LocalImageStore
import com.example.core.RemoteApkRelease
import com.example.core.UpdateFeedClient
import com.example.core.UpdateFeedFetchResult
import com.example.data.backup.BackupManager
import com.example.data.local.NexoDatabase
import com.example.data.local.SessionPreferences
import com.example.data.pdf.PdfGenerator
import com.example.data.repository.NexoRepository
import com.example.ui.NexoViewModel
import com.example.ui.components.AppUpdateDialog
import com.example.ui.theme.NexoContableTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppUpdateTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: NexoDatabase
  private lateinit var repository: NexoRepository

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, NexoDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    repository = NexoRepository(db, SessionPreferences(context), LicenseVerifier())
  }

  @After
  fun tearDown() {
    db.close()
    File(context.cacheDir, AppUpdateManager.UPDATES_SUBDIR).deleteRecursively()
  }

  private class FakeFeedClient(
    var fetchHandler: (etag: String?) -> UpdateFeedFetchResult = { UpdateFeedFetchResult.NoPublishedRelease },
    var payloadBytes: ByteArray = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3, 4),
    var reportedTotalBytes: Long? = null,
    var downloadError: Throwable? = null,
  ) : UpdateFeedClient {
    var fetchCalls = 0
    var lastEtagSent: String? = null

    override suspend fun fetchLatestRelease(etag: String?): UpdateFeedFetchResult {
      fetchCalls++
      lastEtagSent = etag
      return fetchHandler(etag)
    }

    override suspend fun downloadFile(
      url: String,
      destinationFile: File,
      onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): DownloadStreamResult {
      downloadError?.let { throw it }
      val total = reportedTotalBytes ?: payloadBytes.size.toLong()
      val half = (payloadBytes.size / 2).coerceAtLeast(1)
      destinationFile.outputStream().use { out ->
        out.write(payloadBytes, 0, half)
        onProgress(half.toLong(), total)
        if (payloadBytes.size > half) {
          out.write(payloadBytes, half, payloadBytes.size - half)
        }
        onProgress(payloadBytes.size.toLong(), total)
      }
      val sha = MessageDigest.getInstance("SHA-256")
        .digest(payloadBytes)
        .joinToString("") { "%02x".format(it) }
      return DownloadStreamResult(
        bytesDownloaded = payloadBytes.size.toLong(),
        totalExpectedBytes = total,
        sha256Hex = sha,
      )
    }
  }

  private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  @Test
  fun `parseVersionCode handles tags, titles, and explicit body override`() {
    assertEquals(4, AppUpdateManager.parseVersionCode("v4", "NEXOCONTABLE v4", "Versión 4"))
    assertEquals(4, AppUpdateManager.parseVersionCode("v4.0", "", ""))
    assertEquals(5, AppUpdateManager.parseVersionCode("release-final", "NEXOCONTABLE v5", ""))
    assertEquals(6, AppUpdateManager.parseVersionCode("v5", "NEXOCONTABLE v5", "Notas\nversionCode: 6\nMás texto"))
    assertNull(AppUpdateManager.parseVersionCode("sin-numero", "Lanzamiento inicial", "Sin código"))
  }

  @Test
  fun `parseLatestReleaseJson skips drafts and prefers debug apk with sha256 digest`() {
    val draftJson = """{"draft": true, "tag_name": "v5", "assets": []}"""
    assertNull(AppUpdateManager.parseLatestReleaseJson(draftJson))

    val validJson = """
      {
        "draft": false,
        "tag_name": "v5",
        "name": "NEXOCONTABLE v5",
        "body": "versionCode: 5\nMejoras generales",
        "html_url": "https://github.com/danielgarciapino98/Nexocontable_descargas/releases/tag/v5",
        "assets": [
          {
            "name": "app-release.apk",
            "size": 1000,
            "browser_download_url": "https://github.com/danielgarciapino98/Nexocontable_descargas/releases/download/v5/app-release.apk",
            "digest": "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
          },
          {
            "name": "app-debug.apk",
            "size": 43500000,
            "browser_download_url": "https://github.com/danielgarciapino98/Nexocontable_descargas/releases/download/v5/app-debug.apk",
            "digest": "sha256:34992b96e9455683e6aabd1bbc16b11111111111111111111111111111111111"
          }
        ]
      }
    """.trimIndent()

    val parsed = AppUpdateManager.parseLatestReleaseJson(validJson)
    assertNotNull(parsed)
    assertEquals(5, parsed!!.versionCode)
    assertEquals("app-debug.apk", parsed.apkName)
    assertEquals(43_500_000L, parsed.expectedSizeBytes)
    assertEquals("34992b96e9455683e6aabd1bbc16b11111111111111111111111111111111111", parsed.expectedSha256)
  }

  @Test
  fun `parseWebReleaseHtml extracts apk url, sha256, and ignores script noise`() {
    val releaseHtml = """
      <html>
        <head><script>var versionCode = 999;</script></head>
        <body><h1>NEXOCONTABLE v5</h1><p>versionCode: 5</p></body>
      </html>
    """.trimIndent()
    val expandedHtml = """
      <ul>
        <li>
          <a href="/danielgarciapino98/Nexocontable_descargas/releases/download/v5/app-debug.apk">app-debug.apk</a>
          <span>sha256:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb</span>
        </li>
      </ul>
    """.trimIndent()

    val parsed = AppUpdateManager.parseWebReleaseHtml(
      tagName = "v5",
      releaseHtml = releaseHtml,
      expandedAssetsHtml = expandedHtml,
      releaseUrl = "https://github.com/danielgarciapino98/Nexocontable_descargas/releases/tag/v5",
    )
    assertNotNull(parsed)
    assertEquals(5, parsed!!.versionCode)
    assertEquals(
      "https://github.com/danielgarciapino98/Nexocontable_descargas/releases/download/v5/app-debug.apk",
      parsed.apkUrl,
    )
    assertEquals("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", parsed.expectedSha256)
  }

  @Test
  fun `checkForUpdate checks immediately on startup, respects 30m in-session recheck, and retries after silent errors`() = runBlocking {
    val releaseV5 = RemoteApkRelease(
      versionCode = 5,
      versionName = "v5",
      tagName = "v5",
      releaseTitle = "NEXOCONTABLE v5",
      releaseNotes = "Nueva versión",
      apkUrl = "https://example.com/app-debug.apk",
      apkName = "app-debug.apk",
      expectedSizeBytes = 1024L,
      expectedSha256 = null,
      htmlUrl = "https://example.com",
    )
    val client = FakeFeedClient(
      fetchHandler = { UpdateFeedFetchResult.Found(releaseV5, etag = "\"v5-etag\"") },
    )
    val manager = AppUpdateManager(feedClient = client, apkPackageValidator = { _, _, _, _ -> })
    val baseNow = 1_700_000_000_000L

    // Within 30 minutes of last successful check in same session -> skipped without network call
    val skipped = manager.checkForUpdate(
      currentVersionCode = 4,
      lastCheckAtMs = baseNow - 600_000L,
      lastEtag = "\"old\"",
      nowMs = baseNow,
    )
    assertTrue(skipped is AppUpdateManager.CheckOutcome.SkippedCooldown)
    assertEquals(0, client.fetchCalls)

    // After 30 minutes -> checks and finds v5
    val found = manager.checkForUpdate(
      currentVersionCode = 4,
      lastCheckAtMs = baseNow - AppUpdateManager.RECHECK_INTERVAL_MS - 1_000L,
      lastEtag = "\"old\"",
      nowMs = baseNow,
    )
    assertTrue(found is AppUpdateManager.CheckOutcome.UpdateAvailable)
    assertEquals(5, (found as AppUpdateManager.CheckOutcome.UpdateAvailable).release.versionCode)
    assertEquals("\"old\"", client.lastEtagSent)

    // If remote versionCode == installed versionCode -> UpToDate
    val upToDate = manager.checkForUpdate(
      currentVersionCode = 5,
      lastCheckAtMs = 0L,
      lastEtag = null,
      nowMs = baseNow,
    )
    assertTrue(upToDate is AppUpdateManager.CheckOutcome.UpToDate)

    // RateLimited / NetworkError returns FailedSilently so caller doesn't advance session timestamp
    client.fetchHandler = { UpdateFeedFetchResult.RateLimited }
    val failed = manager.checkForUpdate(
      currentVersionCode = 4,
      lastCheckAtMs = 0L,
      lastEtag = null,
      nowMs = baseNow,
    )
    assertTrue(failed is AppUpdateManager.CheckOutcome.FailedSilently)
  }

  @Test
  fun `downloadAndVerifyApk validates magic bytes, size, sha256 and deletes corrupted downloads`() = runBlocking {
    val validApkBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x4E, 0x45, 0x58, 0x4F)
    val validRelease = RemoteApkRelease(
      versionCode = 5,
      versionName = "v5",
      tagName = "v5",
      releaseTitle = "NEXOCONTABLE v5",
      releaseNotes = "",
      apkUrl = "https://example.com/app-debug.apk",
      apkName = "app-debug.apk",
      expectedSizeBytes = validApkBytes.size.toLong(),
      expectedSha256 = sha256Hex(validApkBytes),
      htmlUrl = "https://example.com",
    )

    var validatedPackage = ""
    var validatedMinVersion = 0L
    val client = FakeFeedClient(payloadBytes = validApkBytes)
    val manager = AppUpdateManager(
      feedClient = client,
      apkPackageValidator = { _, file, pkg, minVer ->
        assertTrue(file.exists())
        validatedPackage = pkg
        validatedMinVersion = minVer
      },
    )

    val progressEvents = mutableListOf<Pair<Long, Long>>()
    val successFile = manager.downloadAndVerifyApk(context, validRelease) { dl, total ->
      progressEvents += dl to total
    }.getOrThrow()
    assertTrue(successFile.exists())
    assertEquals(context.packageName, validatedPackage)
    assertEquals(5L, validatedMinVersion)
    assertTrue(progressEvents.isNotEmpty())
    assertEquals(validApkBytes.size.toLong(), progressEvents.last().first)

    // Corrupted SHA-256 must fail and leave no .tmp file
    val badShaRes = manager.downloadAndVerifyApk(
      context,
      validRelease.copy(expectedSha256 = "0".repeat(64)),
    ) { _, _ -> }
    assertTrue(badShaRes.isFailure)
    assertTrue(badShaRes.exceptionOrNull()?.message?.contains("SHA-256") == true)

    // HTML error page pretending to be APK must fail ZIP magic header check
    val htmlBytes = "<html>404 Not Found</html>".toByteArray()
    client.payloadBytes = htmlBytes
    val badMagicRes = manager.downloadAndVerifyApk(
      context,
      validRelease.copy(expectedSizeBytes = htmlBytes.size.toLong(), expectedSha256 = sha256Hex(htmlBytes)),
    ) { _, _ -> }
    assertTrue(badMagicRes.isFailure)
    assertTrue(badMagicRes.exceptionOrNull()?.message?.contains("APK válido") == true)

    // Size mismatch must fail cleanly
    client.payloadBytes = validApkBytes
    val badSizeRes = manager.downloadAndVerifyApk(
      context,
      validRelease.copy(expectedSizeBytes = 9_999L, expectedSha256 = null),
    ) { _, _ -> }
    assertTrue(badSizeRes.isFailure)
    assertFalse(File(context.cacheDir, "${AppUpdateManager.UPDATES_SUBDIR}/nexocontable-update-v5.apk.tmp").exists())
  }

  @Test
  fun `AppUpdateDialog shows prompt, downloads with progress, and transitions to install permission or ready state`() {
    val targetVersionCode = BuildConfig.VERSION_CODE + 1
    val validApkBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 10, 20, 30, 40)
    val releaseNext = RemoteApkRelease(
      versionCode = targetVersionCode,
      versionName = "v$targetVersionCode",
      tagName = "v$targetVersionCode",
      releaseTitle = "NEXOCONTABLE v$targetVersionCode",
      releaseNotes = "Corrección de errores",
      apkUrl = "https://example.com/app-debug.apk",
      apkName = "app-debug.apk",
      expectedSizeBytes = validApkBytes.size.toLong(),
      expectedSha256 = sha256Hex(validApkBytes),
      htmlUrl = "https://example.com",
    )
    val fakeManager = AppUpdateManager(
      feedClient = FakeFeedClient(
        fetchHandler = { UpdateFeedFetchResult.Found(releaseNext, "\"v$targetVersionCode\"") },
        payloadBytes = validApkBytes,
      ),
      apkPackageValidator = { _, _, _, _ -> },
      networkChecker = { true },
    )
    val vm = NexoViewModel(
      repository = repository,
      backupManager = BackupManager(db, LocalImageStore(context)),
      pdfGenerator = PdfGenerator(context),
      imageStore = LocalImageStore(context),
      appUpdateManager = fakeManager,
    )

    composeTestRule.setContent {
      NexoContableTheme {
        val collected = vm.updateState.collectAsStateWithLifecycle().value
        AppUpdateDialog(
          updateState = collected,
          onStartDownload = { vm.startApkUpdateDownload(context) },
          onCancelDownload = vm::cancelApkUpdateDownload,
          onPostpone = vm::postponeApkUpdate,
          onOpenInstallPermissionSettings = {},
          onLaunchInstaller = {},
        )
      }
    }

    // Trigger force check so network shadow details never flake
    vm.checkAppUpdateIfNeeded(context, forceCheck = true)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("app_update_confirm_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("¿Desea actualizar NEXOCONTABLE?").assertIsDisplayed()
    composeTestRule.onNodeWithText("Actualizar").assertIsDisplayed()

    // Confirm download -> completes & requests install permission (default on Robolectric SDK 35)
    composeTestRule.onNodeWithTag("app_update_confirm_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      val cur = vm.updateState.value
      if (cur is AppUpdateUiState.Error) {
        throw AssertionError("Unexpected AppUpdateUiState.Error: ${cur.message}")
      }
      composeTestRule.onAllNodesWithTag("app_update_permission_button").fetchSemanticsNodes().isNotEmpty() ||
        composeTestRule.onAllNodesWithTag("app_update_install_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.waitForIdle()
    assertTrue(
      vm.updateState.value is AppUpdateUiState.NeedsInstallPermission ||
        vm.updateState.value is AppUpdateUiState.ReadyToInstall,
    )
    composeTestRule.onNodeWithTag("app_update_dialog").assertIsDisplayed()

    // Dismiss via "Después" / postpone returns updateState to Idle
    vm.postponeApkUpdate()
    composeTestRule.waitUntil(timeoutMillis = 3_000) {
      composeTestRule.onAllNodesWithTag("app_update_dialog").fetchSemanticsNodes().isEmpty()
    }
    assertTrue(vm.updateState.value is AppUpdateUiState.Idle)
  }
}
