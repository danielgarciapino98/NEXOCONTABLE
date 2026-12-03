package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.TextButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.core.Formatters
import com.example.core.ProductMetadataCodec
import com.example.core.TicketPrinter
import com.example.data.local.MovementType
import com.example.data.local.ProductEntity
import com.example.data.repository.NexoRepository
import com.example.ui.NexoAppState
import com.example.ui.components.AutoShrinkSingleLineText
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.ClearTextButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ProductThumbnail
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalNexoColors
import java.io.File

enum class InventoryFilterMode {
  ALL,
  LOW_STOCK,
  OUT_OF_STOCK,
  ARCHIVED,
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InventoryScreen(
  state: NexoAppState,
  isBusy: Boolean,
  initialFilterMode: InventoryFilterMode = InventoryFilterMode.ALL,
  externalNewProductCode: String? = null,
  onClearExternalNewProductCode: () -> Unit = {},
  scannedProduct: ProductEntity? = null,
  onClearScannedProduct: () -> Unit = {},
  onAdjustStock: (Long, Double, String, String, () -> Unit) -> Unit = { _, _, _, _, _ -> },
  onScanResult: (String) -> Unit = {},
  onCreateTempCameraUri: () -> Pair<Uri, File>? = { null },
  onSaveProductImageUri: (Uri, (String) -> Unit) -> Unit = { _, _ -> },
  onSaveProductImageFile: (File, (String) -> Unit) -> Unit = { _, _ -> },
  onSaveProduct: (
    existingId: Long?,
    code: String,
    name: String,
    description: String,
    category: String,
    costPriceCents: Long,
    salePriceCents: Long,
    initialStock: Double,
    minStock: Double,
    imagePath: String?,
    keepExistingImageWhenNull: Boolean,
    onSaved: () -> Unit,
  ) -> Unit,
  onRecordMovement: (
    productId: Long,
    type: MovementType,
    quantity: Double,
    reason: String,
    allowNegativeAuthorized: Boolean,
    unitCostCents: Long?,
    timestamp: Long?,
    newSalePriceCents: Long?,
    onDone: () -> Unit,
  ) -> Unit,
  onVerifyAdminPassword: suspend (String) -> Boolean,
  onDecodeCropBitmapFromUri: (suspend (Uri) -> Result<Bitmap>)? = null,
  onDecodeCropBitmapFromFile: (suspend (File) -> Result<Bitmap>)? = null,
  onSaveCroppedBitmap: ((Bitmap, (String) -> Unit) -> Unit)? = null,
  onAddCategory: (String, () -> Unit) -> Unit = { _, cb -> cb() },
  onRenameCategory: (String, String, () -> Unit) -> Unit = { _, _, cb -> cb() },
  onRemoveCategory: (String, () -> Unit) -> Unit = { _, cb -> cb() },
  printerPaperWidthMm: Int = 58,
  onPrintAvailableInventoryTicket: () -> Unit = {},
  onSaveAvailableInventoryPdf: (Context, Uri) -> Unit = { _, _ -> },
  onShareAvailableInventoryPdf: () -> Unit = {},
  onPrintAvailableInventoryPdf: (Context) -> Unit = {},
  onSetProductActive: (Long, Boolean, () -> Unit) -> Unit = { _, _, cb -> cb() },
  onMessage: (String) -> Unit = {},
) {
  val nexo = LocalNexoColors.current
  val sym = state.config?.currencySymbol ?: "CUP "
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val canWrite = state.licenseStatus.canWrite
  val context = LocalContext.current
  val saveAvailablePdfLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.CreateDocument("application/pdf"),
  ) { uri ->
    if (uri != null) onSaveAvailableInventoryPdf(context, uri)
  }
  val btPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (!granted) onMessage("Permiso de Bluetooth no concedido. No se puede imprimir el ticket.")
  }

  var selectedTab by remember { mutableIntStateOf(0) }
  var searchQuery by remember { mutableStateOf("") }
  val searchFocusRequester = remember { FocusRequester() }
  var selectedCategory by remember { mutableStateOf("Todas") }
  var filterMode by remember { mutableStateOf(initialFilterMode) }
  LaunchedEffect(initialFilterMode) {
    filterMode = initialFilterMode
  }

  var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
  var showCreateDialog by remember { mutableStateOf(false) }
  var prefillCodeForNew by remember { mutableStateOf("") }
  var movementTargetProduct by remember { mutableStateOf<ProductEntity?>(null) }
  var adjustTargetProduct by remember { mutableStateOf<ProductEntity?>(null) }
  var menuProduct by remember { mutableStateOf<ProductEntity?>(null) }
  var showSearchScanner by remember { mutableStateOf(false) }
  var showCategoriesDialog by remember { mutableStateOf(false) }
  var showAvailableExportDialog by remember { mutableStateOf(false) }
  var hideScannedDialog by remember { mutableStateOf(false) }
  val (availableStockCount, outOfStockCount, lowStockCount) = remember(state.products) {
    var avail = 0
    var out = 0
    var low = 0
    for (p in state.products) {
      if (p.isActive && p.stock > 0.0) avail++
      if (p.stock <= 0.0) out++
      if (p.stock <= p.minStock) low++
    }
    Triple(avail, out, low)
  }
  LaunchedEffect(scannedProduct) {
    if (scannedProduct != null) hideScannedDialog = false
  }

  LaunchedEffect(externalNewProductCode) {
    if (!externalNewProductCode.isNullOrBlank()) {
      selectedTab = 0
      editingProduct = null
      prefillCodeForNew = externalNewProductCode
      showCreateDialog = true
      onClearExternalNewProductCode()
    }
  }

  val mergedCategoryNames = remember(state.savedCategories, state.products) {
    (state.savedCategories + state.products.map { it.category })
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinctBy { it.lowercase() }
      .sortedWith(
        compareBy<String> { !it.equals("General", ignoreCase = true) }
          .thenBy { it.lowercase() }
      )
  }

  val categories = remember(mergedCategoryNames, state.products) {
    val nonGeneral = mergedCategoryNames.filterNot { it.equals("General", ignoreCase = true) }
    val hasGeneralProducts = state.products.any { it.category.equals("General", ignoreCase = true) }
    val visible = when {
      nonGeneral.isEmpty() -> emptyList()
      hasGeneralProducts -> mergedCategoryNames
      else -> nonGeneral
    }
    listOf("Todas") + visible
  }
  LaunchedEffect(categories) {
    if (selectedCategory !in categories) {
      selectedCategory = "Todas"
    }
  }

  val filteredProducts = remember(state.products, state.archivedProducts, searchQuery, selectedCategory, filterMode) {
    val q = searchQuery.trim().lowercase()
    val source = if (filterMode == InventoryFilterMode.ARCHIVED) state.archivedProducts else state.products
    source.filter { p ->
      val matchQuery = q.isEmpty() ||
        p.name.lowercase().contains(q) ||
        p.code.lowercase().contains(q) ||
        p.category.lowercase().contains(q)
      val matchCat = selectedCategory == "Todas" || p.category.equals(selectedCategory, ignoreCase = true)
      val matchMode = when (filterMode) {
        InventoryFilterMode.ALL, InventoryFilterMode.ARCHIVED -> true
        InventoryFilterMode.LOW_STOCK -> p.stock <= p.minStock
        InventoryFilterMode.OUT_OF_STOCK -> p.stock <= 0.0
      }
      matchQuery && matchCat && matchMode
    }.sortedBy { it.name.lowercase() }
  }

  val totalCostValue = remember(state.products) {
    state.products.sumOf { (it.stock.coerceAtLeast(0.0) * it.costPriceCents.toDouble()).toLong() }
  }
  val totalSaleValue = remember(state.products) {
    state.products.sumOf { (it.stock.coerceAtLeast(0.0) * it.salePriceCents.toDouble()).toLong() }
  }

  Scaffold(
    floatingActionButton = {
      if (selectedTab == 0 && canWrite) {
        FloatingActionButton(
          onClick = {
            editingProduct = null
            prefillCodeForNew = ""
            showCreateDialog = true
          },
          containerColor = MaterialTheme.colorScheme.primary,
          modifier = Modifier.testTag("add_product_fab"),
        ) {
          Icon(Icons.Outlined.Add, contentDescription = "Nuevo producto")
        }
      }
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      TabRow(selectedTabIndex = selectedTab) {
        Tab(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          text = { Text("Productos (${state.products.size}/${NexoRepository.MAX_ACTIVE_PRODUCTS})") },
          modifier = Modifier.testTag("inventory_tab_products"),
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          text = { Text("Movimientos (${state.movements.size})") },
          modifier = Modifier.testTag("inventory_tab_movements"),
        )
      }

      if (selectedTab == 0) {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          item {
            Card(
              shape = MaterialTheme.shapes.medium,
              colors = CardDefaults.cardColors(containerColor = nexo.navy),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Valor del Inventario (Costo)",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFCBD5E1),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  AutoShrinkSingleLineText(
                    text = Formatters.formatMoney(totalCostValue, sym),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    minFontSize = 11.sp,
                  )
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                  Text(
                    text = "Valor Potencial Venta",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFCBD5E1),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  AutoShrinkSingleLineText(
                    text = Formatters.formatMoney(totalSaleValue, sym),
                    style = MaterialTheme.typography.titleMedium,
                    color = nexo.profitContainer,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    minFontSize = 11.sp,
                  )
                }
              }
            }
          }

          item {
            OutlinedTextField(
              value = searchQuery,
              onValueChange = { searchQuery = it },
              placeholder = { Text("Buscar por código, nombre o categoría...") },
              leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
              trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  ClearTextButton(value = searchQuery, onClear = { searchQuery = "" })
                  IconButton(
                    onClick = { showSearchScanner = true },
                    modifier = Modifier.testTag("inventory_scan_search_button"),
                  ) {
                    Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Escanear código")
                  }
                }
              },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().focusRequester(searchFocusRequester).testTag("product_search_input"),
            )
          }

          item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                if (canWrite) {
                  FilterChip(
                    selected = showCategoriesDialog,
                    onClick = { showCategoriesDialog = true },
                    leadingIcon = { Icon(Icons.Outlined.Category, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Categorías", maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("inventory_manage_categories_button"),
                  )
                }
                FilterChip(
                  selected = filterMode == InventoryFilterMode.OUT_OF_STOCK,
                  onClick = {
                    filterMode = if (filterMode == InventoryFilterMode.OUT_OF_STOCK) {
                      InventoryFilterMode.ALL
                    } else {
                      InventoryFilterMode.OUT_OF_STOCK
                    }
                  },
                  label = { Text("Agotados ($outOfStockCount)", maxLines = 1, softWrap = false) },
                  modifier = Modifier.testTag("inventory_filter_out_of_stock"),
                )
                FilterChip(
                  selected = filterMode == InventoryFilterMode.LOW_STOCK,
                  onClick = {
                    filterMode = if (filterMode == InventoryFilterMode.LOW_STOCK) {
                      InventoryFilterMode.ALL
                    } else {
                      InventoryFilterMode.LOW_STOCK
                    }
                  },
                  label = { Text("Poco inventario ($lowStockCount)", maxLines = 1, softWrap = false) },
                  modifier = Modifier.testTag("inventory_filter_low_stock"),
                )
                if (state.archivedProducts.isNotEmpty() || filterMode == InventoryFilterMode.ARCHIVED) {
                  FilterChip(
                    selected = filterMode == InventoryFilterMode.ARCHIVED,
                    onClick = {
                      filterMode = if (filterMode == InventoryFilterMode.ARCHIVED) {
                        InventoryFilterMode.ALL
                      } else {
                        InventoryFilterMode.ARCHIVED
                      }
                    },
                    leadingIcon = { Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Archivados (${state.archivedProducts.size})", maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("inventory_filter_archived"),
                  )
                }
              }
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                categories.forEach { cat ->
                  FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat, maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("inventory_category_chip_$cat"),
                  )
                }
              }
            }
          }

          if (state.products.size >= NexoRepository.MAX_ACTIVE_PRODUCTS) {
            item {
              Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = nexo.warningContainer),
                border = BorderStroke(1.dp, nexo.warning.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth().testTag("inventory_limit_banner"),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.Top,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = nexo.warning, modifier = Modifier.size(20.dp))
                  Text(
                    text = "Catálogo al máximo (${state.products.size}/${NexoRepository.MAX_ACTIVE_PRODUCTS} activos). Archiva productos en desuso (stock 0) para liberar espacio o solicita al desarrollador (+53 54344906) la actualización Plus.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }
              }
            }
          }

          item {
            OutlinedButton(
              onClick = { showAvailableExportDialog = true },
              enabled = state.config != null && availableStockCount > 0,
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("inventory_export_available_button"),
            ) {
              Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text(
                text = "Exportar / imprimir disponible ($availableStockCount)",
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          if (filteredProducts.isEmpty()) {
            item {
              EmptyStateCard(
                icon = Icons.Outlined.Inventory2,
                title = "Sin productos que mostrar",
                description = if (filterMode == InventoryFilterMode.ARCHIVED) {
                  "No tienes productos archivados."
                } else {
                  "Toca el botón + para registrar productos (hasta ${NexoRepository.MAX_ACTIVE_PRODUCTS} activos)."
                },
              )
            }
          } else {
            items(filteredProducts, key = { it.id }) { product ->
              val isOutOfStock = product.stock <= 0.0
              val isLow = product.stock <= product.minStock
              val isNegative = product.stock < 0.0
              Card(
                modifier = Modifier.fillMaxWidth().combinedClickable(
                  onClick = {},
                  onLongClick = { menuProduct = product },
                ),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                  1.dp,
                  if (isNegative || isOutOfStock) nexo.loss else if (isLow) nexo.warning else nexo.cardBorder,
                ),
              ) {
                Column(modifier = Modifier.padding(14.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    ProductThumbnail(
                      imagePath = product.imagePath,
                      contentDescription = "Foto de ${product.name}",
                      size = 52.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      val (unitLabel, cleanNotes) = ProductMetadataCodec.extractUnitAndDescription(product.description)
                      Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                          text = product.code,
                          style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                          color = nexo.mediumBlue,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                          text = "${product.category} • $unitLabel",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                      Text(
                        text = product.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      if (cleanNotes.isNotBlank()) {
                        Text(
                          text = cleanNotes,
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }

                    Spacer(Modifier.width(6.dp))
                    StatusPill(
                      text = when {
                        isOutOfStock -> "Agotado (${Formatters.formatQuantity(product.stock)})"
                        else -> "Stock: ${Formatters.formatQuantity(product.stock)}"
                      },
                      color = when {
                        isNegative || isOutOfStock -> nexo.loss
                        isLow -> nexo.warning
                        else -> nexo.profit
                      },
                      containerColor = when {
                        isNegative || isOutOfStock -> nexo.lossContainer
                        isLow -> nexo.warningContainer
                        else -> nexo.profitContainer
                      },
                    )
                  }

                  Spacer(Modifier.height(10.dp))
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = "Costo: ${Formatters.formatMoney(product.costPriceCents, sym)}  •  Venta: ${Formatters.formatMoney(product.salePriceCents, sym)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = "Mínimo: ${Formatters.formatQuantity(product.minStock)}" +
                          when {
                            !product.isActive -> "  •  Archivado (no consume cupo)"
                            isOutOfStock -> "  •  Oculto en POS hasta reponer"
                            else -> ""
                          },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!product.isActive || isOutOfStock) nexo.loss else MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    if (!product.isActive && canWrite) {
                      Spacer(Modifier.width(8.dp))
                      TextButton(
                        onClick = { onSetProductActive(product.id, true) {} },
                        enabled = !isBusy,
                        modifier = Modifier.testTag("reactivate_product_${product.id}"),
                      ) {
                        Icon(Icons.Outlined.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reactivar")
                      }
                    }
                  }
                }
              }
            }
          }
          item { Spacer(Modifier.height(72.dp)) }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (state.movements.isEmpty()) {
            item {
              EmptyStateCard(
                icon = Icons.Outlined.SwapVert,
                title = "Sin movimientos registrados",
                description = "Cada venta, compra, entrada, pérdida o ajuste queda registrado aquí.",
              )
            }
          } else {
            items(state.movements, key = { it.id }) { mv ->
              val positive = mv.quantityDelta >= 0.0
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
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "${mv.productNameSnapshot} (${mv.productCodeSnapshot})",
                      style = MaterialTheme.typography.titleSmall,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "${mv.type.label} • ${mv.reason}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                      text = "${Formatters.formatDateTime(mv.timestamp, df)} • Stock: ${Formatters.formatQuantity(mv.previousStock)} -> ${Formatters.formatQuantity(mv.newStock)}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = "${if (positive) "+" else ""}${Formatters.formatQuantity(mv.quantityDelta)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (positive) nexo.profit else nexo.loss,
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showSearchScanner) {
    BarcodeScannerDialog(
      title = "Buscar Producto por Código",
      onDismiss = { showSearchScanner = false },
      onCodeScanned = { scanned ->
        showSearchScanner = false
        onScanResult(scanned)
      },
    )
  }

  if (showCreateDialog || editingProduct != null) {
    key(editingProduct?.id ?: -1L) {
    ProductFormDialog(
      existing = editingProduct,
      prefillCode = prefillCodeForNew,
      existingProducts = state.products,
      currencySymbol = sym,
      isBusy = isBusy,
      activeProductsCount = state.products.size,
      onCreateTempCameraUri = onCreateTempCameraUri,
      onSaveProductImageUri = onSaveProductImageUri,
      onSaveProductImageFile = onSaveProductImageFile,
      availableCategories = mergedCategoryNames,
      onCreateCategory = onAddCategory,
      onDecodeCropBitmapFromUri = onDecodeCropBitmapFromUri,
      onDecodeCropBitmapFromFile = onDecodeCropBitmapFromFile,
      onSaveCroppedBitmap = onSaveCroppedBitmap,
      onDismiss = {
        showCreateDialog = false
        editingProduct = null
        prefillCodeForNew = ""
      },
      onSave = { code, name, desc, cat, costCents, saleCents, stock, minStock, imagePath, keepExisting ->
        onSaveProduct(
          editingProduct?.id,
          code,
          name,
          desc,
          cat,
          costCents,
          saleCents,
          stock,
          minStock,
          imagePath,
          keepExisting,
        ) {
          showCreateDialog = false
          editingProduct = null
          prefillCodeForNew = ""
        }
      },
    )
    }
  }

  if (showCategoriesDialog) {
    ManageCategoriesDialog(
      categories = state.savedCategories,
      products = state.products,
      isBusy = isBusy,
      onAddCategory = onAddCategory,
      onRenameCategory = { oldName, newName, done ->
        onRenameCategory(oldName, newName) {
          if (selectedCategory.equals(oldName, ignoreCase = true)) {
            selectedCategory = newName
          }
          done()
        }
      },
      onRemoveCategory = { catName, done ->
        onRemoveCategory(catName) {
          if (selectedCategory.equals(catName, ignoreCase = true)) {
            selectedCategory = "Todas"
          }
          done()
        }
      },
      onDismiss = { showCategoriesDialog = false },
    )
  }

  movementTargetProduct?.let { target ->
    InventoryMovementDialog(
      product = target,
      currencySymbol = sym,
      isBusy = isBusy,
      onDismiss = { movementTargetProduct = null },
      onConfirm = { type, qty, reason, allowNeg, cost, dateMs, newSalePriceCents ->
        onRecordMovement(target.id, type, qty, reason, allowNeg, cost, dateMs, newSalePriceCents) {
          movementTargetProduct = null
        }
      },
      onVerifyAdminPassword = onVerifyAdminPassword,
    )
  }

  if (scannedProduct != null && !hideScannedDialog) {
    val product = scannedProduct!!
    AlertDialog(
      onDismissRequest = onClearScannedProduct,
      title = { Text("Producto leído") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("${product.code} • ${product.name}", style = MaterialTheme.typography.titleSmall)
          Text("Existencias: ${Formatters.formatQuantity(product.stock)}", style = MaterialTheme.typography.bodySmall)
          Text("Costo: ${Formatters.formatMoney(product.costPriceCents, sym)} • Venta: ${Formatters.formatMoney(product.salePriceCents, sym)}", style = MaterialTheme.typography.bodySmall)
        }
      },
      confirmButton = {
        Button(onClick = {
          hideScannedDialog = true
          editingProduct = product
          onClearScannedProduct()
        }) { Text("Editar producto") }
      },
      dismissButton = {
        TextButton(onClick = {
          hideScannedDialog = true
          movementTargetProduct = product
          onClearScannedProduct()
        }) { Text("Ajustar existencias") }
      },
    )
  }

  adjustTargetProduct?.let { target ->
    var newQtyInput by remember(target.id) { mutableStateOf(Formatters.formatQuantity(target.stock)) }
    var selectedReason by remember(target.id) { mutableStateOf("MERMA") }
    var reasonNote by remember(target.id) { mutableStateOf("") }
    val reasons = listOf(
      "MERMA" to "Merma",
      "DETERIORO" to "Deterioro",
      "RETIRO_DUENO" to "Retiro del dueño",
      "ERROR_CONTEO" to "Error de conteo",
      "OTRO" to "Otro",
    )
    AlertDialog(
      onDismissRequest = { adjustTargetProduct = null },
      title = { Text("Ajustar existencias: ${target.name}") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text("Existencia actual: ${Formatters.formatQuantity(target.stock)}", style = MaterialTheme.typography.bodySmall)
          OutlinedTextField(
            value = newQtyInput,
            onValueChange = { newQtyInput = it },
            label = { Text("Nueva existencia real") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            reasons.forEach { (value, label) ->
              FilterChip(
                selected = selectedReason == value,
                onClick = { selectedReason = value },
                label = { Text(label, maxLines = 1) },
              )
            }
          }
          OutlinedTextField(
            value = reasonNote,
            onValueChange = { reasonNote = it },
            label = { Text("Observación (opcional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        TextButton(onClick = {
          val qty = Formatters.parseQuantity(newQtyInput)
          if (qty != null && qty >= 0.0) {
            val label = reasons.first { it.first == selectedReason }.second
            onAdjustStock(target.id, qty, label, reasonNote) { adjustTargetProduct = null }
          }
        }) { Text("Guardar ajuste") }
      },
      dismissButton = { TextButton(onClick = { adjustTargetProduct = null }) { Text("Cancelar") } },
    )
  }

  if (menuProduct != null) {
    val p = menuProduct!!
    AlertDialog(
      onDismissRequest = { menuProduct = null },
      title = { Text(p.name) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Elige una acción:")
          if (p.isActive) {
            Button(onClick = {
              showCreateDialog = false
              prefillCodeForNew = ""
              editingProduct = p
              menuProduct = null
            }, modifier = Modifier.fillMaxWidth()) { Text("Editar") }
            Button(onClick = {
              movementTargetProduct = p
              menuProduct = null
            }, modifier = Modifier.fillMaxWidth()) { Text("Movimientos") }
            Button(onClick = {
              adjustTargetProduct = p
              menuProduct = null
            }, modifier = Modifier.fillMaxWidth()) { Text("Ajustar") }
            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            OutlinedButton(
              onClick = {
                onSetProductActive(p.id, false) { menuProduct = null }
              },
              enabled = !isBusy && p.stock <= 0.0001,
              modifier = Modifier.fillMaxWidth().testTag("archive_product_menu_button"),
            ) {
              Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Archivar (liberar cupo)")
            }
            if (p.stock > 0.0001) {
              Text(
                text = "Solo puedes archivar productos con stock en 0.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          } else {
            Button(
              onClick = {
                onSetProductActive(p.id, true) { menuProduct = null }
              },
              enabled = !isBusy,
              modifier = Modifier.fillMaxWidth().testTag("reactivate_product_menu_button"),
            ) {
              Icon(Icons.Outlined.Unarchive, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Reactivar en catálogo activo")
            }
          }
        }
      },
      confirmButton = {},
      dismissButton = {
        TextButton(onClick = { menuProduct = null }) { Text("Cerrar") }
      },
    )
  }

  if (showAvailableExportDialog && state.config != null) {
    val cfg = state.config
    val preview = remember(state.products, cfg, printerPaperWidthMm) {
      TicketPrinter.inventoryStockPreview(state.products, cfg, printerPaperWidthMm)
    }
    val criterionLabel = if (cfg.inventoryValuationMethod == "COST_PRICE") "al costo" else "a precio de venta"
    AlertDialog(
      onDismissRequest = { showAvailableExportDialog = false },
      title = { Text("Inventario disponible ($availableStockCount)") },
      text = {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 460.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = "Solo incluye productos activos con stock > 0, ordenados alfabéticamente y valorados $criterionLabel.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, nexo.cardBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = preview,
              style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
              modifier = Modifier.padding(10.dp),
            )
          }
          HorizontalDivider()
          Button(
            onClick = {
              showAvailableExportDialog = false
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
              ) {
                btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
              } else {
                onPrintAvailableInventoryTicket()
              }
            },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("inventory_export_print_ticket_button"),
          ) {
            Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Imprimir ticket ($printerPaperWidthMm mm)")
          }
          OutlinedButton(
            onClick = { saveAvailablePdfLauncher.launch("Nexo_Inventario_Disponible.pdf") },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("inventory_export_save_pdf_button"),
          ) {
            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Guardar PDF")
          }
          OutlinedButton(
            onClick = { onShareAvailableInventoryPdf() },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("inventory_export_share_pdf_button"),
          ) {
            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Compartir PDF")
          }
          OutlinedButton(
            onClick = { onPrintAvailableInventoryPdf(context) },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("inventory_export_print_pdf_button"),
          ) {
            Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Imprimir PDF")
          }
        }
      },
      confirmButton = {},
      dismissButton = {
        TextButton(onClick = { showAvailableExportDialog = false }) { Text("Cerrar") }
      },
    )
  }
}
