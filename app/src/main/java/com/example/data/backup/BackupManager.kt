package com.example.data.backup

import android.content.Context
import androidx.room.withTransaction
import com.example.core.LocalImageStore
import com.example.data.local.BusinessConfigEntity
import com.example.data.local.CashAuditEntity
import com.example.data.local.CashDenominationEntity
import com.example.data.local.CashMovementEntity
import com.example.data.local.CashMovementType
import com.example.data.local.ConsumedLicenseTokenEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.InventoryAuditEntity
import com.example.data.local.InventoryAuditItemEntity
import com.example.data.local.InventoryMovementEntity
import com.example.data.local.MovementType
import com.example.data.local.NexoDatabase
import com.example.data.local.PaymentAccountEntity
import com.example.data.local.PaymentMethod
import com.example.data.local.ProductEntity
import com.example.data.local.PurchaseEntity
import com.example.data.local.PurchaseItemEntity
import com.example.data.local.SaleEntity
import com.example.data.local.SaleItemEntity
import com.example.data.local.UserAccountEntity
import com.example.data.local.WorkShiftEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupPreview(
  val formatVersion: Int,
  val exportedAt: Long,
  val businessName: String,
  val productsCount: Int,
  val salesCount: Int,
  val purchasesCount: Int,
  val expensesCount: Int,
  val accountsCount: Int,
  val auditsCount: Int,
  val rawJson: String = "",
  val cachedZipFilePath: String? = null,
  val isZip: Boolean = false,
)

class BackupException(message: String) : IllegalStateException(message)

class BackupManager(
  private val db: NexoDatabase,
  private val imageStore: LocalImageStore? = null,
  private val context: Context? = null,
) {

  companion object {
    const val FORMAT_VERSION = 4
    const val MIN_SUPPORTED_VERSION = 1
    const val APP_SIGNATURE = "NEXO_CONTABLE_BACKUP"
    const val ZIP_ENTRY_DB = "nexo_contable.db"
    const val ZIP_ENTRY_JSON = "backup_data.json"
    const val ZIP_ENTRY_CHECKSUM = "checksum.sha256"
  }

  private data class BackupSnapshot(
    val config: BusinessConfigEntity,
    val users: List<UserAccountEntity>,
    val products: List<ProductEntity>,
    val movements: List<InventoryMovementEntity>,
    val sales: List<SaleEntity>,
    val saleItems: List<SaleItemEntity>,
    val purchases: List<PurchaseEntity>,
    val purchaseItems: List<PurchaseItemEntity>,
    val expenses: List<ExpenseEntity>,
    val cashMovements: List<CashMovementEntity>,
    val paymentAccounts: List<PaymentAccountEntity>,
    val denominations: List<CashDenominationEntity>,
    val cashAudits: List<CashAuditEntity>,
    val invAudits: List<InventoryAuditEntity>,
    val invAuditItems: List<InventoryAuditItemEntity>,
    val workShifts: List<WorkShiftEntity>,
  )

  private suspend fun collectSnapshot(): BackupSnapshot {
    val config = db.businessConfigDao().getConfig()
      ?: throw BackupException("No hay configuración de negocio para respaldar.")
    return BackupSnapshot(
      config = config,
      users = db.userAccountDao().getAllUsers(),
      products = db.productDao().getAllProducts(),
      movements = db.inventoryMovementDao().getAll(),
      sales = db.saleDao().getAllSales(),
      saleItems = db.saleDao().getAllSaleItems(),
      purchases = db.purchaseDao().getAllPurchases(),
      purchaseItems = db.purchaseDao().getAllPurchaseItems(),
      expenses = db.expenseDao().getAll(),
      cashMovements = db.cashMovementDao().getAll(),
      paymentAccounts = db.paymentAccountDao().getAll(),
      denominations = db.cashDenominationDao().getAll(),
      cashAudits = db.cashAuditDao().getAll(),
      invAudits = db.inventoryAuditDao().getAllAudits(),
      invAuditItems = db.inventoryAuditDao().getAllAuditItems(),
      workShifts = db.workShiftDao().observeAll().first(),
    )
  }

  private fun buildCoreDataObject(
    snapshot: BackupSnapshot,
    productPathOverrides: Map<Long, String> = emptyMap(),
    qrPathOverrides: Map<Long, String> = emptyMap(),
  ): JSONObject = JSONObject().apply {
    put("businessConfig", configToJson(snapshot.config))
    put("users", JSONArray().apply { snapshot.users.forEach { put(userToJson(it)) } })
    put("products", JSONArray().apply {
      snapshot.products.forEach { p ->
        val relPath = productPathOverrides[p.id]
        put(productToJson(if (relPath != null) p.copy(imagePath = relPath) else p))
      }
    })
    put("inventoryMovements", JSONArray().apply { snapshot.movements.forEach { put(movementToJson(it)) } })
    put("sales", JSONArray().apply { snapshot.sales.forEach { put(saleToJson(it)) } })
    put("saleItems", JSONArray().apply { snapshot.saleItems.forEach { put(saleItemToJson(it)) } })
    put("purchases", JSONArray().apply { snapshot.purchases.forEach { put(purchaseToJson(it)) } })
    put("purchaseItems", JSONArray().apply { snapshot.purchaseItems.forEach { put(purchaseItemToJson(it)) } })
    put("expenses", JSONArray().apply { snapshot.expenses.forEach { put(expenseToJson(it)) } })
    put("cashMovements", JSONArray().apply { snapshot.cashMovements.forEach { put(cashToJson(it)) } })
    put("paymentAccounts", JSONArray().apply {
      snapshot.paymentAccounts.forEach { a ->
        val relQr = qrPathOverrides[a.id]
        put(accountToJson(if (relQr != null) a.copy(qrImagePath = relQr) else a))
      }
    })
    put("cashDenominations", JSONArray().apply { snapshot.denominations.forEach { put(denominationToJson(it)) } })
    put("cashAudits", JSONArray().apply { snapshot.cashAudits.forEach { put(cashAuditToJson(it)) } })
    put("inventoryAudits", JSONArray().apply { snapshot.invAudits.forEach { put(invAuditToJson(it)) } })
    put("inventoryAuditItems", JSONArray().apply { snapshot.invAuditItems.forEach { put(invAuditItemToJson(it)) } })
    put("workShifts", JSONArray().apply { snapshot.workShifts.forEach { put(workShiftToJson(it)) } })
  }

  suspend fun createBackupJson(): String = withContext(Dispatchers.IO) {
    val snapshot = collectSnapshot()

    val productImagesB64 = JSONObject()
    val qrImagesB64 = JSONObject()
    if (imageStore != null) {
      snapshot.products.forEach { p ->
        val b64 = imageStore.encodeFileToBase64(p.imagePath)
        if (b64 != null) productImagesB64.put(p.id.toString(), b64)
      }
      snapshot.paymentAccounts.forEach { a ->
        val b64 = imageStore.encodeFileToBase64(a.qrImagePath)
        if (b64 != null) qrImagesB64.put(a.id.toString(), b64)
      }
    }

    val dataObj = buildCoreDataObject(snapshot).apply {
      // La información de licencias se mantiene fuera de los respaldos comerciales.
      put("productImagesBase64", productImagesB64)
      put("qrImagesBase64", qrImagesB64)
    }

    val canonicalDataString = dataObj.toString()
    val checksum = sha256Hex(canonicalDataString)

    val root = JSONObject().apply {
      put("app", APP_SIGNATURE)
      put("formatVersion", FORMAT_VERSION)
      put("exportedAt", System.currentTimeMillis())
      put("checksumSha256", checksum)
      put("dataPayload", canonicalDataString)
    }
    root.toString(2)
  }

  /**
   * Genera un respaldo ZIP compacto:
   * - backup_data.json (sin Base64 inflado)
   * - nexo_contable.db (archivo SQLite consolidado mediante WAL checkpoint)
   * - images/ (fotos de productos) y qr/ (imágenes QR Transfermóvil byte a byte)
   * - checksum.sha256 (manifiesto SHA-256 por archivo + hash global)
   */
  suspend fun createBackupZip(outputStream: OutputStream) = withContext(Dispatchers.IO) {
    val snapshot = collectSnapshot()
    val entryHashes = linkedMapOf<String, String>()

    val productPathOverrides = mutableMapOf<Long, String>()
    val qrPathOverrides = mutableMapOf<Long, String>()
    val productBytesByEntry = linkedMapOf<String, ByteArray>()
    val qrBytesByEntry = linkedMapOf<String, ByteArray>()

    if (imageStore != null) {
      snapshot.products.forEach { p ->
        val bytes = imageStore.readFileBytes(p.imagePath)
        if (bytes != null && bytes.isNotEmpty()) {
          val entryName = "images/prod_${p.id}.jpg"
          productPathOverrides[p.id] = entryName
          productBytesByEntry[entryName] = bytes
        }
      }
      snapshot.paymentAccounts.forEach { a ->
        val bytes = imageStore.readFileBytes(a.qrImagePath)
        if (bytes != null && bytes.isNotEmpty()) {
          val entryName = "qr/qr_${a.id}.img"
          qrPathOverrides[a.id] = entryName
          qrBytesByEntry[entryName] = bytes
        }
      }
    }

    val dataObj = buildCoreDataObject(snapshot, productPathOverrides, qrPathOverrides).apply {
      put("productImageEntries", JSONObject().apply {
        productPathOverrides.forEach { (id, path) -> put(id.toString(), path) }
      })
      put("qrImageEntries", JSONObject().apply {
        qrPathOverrides.forEach { (id, path) -> put(id.toString(), path) }
      })
    }
    val canonicalDataString = dataObj.toString()
    val dataChecksum = sha256Hex(canonicalDataString)
    val rootJson = JSONObject().apply {
      put("app", APP_SIGNATURE)
      put("formatVersion", FORMAT_VERSION)
      put("exportedAt", System.currentTimeMillis())
      put("checksumSha256", dataChecksum)
      put("dataPayload", canonicalDataString)
    }.toString(2).toByteArray(StandardCharsets.UTF_8)

    runCatching {
      db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").close()
    }
    val dbFile = context?.getDatabasePath(NexoDatabase.DB_NAME)

    ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
      zos.putNextEntry(ZipEntry(ZIP_ENTRY_JSON))
      zos.write(rootJson)
      zos.closeEntry()
      entryHashes[ZIP_ENTRY_JSON] = sha256Hex(rootJson)

      if (dbFile != null && dbFile.exists() && dbFile.isFile) {
        val dbBytes = dbFile.readBytes()
        zos.putNextEntry(ZipEntry(ZIP_ENTRY_DB))
        zos.write(dbBytes)
        zos.closeEntry()
        entryHashes[ZIP_ENTRY_DB] = sha256Hex(dbBytes)
      }

      productBytesByEntry.forEach { (entryName, bytes) ->
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(bytes)
        zos.closeEntry()
        entryHashes[entryName] = sha256Hex(bytes)
      }

      qrBytesByEntry.forEach { (entryName, bytes) ->
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(bytes)
        zos.closeEntry()
        entryHashes[entryName] = sha256Hex(bytes)
      }

      val globalSha256 = computeGlobalManifestHash(entryHashes)
      val checksumManifest = JSONObject().apply {
        put("app", APP_SIGNATURE)
        put("formatVersion", FORMAT_VERSION)
        put("globalSha256", globalSha256)
        put("entries", JSONObject().apply {
          entryHashes.forEach { (k, v) -> put(k, v) }
        })
      }.toString(2).toByteArray(StandardCharsets.UTF_8)

      zos.putNextEntry(ZipEntry(ZIP_ENTRY_CHECKSUM))
      zos.write(checksumManifest)
      zos.closeEntry()
    }
  }

  private fun isSafeZipEntryName(name: String): Boolean {
    if (name.isBlank()) return false
    if (name.startsWith("/") || name.startsWith("\\")) return false
    if (name.contains("..")) return false
    if (name.contains("\\")) return false
    return true
  }

  private fun computeGlobalManifestHash(entries: Map<String, String>): String {
    val canonical = entries.toSortedMap().entries.joinToString("\n") { (k, v) -> "$k:$v" }
    return sha256Hex(canonical)
  }

  /**
   * Validates a ZIP backup file: verifies Zip-Slip safety, SHA-256 of every entry and global manifest,
   * and parses backup_data.json WITHOUT touching the live database or local images.
   */
  suspend fun validateBackupZip(zipFile: File): Result<BackupPreview> = withContext(Dispatchers.IO) {
    runCatching {
      if (!zipFile.exists() || !zipFile.isFile) {
        throw BackupException("No se encontró el archivo ZIP seleccionado.")
      }

      val actualHashes = mutableMapOf<String, String>()
      var backupJsonBytes: ByteArray? = null
      var checksumBytes: ByteArray? = null

      ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          val entryName = entry.name
          if (!isSafeZipEntryName(entryName)) {
            throw BackupException("Archivo ZIP rechazado por ruta insegura: $entryName")
          }
          if (!entry.isDirectory) {
            val digest = MessageDigest.getInstance("SHA-256")
            val capture = if (entryName == ZIP_ENTRY_JSON || entryName == ZIP_ENTRY_CHECKSUM) {
              ByteArrayOutputStream()
            } else {
              null
            }
            val buffer = ByteArray(16 * 1024)
            var read = zis.read(buffer)
            while (read >= 0) {
              if (read > 0) {
                digest.update(buffer, 0, read)
                capture?.write(buffer, 0, read)
              }
              read = zis.read(buffer)
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (entryName == ZIP_ENTRY_JSON) {
              backupJsonBytes = capture?.toByteArray()
              actualHashes[entryName] = hex
            } else if (entryName == ZIP_ENTRY_CHECKSUM) {
              checksumBytes = capture?.toByteArray()
            } else {
              actualHashes[entryName] = hex
            }
          }
          zis.closeEntry()
          entry = zis.nextEntry
        }
      }

      val jsonRawBytes = backupJsonBytes
        ?: throw BackupException("El ZIP no contiene el archivo $ZIP_ENTRY_JSON.")
      val manifestRawBytes = checksumBytes
        ?: throw BackupException("El ZIP no contiene el archivo de integridad $ZIP_ENTRY_CHECKSUM.")

      val manifestJson = runCatching {
        JSONObject(String(manifestRawBytes, StandardCharsets.UTF_8))
      }.getOrElse {
        throw BackupException("El manifiesto $ZIP_ENTRY_CHECKSUM está dañado.")
      }
      if (manifestJson.optString("app") != APP_SIGNATURE) {
        throw BackupException("El archivo ZIP no pertenece a Nexo Contable.")
      }
      val entriesObj = manifestJson.optJSONObject("entries")
        ?: throw BackupException("Manifiesto de integridad incompleto.")
      val expectedEntries = mutableMapOf<String, String>()
      val keys = entriesObj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        expectedEntries[k] = entriesObj.getString(k)
      }
      if (expectedEntries.isEmpty() || !expectedEntries.containsKey(ZIP_ENTRY_JSON)) {
        throw BackupException("Falta la huella SHA-256 de los datos principales.")
      }
      val expectedGlobal = manifestJson.optString("globalSha256", "")
      if (!expectedGlobal.equals(computeGlobalManifestHash(expectedEntries), ignoreCase = true)) {
        throw BackupException("Error de integridad global en $ZIP_ENTRY_CHECKSUM. Tus datos permanecen intactos.")
      }
      for ((name, expectedHex) in expectedEntries) {
        val actualHex = actualHashes[name]
          ?: throw BackupException("Falta el archivo requerido '$name' dentro del ZIP.")
        if (!expectedHex.equals(actualHex, ignoreCase = true)) {
          throw BackupException("El archivo '$name' fue alterado o está corrupto (SHA-256 no coincide). Tus datos permanecen intactos.")
        }
      }

      val rawJson = String(jsonRawBytes, StandardCharsets.UTF_8)
      val jsonPreview = validateBackup(rawJson).getOrThrow()
      jsonPreview.copy(
        rawJson = "",
        cachedZipFilePath = zipFile.absolutePath,
        isZip = true,
      )
    }
  }

  suspend fun restoreVerifiedZip(preview: BackupPreview): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val path = preview.cachedZipFilePath
        ?: throw BackupException("No se encontró el archivo ZIP temporal para restaurar.")
      val zipFile = File(path)
      validateBackupZip(zipFile).getOrThrow()

      var rawJson = ""
      val binaryEntries = mutableMapOf<String, ByteArray>()

      ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          val entryName = entry.name
          if (!isSafeZipEntryName(entryName)) {
            throw BackupException("Ruta inválida en ZIP: $entryName")
          }
          if (!entry.isDirectory) {
            val bytes = zis.readBytes()
            when {
              entryName == ZIP_ENTRY_JSON -> rawJson = String(bytes, StandardCharsets.UTF_8)
              entryName.startsWith("images/") || entryName.startsWith("qr/") -> {
                binaryEntries[entryName] = bytes
              }
            }
          }
          zis.closeEntry()
          entry = zis.nextEntry
        }
      }

      val root = JSONObject(rawJson)
      val data = JSONObject(root.getString("dataPayload"))
      val baseParsed = parseDataObject(data, restoreImages = false)

      val prodMap = data.optJSONObject("productImageEntries")
      val qrMap = data.optJSONObject("qrImageEntries")

      val restoredProducts = baseParsed.products.map { p ->
        val entryName = prodMap?.optString(p.id.toString(), "")?.takeIf { it.isNotBlank() }
          ?: p.imagePath?.takeIf { it.startsWith("images/") }
        val bytes = entryName?.let { binaryEntries[it] }
        val savedPath = if (bytes != null && imageStore != null) {
          imageStore.saveProductImageBytes(bytes)
        } else {
          p.imagePath?.takeIf { !it.startsWith("images/") }
        }
        p.copy(imagePath = savedPath)
      }

      val restoredAccounts = baseParsed.paymentAccounts.map { a ->
        val entryName = qrMap?.optString(a.id.toString(), "")?.takeIf { it.isNotBlank() }
          ?: a.qrImagePath?.takeIf { it.startsWith("qr/") }
        val bytes = entryName?.let { binaryEntries[it] }
        val savedQr = if (bytes != null && imageStore != null) {
          imageStore.saveQrImageBytes(bytes)
        } else {
          a.qrImagePath?.takeIf { !it.startsWith("qr/") }
        }
        a.copy(qrImagePath = savedQr)
      }

      val finalParsed = baseParsed.copy(
        products = restoredProducts,
        paymentAccounts = restoredAccounts,
      )
      applyRestoredData(finalParsed)
    }
  }

  /**
   * Strictly validates file schema, required entities, and SHA-256 integrity BEFORE touching the live DB.
   */
  suspend fun validateBackup(rawJson: String): Result<BackupPreview> = withContext(Dispatchers.Default) {
    runCatching {
      val root = try {
        JSONObject(rawJson)
      } catch (_: Exception) {
        throw BackupException("El archivo seleccionado no tiene un formato JSON válido.")
      }

      if (root.optString("app") != APP_SIGNATURE) {
        throw BackupException("El archivo no corresponde a una copia de seguridad de Nexo Contable.")
      }
      val version = root.optInt("formatVersion", 0)
      if (version !in MIN_SUPPORTED_VERSION..FORMAT_VERSION) {
        throw BackupException("Versión de copia no soportada (v$version).")
      }

      val expectedChecksum = root.optString("checksumSha256", "")
      val dataPayload = root.optString("dataPayload", "")
      if (expectedChecksum.isBlank() || dataPayload.isBlank()) {
        throw BackupException("La copia de seguridad está incompleta o corrupta.")
      }

      val actualChecksum = sha256Hex(dataPayload)
      if (!expectedChecksum.equals(actualChecksum, ignoreCase = true)) {
        throw BackupException("Error de integridad (SHA-256 no coincide). El archivo fue alterado o está dañado. Tus datos actuales permanecen intactos.")
      }

      val data = try {
        JSONObject(dataPayload)
      } catch (_: Exception) {
        throw BackupException("No se pudo leer el contenido interno de la copia de seguridad.")
      }

      val parsed = parseDataObject(data, restoreImages = false)
      if (parsed.users.isEmpty()) {
        throw BackupException("La copia de seguridad no contiene cuentas de usuario válidas.")
      }

      BackupPreview(
        formatVersion = version,
        exportedAt = root.optLong("exportedAt", 0L),
        businessName = parsed.config.businessName,
        productsCount = parsed.products.size,
        salesCount = parsed.sales.size,
        purchasesCount = parsed.purchases.size,
        expensesCount = parsed.expenses.size,
        accountsCount = parsed.paymentAccounts.size,
        auditsCount = parsed.cashAudits.size + parsed.inventoryAudits.size,
        rawJson = rawJson,
      )
    }
  }

  suspend fun restoreVerifiedBackup(preview: BackupPreview): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val recheck = validateBackup(preview.rawJson)
      if (recheck.isFailure) {
        throw recheck.exceptionOrNull() ?: BackupException("Error validando la copia.")
      }
      val root = JSONObject(preview.rawJson)
      val data = JSONObject(root.getString("dataPayload"))
      val parsed = parseDataObject(data, restoreImages = true)
      applyRestoredData(parsed)
    }
  }

  private suspend fun applyRestoredData(parsed: ParsedBackupData): String {
    val currentConfig = db.businessConfigDao().getConfig()
    val now = System.currentTimeMillis()
    val finalConfig = if (currentConfig != null) {
      val currentExp = currentConfig.licenseEffectiveExpiresAt ?: 0L
      val backupExp = parsed.config.licenseEffectiveExpiresAt ?: 0L
      val sameDevice = parsed.config.installationId.equals(currentConfig.installationId, ignoreCase = true)
      val keepCurrentLicense = currentConfig.activeLicenseToken != null &&
        (!sameDevice || parsed.config.activeLicenseToken == null || currentExp >= backupExp)
      parsed.config.copy(
        installationId = currentConfig.installationId,
        trialStartedAt = minOf(currentConfig.trialStartedAt, parsed.config.trialStartedAt),
        activeLicenseToken = if (keepCurrentLicense) currentConfig.activeLicenseToken else parsed.config.activeLicenseToken,
        licenseActivatedAt = if (keepCurrentLicense) currentConfig.licenseActivatedAt else parsed.config.licenseActivatedAt,
        licenseEffectiveExpiresAt = if (keepCurrentLicense) currentConfig.licenseEffectiveExpiresAt else parsed.config.licenseEffectiveExpiresAt,
        maxSeenTimestampMs = maxOf(currentConfig.maxSeenTimestampMs, parsed.config.maxSeenTimestampMs, now),
      )
    } else {
      parsed.config.copy(maxSeenTimestampMs = maxOf(parsed.config.maxSeenTimestampMs, now))
    }

    db.withTransaction {
      db.saleDao().deleteAllItems()
      db.saleDao().deleteAllSales()
      db.purchaseDao().deleteAllItems()
      db.purchaseDao().deleteAllPurchases()
      db.inventoryAuditDao().deleteAllItems()
      db.inventoryAuditDao().deleteAllAudits()
      db.cashAuditDao().deleteAll()
      db.cashDenominationDao().deleteAll()
      db.paymentAccountDao().deleteAll()
      db.inventoryMovementDao().deleteAll()
      db.expenseDao().deleteAll()
      db.cashMovementDao().deleteAll()
      db.productDao().deleteAll()
      db.userAccountDao().deleteAll()
      db.businessConfigDao().deleteAll()
      db.workShiftDao().deleteAll()

      db.businessConfigDao().upsertConfig(finalConfig)
      db.userAccountDao().insertAll(parsed.users)
      db.productDao().insertAll(parsed.products)
      db.inventoryMovementDao().insertAll(parsed.movements)
      db.saleDao().insertAllSales(parsed.sales)
      db.saleDao().insertAllSaleItems(parsed.saleItems)
      db.purchaseDao().insertAllPurchases(parsed.purchases)
      db.purchaseDao().insertAllPurchaseItems(parsed.purchaseItems)
      db.expenseDao().insertAll(parsed.expenses)
      db.cashMovementDao().insertAll(parsed.cashMovements)
      db.paymentAccountDao().insertAll(parsed.paymentAccounts)
      db.cashDenominationDao().insertAll(parsed.cashDenominations)
      db.cashAuditDao().insertAll(parsed.cashAudits)
      db.inventoryAuditDao().insertAllAudits(parsed.inventoryAudits)
      db.inventoryAuditDao().insertAllAuditItems(parsed.inventoryAuditItems)
      db.workShiftDao().insertAll(parsed.workShifts)
    }

    return parsed.users.first().username
  }

  private data class ParsedBackupData(
    val config: BusinessConfigEntity,
    val users: List<UserAccountEntity>,
    val products: List<ProductEntity>,
    val movements: List<InventoryMovementEntity>,
    val sales: List<SaleEntity>,
    val saleItems: List<SaleItemEntity>,
    val purchases: List<PurchaseEntity>,
    val purchaseItems: List<PurchaseItemEntity>,
    val expenses: List<ExpenseEntity>,
    val cashMovements: List<CashMovementEntity>,
    val paymentAccounts: List<PaymentAccountEntity>,
    val cashDenominations: List<CashDenominationEntity>,
    val cashAudits: List<CashAuditEntity>,
    val inventoryAudits: List<InventoryAuditEntity>,
    val inventoryAuditItems: List<InventoryAuditItemEntity>,
    val consumedLicenseTokens: List<ConsumedLicenseTokenEntity>,
    val workShifts: List<WorkShiftEntity>,
  )

  private fun parseDataObject(data: JSONObject, restoreImages: Boolean): ParsedBackupData {
    val cfgJson = data.getJSONObject("businessConfig")
    val config = BusinessConfigEntity(
      id = 1,
      businessName = cfgJson.getString("businessName"),
      ownerName = cfgJson.getString("ownerName"),
      currencyCode = cfgJson.optString("currencyCode", "USD"),
      currencySymbol = cfgJson.optString("currencySymbol", "$"),
      dateFormatPattern = cfgJson.optString("dateFormatPattern", "dd/MM/yyyy"),
      reportHeaderInfo = cfgJson.optString("reportHeaderInfo", ""),
      reportFooterNote = cfgJson.optString("reportFooterNote", ""),
      initialCashBalanceCents = cfgJson.optLong("initialCashBalanceCents", 0L),
      installationId = cfgJson.getString("installationId"),
      trialStartedAt = cfgJson.getLong("trialStartedAt"),
      activeLicenseToken = if (cfgJson.isNull("activeLicenseToken")) null else cfgJson.optString("activeLicenseToken", "").ifBlank { null },
      licenseActivatedAt = if (cfgJson.isNull("licenseActivatedAt") || !cfgJson.has("licenseActivatedAt")) null else cfgJson.optLong("licenseActivatedAt"),
      licenseEffectiveExpiresAt = if (cfgJson.isNull("licenseEffectiveExpiresAt") || !cfgJson.has("licenseEffectiveExpiresAt")) null else cfgJson.optLong("licenseEffectiveExpiresAt"),
      maxSeenTimestampMs = cfgJson.optLong("maxSeenTimestampMs", 0L),
      inventoryValuationMethod = cfgJson.optString("inventoryValuationMethod", "SALE_PRICE"),
      updatedAt = cfgJson.optLong("updatedAt", System.currentTimeMillis()),
    )

    val usersArr = data.getJSONArray("users")
    val users = List(usersArr.length()) { i ->
      val o = usersArr.getJSONObject(i)
      UserAccountEntity(
        id = o.getLong("id"),
        username = o.getString("username"),
        displayName = o.getString("displayName"),
        role = o.optString("role", "ADMIN"),
        passwordHash = o.getString("passwordHash"),
        passwordSalt = o.getString("passwordSalt"),
        isActive = o.optBoolean("isActive", true),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
      )
    }

    val prodImagesJson = data.optJSONObject("productImagesBase64")
    val prodArr = data.getJSONArray("products")
    val products = List(prodArr.length()) { i ->
      val o = prodArr.getJSONObject(i)
      val id = o.getLong("id")
      val restoredPath = if (restoreImages && imageStore != null && prodImagesJson != null && prodImagesJson.has(id.toString())) {
        imageStore.restoreProductImageFromBase64(prodImagesJson.optString(id.toString()))
      } else {
        if (o.isNull("imagePath")) null else o.optString("imagePath", "").ifBlank { null }
      }
      ProductEntity(
        id = id,
        code = o.getString("code"),
        name = o.getString("name"),
        description = o.optString("description", ""),
        category = o.optString("category", "General"),
        costPriceCents = o.getLong("costPriceCents"),
        salePriceCents = o.getLong("salePriceCents"),
        stock = o.getDouble("stock"),
        minStock = o.getDouble("minStock"),
        imagePath = restoredPath,
        isActive = o.optBoolean("isActive", true),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
      )
    }

    val movArr = data.getJSONArray("inventoryMovements")
    val movements = List(movArr.length()) { i ->
      val o = movArr.getJSONObject(i)
      InventoryMovementEntity(
        id = o.getLong("id"),
        productId = o.getLong("productId"),
        productCodeSnapshot = o.getString("productCodeSnapshot"),
        productNameSnapshot = o.getString("productNameSnapshot"),
        type = MovementType.valueOf(o.getString("type")),
        quantityDelta = o.getDouble("quantityDelta"),
        previousStock = o.getDouble("previousStock"),
        newStock = o.getDouble("newStock"),
        unitCostCents = o.getLong("unitCostCents"),
        reason = o.getString("reason"),
        referenceType = if (o.isNull("referenceType")) null else o.optString("referenceType"),
        referenceId = if (o.isNull("referenceId")) null else o.optLong("referenceId"),
        performedBy = o.getString("performedBy"),
        timestamp = o.getLong("timestamp"),
      )
    }

    val salesArr = data.getJSONArray("sales")
    val sales = List(salesArr.length()) { i ->
      val o = salesArr.getJSONObject(i)
      SaleEntity(
        id = o.getLong("id"),
        receiptNumber = o.getString("receiptNumber"),
        clientOperationId = o.getString("clientOperationId"),
        customerName = o.optString("customerName", ""),
        currencyCode = o.optString("currencyCode", ""),
        currencySymbol = o.optString("currencySymbol", ""),
        subtotalCents = o.getLong("subtotalCents"),
        discountCents = o.getLong("discountCents"),
        totalCents = o.getLong("totalCents"),
        totalCostCents = o.getLong("totalCostCents"),
        grossProfitCents = o.getLong("grossProfitCents"),
        paymentMethod = o.getString("paymentMethod"),
        paymentAccountId = if (o.isNull("paymentAccountId") || !o.has("paymentAccountId")) null else o.optLong("paymentAccountId"),
        paymentAccountLabel = o.optString("paymentAccountLabel", ""),
        amountPaidCents = o.getLong("amountPaidCents"),
        changeCents = o.getLong("changeCents"),
        notes = o.optString("notes", ""),
        performedBy = o.getString("performedBy"),
        timestamp = o.getLong("timestamp"),
        shiftId = if (o.isNull("shiftId")) null else o.optLong("shiftId"),
        returnedCents = o.optLong("returnedCents", 0L),
        returnedCostCents = o.optLong("returnedCostCents", 0L),
        returnNotes = o.optString("returnNotes", ""),
      )
    }

    val saleItemsArr = data.getJSONArray("saleItems")
    val saleItems = List(saleItemsArr.length()) { i ->
      val o = saleItemsArr.getJSONObject(i)
      SaleItemEntity(
        id = o.getLong("id"),
        saleId = o.getLong("saleId"),
        productId = o.getLong("productId"),
        productCodeSnapshot = o.getString("productCodeSnapshot"),
        productNameSnapshot = o.getString("productNameSnapshot"),
        quantity = o.getDouble("quantity"),
        unitPriceCents = o.getLong("unitPriceCents"),
        unitCostCents = o.getLong("unitCostCents"),
        lineTotalCents = o.getLong("lineTotalCents"),
        lineCostCents = o.getLong("lineCostCents"),
        returnedQuantity = o.optDouble("returnedQuantity", 0.0),
      )
    }

    val purArr = data.getJSONArray("purchases")
    val purchases = List(purArr.length()) { i ->
      val o = purArr.getJSONObject(i)
      PurchaseEntity(
        id = o.getLong("id"),
        invoiceNumber = o.getString("invoiceNumber"),
        clientOperationId = o.getString("clientOperationId"),
        supplierName = o.getString("supplierName"),
        totalCents = o.getLong("totalCents"),
        paymentMethod = o.getString("paymentMethod"),
        isPaid = o.getBoolean("isPaid"),
        notes = o.optString("notes", ""),
        performedBy = o.getString("performedBy"),
        purchaseDate = o.getLong("purchaseDate"),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        shiftId = if (o.isNull("shiftId")) null else o.optLong("shiftId"),
      )
    }

    val purItemsArr = data.getJSONArray("purchaseItems")
    val purchaseItems = List(purItemsArr.length()) { i ->
      val o = purItemsArr.getJSONObject(i)
      PurchaseItemEntity(
        id = o.getLong("id"),
        purchaseId = o.getLong("purchaseId"),
        productId = o.getLong("productId"),
        productCodeSnapshot = o.getString("productCodeSnapshot"),
        productNameSnapshot = o.getString("productNameSnapshot"),
        quantity = o.getDouble("quantity"),
        unitCostCents = o.getLong("unitCostCents"),
        lineTotalCents = o.getLong("lineTotalCents"),
      )
    }

    val expArr = data.getJSONArray("expenses")
    val expenses = List(expArr.length()) { i ->
      val o = expArr.getJSONObject(i)
      ExpenseEntity(
        id = o.getLong("id"),
        clientOperationId = o.getString("clientOperationId"),
        category = o.getString("category"),
        concept = o.getString("concept"),
        amountCents = o.getLong("amountCents"),
        paymentMethod = o.getString("paymentMethod"),
        notes = o.optString("notes", ""),
        performedBy = o.getString("performedBy"),
        expenseDate = o.getLong("expenseDate"),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        shiftId = if (o.isNull("shiftId")) null else o.optLong("shiftId"),
      )
    }

    val cashArr = data.getJSONArray("cashMovements")
    val cashMovements = List(cashArr.length()) { i ->
      val o = cashArr.getJSONObject(i)
      CashMovementEntity(
        id = o.getLong("id"),
        type = CashMovementType.valueOf(o.getString("type")),
        amountCents = o.getLong("amountCents"),
        isIncome = o.getBoolean("isIncome"),
        paymentChannel = o.optString("paymentChannel", PaymentMethod.CASH.label).ifBlank { PaymentMethod.CASH.label },
        description = o.getString("description"),
        referenceType = if (o.isNull("referenceType")) null else o.optString("referenceType"),
        referenceId = if (o.isNull("referenceId")) null else o.optLong("referenceId"),
        performedBy = o.getString("performedBy"),
        timestamp = o.getLong("timestamp"),
        shiftId = if (o.isNull("shiftId")) null else o.optLong("shiftId"),
      )
    }

    val qrImagesJson = data.optJSONObject("qrImagesBase64")
    val accArr = data.optJSONArray("paymentAccounts") ?: JSONArray()
    val paymentAccounts = List(accArr.length()) { i ->
      val o = accArr.getJSONObject(i)
      val id = o.getLong("id")
      val restoredQr = if (restoreImages && imageStore != null && qrImagesJson != null && qrImagesJson.has(id.toString())) {
        imageStore.restoreQrImageFromBase64(qrImagesJson.optString(id.toString()))
      } else {
        if (o.isNull("qrImagePath")) null else o.optString("qrImagePath", "").ifBlank { null }
      }
      PaymentAccountEntity(
        id = id,
        holderName = o.getString("holderName"),
        bankName = o.getString("bankName"),
        accountOrCardNumber = o.getString("accountOrCardNumber"),
        lastFourDigits = o.getString("lastFourDigits"),
        phoneNumber = o.optString("phoneNumber", ""),
        currencyCode = o.optString("currencyCode", "CUP"),
        qrImagePath = restoredQr,
        supportsTransfer = o.optBoolean("supportsTransfer", true),
        supportsTransfermovil = o.optBoolean("supportsTransfermovil", true),
        isActive = o.optBoolean("isActive", true),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
      )
    }

    val denArr = data.optJSONArray("cashDenominations") ?: JSONArray()
    val cashDenominations = List(denArr.length()) { i ->
      val o = denArr.getJSONObject(i)
      CashDenominationEntity(
        id = o.getLong("id"),
        currencyCode = o.getString("currencyCode"),
        valueCents = o.getLong("valueCents"),
        label = o.getString("label"),
        isCoin = o.optBoolean("isCoin", false),
        sortOrder = o.optInt("sortOrder", i),
        isActive = o.optBoolean("isActive", true),
      )
    }

    val caArr = data.optJSONArray("cashAudits") ?: JSONArray()
    val cashAudits = List(caArr.length()) { i ->
      val o = caArr.getJSONObject(i)
      CashAuditEntity(
        id = o.getLong("id"),
        auditDate = o.getLong("auditDate"),
        openingBalanceCents = o.getLong("openingBalanceCents"),
        cashSalesCents = o.getLong("cashSalesCents"),
        transferSalesCents = o.getLong("transferSalesCents"),
        transfermovilSalesCents = o.getLong("transfermovilSalesCents"),
        otherPaymentSalesCents = o.getLong("otherPaymentSalesCents"),
        otherInflowsCents = o.getLong("otherInflowsCents"),
        expensesCents = o.getLong("expensesCents"),
        purchasePaymentsCents = o.getLong("purchasePaymentsCents"),
        otherOutflowsCents = o.getLong("otherOutflowsCents"),
        expectedCashCents = o.getLong("expectedCashCents"),
        countedCashCents = o.getLong("countedCashCents"),
        differenceCents = o.getLong("differenceCents"),
        denominationBreakdownJson = o.optString("denominationBreakdownJson", "[]"),
        notes = o.optString("notes", ""),
        performedBy = o.getString("performedBy"),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
      )
    }

    val iaArr = data.optJSONArray("inventoryAudits") ?: JSONArray()
    val inventoryAudits = List(iaArr.length()) { i ->
      val o = iaArr.getJSONObject(i)
      InventoryAuditEntity(
        id = o.getLong("id"),
        auditDate = o.getLong("auditDate"),
        totalProductsCount = o.getInt("totalProductsCount"),
        discrepanciesCount = o.getInt("discrepanciesCount"),
        notes = o.optString("notes", ""),
        performedBy = o.getString("performedBy"),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
      )
    }

    val iaiArr = data.optJSONArray("inventoryAuditItems") ?: JSONArray()
    val inventoryAuditItems = List(iaiArr.length()) { i ->
      val o = iaiArr.getJSONObject(i)
      InventoryAuditItemEntity(
        id = o.getLong("id"),
        auditId = o.getLong("auditId"),
        productId = o.getLong("productId"),
        productCodeSnapshot = o.getString("productCodeSnapshot"),
        productNameSnapshot = o.getString("productNameSnapshot"),
        initialStock = o.getDouble("initialStock"),
        purchasesQty = o.optDouble("purchasesQty", 0.0),
        returnsInQty = o.optDouble("returnsInQty", 0.0),
        entriesAndPurchases = o.getDouble("entriesAndPurchases"),
        salesQty = o.optDouble("salesQty", 0.0),
        returnsOutQty = o.optDouble("returnsOutQty", 0.0),
        salesAndExits = o.getDouble("salesAndExits"),
        adjustments = o.getDouble("adjustments"),
        expectedStock = o.getDouble("expectedStock"),
        actualStock = o.getDouble("actualStock"),
        difference = o.getDouble("difference"),
        adjustmentApplied = o.optBoolean("adjustmentApplied", false),
      )
    }

    val tokArr = data.optJSONArray("consumedLicenseTokens") ?: JSONArray()
    val consumedTokens = List(tokArr.length()) { i ->
      val o = tokArr.getJSONObject(i)
      ConsumedLicenseTokenEntity(
        tokenHash = o.getString("tokenHash"),
        licenseId = o.getString("licenseId"),
        activatedAt = o.getLong("activatedAt"),
      )
    }

    val shiftArr = data.optJSONArray("workShifts") ?: JSONArray()
    val workShifts = List(shiftArr.length()) { i ->
      val o = shiftArr.getJSONObject(i)
      WorkShiftEntity(
        id = o.getLong("id"),
        openedAt = o.getLong("openedAt"),
        closedAt = if (o.isNull("closedAt")) null else o.getLong("closedAt"),
        username = o.getString("username"),
        openingCashCents = o.getLong("openingCashCents"),
        notes = o.optString("notes", ""),
        expectedCashCents = if (o.isNull("expectedCashCents")) null else o.optLong("expectedCashCents"),
        countedCashCents = if (o.isNull("countedCashCents")) null else o.optLong("countedCashCents"),
        differenceCents = if (o.isNull("differenceCents")) null else o.optLong("differenceCents"),
        summaryJson = o.optString("summaryJson", "{}"),
        denominationBreakdownJson = o.optString("denominationBreakdownJson", "[]"),
      )
    }

    return ParsedBackupData(
      config = config,
      users = users,
      products = products,
      movements = movements,
      sales = sales,
      saleItems = saleItems,
      purchases = purchases,
      purchaseItems = purchaseItems,
      expenses = expenses,
      cashMovements = cashMovements,
      paymentAccounts = paymentAccounts,
      cashDenominations = cashDenominations,
      cashAudits = cashAudits,
      inventoryAudits = inventoryAudits,
      inventoryAuditItems = inventoryAuditItems,
      consumedLicenseTokens = consumedTokens,
      workShifts = workShifts,
    )
  }

  private fun sha256Hex(input: String): String =
    sha256Hex(input.toByteArray(StandardCharsets.UTF_8))

  private fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
  }

  private fun configToJson(c: BusinessConfigEntity) = JSONObject().apply {
    put("id", c.id)
    put("businessName", c.businessName)
    put("ownerName", c.ownerName)
    put("currencyCode", c.currencyCode)
    put("currencySymbol", c.currencySymbol)
    put("dateFormatPattern", c.dateFormatPattern)
    put("reportHeaderInfo", c.reportHeaderInfo)
    put("reportFooterNote", c.reportFooterNote)
    put("initialCashBalanceCents", c.initialCashBalanceCents)
    put("installationId", c.installationId)
    put("trialStartedAt", c.trialStartedAt)
    // activeLicenseToken, licenseActivatedAt y licenseEffectiveExpiresAt se excluyen
    // deliberadamente: la licencia vive en la bóveda cifrada, no en el respaldo.
    put("maxSeenTimestampMs", c.maxSeenTimestampMs)
    put("inventoryValuationMethod", c.inventoryValuationMethod)
    put("updatedAt", c.updatedAt)
  }

  private fun userToJson(u: UserAccountEntity) = JSONObject().apply {
    put("id", u.id)
    put("username", u.username)
    put("displayName", u.displayName)
    put("role", u.role)
    put("passwordHash", u.passwordHash)
    put("passwordSalt", u.passwordSalt)
    put("isActive", u.isActive)
    put("createdAt", u.createdAt)
  }

  private fun productToJson(p: ProductEntity) = JSONObject().apply {
    put("id", p.id)
    put("code", p.code)
    put("name", p.name)
    put("description", p.description)
    put("category", p.category)
    put("costPriceCents", p.costPriceCents)
    put("salePriceCents", p.salePriceCents)
    put("stock", p.stock)
    put("minStock", p.minStock)
    put("imagePath", p.imagePath ?: JSONObject.NULL)
    put("isActive", p.isActive)
    put("createdAt", p.createdAt)
    put("updatedAt", p.updatedAt)
  }

  private fun movementToJson(m: InventoryMovementEntity) = JSONObject().apply {
    put("id", m.id)
    put("productId", m.productId)
    put("productCodeSnapshot", m.productCodeSnapshot)
    put("productNameSnapshot", m.productNameSnapshot)
    put("type", m.type.name)
    put("quantityDelta", m.quantityDelta)
    put("previousStock", m.previousStock)
    put("newStock", m.newStock)
    put("unitCostCents", m.unitCostCents)
    put("reason", m.reason)
    put("referenceType", m.referenceType ?: JSONObject.NULL)
    put("referenceId", m.referenceId ?: JSONObject.NULL)
    put("performedBy", m.performedBy)
    put("timestamp", m.timestamp)
  }

  private fun saleToJson(s: SaleEntity) = JSONObject().apply {
    put("id", s.id)
    put("receiptNumber", s.receiptNumber)
    put("clientOperationId", s.clientOperationId)
    put("customerName", s.customerName)
    put("currencyCode", s.currencyCode)
    put("currencySymbol", s.currencySymbol)
    put("subtotalCents", s.subtotalCents)
    put("discountCents", s.discountCents)
    put("totalCents", s.totalCents)
    put("totalCostCents", s.totalCostCents)
    put("grossProfitCents", s.grossProfitCents)
    put("paymentMethod", s.paymentMethod)
    put("paymentAccountId", s.paymentAccountId ?: JSONObject.NULL)
    put("paymentAccountLabel", s.paymentAccountLabel)
    put("amountPaidCents", s.amountPaidCents)
    put("changeCents", s.changeCents)
    put("notes", s.notes)
    put("performedBy", s.performedBy)
    put("timestamp", s.timestamp)
    put("shiftId", s.shiftId ?: JSONObject.NULL)
    put("returnedCents", s.returnedCents)
    put("returnedCostCents", s.returnedCostCents)
    put("returnNotes", s.returnNotes)
  }

  private fun saleItemToJson(i: SaleItemEntity) = JSONObject().apply {
    put("id", i.id)
    put("saleId", i.saleId)
    put("productId", i.productId)
    put("productCodeSnapshot", i.productCodeSnapshot)
    put("productNameSnapshot", i.productNameSnapshot)
    put("quantity", i.quantity)
    put("unitPriceCents", i.unitPriceCents)
    put("unitCostCents", i.unitCostCents)
    put("lineTotalCents", i.lineTotalCents)
    put("lineCostCents", i.lineCostCents)
    put("returnedQuantity", i.returnedQuantity)
  }

  private fun purchaseToJson(p: PurchaseEntity) = JSONObject().apply {
    put("id", p.id)
    put("invoiceNumber", p.invoiceNumber)
    put("clientOperationId", p.clientOperationId)
    put("supplierName", p.supplierName)
    put("totalCents", p.totalCents)
    put("paymentMethod", p.paymentMethod)
    put("isPaid", p.isPaid)
    put("notes", p.notes)
    put("performedBy", p.performedBy)
    put("purchaseDate", p.purchaseDate)
    put("createdAt", p.createdAt)
    put("shiftId", p.shiftId ?: JSONObject.NULL)
  }

  private fun purchaseItemToJson(i: PurchaseItemEntity) = JSONObject().apply {
    put("id", i.id)
    put("purchaseId", i.purchaseId)
    put("productId", i.productId)
    put("productCodeSnapshot", i.productCodeSnapshot)
    put("productNameSnapshot", i.productNameSnapshot)
    put("quantity", i.quantity)
    put("unitCostCents", i.unitCostCents)
    put("lineTotalCents", i.lineTotalCents)
  }

  private fun expenseToJson(e: ExpenseEntity) = JSONObject().apply {
    put("id", e.id)
    put("clientOperationId", e.clientOperationId)
    put("category", e.category)
    put("concept", e.concept)
    put("amountCents", e.amountCents)
    put("paymentMethod", e.paymentMethod)
    put("notes", e.notes)
    put("performedBy", e.performedBy)
    put("expenseDate", e.expenseDate)
    put("createdAt", e.createdAt)
    put("shiftId", e.shiftId ?: JSONObject.NULL)
  }

  private fun cashToJson(c: CashMovementEntity) = JSONObject().apply {
    put("id", c.id)
    put("type", c.type.name)
    put("amountCents", c.amountCents)
    put("isIncome", c.isIncome)
    put("paymentChannel", c.paymentChannel)
    put("description", c.description)
    put("referenceType", c.referenceType ?: JSONObject.NULL)
    put("referenceId", c.referenceId ?: JSONObject.NULL)
    put("performedBy", c.performedBy)
    put("timestamp", c.timestamp)
    put("shiftId", c.shiftId ?: JSONObject.NULL)
  }

  private fun accountToJson(a: PaymentAccountEntity) = JSONObject().apply {
    put("id", a.id)
    put("holderName", a.holderName)
    put("bankName", a.bankName)
    put("accountOrCardNumber", a.accountOrCardNumber)
    put("lastFourDigits", a.lastFourDigits)
    put("phoneNumber", a.phoneNumber)
    put("currencyCode", a.currencyCode)
    put("qrImagePath", a.qrImagePath ?: JSONObject.NULL)
    put("supportsTransfer", a.supportsTransfer)
    put("supportsTransfermovil", a.supportsTransfermovil)
    put("isActive", a.isActive)
    put("createdAt", a.createdAt)
  }

  private fun denominationToJson(d: CashDenominationEntity) = JSONObject().apply {
    put("id", d.id)
    put("currencyCode", d.currencyCode)
    put("valueCents", d.valueCents)
    put("label", d.label)
    put("isCoin", d.isCoin)
    put("sortOrder", d.sortOrder)
    put("isActive", d.isActive)
  }

  private fun cashAuditToJson(a: CashAuditEntity) = JSONObject().apply {
    put("id", a.id)
    put("auditDate", a.auditDate)
    put("openingBalanceCents", a.openingBalanceCents)
    put("cashSalesCents", a.cashSalesCents)
    put("transferSalesCents", a.transferSalesCents)
    put("transfermovilSalesCents", a.transfermovilSalesCents)
    put("otherPaymentSalesCents", a.otherPaymentSalesCents)
    put("otherInflowsCents", a.otherInflowsCents)
    put("expensesCents", a.expensesCents)
    put("purchasePaymentsCents", a.purchasePaymentsCents)
    put("otherOutflowsCents", a.otherOutflowsCents)
    put("expectedCashCents", a.expectedCashCents)
    put("countedCashCents", a.countedCashCents)
    put("differenceCents", a.differenceCents)
    put("denominationBreakdownJson", a.denominationBreakdownJson)
    put("notes", a.notes)
    put("performedBy", a.performedBy)
    put("createdAt", a.createdAt)
  }

  private fun invAuditToJson(a: InventoryAuditEntity) = JSONObject().apply {
    put("id", a.id)
    put("auditDate", a.auditDate)
    put("totalProductsCount", a.totalProductsCount)
    put("discrepanciesCount", a.discrepanciesCount)
    put("notes", a.notes)
    put("performedBy", a.performedBy)
    put("createdAt", a.createdAt)
  }

  private fun invAuditItemToJson(i: InventoryAuditItemEntity) = JSONObject().apply {
    put("id", i.id)
    put("auditId", i.auditId)
    put("productId", i.productId)
    put("productCodeSnapshot", i.productCodeSnapshot)
    put("productNameSnapshot", i.productNameSnapshot)
    put("initialStock", i.initialStock)
    put("purchasesQty", i.purchasesQty)
    put("returnsInQty", i.returnsInQty)
    put("entriesAndPurchases", i.entriesAndPurchases)
    put("salesQty", i.salesQty)
    put("returnsOutQty", i.returnsOutQty)
    put("salesAndExits", i.salesAndExits)
    put("adjustments", i.adjustments)
    put("expectedStock", i.expectedStock)
    put("actualStock", i.actualStock)
    put("difference", i.difference)
    put("adjustmentApplied", i.adjustmentApplied)
  }

  private fun workShiftToJson(s: WorkShiftEntity) = JSONObject().apply {
    put("id", s.id)
    put("openedAt", s.openedAt)
    put("closedAt", s.closedAt ?: JSONObject.NULL)
    put("username", s.username)
    put("openingCashCents", s.openingCashCents)
    put("notes", s.notes)
    put("expectedCashCents", s.expectedCashCents ?: JSONObject.NULL)
    put("countedCashCents", s.countedCashCents ?: JSONObject.NULL)
    put("differenceCents", s.differenceCents ?: JSONObject.NULL)
    put("summaryJson", s.summaryJson)
    put("denominationBreakdownJson", s.denominationBreakdownJson)
  }

  private fun consumedTokenToJson(t: ConsumedLicenseTokenEntity) = JSONObject().apply {
    put("tokenHash", t.tokenHash)
    put("licenseId", t.licenseId)
    put("activatedAt", t.activatedAt)
  }
}
