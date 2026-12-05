package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.DEFAULT_CUP_DENOMINATIONS
import com.example.core.EmbeddedLicenseCodes
import com.example.core.Formatters
import com.example.core.LicenseContract
import com.example.core.LicenseStatus
import com.example.core.LicenseValidationResult
import com.example.core.LicenseVerifier
import com.example.core.LocalImageStore
import com.example.core.ProductMetadataCodec
import com.example.core.TicketPrinter
import com.example.data.backup.BackupManager
import com.example.data.local.CashMovementType
import com.example.data.local.ExpenseCategory
import com.example.data.local.MovementType
import com.example.data.local.NexoDatabase
import com.example.data.local.PaymentMethod
import com.example.data.local.PrinterTextEncoding
import com.example.data.local.SessionPreferences
import com.example.data.pdf.PdfGenerator
import com.example.data.pdf.ReportType
import com.example.ui.NexoViewModel
import com.example.data.repository.NexoRepository
import com.example.data.repository.PurchaseCartLine
import com.example.data.repository.SaleCartLine
import com.example.data.repository.SaleReturnLine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

@Implements(PdfDocument.Page::class)
class TestShadowPdfDocumentPage {
  private val canvas = Canvas()

  @Implementation
  fun getCanvas(): Canvas = canvas
}

@Implements(PdfDocument::class)
class TestShadowPdfDocument {
  private var pagesCount = 0
  private var closed = false

  @Implementation
  fun __constructor__() {
    closed = false
    pagesCount = 0
  }

  @Implementation
  fun startPage(pageInfo: PdfDocument.PageInfo): PdfDocument.Page {
    check(!closed) { "document is closed" }
    pagesCount++
    return Shadow.newInstanceOf(PdfDocument.Page::class.java)
  }

  @Implementation
  fun finishPage(page: PdfDocument.Page) {
    // No-op in JVM test shadow
  }

  @Implementation
  fun writeTo(out: OutputStream) {
    check(!closed) { "document is closed" }
    out.write("%PDF-1.4\n%NexoTestPages=$pagesCount\n%%EOF\n".toByteArray(StandardCharsets.UTF_8))
  }

  @Implementation
  fun close() {
    closed = true
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [TestShadowPdfDocument::class, TestShadowPdfDocumentPage::class])
class NexoBusinessLogicTest {

  private lateinit var context: Context
  private lateinit var db: NexoDatabase
  private lateinit var imageStore: LocalImageStore
  private lateinit var repository: NexoRepository
  private lateinit var backupManager: BackupManager
  private lateinit var pdfGenerator: PdfGenerator

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = Room.inMemoryDatabaseBuilder(context, NexoDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    imageStore = LocalImageStore(context)
    val prefs = SessionPreferences(context)
    repository = NexoRepository(db, prefs, LicenseVerifier())
    backupManager = BackupManager(db, imageStore)
    pdfGenerator = PdfGenerator(context)
  }

  @After
  fun tearDown() {
    db.close()
  }

  private fun createSampleJpgFile(name: String): File {
    val file = File(context.cacheDir, name)
    val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(android.graphics.Color.rgb(13, 37, 63))
    FileOutputStream(file).use { out ->
      bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
    }
    bmp.recycle()
    return file
  }

  private fun signLicensePayload(privateKey: PrivateKey, json: JSONObject): String {
    val payloadBytes = json.toString().toByteArray(StandardCharsets.UTF_8)
    val signer = Signature.getInstance("SHA256withECDSA")
    signer.initSign(privateKey)
    signer.update(payloadBytes)
    val sigBytes = signer.sign()
    val pB64 = Base64.encodeToString(payloadBytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    val sB64 = Base64.encodeToString(sigBytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    return "${LicenseContract.TOKEN_PREFIX}.$pB64.$sB64"
  }

  @Test
  fun `password is hashed with PBKDF2 and local login verifies credentials`() = runBlocking {
    val setup = repository.setupBusinessAndAdmin(
      businessName = "Comercial Sol",
      ownerName = "Carlos Ruiz",
      username = "admin",
      password = "miPinSecreto99",
      currencyCode = "CUP",
      currencySymbol = "CUP ",
      initialCashCents = 50_000L,
    )
    assertTrue(setup.isSuccess)

    val storedUser = db.userAccountDao().findByUsername("admin")!!
    assertNotEquals("miPinSecreto99", storedUser.passwordHash)
    assertTrue(storedUser.passwordHash.isNotBlank())
    assertTrue(storedUser.passwordSalt.isNotBlank())

    assertTrue(repository.login("admin", "miPinSecreto99").isSuccess)
    assertTrue(repository.login("admin", "incorrecto").isFailure)
  }

  @Test
  fun `CUP currency formatting, seed denominations, and currency switch preserve historical sale currency`() = runBlocking {
    repository.setupBusinessAndAdmin(
      businessName = "Bodega La Habana",
      ownerName = "Marcos DÃ­az",
      username = "admin",
      password = "1234",
      currencyCode = "CUP",
      currencySymbol = "CUP ",
      initialCashCents = 500_000L,
    ).getOrThrow()
    repository.openShift(0L, "test", "admin").getOrThrow()

    assertEquals("CUP 1,250.50", Formatters.formatMoney(125_050L, "CUP "))
    // Initial cash > 0 creates OPENING movement
    assertTrue(repository.hasAnyMovements())

    val denoms = repository.cashDenominationsFlow.first()
    assertEquals(DEFAULT_CUP_DENOMINATIONS.size, denoms.size)

    val product = repository.saveProduct(
      existingId = null,
      code = "7501055300001",
      name = "Arroz Criollo 1kg",
      description = "Paquete sellado",
      category = "Alimentos",
      costPriceCents = 18_000L,
      salePriceCents = 25_000L,
      initialStock = 10.0,
      minStock = 2.0,
      performedBy = "admin",
    ).getOrThrow()

    val cupSale = repository.confirmSale(
      lines = listOf(SaleCartLine(product.id, 2.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.CASH,
      amountPaidCents = 50_000L,
      notes = "",
      performedBy = "admin",
      customerName = "Cliente Regular",
    ).getOrThrow()

    assertEquals("CUP", cupSale.sale.currencyCode)
    assertEquals("CUP ", cupSale.sale.currencySymbol)
    assertEquals(50_000L, cupSale.sale.totalCents)

    // Switching currency to USD must NOT alter historical sale amount or stored currency
    repository.updateBusinessSettings(
      businessName = "Bodega La Habana",
      ownerName = "Marcos DÃ­az",
      currencyCode = "USD",
      currencySymbol = "$",
      dateFormatPattern = "dd/MM/yyyy",
      reportHeaderInfo = "Tel: 555-0101",
      reportFooterNote = "Gracias",
      inventoryValuationMethod = "SALE_PRICE",
    ).getOrThrow()

    val historicalSale = db.saleDao().getSaleWithItems(cupSale.sale.id)!!
    assertEquals("CUP", historicalSale.sale.currencyCode)
    assertEquals("CUP ", historicalSale.sale.currencySymbol)
    assertEquals(50_000L, historicalSale.sale.totalCents)
  }

  @Test
  fun `purchases weighted average cost sales inventory deduction out-of-stock block expenses and reports work end to end`() = runBlocking {
    repository.setupBusinessAndAdmin(
      businessName = "FerreterÃ­a Norte",
      ownerName = "Ana PÃ©rez",
      username = "admin",
      password = "1234",
      currencyCode = "USD",
      currencySymbol = "$",
      initialCashCents = 100_000L, // $1,000.00
    ).getOrThrow()
    repository.openShift(100_000L, "test", "admin").getOrThrow()

    val product = repository.saveProduct(
      existingId = null,
      code = "MART-01",
      name = "Martillo Acero",
      description = "Mango fibra",
      category = "Herramientas",
      costPriceCents = 1_000L,
      salePriceCents = 2_500L,
      initialStock = 10.0,
      minStock = 3.0,
      performedBy = "admin",
    ).getOrThrow()

    // Duplicate barcode/SKU rejected cleanly
    val dup = repository.saveProduct(
      existingId = null,
      code = "mart-01",
      name = "Duplicado",
      description = "",
      category = "Herramientas",
      costPriceCents = 500L,
      salePriceCents = 900L,
      initialStock = 1.0,
      minStock = 0.0,
      performedBy = "admin",
    )
    assertTrue(dup.isFailure)

    // Purchase 10 more units @ $20.00 -> weighted average cost = $15.00, stock = 20
    val now = System.currentTimeMillis()
    repository.confirmPurchase(
      supplierName = "Distribuidora Alfa",
      purchaseDate = now,
      lines = listOf(PurchaseCartLine(product.id, 10.0, 2_000L)),
      paymentMethod = PaymentMethod.CASH,
      notes = "ReposiciÃ³n",
      performedBy = "admin",
    ).getOrThrow()

    // Entrada por transferencia: se paga al contado y no reduce el efectivo fisico
    val creditPurchaseId = repository.confirmPurchase(
      supplierName = "Proveedor CrÃ©dito",
      purchaseDate = now,
      lines = listOf(PurchaseCartLine(product.id, 5.0, 1_500L)),
      paymentMethod = PaymentMethod.TRANSFER,
      notes = "Transferencia bancaria",
      performedBy = "admin",
    ).getOrThrow()
    assertTrue(db.purchaseDao().getById(creditPurchaseId)!!.isPaid)

    val afterPurchases = db.productDao().getById(product.id)!!
    assertEquals(25.0, afterPurchases.stock, 0.001)
    assertEquals(1_500L, afterPurchases.costPriceCents)

    // Sell 25 units -> stock drops to 0.0 (exhausted)
    val sale = repository.confirmSale(
      lines = listOf(SaleCartLine(product.id, 25.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.CASH,
      amountPaidCents = 65_000L,
      notes = "",
      performedBy = "admin",
      customerName = "Taller Central",
    ).getOrThrow()

    assertEquals(62_500L, sale.sale.totalCents)
    assertEquals(37_500L, sale.sale.totalCostCents)
    assertEquals(25_000L, sale.sale.grossProfitCents)
    assertEquals(2_500L, sale.sale.changeCents)

    val afterDepletion = db.productDao().getById(product.id)!!
    assertEquals(0.0, afterDepletion.stock, 0.001)
    // Exhausted product remains in inventory list
    assertTrue(repository.productsFlow.first().any { it.id == product.id })

    // Selling an exhausted product (stock == 0) is strictly blocked
    val sellExhausted = repository.confirmSale(
      lines = listOf(SaleCartLine(product.id, 1.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.CASH,
      amountPaidCents = 5_000L,
      notes = "",
      performedBy = "admin",
    )
    assertTrue(sellExhausted.isFailure)

    // Negative inventory adjustment blocked unless expressly authorized
    val unauthorizedNeg = repository.recordInventoryMovement(
      productId = product.id,
      type = MovementType.EXIT,
      quantity = 1.0,
      reason = "Merma",
      performedBy = "admin",
      allowNegativeAuthorized = false,
    )
    assertTrue(unauthorizedNeg.isFailure)

    // Record $15.00 electricity expense
    repository.recordExpense(
      category = ExpenseCategory.ELECTRICITY,
      concept = "Recibo luz mensual",
      amountCents = 1_500L,
      expenseDate = now,
      paymentMethod = PaymentMethod.CASH,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()

    // Cash balance: $1000 setup - $200 cash purchase + $625 sale - $15 expense = $1,410.00 (141,000 cents; transfer purchase covered by Capital+)
    val cashSummary = repository.computeCashSummary(repository.cashMovementsFlow.first())
    assertEquals(141_000L, cashSummary.availableBalanceCents)

    val config = repository.getBusinessConfig()!!
    val profitReport = pdfGenerator.buildReportPayload(
      type = ReportType.PROFIT,
      config = config,
      fromMs = now - 60_000L,
      toMs = now + 60_000L,
      products = repository.productsFlow.first(),
      sales = repository.salesFlow.first(),
      purchases = repository.purchasesFlow.first(),
      expenses = repository.expensesFlow.first(),
      movements = repository.movementsFlow.first(),
      cashMovements = repository.cashMovementsFlow.first(),
      cashSummaryAllTime = cashSummary,
    )
    // Sales $625 - Cost $375 - Expense $15 = Net Operating Profit $235.00
    assertTrue(profitReport.kpis.any { it.label == "Ganancia Estimada" && it.value == "$235.00" })

    val receiptPdf = pdfGenerator.generateReceiptPdf(sale, config)
    assertTrue(receiptPdf.exists() && receiptPdf.readText().startsWith("%PDF-"))
    val reportPdf = pdfGenerator.generateReportPdf(profitReport)
    assertTrue(reportPdf.exists() && reportPdf.readText().startsWith("%PDF-"))
  }

  @Test
  fun `payment accounts, Transfermovil QR storage, cash audit and inventory audit work cleanly`() = runBlocking {
    repository.setupBusinessAndAdmin(
      businessName = "Mercado Vedado",
      ownerName = "Elena Torres",
      username = "admin",
      password = "1234",
      currencyCode = "CUP",
      currencySymbol = "CUP ",
      initialCashCents = 100_000L, // CUP 1000
    ).getOrThrow()
    repository.openShift(0L, "test", "admin").getOrThrow()

    val qrFile = createSampleJpgFile("tm_qr.jpg")
    val savedQrPath = imageStore.saveOriginalQrImageFromUri(Uri.fromFile(qrFile)).getOrThrow()

    val account = repository.savePaymentAccount(
      existingId = null,
      holderName = "Elena Torres",
      bankName = "BPA",
      accountOrCardNumber = "9205959912345678",
      phoneNumber = "52345678",
      currencyCode = "CUP",
      qrImagePath = savedQrPath,
      supportsTransfer = true,
      supportsTransfermovil = true,
    ).getOrThrow()
    assertEquals("5678", account.lastFourDigits)
    assertNotNull(account.qrImagePath)

    // Denomination CRUD (add custom coin, update, delete)
    repository.saveCashDenomination(
      existingId = null,
      currencyCode = "CUP",
      valueCents = 250_000L,
      label = "Billete especial",
      isCoin = false,
    ).getOrThrow()
    val customDenom = repository.cashDenominationsFlow.first().first { it.valueCents == 250_000L }
    repository.deleteCashDenomination(customDenom.id).getOrThrow()
    assertFalse(repository.cashDenominationsFlow.first().any { it.id == customDenom.id })

    val prod = repository.saveProduct(
      existingId = null,
      code = "CAF-01",
      name = "CafÃ© Serrano",
      description = "250g",
      category = "Alimentos",
      costPriceCents = 10_000L,
      salePriceCents = 15_000L,
      initialStock = 10.0,
      minStock = 2.0,
      performedBy = "admin",
    ).getOrThrow()

    // Sale 1: Cash (CUP 300.00 = 30,000 cents)
    repository.confirmSale(
      lines = listOf(SaleCartLine(prod.id, 2.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.CASH,
      amountPaidCents = 30_000L,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()

    // Sale 2: Transfermovil to destination account (CUP 150.00 = 15,000 cents)
    val tmSale = repository.confirmSale(
      lines = listOf(SaleCartLine(prod.id, 1.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.TRANSFERMOVIL,
      amountPaidCents = 15_000L,
      notes = "",
      performedBy = "admin",
      customerName = "Pedro",
      paymentAccountId = account.id,
    ).getOrThrow()
    assertTrue(tmSale.sale.paymentAccountLabel.contains("5678"))

    // Cash Audit Snapshot separates Transfermovil from physical Cash!
    val snapshot = repository.computeCashAuditSnapshot(
      sales = repository.salesFlow.first(),
      purchases = repository.purchasesFlow.first(),
      expenses = repository.expensesFlow.first(),
      cashMovements = repository.cashMovementsFlow.first(),
    )
    assertEquals(30_000L, snapshot.cashSalesCents)
    assertEquals(15_000L, snapshot.transfermovilSalesCents)
    assertEquals(130_000L, snapshot.expectedPhysicalCashCents) // 1000 opening + 300 cash sales
    assertEquals(145_000L, snapshot.totalAllChannelsBalanceCents) // 1300 physical + 150 Transfermovil

    repository.saveCashAudit(
      snapshot = snapshot,
      countedCashCents = 129_500L,
      denominationBreakdownJson = "[]",
      notes = "Faltan 5 CUP en caja",
      performedBy = "admin",
    ).getOrThrow()
    val savedCashAudit = repository.cashAuditsFlow.first().first()
    assertEquals(-500L, savedCashAudit.differenceCents)

    // Inventory Audit: expected 7.0, actual 6.0 -> adjustment applied without changing historical sales
    val draft = repository.buildInventoryAuditDraft(
      products = repository.productsFlow.first(),
      movements = repository.movementsFlow.first(),
    )
    assertEquals(7.0, draft.first().expectedStock, 0.001)
    val modifiedDraft = draft.map { it.copy(actualStock = 6.0) }
    repository.saveInventoryAudit(
      lines = modifiedDraft,
      applyAdjustments = true,
      notes = "Conteo de cierre",
      performedBy = "admin",
    ).getOrThrow()
    assertEquals(6.0, db.productDao().getById(prod.id)!!.stock, 0.001)
    assertEquals(2, repository.salesFlow.first().size)
  }

  @Test
  fun `backup v2 includes product photos, QR images, accounts and audits, and rejects tampered files`() = runBlocking {
    repository.setupBusinessAndAdmin("Negocio Backup", "Luis", "admin", "1234", "CUP", "CUP ", 10_000L).getOrThrow()
    val prodPhotoFile = createSampleJpgFile("prod_photo.jpg")
    val prodPhotoPath = imageStore.saveProductImageFromFile(prodPhotoFile).getOrThrow()
    val qrFile = createSampleJpgFile("acc_qr.jpg")
    val qrPath = imageStore.saveOriginalQrImageFromUri(Uri.fromFile(qrFile)).getOrThrow()

    repository.saveProduct(
      existingId = null,
      code = "SKU1",
      name = "CafÃ© Molido",
      description = "",
      category = "Alimentos",
      costPriceCents = 300L,
      salePriceCents = 600L,
      initialStock = 12.0,
      minStock = 2.0,
      performedBy = "admin",
      imagePath = prodPhotoPath,
    ).getOrThrow()
    repository.savePaymentAccount(
      existingId = null,
      holderName = "Luis",
      bankName = "BANDEC",
      accountOrCardNumber = "9204111122223333",
      phoneNumber = "53334444",
      currencyCode = "CUP",
      qrImagePath = qrPath,
      supportsTransfer = true,
      supportsTransfermovil = true,
    ).getOrThrow()

    val validJson = backupManager.createBackupJson()
    val preview = backupManager.validateBackup(validJson).getOrThrow()
    assertEquals(BackupManager.FORMAT_VERSION, preview.formatVersion)
    assertEquals(1, preview.productsCount)
    assertEquals(1, preview.accountsCount)

    // Tampered backup must be rejected without touching live DB
    val tampered = validJson.replace("CafÃ© Molido", "CafÃ© Alterado")
    assertTrue(backupManager.validateBackup(tampered).isFailure)
    assertEquals("CafÃ© Molido", db.productDao().getByCode("SKU1")!!.name)

    // Wipe DB and delete original files to verify Base64 photo/QR restoration
    File(prodPhotoPath).delete()
    File(qrPath).delete()
    db.productDao().deleteAll()
    db.paymentAccountDao().deleteAll()

    backupManager.restoreVerifiedBackup(preview).getOrThrow()
    val restoredProd = db.productDao().getByCode("SKU1")!!
    val restoredAcc = db.paymentAccountDao().getAll().first()
    assertEquals("CafÃ© Molido", restoredProd.name)
    assertTrue(File(restoredProd.imagePath!!).exists())
    assertTrue(File(restoredAcc.qrImagePath!!).exists())
  }

  @Test
  fun `ECDSA license enforces device binding, single-use replay rejection, and read-only mode on expiration`() = runBlocking {
    val kpg = KeyPairGenerator.getInstance("EC")
    kpg.initialize(ECGenParameterSpec("secp256r1"))
    val keyPair = kpg.generateKeyPair()
    val pubBase64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)

    val customVerifier = LicenseVerifier(publicKeySpkiBase64 = pubBase64)
    val customRepo = NexoRepository(db, SessionPreferences(context), customVerifier)

    customRepo.setupBusinessAndAdmin("Tienda Licencia", "Carla", "admin", "1234", "CUP", "CUP ", 5_000L).getOrThrow()
    val deviceId = customRepo.getBusinessConfig()!!.installationId
    val now = System.currentTimeMillis()

    val validToken = signLicensePayload(
      keyPair.private,
      JSONObject().apply {
        put("v", 1)
        put("licenseId", "NX-2026-0042")
        put("business", "Tienda Licencia")
        put("deviceId", deviceId)
        put("plan", "MONTHLY")
        put("migration", false)
        put("issuedAt", now - 1_000L)
        put("expiresAt", now + 30L * 86_400_000L)
      },
    )

    // Activate valid token -> Active with activatedAt timestamp
    val active = customRepo.activateLicense(validToken).getOrThrow()
    assertEquals("NX-2026-0042", active.payload.licenseId)
    assertTrue(active.canWrite)

    // Single-use enforcement: activating the exact same token or licenseId again must fail
    val replay = customRepo.activateLicense(validToken)
    assertTrue(replay.isFailure)

    // Wrong device rejected
    assertTrue(customVerifier.verifyToken(validToken, "NX-OTHER", now) is LicenseValidationResult.Invalid)

    // Tampered payload rejected
    val parts = validToken.split(".")
    val fakePayload = Base64.encodeToString(
      JSONObject().apply {
        put("v", 1)
        put("licenseId", "NX-2026-0042")
        put("business", "Tienda Licencia")
        put("deviceId", deviceId)
        put("plan", "MONTHLY")
        put("issuedAt", now - 1_000L)
        put("expiresAt", now + 365L * 86_400_000L)
      }.toString().toByteArray(),
      Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
    )
    assertTrue(customVerifier.verifyToken("${parts[0]}.$fakePayload.${parts[2]}", deviceId, now) is LicenseValidationResult.Invalid)

    // Expired license keeps read/export enabled while blocking writes
    val expiredStatus = customVerifier.evaluateCurrentStatus(
      activeToken = validToken,
      licenseActivatedAt = now - 1_000L,
      trialStartedAt = now - 60L * 86_400_000L,
      currentDeviceId = deviceId,
      nowMs = now + 45L * 86_400_000L,
    )
    assertTrue(expiredStatus is LicenseStatus.Expired)
    assertFalse(expiredStatus.canWrite)
    assertTrue(expiredStatus.canReadAndExport)
  }

  @Test
  fun `Room MIGRATION_1_2 preserves existing v1 records and adds v2 tables`() = runBlocking {
    val dbName = "migration_test_v1_to_v2.db"
    context.deleteDatabase(dbName)

    val helper = object : SQLiteOpenHelper(context, dbName, null, 1) {
      override fun onCreate(sqliteDb: SQLiteDatabase) {
        sqliteDb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS business_config (
            id INTEGER NOT NULL PRIMARY KEY,
            businessName TEXT NOT NULL,
            ownerName TEXT NOT NULL,
            currencyCode TEXT NOT NULL,
            currencySymbol TEXT NOT NULL,
            dateFormatPattern TEXT NOT NULL,
            reportHeaderInfo TEXT NOT NULL,
            reportFooterNote TEXT NOT NULL,
            initialCashBalanceCents INTEGER NOT NULL,
            installationId TEXT NOT NULL,
            trialStartedAt INTEGER NOT NULL,
            activeLicenseToken TEXT,
            updatedAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
        sqliteDb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS user_accounts (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            username TEXT NOT NULL,
            displayName TEXT NOT NULL,
            role TEXT NOT NULL,
            passwordHash TEXT NOT NULL,
            passwordSalt TEXT NOT NULL,
            isActive INTEGER NOT NULL,
            createdAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
        sqliteDb.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_user_accounts_username ON user_accounts (username)")
        sqliteDb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS products (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            code TEXT NOT NULL,
            name TEXT NOT NULL,
            description TEXT NOT NULL,
            category TEXT NOT NULL,
            costPriceCents INTEGER NOT NULL,
            salePriceCents INTEGER NOT NULL,
            stock REAL NOT NULL,
            minStock REAL NOT NULL,
            isActive INTEGER NOT NULL,
            createdAt INTEGER NOT NULL,
            updatedAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
        sqliteDb.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_products_code ON products (code)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_products_category ON products (category)")
        sqliteDb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inventory_movements (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            productId INTEGER NOT NULL,
            productCodeSnapshot TEXT NOT NULL,
            productNameSnapshot TEXT NOT NULL,
            type TEXT NOT NULL,
            quantityDelta REAL NOT NULL,
            previousStock REAL NOT NULL,
            newStock REAL NOT NULL,
            unitCostCents INTEGER NOT NULL,
            reason TEXT NOT NULL,
            referenceType TEXT,
            referenceId INTEGER,
            performedBy TEXT NOT NULL,
            timestamp INTEGER NOT NULL
          )
          """.trimIndent()
        )
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_movements_productId ON inventory_movements (productId)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_movements_timestamp ON inventory_movements (timestamp)")
        sqliteDb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS sales (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            receiptNumber TEXT NOT NULL,
            clientOperationId TEXT NOT NULL,
            subtotalCents INTEGER NOT NULL,
            discountCents INTEGER NOT NULL,
            totalCents INTEGER NOT NULL,
            totalCostCents INTEGER NOT NULL,
            grossProfitCents INTEGER NOT NULL,
            paymentMethod TEXT NOT NULL,
            amountPaidCents INTEGER NOT NULL,
            changeCents INTEGER NOT NULL,
            notes TEXT NOT NULL,
            performedBy TEXT NOT NULL,
            timestamp INTEGER NOT NULL
          )
          """.trimIndent()
        )
        sqliteDb.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sales_clientOperationId ON sales (clientOperationId)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_sales_timestamp ON sales (timestamp)")
        sqliteDb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS sale_items (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            saleId INTEGER NOT NULL,
            productId INTEGER NOT NULL,
            productCodeSnapshot TEXT NOT NULL,
            productNameSnapshot TEXT NOT NULL,
            quantity REAL NOT NULL,
            unitPriceCents INTEGER NOT NULL,
            unitCostCents INTEGER NOT NULL,
            lineTotalCents INTEGER NOT NULL,
            lineCostCents INTEGER NOT NULL,
            FOREIGN KEY(saleId) REFERENCES sales(id) ON UPDATE NO ACTION ON DELETE CASCADE
          )
          """.trimIndent()
        )
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_sale_items_saleId ON sale_items (saleId)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_sale_items_productId ON sale_items (productId)")
        sqliteDb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS purchases (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            invoiceNumber TEXT NOT NULL,
            clientOperationId TEXT NOT NULL,
            supplierName TEXT NOT NULL,
            totalCents INTEGER NOT NULL,
            paymentMethod TEXT NOT NULL,
            isPaid INTEGER NOT NULL,
            notes TEXT NOT NULL,
            performedBy TEXT NOT NULL,
            purchaseDate INTEGER NOT NULL,
            createdAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
        sqliteDb.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_purchases_clientOperationId ON purchases (clientOperationId)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_purchases_purchaseDate ON purchases (purchaseDate)")
        sqliteDb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS purchase_items (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            purchaseId INTEGER NOT NULL,
            productId INTEGER NOT NULL,
            productCodeSnapshot TEXT NOT NULL,
            productNameSnapshot TEXT NOT NULL,
            quantity REAL NOT NULL,
            unitCostCents INTEGER NOT NULL,
            lineTotalCents INTEGER NOT NULL,
            FOREIGN KEY(purchaseId) REFERENCES purchases(id) ON UPDATE NO ACTION ON DELETE CASCADE
          )
          """.trimIndent()
        )
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_items_purchaseId ON purchase_items (purchaseId)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_purchase_items_productId ON purchase_items (productId)")
        sqliteDb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS expenses (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            clientOperationId TEXT NOT NULL,
            category TEXT NOT NULL,
            concept TEXT NOT NULL,
            amountCents INTEGER NOT NULL,
            paymentMethod TEXT NOT NULL,
            notes TEXT NOT NULL,
            performedBy TEXT NOT NULL,
            expenseDate INTEGER NOT NULL,
            createdAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
        sqliteDb.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_expenses_clientOperationId ON expenses (clientOperationId)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_expenses_expenseDate ON expenses (expenseDate)")
        sqliteDb.execSQL(
          """
          CREATE TABLE IF NOT EXISTS cash_movements (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            type TEXT NOT NULL,
            amountCents INTEGER NOT NULL,
            isIncome INTEGER NOT NULL,
            description TEXT NOT NULL,
            referenceType TEXT,
            referenceId INTEGER,
            performedBy TEXT NOT NULL,
            timestamp INTEGER NOT NULL
          )
          """.trimIndent()
        )
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_cash_movements_timestamp ON cash_movements (timestamp)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_cash_movements_type ON cash_movements (type)")

        // Seed v1 user records
        sqliteDb.execSQL(
          "INSERT INTO business_config VALUES (1, 'Tienda V1', 'Roberto', 'USD', '$', 'dd/MM/yyyy', '', 'Gracias', 1000, 'NX-V1ID', 1700000000000, NULL, 1700000000000)"
        )
        sqliteDb.execSQL(
          "INSERT INTO products (id, code, name, description, category, costPriceCents, salePriceCents, stock, minStock, isActive, createdAt, updatedAt) VALUES (1, 'V1-PROD', 'Producto Legado', 'Desc', 'General', 500, 1000, 5.0, 1.0, 1, 1700000000000, 1700000000000)"
        )
        sqliteDb.execSQL(
          "INSERT INTO sales (id, receiptNumber, clientOperationId, subtotalCents, discountCents, totalCents, totalCostCents, grossProfitCents, paymentMethod, amountPaidCents, changeCents, notes, performedBy, timestamp) VALUES (1, 'V-00000001', 'op-v1-1', 1000, 0, 1000, 500, 500, 'Efectivo', 1000, 0, '', 'admin', 1700000000000)"
        )
      }

      override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    helper.writableDatabase.close()
    helper.close()

    val migratedDb = Room.databaseBuilder(context, NexoDatabase::class.java, dbName)
      .addMigrations(
        NexoDatabase.MIGRATION_1_2,
        NexoDatabase.MIGRATION_2_3,
        NexoDatabase.MIGRATION_3_4,
        NexoDatabase.MIGRATION_4_5,
        NexoDatabase.MIGRATION_5_6,
        NexoDatabase.MIGRATION_6_7,
      )
      .allowMainThreadQueries()
      .build()

    try {
      val cfg = migratedDb.businessConfigDao().getConfig()!!
      assertEquals("Tienda V1", cfg.businessName)
      assertEquals("NX-V1ID", cfg.installationId)
      val prod = migratedDb.productDao().getByCode("V1-PROD")!!
      assertEquals("Producto Legado", prod.name)
      assertEquals(5.0, prod.stock, 0.001)
      val sale = migratedDb.saleDao().getAllSales().first()
      assertEquals("V-00000001", sale.receiptNumber)
      // Verify v2 tables work seamlessly
      assertTrue(migratedDb.paymentAccountDao().getAll().isEmpty())
      assertTrue(migratedDb.cashDenominationDao().getAll().isEmpty())
    } finally {
      migratedDb.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun `calendar-month licensing handles exact months, leap years, early renewal stacking, and clock rollback`() = runBlocking {
    val cal = java.util.Calendar.getInstance()
    cal.set(2026, java.util.Calendar.NOVEMBER, 20, 10, 0, 0)
    val nov20 = cal.timeInMillis
    val dec20 = Formatters.addCalendarMonths(nov20, 1)
    val decCal = java.util.Calendar.getInstance().apply { timeInMillis = dec20 }
    assertEquals(2026, decCal.get(java.util.Calendar.YEAR))
    assertEquals(java.util.Calendar.DECEMBER, decCal.get(java.util.Calendar.MONTH))
    assertEquals(20, decCal.get(java.util.Calendar.DAY_OF_MONTH))

    cal.set(2025, java.util.Calendar.JANUARY, 31, 10, 0, 0)
    val feb28 = java.util.Calendar.getInstance().apply { timeInMillis = Formatters.addCalendarMonths(cal.timeInMillis, 1) }
    assertEquals(java.util.Calendar.FEBRUARY, feb28.get(java.util.Calendar.MONTH))
    assertEquals(28, feb28.get(java.util.Calendar.DAY_OF_MONTH))

    cal.set(2024, java.util.Calendar.JANUARY, 31, 10, 0, 0)
    val feb29 = java.util.Calendar.getInstance().apply { timeInMillis = Formatters.addCalendarMonths(cal.timeInMillis, 1) }
    assertEquals(java.util.Calendar.FEBRUARY, feb29.get(java.util.Calendar.MONTH))
    assertEquals(29, feb29.get(java.util.Calendar.DAY_OF_MONTH))

    // Early renewal vs post-expiry + clock rollback
    val kpg = KeyPairGenerator.getInstance("EC")
    kpg.initialize(ECGenParameterSpec("secp256r1"))
    val keyPair = kpg.generateKeyPair()
    val pubBase64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
    val verifier = LicenseVerifier(publicKeySpkiBase64 = pubBase64)
    val repo = NexoRepository(db, SessionPreferences(context), verifier)

    repo.setupBusinessAndAdmin("Negocio Mes", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    val deviceId = repo.getBusinessConfig()!!.installationId
    val now = System.currentTimeMillis()

    val tok1 = signLicensePayload(
      keyPair.private,
      JSONObject().apply {
        put("v", 1)
        put("licenseId", "NX-M-01")
        put("business", "Negocio Mes")
        put("deviceId", deviceId)
        put("plan", "MONTHLY")
        put("months", 1)
        put("migration", false)
        put("issuedAt", now - 1_000L)
        put("expiresAt", Formatters.addCalendarMonths(now, 1))
      },
    )
    val active1 = repo.activateLicense(tok1).getOrThrow()
    val firstExp = active1.payload.expiresAt

    // Early renewal while tok1 is active should extend on top of firstExp by 1 exact calendar month
    val tok2 = signLicensePayload(
      keyPair.private,
      JSONObject().apply {
        put("v", 1)
        put("licenseId", "NX-M-02")
        put("business", "Negocio Mes")
        put("deviceId", deviceId)
        put("plan", "MONTHLY")
        put("months", 1)
        put("migration", false)
        put("issuedAt", now)
        put("expiresAt", Formatters.addCalendarMonths(now, 1))
      },
    )
    val active2 = repo.activateLicense(tok2).getOrThrow()
    assertEquals(Formatters.addCalendarMonths(firstExp, 1), active2.payload.expiresAt)

    // Anti-clock-rollback: even if system clock says 'now', a recorded maxSeenTimestampMs past expiresAt marks it Expired!
    val rolledBackStatus = verifier.evaluateCurrentStatus(
      activeToken = tok2,
      licenseActivatedAt = now,
      trialStartedAt = now,
      currentDeviceId = deviceId,
      nowMs = now,
      licenseEffectiveExpiresAt = active2.payload.expiresAt,
      maxSeenTimestampMs = active2.payload.expiresAt + 86_400_000L,
    )
    assertTrue(rolledBackStatus is LicenseStatus.Expired)
  }

  @Test
  fun `backup restore preserves active device license and unions consumed tokens`() = runBlocking {
    val kpg = KeyPairGenerator.getInstance("EC")
    kpg.initialize(ECGenParameterSpec("secp256r1"))
    val keyPair = kpg.generateKeyPair()
    val pubBase64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
    val customRepo = NexoRepository(db, SessionPreferences(context), LicenseVerifier(pubBase64))

    customRepo.setupBusinessAndAdmin("Tienda Respaldo", "Luis", "admin", "1234", "CUP", "CUP ", 1_000L).getOrThrow()
    val deviceId = customRepo.getBusinessConfig()!!.installationId
    val now = System.currentTimeMillis()

    val tokA = signLicensePayload(
      keyPair.private,
      JSONObject().apply {
        put("v", 1); put("licenseId", "NX-BK-A"); put("business", "Tienda Respaldo")
        put("deviceId", deviceId); put("plan", "MONTHLY"); put("months", 1)
        put("issuedAt", now - 1_000L); put("expiresAt", Formatters.addCalendarMonths(now, 1))
      },
    )
    customRepo.activateLicense(tokA).getOrThrow()
    val backupJson = backupManager.createBackupJson()

    // Activate newer token B after backup was created
    val tokB = signLicensePayload(
      keyPair.private,
      JSONObject().apply {
        put("v", 1); put("licenseId", "NX-BK-B"); put("business", "Tienda Respaldo")
        put("deviceId", deviceId); put("plan", "MONTHLY"); put("months", 1)
        put("issuedAt", now); put("expiresAt", Formatters.addCalendarMonths(now, 1))
      },
    )
    customRepo.activateLicense(tokB).getOrThrow()

    val preview = backupManager.validateBackup(backupJson).getOrThrow()
    backupManager.restoreVerifiedBackup(preview).getOrThrow()

    val cfgAfterRestore = customRepo.getBusinessConfig()!!
    assertEquals(tokB, cfgAfterRestore.activeLicenseToken)
    assertNotNull(db.consumedLicenseTokenDao().findByLicenseId("NX-BK-A"))
    assertNotNull(db.consumedLicenseTokenDao().findByLicenseId("NX-BK-B"))
  }

  @Test
  fun `physical cash vs bank channel separation isolates Transfermovil from cash audit and tracks detailed inventory audit`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Canales", "Marta", "admin", "1234", "CUP", "CUP ", 10_000L).getOrThrow()
    repository.openShift(0L, "Turno canales", "admin").getOrThrow()

    val prod = repository.saveProduct(
      existingId = null,
      code = "CHAN-01",
      name = "Refresco Lata",
      description = "",
      category = "Bebidas",
      costPriceCents = 100L,
      salePriceCents = 250L,
      initialStock = 10.0,
      minStock = 2.0,
      performedBy = "admin",
    ).getOrThrow()

    // Sell 3 units via Transfermovil (+750), then purchase 5 units via Transfer (-500)
    val now = System.currentTimeMillis()
    repository.confirmSale(
      lines = listOf(SaleCartLine(prod.id, 3.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.TRANSFERMOVIL,
      amountPaidCents = 750L,
      notes = "",
      performedBy = "admin",
    ).getOrThrow() // +750 bank/TM

    repository.confirmPurchase(
      supplierName = "Prov",
      purchaseDate = now,
      lines = listOf(PurchaseCartLine(prod.id, 5.0, 100L)),
      paymentMethod = PaymentMethod.TRANSFER,
      notes = "",
      performedBy = "admin",
    ).getOrThrow() // -500 bank/TM

    repository.recordManualCashMovement(
      isIncome = false,
      amountCents = 100L,
      description = "Comisión bancaria",
      performedBy = "admin",
      paymentMethod = PaymentMethod.TRANSFERMOVIL,
    ).getOrThrow() // -100 bank/TM

    val summary = repository.computeCashSummary(repository.cashMovementsFlow.first())
    assertEquals(10_000L, summary.physicalCashBalanceCents) // Opening 10,000 physical untouched by TM!
    assertEquals(150L, summary.bankTransferBalanceCents) // -500 + 750 - 100 = +150
    assertEquals(10_150L, summary.availableBalanceCents)

    val cashSnapshot = repository.computeCashAuditSnapshot(
      sales = repository.salesFlow.first(),
      purchases = repository.purchasesFlow.first(),
      expenses = repository.expensesFlow.first(),
      cashMovements = repository.cashMovementsFlow.first(),
    )
    assertEquals(10_000L, cashSnapshot.expectedPhysicalCashCents)
    assertEquals(10_150L, cashSnapshot.totalAllChannelsBalanceCents)

    val invDraft = repository.buildInventoryAuditDraft(
      products = repository.productsFlow.first(),
      movements = repository.movementsFlow.first(),
    ).first()
    assertEquals(10.0, invDraft.initialStock, 0.001)
    assertEquals(5.0, invDraft.purchasesQty, 0.001)
    assertEquals(3.0, invDraft.salesQty, 0.001)
    assertEquals(12.0, invDraft.expectedStock, 0.001)
  }

  @Test
  fun `closeShift separates physical cash from transfers and applies inventory write-off adjustments`() = runBlocking {
    repository.setupBusinessAndAdmin(
      businessName = "Tienda Turno",
      ownerName = "Laura",
      username = "admin",
      password = "1234",
      currencyCode = "CUP",
      currencySymbol = "CUP ",
      initialCashCents = 50_000L,
    ).getOrThrow()
    val shiftId = repository.openShift(50_000L, "Apertura", "admin").getOrThrow()

    val prod = repository.saveProduct(
      existingId = null,
      code = "TUR-01",
      name = "Refresco",
      description = "",
      category = "Bebidas",
      costPriceCents = 1_000L,
      salePriceCents = 2_000L,
      initialStock = 10.0,
      minStock = 2.0,
      performedBy = "admin",
    ).getOrThrow()

    // 1 cash sale (+4,000) + 1 Transfermovil sale (+2,000) + 1 cash expense (-500)
    repository.confirmSale(
      lines = listOf(SaleCartLine(prod.id, 2.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.CASH,
      amountPaidCents = 4_000L,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()

    repository.confirmSale(
      lines = listOf(SaleCartLine(prod.id, 1.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.TRANSFERMOVIL,
      amountPaidCents = 2_000L,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()

    repository.recordExpense(
      category = ExpenseCategory.OTHER,
      concept = "Hielo",
      amountCents = 500L,
      expenseDate = System.currentTimeMillis(),
      paymentMethod = PaymentMethod.CASH,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()

    // Expected physical cash = 50,000 + 4,000 - 500 = 53,500
    // Remaining stock = 7.0 -> user counts 5.0 (2.0 bajas = -2,000 cost)
    repository.closeShift(
      shiftId = shiftId,
      countedCashCents = 53_500L,
      breakdownJson = "[]",
      notes = "Cierre OK",
      username = "admin",
      stockDifferenceCents = -2_000L,
      reportedTransferCents = 2_000L,
      stockAdjustments = listOf(com.example.data.repository.ShiftStockAdjustment(prod.id, 5.0)),
    ).getOrThrow()

    val closed = repository.getShift(shiftId)!!
    assertNotNull(closed.closedAt)
    assertEquals(53_500L, closed.expectedCashCents)
    assertEquals(53_500L, closed.countedCashCents)
    // Pure cash difference must be 0 even with Transfermovil sale and stock write-off!
    assertEquals(0L, closed.differenceCents)

    val updatedProduct = db.productDao().getById(prod.id)!!
    assertEquals(5.0, updatedProduct.stock, 0.001)

    val shiftMovements = db.inventoryMovementDao().getAll().filter {
      it.referenceType == "CUADRE_TURNO" && it.referenceId == shiftId
    }
    assertEquals(1, shiftMovements.size)
    assertEquals(-2.0, shiftMovements.first().quantityDelta, 0.001)

    // Opening a second shift with explicit 0L must stay 0L (not fallback to config initialCash)
    val shift2Id = repository.openShift(0L, "Turno 2 vacio", "admin").getOrThrow()
    val shift2 = repository.getShift(shift2Id)!!
    assertEquals(0L, shift2.openingCashCents)
  }

  @Test
  fun `reopenLastShift reverts closing stock adjustments, restores active shift, and generates balance-style shift PDF`() = runBlocking {
    repository.setupBusinessAndAdmin(
      businessName = "Comercial Reapertura",
      ownerName = "Elena",
      username = "admin",
      password = "1234",
      currencyCode = "CUP",
      currencySymbol = "CUP ",
      initialCashCents = 20_000L,
    ).getOrThrow()

    val shift1Id = repository.openShift(20_000L, "Turno 1", "admin").getOrThrow()
    val prod = repository.saveProduct(
      existingId = null,
      code = "REOP-01",
      name = "Jugo Naranja",
      description = "",
      category = "Bebidas",
      costPriceCents = 500L,
      salePriceCents = 1_000L,
      initialStock = 10.0,
      minStock = 2.0,
      performedBy = "admin",
    ).getOrThrow()

    // Mid-shift write-off (1 unit) and sale (2 units) -> remaining stock 7.0
    repository.recordInventoryMovement(
      productId = prod.id,
      type = MovementType.LOSS,
      quantity = 1.0,
      reason = "MERMA - Envase roto",
      performedBy = "admin",
      unitCostCents = prod.costPriceCents,
      timestamp = System.currentTimeMillis() - 5_000L,
      referenceType = "CUADRE_TURNO",
      referenceId = shift1Id,
    ).getOrThrow()
    repository.confirmSale(
      lines = listOf(SaleCartLine(prod.id, 2.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.CASH,
      amountPaidCents = 2_000L,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()
    assertEquals(7.0, db.productDao().getById(prod.id)!!.stock, 0.001)

    // Close shift 1 with closing stock count = 5.0 (2.0 extra closing adjustment)
    repository.closeShift(
      shiftId = shift1Id,
      countedCashCents = 22_000L,
      breakdownJson = "[]",
      notes = "Cierre inicial",
      username = "admin",
      stockDifferenceCents = -1_000L,
      reportedTransferCents = 0L,
      stockAdjustments = listOf(com.example.data.repository.ShiftStockAdjustment(prod.id, 5.0)),
    ).getOrThrow()
    assertEquals(5.0, db.productDao().getById(prod.id)!!.stock, 0.001)

    // Generate Balance-style Shift Report PDF for closed shift 1
    val closedShift = repository.getShift(shift1Id)!!
    val shiftPdf = pdfGenerator.generateShiftReportPdf(
      shift = closedShift,
      config = repository.getBusinessConfig()!!,
      sales = repository.salesFlow.first(),
      purchases = repository.purchasesFlow.first(),
      expenses = repository.expensesFlow.first(),
      cashMovements = repository.cashMovementsFlow.first(),
      inventoryMovements = repository.movementsFlow.first(),
    )
    assertTrue(shiftPdf.exists() && shiftPdf.readText().startsWith("%PDF-"))

    // Reopening shift 1 succeeds, restores active shift, reverts only closing adjustment (back to 7.0), keeps mid-shift write-off
    repository.reopenLastShift(shift1Id, "admin").getOrThrow()
    val reopened = repository.getShift(shift1Id)!!
    assertEquals(null, reopened.closedAt)
    assertEquals(shift1Id, db.workShiftDao().getActive()?.id)
    assertEquals(7.0, db.productDao().getById(prod.id)!!.stock, 0.001)

    // Cannot open or reopen another shift while active shift exists, and cannot reopen older shift once a newer one closes
    repository.closeShift(
      shiftId = shift1Id,
      countedCashCents = 22_000L,
      breakdownJson = "[]",
      notes = "Cierre definitivo",
      username = "admin",
      stockDifferenceCents = 0L,
      reportedTransferCents = 0L,
      stockAdjustments = emptyList(),
    ).getOrThrow()
    val shift2Id = repository.openShift(22_000L, "Turno 2", "admin").getOrThrow()
    assertTrue(repository.reopenLastShift(shift1Id, "admin").isFailure)

    repository.closeShift(
      shiftId = shift2Id,
      countedCashCents = 22_000L,
      breakdownJson = "[]",
      notes = "Cierre 2",
      username = "admin",
      stockDifferenceCents = 0L,
      reportedTransferCents = 0L,
      stockAdjustments = emptyList(),
    ).getOrThrow()
    assertTrue(repository.reopenLastShift(shift1Id, "admin").isFailure)
    assertTrue(repository.reopenLastShift(shift2Id, "admin").isSuccess)
  }

  @Test
  fun `7-day trial and 12 sequential calendar-month codes yield exact 1-year date preserving anchor day`() {
    assertEquals(7L, LicenseContract.TRIAL_DURATION_DAYS)
    assertEquals(300, EmbeddedLicenseCodes.count())
    assertFalse(EmbeddedLicenseCodes.matches(1, "INVALID-CODE-XYZ"))

    val cal = java.util.Calendar.getInstance()
    cal.set(2026, java.util.Calendar.JANUARY, 31, 9, 30, 0)
    cal.set(java.util.Calendar.MILLISECOND, 0)
    var current = cal.timeInMillis
    val anchorDay = 31

    // Month 1 (Jan 31 -> Feb 28 in non-leap 2026)
    current = Formatters.addCalendarMonthsWithAnchor(current, 1, anchorDay)
    val febCal = java.util.Calendar.getInstance().apply { timeInMillis = current }
    assertEquals(java.util.Calendar.FEBRUARY, febCal.get(java.util.Calendar.MONTH))
    assertEquals(28, febCal.get(java.util.Calendar.DAY_OF_MONTH))

    // Month 2 (Feb 28 -> Mar 31 restoring anchor day 31!)
    current = Formatters.addCalendarMonthsWithAnchor(current, 1, anchorDay)
    val marCal = java.util.Calendar.getInstance().apply { timeInMillis = current }
    assertEquals(java.util.Calendar.MARCH, marCal.get(java.util.Calendar.MONTH))
    assertEquals(31, marCal.get(java.util.Calendar.DAY_OF_MONTH))

    // Remaining 10 codes -> total 12 codes = Jan 31, 2027 (1 exact calendar year)
    repeat(10) {
      current = Formatters.addCalendarMonthsWithAnchor(current, 1, anchorDay)
    }
    val endCal = java.util.Calendar.getInstance().apply { timeInMillis = current }
    assertEquals(2027, endCal.get(java.util.Calendar.YEAR))
    assertEquals(java.util.Calendar.JANUARY, endCal.get(java.util.Calendar.MONTH))
    assertEquals(31, endCal.get(java.util.Calendar.DAY_OF_MONTH))
  }

  @Test
  fun `ZIP backup exports images and SHA-256 manifest without Base64 bloat, detects tampering, and keeps JSON compatibility`() = runBlocking {
    val zipMgr = BackupManager(db, imageStore, context)
    repository.setupBusinessAndAdmin("Comercial ZIP", "Luis", "admin", "1234", "CUP", "CUP ", 5_000L).getOrThrow()

    val imgBytes = createSampleJpgFile("zip_prod.jpg").readBytes()
    val savedImgPath = imageStore.saveProductImageBytes(imgBytes)!!
    val savedQrPath = imageStore.saveQrImageBytes(imgBytes)!!

    val prod = repository.saveProduct(
      existingId = null,
      code = "ZIP-01",
      name = "Café Molido",
      description = "",
      category = "Alimentos",
      costPriceCents = 1_500L,
      salePriceCents = 2_500L,
      initialStock = 12.0,
      minStock = 3.0,
      imagePath = savedImgPath,
      performedBy = "admin",
    ).getOrThrow()
    repository.savePaymentAccount(
      existingId = null,
      holderName = "Luis",
      bankName = "BPA",
      accountOrCardNumber = "9205000011112222",
      phoneNumber = "55551234",
      currencyCode = "CUP",
      qrImagePath = savedQrPath,
      supportsTransfer = true,
      supportsTransfermovil = true,
    ).getOrThrow()

    val zipFile = File(context.cacheDir, "nexo_test_backup.zip")
    FileOutputStream(zipFile).use { fos -> zipMgr.createBackupZip(fos) }
    assertTrue(zipFile.exists() && zipFile.length() > 0L)

    // Verify ZIP entries
    val entryNames = mutableSetOf<String>()
    var backupJsonInsideZip = ""
    java.util.zip.ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entryNames += entry.name
        if (entry.name == BackupManager.ZIP_ENTRY_JSON) {
          backupJsonInsideZip = zis.readBytes().toString(StandardCharsets.UTF_8)
        }
        zis.closeEntry()
        entry = zis.nextEntry
      }
    }
    assertTrue(BackupManager.ZIP_ENTRY_JSON in entryNames)
    assertTrue(BackupManager.ZIP_ENTRY_CHECKSUM in entryNames)
    assertTrue(entryNames.any { it.startsWith("images/") })
    assertTrue(entryNames.any { it.startsWith("qr/") })
    assertFalse(backupJsonInsideZip.contains("productImagesBase64"))

    val validPreview = zipMgr.validateBackupZip(zipFile).getOrThrow()
    assertTrue(validPreview.isZip)
    assertEquals(1, validPreview.productsCount)

    // Tamper with backup_data.json inside a copied ZIP -> must fail SHA-256 verification
    val tamperedZip = File(context.cacheDir, "nexo_test_tampered.zip")
    java.util.zip.ZipOutputStream(FileOutputStream(tamperedZip).buffered()).use { zos ->
      java.util.zip.ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          val bytes = zis.readBytes()
          zos.putNextEntry(java.util.zip.ZipEntry(entry.name))
          if (entry.name == BackupManager.ZIP_ENTRY_JSON) {
            zos.write((String(bytes, StandardCharsets.UTF_8) + " ").toByteArray(StandardCharsets.UTF_8))
          } else {
            zos.write(bytes)
          }
          zos.closeEntry()
          zis.closeEntry()
          entry = zis.nextEntry
        }
      }
    }
    assertTrue(zipMgr.validateBackupZip(tamperedZip).isFailure)

    // Modify live product then restore ZIP
    repository.saveProduct(
      existingId = prod.id,
      code = "ZIP-01",
      name = "Nombre Temporal",
      description = "",
      category = "Alimentos",
      costPriceCents = 1_500L,
      salePriceCents = 2_500L,
      initialStock = 1.0,
      minStock = 3.0,
      imagePath = "",
      performedBy = "admin",
    ).getOrThrow()

    zipMgr.restoreVerifiedZip(validPreview).getOrThrow()
    val restoredProd = db.productDao().getById(prod.id)!!
    assertEquals("Café Molido", restoredProd.name)
    assertTrue(File(restoredProd.imagePath).exists())

    // Legacy JSON backup still validates & works
    val legacyJson = zipMgr.createBackupJson()
    val legacyPreview = zipMgr.validateBackup(legacyJson).getOrThrow()
    assertFalse(legacyPreview.isZip)
    assertEquals(1, legacyPreview.productsCount)
  }

  @Test
  fun `ViewModel manages up to 8 simultaneous sale carts without mixing items`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda MultiCarrito", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    val p1 = repository.saveProduct(null, "MC-1", "Agua", "", "Bebidas", 100L, 200L, 20.0, 2.0, performedBy = "admin").getOrThrow()
    val p2 = repository.saveProduct(null, "MC-2", "Pan", "", "Alimentos", 150L, 300L, 20.0, 2.0, performedBy = "admin").getOrThrow()

    val vm = NexoViewModel(repository, backupManager, pdfGenerator, imageStore)
    assertEquals(1, vm.saleCartTabs.value.size)

    // Add item to Cart 1
    assertTrue(vm.addToSaleCart(p1, 2.0))
    assertEquals(1, vm.saleCart.value.size)

    // Create 7 more carts (total 8 max) and confirm 9th is blocked
    repeat(8) { vm.createSaleCart() }
    assertEquals(8, vm.saleCartTabs.value.size)
    assertEquals(7, vm.activeSaleCartIndex.value)
    assertTrue(vm.saleCart.value.isEmpty())

    // Add p2 to Cart 8
    assertTrue(vm.addToSaleCart(p2, 3.0))
    assertEquals(1, vm.saleCart.value.size)
    assertEquals(p2.id, vm.saleCart.value.first().product.id)

    // Switch back to Cart 1 -> still has p1 x2
    vm.selectSaleCart(0)
    assertEquals(1, vm.saleCart.value.size)
    assertEquals(p1.id, vm.saleCart.value.first().product.id)
    assertEquals(2.0, vm.saleCart.value.first().quantity, 0.001)

    // Close Cart 1 -> Cart 8 remains intact with p2 x3
    vm.closeSaleCart(0)
    assertEquals(7, vm.saleCartTabs.value.size)
    vm.selectSaleCart(vm.saleCartTabs.value.lastIndex)
    assertEquals(p2.id, vm.saleCart.value.first().product.id)
  }

  @Test
  fun `shift ticket and purchase receipt render complete data at 58mm and 80mm without truncating large amounts`() = runBlocking {
    repository.setupBusinessAndAdmin("Mega Comercial", "Rosa", "admin", "1234", "CUP", "CUP ", 1_000_000_00L).getOrThrow()
    val shiftId = repository.openShift(1_000_000_00L, "Turno grande", "admin").getOrThrow()

    val lowProd = repository.saveProduct(null, "LOW-1", "Aceite Vegetal", "", "Viveres", 20_000L, 35_000L, 4.0, 5.0, performedBy = "admin").getOrThrow()
    val purchaseId = repository.confirmPurchase(
      supplierName = "Distribuidora Nacional",
      purchaseDate = System.currentTimeMillis(),
      lines = listOf(PurchaseCartLine(lowProd.id, 1.0, 20_000L)),
      paymentMethod = PaymentMethod.CASH,
      notes = "Entrada test",
      performedBy = "admin",
    ).getOrThrow() // stock becomes 5.0, lowStock threshold 5.0

    repository.recordInventoryMovement(
      productId = lowProd.id,
      type = MovementType.LOSS,
      quantity = 2.0,
      reason = "MERMA - Botella rota",
      performedBy = "admin",
      unitCostCents = 20_000L,
      timestamp = System.currentTimeMillis(),
    ).getOrThrow() // stock becomes 3.0 (<= minStock 5.0)

    repository.confirmSale(
      lines = listOf(SaleCartLine(lowProd.id, 1.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.CASH,
      amountPaidCents = 35_000L,
      notes = "",
      performedBy = "admin",
    ).getOrThrow() // stock becomes 2.0

    repository.closeShift(
      shiftId = shiftId,
      countedCashCents = 1_000_150_00L,
      breakdownJson = "[]",
      notes = "Cierre completo",
      username = "admin",
      stockDifferenceCents = 0L,
      reportedTransferCents = 0L,
      stockAdjustments = emptyList(),
    ).getOrThrow()

    val cfg = repository.getBusinessConfig()!!
    val closedShift = repository.getShift(shiftId)!!
    val sales = repository.salesFlow.first()
    val purchases = repository.purchasesFlow.first()
    val expenses = repository.expensesFlow.first()

    val ticket58 = TicketPrinter.shiftPreview(
      shift = closedShift,
      symbol = cfg.currencySymbol,
      dateFormat = cfg.dateFormatPattern,
      paperWidthMm = 58,
      businessName = cfg.businessName,
      sales = sales,
      purchases = purchases,
      expenses = expenses,
    )
    assertTrue(ticket58.contains("1,000,150.00"))
    assertTrue(ticket58.contains("Bajas (P. venta):"))
    assertTrue(ticket58.contains("Aceite Vegetal"))
    assertTrue(ticket58.contains("Stock bajo nuevo"))
    assertTrue(ticket58.lines().all { it.length <= 32 })

    val ticket80 = TicketPrinter.shiftPreview(
      shift = closedShift,
      symbol = cfg.currencySymbol,
      dateFormat = cfg.dateFormatPattern,
      paperWidthMm = 80,
      businessName = cfg.businessName,
      sales = sales,
      purchases = purchases,
      expenses = expenses,
    )
    assertTrue(ticket80.contains("1,000,150.00"))
    assertTrue(ticket80.lines().all { it.length <= 48 })

    val purchase = repository.getPurchaseWithItems(purchaseId)!!
    val purchaseTicket58 = TicketPrinter.purchasePreview(purchase, cfg, paperWidthMm = 58)
    assertTrue(purchaseTicket58.contains("ENTRADA DE INVENTARIO"))
    assertTrue(purchaseTicket58.contains("COSTO TOTAL:"))
    assertTrue(purchaseTicket58.lines().all { it.length <= 32 })

    val purchasePdf = pdfGenerator.generatePurchaseReceiptPdf(purchase, cfg)
    assertTrue(purchasePdf.exists() && purchasePdf.readText().startsWith("%PDF-"))
  }

  @Test
  fun `confirmPurchase locks closed shifts to Capital+ and splits insufficient open-shift cash or transfer without negative balances`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Capital", "Rosa", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    val prod = repository.saveProduct(null, "CAP-1", "Arroz", "", "Granos", 5_000L, 10_000L, 10.0, 2.0, performedBy = "admin").getOrThrow()

    // 1. Shift CLOSED -> CASH & TRANSFER must fail; OWNER (Capital+) succeeds without cash movement
    val closedCash = repository.confirmPurchase(
      supplierName = "Prov Cerrado",
      purchaseDate = System.currentTimeMillis(),
      lines = listOf(PurchaseCartLine(prod.id, 1.0, 5_000L)),
      paymentMethod = PaymentMethod.CASH,
      notes = "",
      performedBy = "admin",
    )
    assertTrue(closedCash.isFailure)

    val closedTransfer = repository.confirmPurchase(
      supplierName = "Prov Cerrado",
      purchaseDate = System.currentTimeMillis(),
      lines = listOf(PurchaseCartLine(prod.id, 1.0, 5_000L)),
      paymentMethod = PaymentMethod.TRANSFER,
      notes = "",
      performedBy = "admin",
    )
    assertTrue(closedTransfer.isFailure)

    val closedOwnerId = repository.confirmPurchase(
      supplierName = "Prov Capital",
      purchaseDate = System.currentTimeMillis(),
      lines = listOf(PurchaseCartLine(prod.id, 2.0, 5_000L)),
      paymentMethod = PaymentMethod.OWNER,
      notes = "Aporte propio",
      performedBy = "admin",
    ).getOrThrow()
    val closedPurchase = repository.getPurchaseWithItems(closedOwnerId)!!.purchase
    assertEquals(null, closedPurchase.shiftId)
    assertEquals(PaymentMethod.OWNER.label, closedPurchase.paymentMethod)
    assertTrue(repository.cashMovementsFlow.first().isEmpty())

    // 2. Shift OPEN with 400.00 cash -> 1,000.00 CASH purchase deducts only 400.00 and sends 600.00 to Capital+
    val shiftId = repository.openShift(40_000L, "Turno caja corta", "admin").getOrThrow()
    val splitCashPurchaseId = repository.confirmPurchase(
      supplierName = "Mayorista A",
      purchaseDate = System.currentTimeMillis(),
      lines = listOf(PurchaseCartLine(prod.id, 2.0, 50_000L)), // 100,000 cents = 1,000.00
      paymentMethod = PaymentMethod.CASH,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()

    val splitCashPurchase = repository.getPurchaseWithItems(splitCashPurchaseId)!!.purchase
    assertTrue(splitCashPurchase.paymentMethod.contains(PaymentMethod.CASH.label))
    assertTrue(splitCashPurchase.paymentMethod.contains("Capital+"))

    val cashPayments = repository.cashMovementsFlow.first().filter {
      it.type == CashMovementType.PURCHASE_PAYMENT && it.referenceId == splitCashPurchaseId
    }
    assertEquals(1, cashPayments.size)
    assertEquals(40_000L, cashPayments.first().amountCents)

    val shiftAfterCash = repository.getShift(shiftId)!!
    val balancesAfterCash = repository.computeCurrentShiftChannelBalances(
      activeShift = shiftAfterCash,
      cashMovements = repository.cashMovementsFlow.first(),
    )
    assertEquals(0L, balancesAfterCash.first)

    // 3. Transfer sale of 300.00 -> 1,000.00 TRANSFER purchase deducts 300.00 and puts 700.00 in Capital+
    repository.confirmSale(
      lines = listOf(SaleCartLine(prod.id, 3.0)), // 3 * 10,000 = 30,000 cents
      discountCents = 0L,
      paymentMethod = PaymentMethod.TRANSFER,
      amountPaidCents = 30_000L,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()

    val splitTransferPurchaseId = repository.confirmPurchase(
      supplierName = "Mayorista B",
      purchaseDate = System.currentTimeMillis(),
      lines = listOf(PurchaseCartLine(prod.id, 2.0, 50_000L)), // 100,000 cents = 1,000.00
      paymentMethod = PaymentMethod.TRANSFER,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()

    val splitTransferPurchase = repository.getPurchaseWithItems(splitTransferPurchaseId)!!.purchase
    assertTrue(splitTransferPurchase.paymentMethod.contains(PaymentMethod.TRANSFER.label))
    assertTrue(splitTransferPurchase.paymentMethod.contains("Capital+"))

    val transferPayments = repository.cashMovementsFlow.first().filter {
      it.type == CashMovementType.PURCHASE_PAYMENT && it.referenceId == splitTransferPurchaseId
    }
    assertEquals(1, transferPayments.size)
    assertEquals(30_000L, transferPayments.first().amountCents)

    val balancesAfterTransfer = repository.computeCurrentShiftChannelBalances(
      activeShift = shiftAfterCash,
      cashMovements = repository.cashMovementsFlow.first(),
    )
    assertEquals(0L, balancesAfterTransfer.first)
    assertEquals(0L, balancesAfterTransfer.second)

    // Closing shift expects 0 cash (never negative)
    repository.closeShift(
      shiftId = shiftId,
      countedCashCents = 0L,
      breakdownJson = "[]",
      notes = "",
      username = "admin",
      stockDifferenceCents = 0L,
      reportedTransferCents = 0L,
      stockAdjustments = emptyList(),
    ).getOrThrow()
    assertEquals(0L, repository.getShift(shiftId)!!.expectedCashCents)
  }

  private suspend fun waitUntilAppState(
    vm: NexoViewModel,
    timeoutMs: Long = 5_000L,
    predicate: (com.example.ui.NexoAppState) -> Boolean,
  ) {
    val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
      vm.appState.collect {}
    }
    try {
      val deadline = System.currentTimeMillis() + timeoutMs
      while (!predicate(vm.appState.value) && System.currentTimeMillis() < deadline) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        kotlinx.coroutines.delay(15L)
      }
      assertTrue("Timed out waiting for NexoViewModel.appState", predicate(vm.appState.value))
    } finally {
      job.cancel()
    }
  }

  @Test
  fun `finance HID scan is ignored until Nueva entrada dialog is open`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Scan", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    repository.saveProduct(null, "EXIST-1", "Jugo Mango", "", "Bebidas", 100L, 200L, 5.0, 1.0, performedBy = "admin").getOrThrow()

    val vm = NexoViewModel(repository, backupManager, pdfGenerator, imageStore)
    waitUntilAppState(vm) { it.products.isNotEmpty() }
    vm.setCurrentRoute("finance")

    // Before opening "Nueva entrada" -> scan does nothing
    vm.handleHardwareScan("EXIST-1")
    assertEquals(null, vm.scannedProductCode.value)
    vm.handleHardwareScan("UNKNOWN-99")
    assertEquals(null, vm.scannedProductCode.value)

    // Inside "Nueva entrada" -> captures both known and unknown codes
    vm.setPurchaseEntryDialogOpen(true)
    vm.handleHardwareScan("EXIST-1")
    assertEquals("EXIST-1", vm.scannedProductCode.value)
    vm.clearScannedProductCode()

    vm.handleHardwareScan("UNKNOWN-99")
    assertEquals("UNKNOWN-99", vm.scannedProductCode.value)
  }

  @Test
  fun `multi-cart tabs reuse lowest free client numbers after deletion and auto-close on sale`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Carritos", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    repository.openShift(0L, "Apertura", "admin").getOrThrow()
    val p1 = repository.saveProduct(null, "TAB-1", "Café", "", "Bebidas", 100L, 200L, 20.0, 1.0, performedBy = "admin").getOrThrow()

    val vm = NexoViewModel(repository, backupManager, pdfGenerator, imageStore)
    waitUntilAppState(vm) { it.products.isNotEmpty() }

    assertEquals(listOf(1), vm.saleCartTabs.value.map { it.clientNumber })
    vm.createSaleCart() // 2
    vm.createSaleCart() // 3
    vm.createSaleCart() // 4
    assertEquals(listOf(1, 2, 3, 4), vm.saleCartTabs.value.map { it.clientNumber })

    // Close Cliente 2 and Cliente 3 -> next created must reuse 2, then 3 (never 5)
    vm.closeSaleCart(1) // removes Cliente 2 -> [1, 3, 4]
    vm.closeSaleCart(1) // removes Cliente 3 -> [1, 4]
    vm.createSaleCart()
    assertEquals(listOf(1, 4, 2), vm.saleCartTabs.value.map { it.clientNumber })
    vm.createSaleCart()
    assertEquals(listOf(1, 4, 2, 3), vm.saleCartTabs.value.map { it.clientNumber })

    // Select Cliente 4 (index 1), add item, checkout -> that tab closes automatically
    vm.selectSaleCart(1)
    assertTrue(vm.addToSaleCart(p1, 1.0))
    var finished = false
    vm.confirmSale(0L, PaymentMethod.CASH, 200L, "", "", null) { finished = true }
    val deadline = System.currentTimeMillis() + 5_000L
    while (!finished && System.currentTimeMillis() < deadline) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      kotlinx.coroutines.delay(15L)
    }
    assertTrue(finished)
    assertEquals(listOf(1, 2, 3), vm.saleCartTabs.value.map { it.clientNumber })
  }

  @Test
  fun `processSaleReturn handles restock vs defective items, cash split to Capital+, and receipt preview`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Devoluciones", "Luis", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    val shiftId = repository.openShift(0L, "Turno dev", "admin").getOrThrow()
    val prod = repository.saveProduct(null, "DEV-1", "Leche", "", "Lácteos", 200L, 500L, 10.0, 2.0, performedBy = "admin").getOrThrow()

    val saleBeforeReturn = repository.confirmSale(
      lines = listOf(SaleCartLine(prod.id, 4.0)), // total = 2000 cents, profit = 1200 cents
      discountCents = 0L,
      paymentMethod = PaymentMethod.CASH,
      amountPaidCents = 2_000L,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()

    // Stock after sale = 6.0; withdraw 1500 cents as expense -> remaining shift cash = 500 cents
    repository.recordExpense(ExpenseCategory.OTHER, "Hielo", 1_500L, System.currentTimeMillis(), PaymentMethod.CASH, "", "admin").getOrThrow()

    val saleId = saleBeforeReturn.sale.id
    val saleItemId = saleBeforeReturn.items.first().id

    // Return 2 units total: 1 restockable (500 cents), 1 defective (500 cents) -> refund 1000 cents cash
    // Shift has only 500 cash -> deducts 500 cash (0 left, never negative) + 500 Capital+
    repository.processSaleReturn(
      saleId = saleId,
      returnLines = listOf(
        SaleReturnLine(saleItemId = saleItemId, quantity = 1.0, restockToSellable = true),
        SaleReturnLine(saleItemId = saleItemId, quantity = 1.0, restockToSellable = false),
      ),
      refundMethod = PaymentMethod.CASH,
      reason = "Caja rota y cambio",
      performedBy = "admin",
    ).getOrThrow()

    // Stock: 6.0 + 1.0 (restock) + 1.0 (defective return) - 1.0 (damaged write-off) = 7.0
    val prodAfter = db.productDao().getById(prod.id)!!
    assertEquals(7.0, prodAfter.stock, 0.001)

    val saleAfter = repository.salesFlow.first().first { it.sale.id == saleId }
    assertEquals(1_000L, saleAfter.sale.returnedCents)
    assertEquals(1_000L, saleAfter.sale.netTotalCents)
    assertEquals(2.0, saleAfter.items.first().returnedQuantity, 0.001)

    val balances = repository.computeCurrentShiftChannelBalances(
      activeShift = repository.getShift(shiftId)!!,
      cashMovements = repository.cashMovementsFlow.first(),
    )
    assertEquals(0L, balances.first) // 2000 - 1500 - 500 = 0 (never negative)

    val cfg = repository.getBusinessConfig()!!
    val receiptTxt = TicketPrinter.salePreview(saleAfter, cfg, 58)
    assertTrue(receiptTxt.contains("Devuelto:"))
    assertTrue(receiptTxt.contains("TOTAL NETO:"))

    val shiftTicket = TicketPrinter.shiftPreview(
      shift = repository.getShift(shiftId)!!,
      symbol = cfg.currencySymbol,
      dateFormat = cfg.dateFormatPattern,
      paperWidthMm = 58,
      businessName = cfg.businessName,
      sales = repository.salesFlow.first(),
      purchases = repository.purchasesFlow.first(),
      expenses = repository.expensesFlow.first(),
      writeOffMovements = repository.movementsFlow.first(),
      cashMovements = repository.cashMovementsFlow.first(),
    )
    assertTrue(shiftTicket.contains("Hielo"))
    assertTrue(shiftTicket.contains("Devoluciones ef.:"))
  }

  @Test
  fun `ProductMetadataCodec, persistent category CRUD, and sale price update work end-to-end`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Cat", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    val encoded = ProductMetadataCodec.composeDescription("Kg", "Importado")
    val (u, note) = ProductMetadataCodec.extractUnitAndDescription(encoded)
    assertEquals("Kg", u)
    assertEquals("Importado", note)

    repository.addSavedCategory("Bebidas Frías").getOrThrow()
    val p = repository.saveProduct(null, "CAT-1", "Refresco", encoded, "Bebidas Frías", 100L, 200L, 5.0, 1.0, performedBy = "admin").getOrThrow()

    repository.renameCategory("Bebidas Frías", "Líquidos").getOrThrow()
    assertEquals("Líquidos", db.productDao().getById(p.id)!!.category)
    assertTrue(repository.savedCategoriesFlow.first().contains("Líquidos"))

    repository.updateProductSalePrice(p.id, 350L).getOrThrow()
    assertEquals(350L, db.productDao().getById(p.id)!!.salePriceCents)

    repository.removeCategory("Líquidos").getOrThrow()
    assertEquals("General", db.productDao().getById(p.id)!!.category)
  }

  @Test
  fun `TicketPrinter encodeLineBytes preserves Spanish accents and enie in PC858 and WPC1252 and normalizes in ASCII`() {
    val sample = "Piña café ÁÉÍÓÚ ñÑ üÜ ¿¡"

    val pc858 = TicketPrinter.encodeLineBytes(sample, PrinterTextEncoding.PC858)
    assertEquals(0xA4.toByte(), pc858[2]) // ñ
    assertEquals(0x82.toByte(), pc858[8]) // é
    assertEquals(0xA5.toByte(), pc858[17]) // Ñ
    assertEquals(0xA8.toByte(), pc858[22]) // ¿
    assertEquals(0xAD.toByte(), pc858[23]) // ¡

    val wpc1252 = TicketPrinter.encodeLineBytes(sample, PrinterTextEncoding.WPC1252)
    assertEquals(0xF1.toByte(), wpc1252[2]) // ñ
    assertEquals(0xE9.toByte(), wpc1252[8]) // é
    assertEquals(0xD1.toByte(), wpc1252[17]) // Ñ

    val ascii = TicketPrinter.encodeLineBytes(sample, PrinterTextEncoding.ASCII)
    assertEquals("Pina cafe AEIOU nN uU ?!", String(ascii, StandardCharsets.US_ASCII))
  }

  @Test
  fun `openShift starts with explicit 0 opening cash even on the first shift or after previous shift cash`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Cero", "Ana", "admin", "1234", "CUP", "CUP ", 50_000L).getOrThrow()

    val firstShiftId = repository.openShift(0L, "Turno 1 en cero", "admin").getOrThrow()
    assertEquals(0L, repository.getShift(firstShiftId)!!.openingCashCents)

    val prod = repository.saveProduct(null, "ZERO-1", "Agua", "", "Bebidas", 100L, 500L, 10.0, 1.0, performedBy = "admin").getOrThrow()
    repository.confirmSale(
      lines = listOf(SaleCartLine(prod.id, 2.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.CASH,
      amountPaidCents = 1_000L,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()

    repository.closeShift(
      shiftId = firstShiftId,
      countedCashCents = 1_000L,
      breakdownJson = "[]",
      notes = "",
      username = "admin",
    ).getOrThrow()

    // Second shift explicitly opened with 0L must stay 0L (not inherited 1_000L)
    val secondShiftId = repository.openShift(0L, "Turno 2 en cero", "admin").getOrThrow()
    assertEquals(0L, repository.getShift(secondShiftId)!!.openingCashCents)
  }

  @Test
  fun `closeShift, shiftPreview, and generateShiftReportPdf value write-offs and consumption at SALE_PRICE when configured`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Valor", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    repository.updateBusinessSettings("Tienda Valor", "Ana", "CUP", "CUP ", "dd/MM/yyyy", "", "", "SALE_PRICE").getOrThrow()

    val shiftId = repository.openShift(0L, "Turno valor venta", "admin").getOrThrow()
    // Cost = 100.00 (10,000), Sale = 250.00 (25,000)
    val prod = repository.saveProduct(null, "VAL-1", "Café Molido", "", "Despensa", 10_000L, 25_000L, 10.0, 1.0, performedBy = "admin").getOrThrow()

    // Owner consumption / write-off of 2 units -> at SALE_PRICE = 500.00 (50,000 cents), at COST = 200.00 (20,000 cents)
    repository.recordInventoryMovement(
      productId = prod.id,
      type = MovementType.LOSS,
      quantity = 2.0,
      reason = "Consumo dueño",
      performedBy = "admin",
    ).getOrThrow()

    repository.closeShift(
      shiftId = shiftId,
      countedCashCents = 0L,
      breakdownJson = "[]",
      notes = "",
      username = "admin",
    ).getOrThrow()

    val closed = repository.getShift(shiftId)!!
    val json = JSONObject(closed.summaryJson)
    assertEquals("SALE_PRICE", json.getString("valuationMethod"))
    assertEquals(50_000L, json.getLong("writeOffCents"))

    val cfg = repository.getBusinessConfig()!!
    val products = repository.productsFlow.first()
    val ticket = TicketPrinter.shiftPreview(
      shift = closed,
      symbol = cfg.currencySymbol,
      dateFormat = cfg.dateFormatPattern,
      paperWidthMm = 58,
      businessName = cfg.businessName,
      sales = repository.salesFlow.first(),
      purchases = repository.purchasesFlow.first(),
      expenses = repository.expensesFlow.first(),
      writeOffMovements = repository.movementsFlow.first(),
      cashMovements = repository.cashMovementsFlow.first(),
      valuationMethod = cfg.inventoryValuationMethod,
      products = products,
    )
    assertTrue(ticket.contains("Bajas (P. venta):"))
    assertTrue(ticket.contains("500.00"))

    val pdf = pdfGenerator.generateShiftReportPdf(
      shift = closed,
      config = cfg,
      sales = repository.salesFlow.first(),
      purchases = repository.purchasesFlow.first(),
      expenses = repository.expensesFlow.first(),
      cashMovements = repository.cashMovementsFlow.first(),
      inventoryMovements = repository.movementsFlow.first(),
      products = products,
    )
    assertTrue(pdf.exists() && pdf.readText().startsWith("%PDF-"))
  }

  @Test
  fun `buildScaledSalesCutDraft scales real shift sales proportionally to target percent without modifying database state`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Corte", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    val shiftId = repository.openShift(0L, "Turno corte", "admin").getOrThrow()
    val p1 = repository.saveProduct(null, "COR-1", "Refresco Cola", "", "Bebidas", 100L, 1_000L, 50.0, 2.0, performedBy = "admin").getOrThrow()
    val p2 = repository.saveProduct(null, "COR-2", "Galleta Dulce", "", "Snacks", 50L, 500L, 50.0, 2.0, performedBy = "admin").getOrThrow()

    // 10 x 10.00 = 100.00 (10,000) Cash + 20 x 5.00 = 100.00 (10,000) Transfer -> Total 200.00 (20,000)
    repository.confirmSale(listOf(SaleCartLine(p1.id, 10.0)), 0L, PaymentMethod.CASH, 10_000L, "", "admin").getOrThrow()
    repository.confirmSale(listOf(SaleCartLine(p2.id, 20.0)), 0L, PaymentMethod.TRANSFER, 10_000L, "", "admin").getOrThrow()

    val shiftSales = repository.salesFlow.first().filter { it.sale.shiftId == shiftId }
    val draft10 = TicketPrinter.buildScaledSalesCutDraft(shiftSales, 10.0)
    assertEquals(10.0, draft10.percent, 0.01)
    assertEquals(20_000L, draft10.realSalesTotalCents)
    assertEquals(2_000L, draft10.totalCents)
    assertEquals(1_000L, draft10.cashSalesCents)
    assertEquals(1_000L, draft10.transferSalesCents)

    val cfg = repository.getBusinessConfig()!!
    val preview = TicketPrinter.partialSalesCutPreview(draft10, repository.getShift(shiftId), cfg, 58)
    assertTrue(preview.contains("CORTE DE VENTAS"))
    assertFalse(preview.contains("10%"))
    assertTrue(preview.contains("20.00"))

    // Database state unchanged
    assertEquals(2, repository.salesFlow.first().size)
  }

  @Test
  fun `inventoryStockPreview and generateAvailableInventoryPdf include only active products with stock greater than zero alphabetically`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Export", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    repository.saveProduct(null, "Z-1", "Zumo Naranja", "", "Bebidas", 100L, 250L, 4.0, 1.0, performedBy = "admin").getOrThrow()
    repository.saveProduct(null, "A-1", "Arroz Blanco", "", "Granos", 200L, 400L, 6.0, 1.0, performedBy = "admin").getOrThrow()
    repository.saveProduct(null, "M-0", "Mantequilla Agotada", "", "Lácteos", 300L, 500L, 0.0, 1.0, performedBy = "admin").getOrThrow()

    val cfg = repository.getBusinessConfig()!!
    val products = repository.productsFlow.first()
    val preview = TicketPrinter.inventoryStockPreview(products, cfg, 58)

    assertTrue(preview.contains("Arroz Blanco"))
    assertTrue(preview.contains("Zumo Naranja"))
    assertFalse(preview.contains("Mantequilla Agotada"))
    assertTrue(preview.indexOf("Arroz Blanco") < preview.indexOf("Zumo Naranja"))

    val pdf = pdfGenerator.generateAvailableInventoryPdf(products, cfg)
    assertTrue(pdf.exists() && pdf.readText().startsWith("%PDF-"))
  }

  @Test
  fun `enforces 550 active product limit while allowing sales and archiving stock-zero items to free slots`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Limite", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    val dao = db.productDao()
    val now = System.currentTimeMillis()
    var zeroStockId = 0L
    var positiveStockId = 0L
    for (i in 1..NexoRepository.MAX_ACTIVE_PRODUCTS) {
      val id = dao.insert(
        com.example.data.local.ProductEntity(
          code = "CAP-$i",
          name = "Producto $i",
          category = "General",
          costPriceCents = 100L,
          salePriceCents = 200L,
          stock = if (i == 1) 0.0 else 5.0,
          minStock = 1.0,
          createdAt = now,
          updatedAt = now,
        ),
      )
      if (i == 1) zeroStockId = id
      if (i == 2) positiveStockId = id
    }
    assertEquals(NexoRepository.MAX_ACTIVE_PRODUCTS, dao.countActiveProducts())

    // 551st active product must fail with clear limit message
    val overflow = repository.saveProduct(
      existingId = null,
      code = "CAP-551",
      name = "Excedente",
      description = "",
      category = "General",
      costPriceCents = 100L,
      salePriceCents = 200L,
      initialStock = 3.0,
      minStock = 1.0,
      performedBy = "admin",
    )
    assertTrue(overflow.isFailure)
    assertTrue(overflow.exceptionOrNull()?.message?.contains("550") == true)

    // Sales must continue working at 550 active products
    val shiftId = repository.openShift(0L, "", "admin").getOrThrow()
    val saleRes = repository.confirmSale(
      lines = listOf(SaleCartLine(positiveStockId, 1.0)),
      discountCents = 0L,
      paymentMethod = PaymentMethod.CASH,
      amountPaidCents = 200L,
      notes = "",
      performedBy = "admin",
    )
    assertTrue(saleRes.isSuccess)
    repository.closeShift(shiftId, 200L, "[]", "", "admin").getOrThrow()

    // Cannot archive a product with stock > 0
    val archiveNonZero = repository.setProductActive(positiveStockId, false)
    assertTrue(archiveNonZero.isFailure)

    // Archiving a stock-0 product frees one slot
    repository.setProductActive(zeroStockId, false).getOrThrow()
    assertEquals(NexoRepository.MAX_ACTIVE_PRODUCTS - 1, dao.countActiveProducts())

    // Can now create a new active product (filling 550/550 again)
    val newProd = repository.saveProduct(
      existingId = null,
      code = "CAP-551",
      name = "Nuevo En Cupo",
      description = "",
      category = "General",
      costPriceCents = 100L,
      salePriceCents = 200L,
      initialStock = 3.0,
      minStock = 1.0,
      performedBy = "admin",
    ).getOrThrow()
    assertEquals(NexoRepository.MAX_ACTIVE_PRODUCTS, dao.countActiveProducts())

    // Reactivating archived item while at 550 active must fail
    val reactivateFull = repository.setProductActive(zeroStockId, true)
    assertTrue(reactivateFull.isFailure)
    assertNotNull(newProd)
  }

  @Test
  fun `low stock alerts trigger once per drop across shifts and reset upon restock or shift reopen`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Alertas", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    val prodA = repository.saveProduct(null, "AL-A", "Azúcar", "", "Granos", 100L, 200L, 5.0, 2.0, performedBy = "admin").getOrThrow()
    val prodB = repository.saveProduct(null, "AL-B", "Sal", "", "Granos", 100L, 200L, 5.0, 2.0, performedBy = "admin").getOrThrow()

    // Shift 1: Sell prodA down to 1.0 (<= minStock 2.0) -> Shift 1 ticket lists Azúcar
    val s1 = repository.openShift(0L, "", "admin").getOrThrow()
    repository.confirmSale(listOf(SaleCartLine(prodA.id, 4.0)), 0L, PaymentMethod.CASH, 800L, "", "admin").getOrThrow()
    repository.closeShift(s1, 800L, "[]", "", "admin").getOrThrow()

    val closed1 = repository.getShift(s1)!!
    val json1 = JSONObject(closed1.summaryJson)
    val arr1 = json1.getJSONArray("lowStockProducts")
    assertEquals(1, arr1.length())
    assertEquals(prodA.id, arr1.getJSONObject(0).getLong("productId"))
    assertEquals(1, json1.getInt("lowStockTotalCount"))
    assertTrue(prodA.id in repository.alertedLowStockIdsFlow.first())

    // Shift 2: prodA is STILL low stock (unchanged), prodB drops to 0.0 -> Shift 2 alerts ONLY prodB
    val s2 = repository.openShift(0L, "", "admin").getOrThrow()
    repository.confirmSale(listOf(SaleCartLine(prodB.id, 5.0)), 0L, PaymentMethod.CASH, 1_000L, "", "admin").getOrThrow()
    repository.closeShift(s2, 1_000L, "[]", "", "admin").getOrThrow()

    val closed2 = repository.getShift(s2)!!
    val json2 = JSONObject(closed2.summaryJson)
    val arr2 = json2.getJSONArray("lowStockProducts")
    assertEquals(1, arr2.length())
    assertEquals(prodB.id, arr2.getJSONObject(0).getLong("productId"))
    assertEquals(2, json2.getInt("lowStockTotalCount"))
    assertEquals(1, json2.getInt("outOfStockTotalCount"))

    // Reopen Shift 2 -> restores alerted set to before Shift 2 (prodA alerted, prodB not yet alerted)
    repository.reopenLastShift(s2, "admin").getOrThrow()
    assertTrue(prodA.id in repository.alertedLowStockIdsFlow.first())
    assertFalse(prodB.id in repository.alertedLowStockIdsFlow.first())
    repository.closeShift(s2, 1_000L, "[]", "", "admin").getOrThrow()
    val reclosed2Arr = JSONObject(repository.getShift(s2)!!.summaryJson).getJSONArray("lowStockProducts")
    assertEquals(1, reclosed2Arr.length())
    assertEquals(prodB.id, reclosed2Arr.getJSONObject(0).getLong("productId"))

    // Restock prodA above minStock via purchase -> clears prodA from alertedLowStockIds
    repository.confirmPurchase(
      supplierName = "Proveedor",
      purchaseDate = System.currentTimeMillis(),
      lines = listOf(PurchaseCartLine(prodA.id, 5.0, 100L)),
      paymentMethod = PaymentMethod.OWNER,
      notes = "",
      performedBy = "admin",
    ).getOrThrow()
    assertFalse(prodA.id in repository.alertedLowStockIdsFlow.first())

    // Shift 3: prodA drops to 2.0 (<= minStock) again -> alerts prodA again, still ignores prodB
    val s3 = repository.openShift(0L, "", "admin").getOrThrow()
    repository.confirmSale(listOf(SaleCartLine(prodA.id, 4.0)), 0L, PaymentMethod.CASH, 800L, "", "admin").getOrThrow()
    repository.closeShift(s3, 800L, "[]", "", "admin").getOrThrow()

    val arr3 = JSONObject(repository.getShift(s3)!!.summaryJson).getJSONArray("lowStockProducts")
    assertEquals(1, arr3.length())
    assertEquals(prodA.id, arr3.getJSONObject(0).getLong("productId"))
  }

  @Test
  fun `escPosSelectCodePage emits PC850 and UTF8 exit Chinese mode commands accurately`() {
    val pc850Cmd = TicketPrinter.escPosSelectCodePage(PrinterTextEncoding.PC850)
    assertEquals(listOf<Byte>(0x1B, 0x74, 0x02), pc850Cmd.toList())

    val utf8Cmd = TicketPrinter.escPosSelectCodePage(PrinterTextEncoding.UTF8)
    assertEquals(listOf<Byte>(0x1C, 0x2E), utf8Cmd.toList())

    val sample = "Ñandú café"
    val pc850Bytes = TicketPrinter.encodeLineBytes(sample, PrinterTextEncoding.PC850)
    assertEquals(0xA5.toByte(), pc850Bytes[0]) // Ñ in CP850
    assertEquals(0xA3.toByte(), pc850Bytes[4]) // ú in CP850
    assertEquals(0x82.toByte(), pc850Bytes[9]) // é in CP850
  }

  @Test
  fun `suggested 30 percent sale price, optional ENTRY reason with atomic sale price update, and clean default categories work`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Margen", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()

    // Default savedCategories must not force "General"
    assertTrue(repository.savedCategoriesFlow.first().isEmpty())

    // 30% suggested markup helper and real markup calculation
    assertEquals(1_300L, com.example.ui.screens.computeSuggested30PercentSalePriceCents(1_000L))
    assertEquals(13_000L, com.example.ui.screens.computeSuggested30PercentSalePriceCents(10_000L))
    val realPct = com.example.ui.screens.computeRealMarkupPercent(1_000L, 1_450L)!!
    assertEquals(45.0, realPct, 0.01)

    val prod = repository.saveProduct(
      existingId = null,
      code = "MARG-1",
      name = "Aceite Cocina",
      description = "",
      category = "General",
      costPriceCents = 1_000L,
      salePriceCents = 1_300L,
      initialStock = 10.0,
      minStock = 2.0,
      performedBy = "admin",
    ).getOrThrow()
    assertTrue(repository.savedCategoriesFlow.first().isEmpty())
    repository.openShift(0L, "", "admin").getOrThrow()

    // LOSS without reason must still fail
    val lossNoReason = repository.recordInventoryMovement(
      productId = prod.id,
      type = MovementType.LOSS,
      quantity = 1.0,
      reason = "   ",
      performedBy = "admin",
    )
    assertTrue(lossNoReason.isFailure)

    // ENTRY with blank reason succeeds with default reason and atomically updates sale price
    repository.recordInventoryMovement(
      productId = prod.id,
      type = MovementType.ENTRY,
      quantity = 10.0,
      reason = "",
      performedBy = "admin",
      unitCostCents = 2_000L,
      newSalePriceCents = 2_600L,
    ).getOrThrow()

    val updatedProd = db.productDao().getById(prod.id)!!
    assertEquals(20.0, updatedProd.stock, 0.001)
    assertEquals(1_500L, updatedProd.costPriceCents) // weighted average of 10@1000 + 10@2000
    assertEquals(2_600L, updatedProd.salePriceCents)
    val entryMovement = repository.movementsFlow.first().first { it.productId == prod.id && it.type == MovementType.ENTRY }
    assertEquals("Entrada manual de inventario", entryMovement.reason)
  }

  @Test
  fun `multi cart reconciliation removes depleted products and clamps partial stock after sale`() = runBlocking {
    repository.setupBusinessAndAdmin("MultiCarrito", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    repository.login("admin", "1234").getOrThrow()
    repository.openShift(0L, "", "admin").getOrThrow()
    val acond = repository.saveProduct(null, "ACOND-1", "Acondicionador", "", "Cuidado", 500L, 1_000L, 1.0, 0.0, performedBy = "admin").getOrThrow()
    val jabon = repository.saveProduct(null, "JAB-1", "Jabón", "", "Cuidado", 200L, 400L, 3.0, 0.0, performedBy = "admin").getOrThrow()

    val vm = NexoViewModel(
      repository = repository,
      backupManager = backupManager,
      pdfGenerator = pdfGenerator,
      imageStore = imageStore,
    )
    waitUntilAppState(vm) {
      it.products.size >= 2 && it.authState is com.example.ui.AuthGateState.Authenticated
    }

    // Add last unit of Acondicionador to Cart 1, then create Cart 2 and add same last unit + 3 Jabón
    assertTrue(vm.addToSaleCart(acond, 1.0))
    assertTrue(vm.addToSaleCart(jabon, 2.0))
    vm.createSaleCart()
    assertTrue(vm.addToSaleCart(acond, 1.0))
    assertTrue(vm.addToSaleCart(jabon, 3.0))

    // Switch back to Cart 1 and complete sale
    vm.selectSaleCart(0)
    var completed = false
    vm.confirmSale(0L, PaymentMethod.CASH, 1_800L, "", "", null) { completed = true }
    val saleDeadline = System.currentTimeMillis() + 5_000L
    while (!completed && System.currentTimeMillis() < saleDeadline) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      kotlinx.coroutines.delay(15L)
    }
    assertTrue(completed)

    // Cart 1 auto-closed upon checkout; Cart 2 (Cliente 2) must now have dropped Acondicionador (stock 0) and clamped Jabón from 3 -> 1
    val cart2Items = vm.saleCartTabs.value.first { it.clientNumber == 2 }.items
    assertFalse(cart2Items.any { it.product.id == acond.id })
    val jabonInCart2 = cart2Items.firstOrNull { it.product.id == jabon.id }
    assertNotNull(jabonInCart2)
    assertEquals(1.0, jabonInCart2!!.quantity, 0.001)
  }

  @Test
  fun `shift close cash-stock compensation evaluates at sale price and marks compensated cuadre`() = runBlocking {
    repository.setupBusinessAndAdmin("Cuadre Compensado", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    val shId = repository.openShift(0L, "", "admin").getOrThrow()
    val prod = repository.saveProduct(null, "CMP-1", "Refresco", "", "Bebidas", 500L, 1_000L, 5.0, 1.0, performedBy = "admin").getOrThrow()

    // Physical count = 4 (-1 unit = -1000 cents at sale price), counted cash = +1000 cents -> compensated!
    val eval = com.example.core.evaluateShiftCuadre(
      cashDiffCents = 1_000L,
      transferDiffCents = 0L,
      stockValueCents = -1_000L,
      valuationMethod = "SALE_PRICE",
      excessUnits = 0.0,
    )
    assertEquals(com.example.core.ShiftCuadreStatus.COMPENSATED, eval.status)
    assertEquals(0L, eval.netBalanceCents)

    repository.closeShift(
      shiftId = shId,
      countedCashCents = 1_000L,
      breakdownJson = "[]",
      notes = "Venta sin registrar cubierta con efectivo",
      username = "admin",
      stockDifferenceCents = -1_000L,
      reportedTransferCents = 0L,
      stockAdjustments = listOf(com.example.data.repository.ShiftStockAdjustment(prod.id, 4.0)),
    ).getOrThrow()

    val closed = repository.getShift(shId)!!
    val json = JSONObject(closed.summaryJson)
    assertTrue(json.getBoolean("isCompensated"))
    assertEquals(0L, json.getLong("netBalanceCents"))
    assertEquals(4.0, db.productDao().getById(prod.id)!!.stock, 0.001)

    val preview = TicketPrinter.shiftPreview(
      shift = closed,
      symbol = "CUP ",
      dateFormat = "dd/MM/yyyy",
      paperWidthMm = 58,
      businessName = "Cuadre Compensado",
    )
    assertTrue(preview.contains("CUADRE COMPENSADO"))
  }

  @Test
  fun `seller account creation, deactivation, login role, and permission restrictions work end-to-end`() = runBlocking {
    repository.setupBusinessAndAdmin("Tienda Roles", "Ana", "admin", "1234", "CUP", "CUP ", 0L).getOrThrow()
    val seller = repository.createSellerUser("Pedro Pérez", "pedro", "9999").getOrThrow()
    assertEquals("SELLER", seller.role)
    assertTrue(seller.isActive)

    // Deactivated seller cannot log in
    repository.setUserActive(seller.id, false).getOrThrow()
    assertTrue(repository.login("pedro", "9999").isFailure)

    // Reactivated seller can log in and reset password works
    repository.setUserActive(seller.id, true).getOrThrow()
    repository.resetUserPassword(seller.id, "8888").getOrThrow()
    val loggedSeller = repository.login("pedro", "8888").getOrThrow()
    assertEquals("SELLER", loggedSeller.role)

    // Seller can open a shift, sell, and record expense
    val prod = repository.saveProduct(null, "ROL-1", "Café", "", "Bebidas", 100L, 250L, 10.0, 1.0, performedBy = "admin").getOrThrow()
    val shId = repository.openShift(0L, "", loggedSeller.username).getOrThrow()
    val sale = repository.confirmSale(listOf(SaleCartLine(prod.id, 2.0)), 0L, PaymentMethod.CASH, 500L, "", loggedSeller.username).getOrThrow()
    assertEquals(shId, sale.sale.shiftId)
    val expId = repository.recordExpense(ExpenseCategory.OTHER, "Hielo", 100L, System.currentTimeMillis(), PaymentMethod.CASH, "", loggedSeller.username).getOrThrow()
    val exp = db.expenseDao().getAll().first { it.id == expId }
    assertEquals(shId, exp.shiftId)

    // ViewModel blocks seller from closing shift or modifying settings
    val vm = NexoViewModel(repository, backupManager, pdfGenerator, imageStore)
    waitUntilAppState(vm) { it.isSeller }
    assertTrue(vm.appState.value.isSeller)
    var closeCalled = false
    vm.closeShift(shId, 400L, "[]", "") { closeCalled = true }
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    kotlinx.coroutines.delay(150)
    org.robolectric.shadows.ShadowLooper.idleMainLooper()
    assertFalse(closeCalled)
    assertNotNull(repository.activeShiftFlow.first())
  }
}



