package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.core.TicketPrinter
import com.example.data.local.PaymentMethod
import com.example.data.local.ProductEntity
import com.example.data.local.SaleWithItems
import com.example.ui.NexoAppState
import com.example.ui.SaleCartEntry
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.ClearTextButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ProductThumbnail
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalNexoColors
import kotlin.math.roundToLong

@Composable
fun SalesScreen(
  state: NexoAppState,
  cart: List<SaleCartEntry>,
  lastCompletedSale: SaleWithItems?,
  isBusy: Boolean,
  onAddToCart: (ProductEntity) -> Unit,
  onAddToCartWithQty: (ProductEntity, Double) -> Boolean = { p, _ -> onAddToCart(p); true },
  onUpdateCartQty: (Long, Double) -> Unit,
  onRemoveFromCart: (Long) -> Unit,
  onClearCart: () -> Unit,
  onConfirmSale: (
    discountCents: Long,
    paymentMethod: PaymentMethod,
    amountPaidCents: Long,
    notes: String,
    customerName: String,
    paymentAccountId: Long?,
    onDone: () -> Unit,
  ) -> Unit,
  onOpenReceipt: (SaleWithItems) -> Unit,
  onDismissReceipt: () -> Unit,
  onShareReceiptPdf: (SaleWithItems) -> Unit,
  onPrintReceiptPdf: (Context, SaleWithItems) -> Unit,
  onPrintTicket: (SaleWithItems) -> Unit,
  onBarcodeNotFoundCreateProduct: (String) -> Unit = {},
  onMessage: (String) -> Unit = {},
) {
  val nexo = LocalNexoColors.current
  val sym = state.config?.currencySymbol ?: "CUP "
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val canWrite = state.licenseStatus.canWrite
  val context = LocalContext.current
  val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (!granted) onMessage("Permiso de Bluetooth no concedido. No se puede imprimir el ticket.")
  }

  var selectedTab by remember { mutableIntStateOf(0) }
  var productSearch by remember { mutableStateOf("") }
  var showCheckoutDialog by remember { mutableStateOf(false) }
  var editingQtyEntry by remember { mutableStateOf<SaleCartEntry?>(null) }
  var showPosScanner by remember { mutableStateOf(false) }
  var showTicketPreview by remember { mutableStateOf(false) }

  val filteredProducts = remember(state.products, productSearch) {
    val q = productSearch.trim().lowercase()
    state.products.filter { p ->
      p.stock > 0.0 && (q.isEmpty() || p.name.lowercase().contains(q) || p.code.lowercase().contains(q))
    }.distinctBy { it.id }
  }

  val cartSubtotalCents = remember(cart) {
    cart.sumOf { (it.product.salePriceCents.toDouble() * it.quantity).roundToLong() }
  }
  val cartCostCents = remember(cart) {
    cart.sumOf { (it.product.costPriceCents.toDouble() * it.quantity).roundToLong() }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    TabRow(selectedTabIndex = selectedTab) {
      Tab(
        selected = selectedTab == 0,
        onClick = { selectedTab = 0 },
        text = { Text("Nueva Venta") },
        modifier = Modifier.testTag("sales_tab_pos"),
      )
      Tab(
        selected = selectedTab == 1,
        onClick = { selectedTab = 1 },
        text = { Text("Historial (${state.sales.size})") },
        modifier = Modifier.testTag("sales_tab_history"),
      )
    }

    if (selectedTab == 0) {
      Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
          modifier = Modifier.weight(1f),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          item {
            OutlinedTextField(
              value = productSearch,
              onValueChange = { productSearch = it },
              placeholder = { Text("Buscar producto por nombre o código...") },
              leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
              trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  ClearTextButton(value = productSearch, onClear = { productSearch = "" })
                  IconButton(
                    onClick = { showPosScanner = true },
                    modifier = Modifier.testTag("pos_scan_barcode_button"),
                  ) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Escanear código de barras")
                  }
                }
              },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("pos_product_search"),
            )
          }

          if (cart.isNotEmpty()) {
            item {
              Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                border = BorderStroke(1.dp, nexo.mediumBlue.copy(alpha = 0.35f)),
              ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "Carrito (${cart.size} productos)",
                      style = MaterialTheme.typography.titleSmall,
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                    TextButton(onClick = onClearCart) { Text("Vaciar") }
                  }

                  cart.forEach { entry ->
                    val lineTotal = (entry.product.salePriceCents.toDouble() * entry.quantity).roundToLong()
                    Column(
                      modifier = Modifier.fillMaxWidth(),
                      verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Text(
                          text = entry.product.name,
                          style = MaterialTheme.typography.bodyMedium,
                          fontWeight = FontWeight.SemiBold,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.weight(1f),
                        )
                        IconButton(
                          onClick = { onRemoveFromCart(entry.product.id) },
                          modifier = Modifier.size(36.dp),
                        ) {
                          Icon(Icons.Outlined.DeleteOutline, contentDescription = "Quitar", tint = nexo.loss)
                        }
                      }
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                      ) {
                        Text(
                          text = "${Formatters.formatMoney(entry.product.salePriceCents, sym)} c/u • ${Formatters.formatMoney(lineTotal, sym)}",
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                          IconButton(
                            onClick = { onUpdateCartQty(entry.product.id, entry.quantity - 1.0) },
                            modifier = Modifier.size(36.dp),
                          ) {
                            Icon(Icons.Outlined.Remove, contentDescription = "Restar cantidad")
                          }
                          Surface(
                            onClick = { editingQtyEntry = entry },
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, nexo.cardBorder),
                          ) {
                            Text(
                              text = Formatters.formatQuantity(entry.quantity),
                              style = MaterialTheme.typography.titleSmall,
                              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                          }
                          IconButton(
                            onClick = { onUpdateCartQty(entry.product.id, entry.quantity + 1.0) },
                            modifier = Modifier.size(36.dp),
                          ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Sumar cantidad")
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
          }

          item {
            Text(
              text = "Catálogo disponible",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onBackground,
            )
          }

          if (filteredProducts.isEmpty()) {
            item {
              EmptyStateCard(
                icon = Icons.Outlined.ShoppingCart,
                title = "Sin productos con existencias",
                description = "Los productos agotados se muestran en Inventario hasta que repongas stock.",
              )
            }
          } else {
            items(filteredProducts, key = { it.id }) { product ->
              val hasStock = product.stock > 0.0
              Card(
                shape = MaterialTheme.shapes.small,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, nexo.cardBorder),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  ProductThumbnail(
                    imagePath = product.imagePath,
                    contentDescription = "Foto de ${product.name}",
                    size = 44.dp,
                  )
                  Spacer(Modifier.width(10.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "${product.code} • ${product.name}",
                      style = MaterialTheme.typography.titleSmall,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "Precio: ${Formatters.formatMoney(product.salePriceCents, sym)} • Stock: ${Formatters.formatQuantity(product.stock)}",
                      style = MaterialTheme.typography.bodySmall,
                      color = if (hasStock) MaterialTheme.colorScheme.onSurfaceVariant else nexo.loss,
                    )
                  }
                  Spacer(Modifier.width(8.dp))
                  Button(
                    onClick = { onAddToCart(product) },
                    enabled = canWrite && hasStock,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("add_to_cart_${product.code}"),
                  ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Agregar", maxLines = 1, softWrap = false)
                  }
                }
              }
            }
          }
        }

        // Sticky POS Checkout Bar
        if (cart.isNotEmpty()) {
          Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            modifier = Modifier
              .fillMaxWidth()
              .padding(12.dp),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                  text = "Subtotal: ${Formatters.formatMoney(cartSubtotalCents, sym)}",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                val estGross = cartSubtotalCents - cartCostCents
                Text(
                  text = "Ganancia bruta est.: ${Formatters.formatMoney(estGross, sym)}",
                  style = MaterialTheme.typography.bodySmall,
                  color = if (estGross >= 0L) nexo.profit else nexo.loss,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Button(
                onClick = { showCheckoutDialog = true },
                enabled = canWrite && !isBusy,
                modifier = Modifier.height(48.dp).testTag("pos_checkout_button"),
              ) {
                Icon(Icons.Outlined.PointOfSale, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Cobrar", maxLines = 1, softWrap = false)
              }
            }
          }
        }
      }
    } else {
      // Past Sales History
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (state.sales.isEmpty()) {
          item {
            EmptyStateCard(
              icon = Icons.Outlined.ReceiptLong,
              title = "Sin ventas registradas",
              description = "Las ventas confirmadas y sus comprobantes aparecerán aquí.",
            )
          }
        } else {
          items(state.sales, key = { it.sale.id }) { saleWithItems ->
            val s = saleWithItems.sale
            val saleSym = s.currencySymbol.ifBlank { sym }
            Card(
              onClick = { onOpenReceipt(saleWithItems) },
              shape = MaterialTheme.shapes.medium,
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, nexo.cardBorder),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = s.receiptNumber + if (s.customerName.isNotBlank()) " • ${s.customerName}" else "",
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = nexo.mediumBlue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  Spacer(Modifier.width(8.dp))
                  StatusPill(
                    text = s.paymentMethod,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                  )
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "${saleWithItems.items.size} productos • ${Formatters.formatDateTime(s.timestamp, df)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = Formatters.formatMoney(s.totalCents, saleSym),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                  )
                }
                Text(
                  text = "Costo: ${Formatters.formatMoney(s.totalCostCents, saleSym)}  •  Ganancia bruta: ${Formatters.formatMoney(s.grossProfitCents, saleSym)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (s.grossProfitCents >= 0L) nexo.profit else nexo.loss,
                )
              }
            }
          }
        }
      }
    }
  }

  if (showPosScanner) {
    BarcodeScannerDialog(
      title = "Escáner Continuo POS",
      onDismiss = { showPosScanner = false },
      onCodeScanned = { /* Handled inline inside continuous scanner */ },
      continuousPosMode = true,
      products = state.products,
      cart = cart,
      currencySymbol = sym,
      onAddScannedToCart = { product, qty ->
        val added = onAddToCartWithQty(product, qty)
        if (added) {
          onMessage("${Formatters.formatQuantity(qty)}x ${product.name} agregado al carrito")
        }
        added
      },
      onCreateMissingProduct = { missingCode ->
        showPosScanner = false
        onBarcodeNotFoundCreateProduct(missingCode)
      },
    )
  }

  if (showCheckoutDialog) {
    val activeCurrencyCode = state.config?.currencyCode ?: "CUP"
    val matchingDenominations = remember(state.cashDenominations, activeCurrencyCode) {
      state.cashDenominations
        .filter { it.currencyCode.equals(activeCurrencyCode, ignoreCase = true) }
        .ifEmpty { state.cashDenominations }
        .distinctBy { it.id }
    }
    CheckoutSaleDialog(
      subtotalCents = cartSubtotalCents,
      currencySymbol = sym,
      paymentAccounts = state.paymentAccounts,
      cashDenominations = matchingDenominations,
      isBusy = isBusy,
      onDismiss = { showCheckoutDialog = false },
      onConfirm = { discountCents, method, amountPaidCents, notes, customerName, paymentAccountId ->
        onConfirmSale(discountCents, method, amountPaidCents, notes, customerName, paymentAccountId) {
          showCheckoutDialog = false
        }
      },
    )
  }

  lastCompletedSale?.let { sale ->
    SaleReceiptDialog(
      saleWithItems = sale,
      currencySymbol = sym,
      dateFormat = df,
      businessName = state.config?.businessName ?: "Nexo Contable",
      onDismiss = onDismissReceipt,
      onSharePdf = { onShareReceiptPdf(sale) },
      onPrintPdf = { onPrintReceiptPdf(context, sale) },
      onPrintTicket = { showTicketPreview = true },
    )
  }

  if (showTicketPreview && lastCompletedSale != null) {
    val sale = lastCompletedSale!!
    val config = state.config
    AlertDialog(
      onDismissRequest = { showTicketPreview = false },
      title = { Text("Vista previa del ticket") },
      text = {
        Text(
          text = if (config != null) TicketPrinter.salePreview(sale, config) else "Sin configuración de negocio",
          style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
          modifier = Modifier.verticalScroll(rememberScrollState()),
        )
      },
      confirmButton = {
        TextButton(onClick = {
          showTicketPreview = false
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
          ) {
            bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
          } else {
            onPrintTicket(sale)
          }
        }) { Text("Imprimir") }
      },
      dismissButton = { TextButton(onClick = { showTicketPreview = false }) { Text("Cancelar") } },
    )
  }

  editingQtyEntry?.let { entry ->
    var qtyText by remember(entry) { mutableStateOf(Formatters.formatQuantity(entry.quantity)) }
    var qtyError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { editingQtyEntry = null },
      title = { Text("Cantidad: ${entry.product.name}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Disponible en inventario: ${Formatters.formatQuantity(entry.product.stock)}",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = qtyText,
            onValueChange = { qtyText = it; qtyError = null },
            label = { Text("Cantidad") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("pos_exact_qty_input"),
          )
          if (qtyError != null) {
            Text(qtyError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        Button(onClick = {
          val parsed = Formatters.parseQuantity(qtyText)
          when {
            parsed == null || parsed <= 0.0 -> qtyError = "Ingresa una cantidad mayor a cero."
            parsed > entry.product.stock -> qtyError = "Supera el stock disponible."
            else -> {
              onUpdateCartQty(entry.product.id, parsed)
              editingQtyEntry = null
            }
          }
        }) { Text("Aplicar") }
      },
      dismissButton = {
        TextButton(onClick = { editingQtyEntry = null }) { Text("Cancelar") }
      },
    )
  }
}
