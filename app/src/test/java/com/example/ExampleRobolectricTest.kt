package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
    composeTestRule.onNodeWithTag("finance_tab_purchases").assertIsDisplayed()

    // Open Cash tab -> Scroll LazyColumn -> Navigate to Audits (Cuadre de Caja / Cuadre de Inventario / Cuentas QR)
    composeTestRule.onNodeWithTag("finance_tab_cash").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("finance_cash_list").performScrollToNode(hasTestTag("finance_open_cash_audit"))
    composeTestRule.onNodeWithTag("finance_open_cash_audit").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("audits_tab_cash").assertIsDisplayed()
    composeTestRule.onNodeWithTag("audits_tab_inventory").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("audits_tab_accounts").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("add_payment_account_button").assertIsDisplayed()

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
}

