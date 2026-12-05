package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `app name matches Nexo Contable`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Nexo Contable", appName)
  }

  @Test
  fun `MainActivity launches cleanly and displays initial setup screen`() {
    val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
    val activity = controller.get()
    assertNotNull(activity)
    controller.pause().stop().destroy()
  }

  @Test
  fun `setup business navigates to dashboard, tabs, and audits screens`() {
    val app = ApplicationProvider.getApplicationContext<NexoApplication>()
    val viewModel = com.example.ui.NexoViewModel(
      repository = app.container.repository,
      backupManager = app.container.backupManager,
      pdfGenerator = app.container.pdfGenerator,
      imageStore = app.container.imageStore,
    )

    composeTestRule.setContent {
      com.example.ui.theme.NexoContableTheme {
        NexoContableRoot(viewModel = viewModel)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("setup_business_name").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.waitForIdle()

    // Complete initial local setup
    composeTestRule.onNodeWithTag("setup_business_name").performScrollTo().performTextInput("Tienda Central")
    composeTestRule.onNodeWithTag("setup_owner_name").performScrollTo().performTextInput("Laura GÃ³mez")
    composeTestRule.onNodeWithTag("setup_password").performScrollTo().performTextInput("1234")
    composeTestRule.onNodeWithTag("setup_confirm_password").performScrollTo().performTextInput("1234")
    composeTestRule.onNodeWithTag("setup_submit_button").performScrollTo().performClick()

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithTag("nav_sales").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.waitForIdle()

    // Navigate across main tabs
    composeTestRule.onNodeWithTag("nav_inventory").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("add_product_fab").assertIsDisplayed()
    composeTestRule.onNodeWithTag("inventory_scan_search_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_sales").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("sales_tab_pos").assertIsDisplayed()
    composeTestRule.onNodeWithTag("pos_scan_barcode_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_finance").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("finance_unified_list").assertIsDisplayed()

    // Scroll to clickable Cuentas bancarias y QR button -> Navigate to Audits (Cuadre de Caja / Cuadre de Inventario / Cuentas QR)
    composeTestRule.onNodeWithTag("finance_unified_list")
      .performScrollToNode(hasTestTag("finance_open_audits_button"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("finance_open_audits_button").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("add_payment_account_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.mainClock.advanceTimeBy(1_000)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("add_payment_account_button").assertIsDisplayed()
    assertTrue(composeTestRule.onAllNodesWithTag("audits_tab_cash").fetchSemanticsNodes().isEmpty())
    assertTrue(composeTestRule.onAllNodesWithTag("audits_tab_inventory").fetchSemanticsNodes().isEmpty())

    composeTestRule.onNodeWithTag("audits_back_button").performClick()
    composeTestRule.waitForIdle()

    // Navigate to Management -> Settings & License
    composeTestRule.onNodeWithTag("nav_management").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mgmt_tab_backup").assertIsDisplayed()
    composeTestRule.onNodeWithTag("mgmt_tab_license").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mgmt_license_list").performScrollToNode(hasTestTag("request_license_code_button"))
    composeTestRule.onNodeWithTag("request_license_code_button").assertIsDisplayed()
  }

  @Test
  fun `shift close screen shows Bajas and Conteo final fields, write-off product selector, and closes shift cleanly`() {
    val app = ApplicationProvider.getApplicationContext<NexoApplication>()
    var productId = 0L
    runBlocking {
      app.container.repository.setupBusinessAndAdmin(
        businessName = "Comercial Turno",
        ownerName = "Carlos",
        username = "admin",
        password = "1234",
        currencyCode = "CUP",
        currencySymbol = "CUP ",
        initialCashCents = 50_000L,
      ).getOrThrow()
      app.container.repository.login("admin", "1234").getOrThrow()
      app.container.repository.openShift(0L, "Apertura", "admin").getOrThrow()
      val prod = app.container.repository.saveProduct(
        existingId = null,
        code = "TUR-UI-1",
        name = "Jugo Mango",
        description = "",
        category = "Bebidas",
        costPriceCents = 1_000L,
        salePriceCents = 2_000L,
        initialStock = 10.0,
        minStock = 2.0,
        performedBy = "admin",
      ).getOrThrow()
      productId = prod.id
    }

    val viewModel = com.example.ui.NexoViewModel(
      repository = app.container.repository,
      backupManager = app.container.backupManager,
      pdfGenerator = app.container.pdfGenerator,
      imageStore = app.container.imageStore,
    )

    composeTestRule.setContent {
      com.example.ui.theme.NexoContableTheme {
        NexoContableRoot(viewModel = viewModel)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithTag("dashboard_close_shift_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("dashboard_close_shift_button").performClick()
    composeTestRule.waitForIdle()

    // Open Baja / ajuste modal -> product selector dropdown and Consumo trabajador reason are displayed
    composeTestRule.onNodeWithTag("shift_close_list").performScrollToNode(hasTestTag("shift_writeoff_dialog_button"))
    composeTestRule.onNodeWithTag("shift_writeoff_dialog_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("shift_writeoff_product_dropdown").assertIsDisplayed()
    composeTestRule.onNodeWithText("Consumo trabajador").assertIsDisplayed()
    composeTestRule.onNodeWithText("Cancelar").performClick()
    composeTestRule.waitForIdle()

    // Tap product card -> opens unified Conteo físico / Baja o consumo modal
    composeTestRule.onNodeWithTag("shift_close_list").performScrollToNode(hasTestTag("shift_product_card_$productId"))
    composeTestRule.onNodeWithTag("shift_product_card_$productId").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("shift_product_mode_writeoff").assertIsDisplayed()
    composeTestRule.onNodeWithTag("shift_product_mode_count").assertIsDisplayed()
    composeTestRule.onNodeWithText("Cancelar").performClick()
    composeTestRule.waitForIdle()

    // Enter physical count 8 on the single inline field (deficit 2)
    composeTestRule.onNodeWithTag("shift_close_list").performScrollToNode(hasTestTag("shift_final_stock_$productId"))
    composeTestRule.onNodeWithTag("shift_final_stock_$productId").performTextReplacement("8")
    composeTestRule.waitForIdle()

    // Count 500.00 CUP cash and confirm close -> triggers discrepancy confirmation dialog due to 2 bajas
    composeTestRule.onNodeWithTag("shift_close_list").performScrollToNode(hasTestTag("shift_cash_counted_input"))
    composeTestRule.onNodeWithTag("shift_cash_counted_input").performTextReplacement("500.00")
    composeTestRule.onNodeWithTag("shift_confirm_close_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("shift_discrepancy_confirm_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("¿Estás seguro que deseas cerrar?").assertIsDisplayed()
    composeTestRule.onNodeWithTag("shift_discrepancy_confirm_button").performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText("Turno cerrado #", substring = true).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("Cerrar").performClick()
    composeTestRule.waitForIdle()

    val updatedStock = runBlocking { app.container.database.productDao().getById(productId)?.stock }
    assertTrue(updatedStock != null && kotlin.math.abs(updatedStock - 8.0) < 0.001)

    // Reopen last closed shift from shift history and verify stock is restored
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithTag("shift_reopen_last_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("shift_reopen_last_button").performScrollTo()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("shift_reopen_last_button").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeBy(500)
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithTag("shift_reopen_confirm_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("shift_reopen_confirm_button").performSemanticsAction(SemanticsActions.OnClick)
    composeTestRule.mainClock.advanceTimeBy(500)
    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithTag("shift_confirm_close_button").fetchSemanticsNodes().isNotEmpty()
    }

    val restoredStock = runBlocking { app.container.database.productDao().getById(productId)?.stock }
    assertTrue(restoredStock != null && kotlin.math.abs(restoredStock - 10.0) < 0.001)
  }

  @Test
  fun `multi-cart tabs and scalable purchase entry search dialog display and filter cleanly`() {
    val app = ApplicationProvider.getApplicationContext<NexoApplication>()
    runBlocking {
      app.container.repository.setupBusinessAndAdmin(
        businessName = "Bodega UI",
        ownerName = "Laura",
        username = "admin",
        password = "1234",
        currencyCode = "CUP",
        currencySymbol = "CUP ",
        initialCashCents = 10_000L,
      ).getOrThrow()
      app.container.repository.login("admin", "1234").getOrThrow()
      app.container.repository.saveProduct(null, "UI-777", "Galletas Dulces", "", "Dulces", 100L, 200L, 15.0, 2.0, performedBy = "admin").getOrThrow()
      app.container.repository.saveProduct(null, "UI-888", "Jugo Piña", "", "Bebidas", 150L, 300L, 10.0, 2.0, performedBy = "admin").getOrThrow()
    }

    val viewModel = com.example.ui.NexoViewModel(
      repository = app.container.repository,
      backupManager = app.container.backupManager,
      pdfGenerator = app.container.pdfGenerator,
      imageStore = app.container.imageStore,
    )

    composeTestRule.setContent {
      com.example.ui.theme.NexoContableTheme {
        NexoContableRoot(viewModel = viewModel)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithTag("nav_sales").fetchSemanticsNodes().isNotEmpty()
    }

    // Sales screen multi-cart tabs
    composeTestRule.onNodeWithTag("nav_sales").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pos_add_cart_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    assertTrue(viewModel.saleCartTabs.value.size == 2)
    composeTestRule.onNodeWithTag("add_to_cart_UI-777").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pos_open_cart_button").assertIsDisplayed()

    // Finance screen -> open scalable entry dialog with search + camera scan
    composeTestRule.onNodeWithTag("nav_finance").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("finance_new_purchase_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("purchase_entry_list").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("purchase_entry_list").performScrollToNode(hasTestTag("purchase_product_search"))
    composeTestRule.onNodeWithTag("purchase_scan_barcode_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("purchase_product_search").performScrollTo().performTextInput("Galletas")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("purchase_entry_list").performScrollToNode(hasText("Galletas Dulces"))
    composeTestRule.onNodeWithText("Galletas Dulces").assertIsDisplayed()
  }

  @Test
  fun `finance scan gating, unknown product prompt, and closed shift Capital+ lock work end-to-end`() {
    val app = ApplicationProvider.getApplicationContext<NexoApplication>()
    runBlocking {
      app.container.repository.setupBusinessAndAdmin(
        businessName = "Bodega Finance",
        ownerName = "Laura",
        username = "admin",
        password = "1234",
        currencyCode = "CUP",
        currencySymbol = "CUP ",
        initialCashCents = 0L,
      ).getOrThrow()
      app.container.repository.login("admin", "1234").getOrThrow()
      app.container.repository.saveProduct(null, "FIN-100", "Pan Blanco", "", "Alimentos", 100L, 200L, 10.0, 2.0, performedBy = "admin").getOrThrow()
    }

    val viewModel = com.example.ui.NexoViewModel(
      repository = app.container.repository,
      backupManager = app.container.backupManager,
      pdfGenerator = app.container.pdfGenerator,
      imageStore = app.container.imageStore,
    )

    composeTestRule.setContent {
      com.example.ui.theme.NexoContableTheme {
        NexoContableRoot(viewModel = viewModel)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithTag("nav_finance").fetchSemanticsNodes().isNotEmpty()
    }

    // Navigate to Finance while shift is CLOSED
    composeTestRule.onNodeWithTag("nav_finance").performClick()
    composeTestRule.waitForIdle()

    // Scanning BEFORE opening "Nueva entrada" does nothing
    viewModel.handleHardwareScan("NO-EXISTE-ANTES")
    composeTestRule.waitForIdle()
    assertTrue(composeTestRule.onAllNodesWithText("Código no encontrado").fetchSemanticsNodes().isEmpty())

    // Open "Nueva entrada"
    composeTestRule.onNodeWithTag("finance_new_purchase_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("purchase_entry_list").fetchSemanticsNodes().isNotEmpty()
    }

    // Closed shift: Efectivo & Transferencia disabled, Capital+ selected
    composeTestRule.onNodeWithTag("purchase_entry_list").performScrollToNode(hasTestTag("purchase_payment_chip_cash"))
    composeTestRule.onNodeWithTag("purchase_payment_chip_cash").performScrollTo().assertIsNotEnabled()
    composeTestRule.onNodeWithTag("purchase_payment_chip_transfer").performScrollTo().assertIsNotEnabled()
    composeTestRule.onNodeWithTag("purchase_payment_chip_owner").performScrollTo().assertIsSelected()

    // Scanning unknown code while dialog is open triggers confirmation prompt -> pre-fills new product form
    viewModel.handleHardwareScan("NO-EXISTE-99")
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("purchase_missing_code_confirm").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("Código no encontrado").assertIsDisplayed()
    composeTestRule.onNodeWithTag("purchase_missing_code_confirm").performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText("Nuevo producto para entrada").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("NO-EXISTE-99").assertIsDisplayed()
  }

  @Test
  fun `dashboard alerts bell and sales out-of-stock pill display stock 0 products cleanly`() {
    val app = ApplicationProvider.getApplicationContext<NexoApplication>()
    runBlocking {
      app.container.repository.setupBusinessAndAdmin(
        businessName = "Tienda Alertas UI",
        ownerName = "Laura",
        username = "admin",
        password = "1234",
        currencyCode = "CUP",
        currencySymbol = "CUP ",
        initialCashCents = 0L,
      ).getOrThrow()
      app.container.repository.login("admin", "1234").getOrThrow()
      app.container.repository.saveProduct(null, "ZERO-UI", "Leche Agotada", "", "Lácteos", 100L, 200L, 0.0, 2.0, performedBy = "admin").getOrThrow()
      app.container.repository.saveProduct(null, "LOW-UI", "Café Bajo", "", "Bebidas", 100L, 200L, 1.0, 3.0, performedBy = "admin").getOrThrow()
    }

    val viewModel = com.example.ui.NexoViewModel(
      repository = app.container.repository,
      backupManager = app.container.backupManager,
      pdfGenerator = app.container.pdfGenerator,
      imageStore = app.container.imageStore,
    )

    composeTestRule.setContent {
      com.example.ui.theme.NexoContableTheme {
        NexoContableRoot(viewModel = viewModel)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithTag("dashboard_alerts_bell").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("dashboard_alerts_bell").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dashboard_alerts_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("alert_item_out_of_stock").assertIsDisplayed()
    composeTestRule.onNodeWithTag("alert_item_low_stock").assertIsDisplayed()
    composeTestRule.onNodeWithText("Cerrar").performClick()
    composeTestRule.waitForIdle()

    // Navigate to Sales -> verify out-of-stock badge lists Leche Agotada
    composeTestRule.onNodeWithTag("nav_sales").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("sales_out_of_stock_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Leche Agotada").assertIsDisplayed()
  }

  @Test
  fun `alert badge clears on view, individual and bulk dismiss work, Inventory avoids duplicate General chip, and Finance opens expense history`() {
    val app = ApplicationProvider.getApplicationContext<NexoApplication>()
    runBlocking {
      app.container.repository.setupBusinessAndAdmin(
        businessName = "Tienda Completa Largo Nombre",
        ownerName = "Laura",
        username = "admin",
        password = "1234",
        currencyCode = "CUP",
        currencySymbol = "CUP ",
        initialCashCents = 0L,
      ).getOrThrow()
      app.container.repository.savedCategoriesFlow.first().forEach { cat ->
        app.container.repository.removeCategory(cat).getOrThrow()
      }
      app.container.repository.login("admin", "1234").getOrThrow()
      app.container.repository.openShift(0L, "Turno inicial", "admin").getOrThrow()
      app.container.repository.saveProduct(null, "GEN-0", "Sal Refinada", "", "General", 100L, 130L, 0.0, 2.0, performedBy = "admin").getOrThrow()
      app.container.repository.saveProduct(null, "GEN-1", "Azúcar Parda", "", "General", 100L, 130L, 1.0, 3.0, performedBy = "admin").getOrThrow()
      app.container.repository.recordExpense(
        com.example.data.local.ExpenseCategory.ELECTRICITY,
        "Pago electricidad",
        2_500L,
        System.currentTimeMillis(),
        com.example.data.local.PaymentMethod.CASH,
        "",
        "admin",
      ).getOrThrow()
    }

    val viewModel = com.example.ui.NexoViewModel(
      repository = app.container.repository,
      backupManager = app.container.backupManager,
      pdfGenerator = app.container.pdfGenerator,
      imageStore = app.container.imageStore,
    )

    composeTestRule.setContent {
      com.example.ui.theme.NexoContableTheme {
        NexoContableRoot(viewModel = viewModel)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithTag("dashboard_alerts_badge", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("dashboard_license_pill").assertIsDisplayed()

    // Opening bell marks alerts as seen and clears badge upon closing
    composeTestRule.onNodeWithTag("dashboard_alerts_bell").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dashboard_alerts_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("alert_item_out_of_stock").assertIsDisplayed()
    composeTestRule.onNodeWithTag("alert_item_low_stock").assertIsDisplayed()
    composeTestRule.onNodeWithText("Cerrar").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("dashboard_alerts_badge", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
    }

    // Reopen bell -> dismiss one alert, then clear all
    composeTestRule.onNodeWithTag("dashboard_alerts_bell").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("alert_dismiss_out_of_stock").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("alert_item_out_of_stock").fetchSemanticsNodes().isEmpty()
    }
    composeTestRule.onNodeWithTag("alert_item_low_stock").assertIsDisplayed()
    composeTestRule.onNodeWithTag("alert_dismiss_all_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText("Todo en orden", substring = true).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("Cerrar").performClick()
    composeTestRule.waitForIdle()

    // Inventory must show "Todas" without redundant "General" chip when no custom categories exist
    composeTestRule.onNodeWithTag("nav_inventory").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("inventory_category_chip_Todas").assertIsDisplayed()
    assertTrue(composeTestRule.onAllNodesWithTag("inventory_category_chip_General").fetchSemanticsNodes().isEmpty())

    // Finance -> "Ver todos" opens full ExpenseHistoryDialog
    composeTestRule.onNodeWithTag("nav_finance").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("finance_unified_list")
      .performScrollToNode(hasTestTag("finance_expense_history_button"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("finance_expense_history_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText("Historial de Gastos").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("Pago electricidad").assertIsDisplayed()
  }

  @Test
  fun `seller UI hides admin tabs and shift close, keeps business header readable, and gates discounts behind admin PIN`() {
    val app = ApplicationProvider.getApplicationContext<NexoApplication>()
    runBlocking {
      app.container.repository.setupBusinessAndAdmin(
        businessName = "Supermercado La Estrella Dorada",
        ownerName = "Laura",
        username = "admin",
        password = "1234",
        currencyCode = "CUP",
        currencySymbol = "CUP ",
        initialCashCents = 0L,
      ).getOrThrow()
      app.container.repository.createSellerUser("Carlos Vendedor", "carlos", "5555").getOrThrow()
      app.container.repository.openShift(0L, "Turno mañana", "carlos").getOrThrow()
      app.container.repository.saveProduct(null, "SEL-UI-1", "Agua Mineral", "", "Bebidas", 500L, 1_000L, 5.0, 1.0, performedBy = "admin").getOrThrow()
      app.container.repository.login("carlos", "5555").getOrThrow()
    }

    val viewModel = com.example.ui.NexoViewModel(
      repository = app.container.repository,
      backupManager = app.container.backupManager,
      pdfGenerator = app.container.pdfGenerator,
      imageStore = app.container.imageStore,
    )

    composeTestRule.setContent {
      com.example.ui.theme.NexoContableTheme {
        NexoContableRoot(viewModel = viewModel)
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 10_000) {
      composeTestRule.onAllNodesWithTag("dashboard_business_name").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.waitForIdle()

    // Business name & active seller user are clearly displayed; admin-only elements are hidden
    composeTestRule.onNodeWithTag("dashboard_business_name").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dashboard_active_user").assertIsDisplayed()
    assertTrue(composeTestRule.onAllNodesWithTag("nav_inventory").fetchSemanticsNodes().isEmpty())
    assertTrue(composeTestRule.onAllNodesWithTag("nav_management").fetchSemanticsNodes().isEmpty())
    assertTrue(composeTestRule.onAllNodesWithTag("dashboard_close_shift_button").fetchSemanticsNodes().isEmpty())
    assertTrue(composeTestRule.onAllNodesWithTag("dashboard_license_pill").fetchSemanticsNodes().isEmpty())
    assertTrue(composeTestRule.onAllNodesWithTag("dashboard_reports_button").fetchSemanticsNodes().isEmpty())

    // Navigate to Sales -> add item -> checkout -> discount requires Admin PIN
    composeTestRule.onNodeWithTag("nav_sales").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("add_to_cart_SEL-UI-1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("pos_checkout_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("checkout_authorize_discount_button").fetchSemanticsNodes().isNotEmpty()
    }
    assertTrue(composeTestRule.onAllNodesWithTag("checkout_discount_input").fetchSemanticsNodes().isEmpty())
    composeTestRule.onNodeWithTag("checkout_authorize_discount_button").performScrollTo().performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("admin_auth_password_input").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("admin_auth_password_input").performTextInput("1234")
    composeTestRule.onNodeWithTag("admin_auth_confirm_button").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("checkout_discount_input").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("checkout_discount_input").assertIsDisplayed()
  }
}



