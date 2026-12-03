package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.Formatters
import com.example.core.ProductMetadataCodec
import com.example.data.local.MovementType
import com.example.data.local.ProductEntity
import com.example.data.repository.NexoRepository
import com.example.ui.components.AdminAuthDialog
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.ClearTextButton
import com.example.ui.components.ImageCropDialog
import com.example.ui.components.ProductThumbnail
import com.example.ui.theme.LocalNexoColors
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToLong

fun computeSuggested30PercentSalePriceCents(costCents: Long): Long {
  if (costCents <= 0L) return 0L
  return (costCents.toDouble() * 1.30).roundToLong().coerceAtLeast(costCents)
}

fun computeRealMarkupPercent(costCents: Long, saleCents: Long): Double? {
  if (costCents <= 0L) return null
  return ((saleCents - costCents).toDouble() / costCents.toDouble()) * 100.0
}

@Composable
fun SalePriceMarginPreview(
  costCents: Long?,
  saleCents: Long?,
  currencySymbol: String,
  modifier: Modifier = Modifier,
) {
  val nexo = LocalNexoColors.current
  if (costCents == null || saleCents == null) return
  val profitCents = saleCents - costCents
  val pct = computeRealMarkupPercent(costCents, saleCents)
  val statusColor = when {
    profitCents < 0L -> nexo.loss
    pct != null && pct < 10.0 -> nexo.warning
    else -> nexo.profit
  }
  val text = if (pct != null) {
    val pctFormatted = String.format(Locale.US, "%+.1f%%", pct)
    "Porcentaje real sobre costo: $pctFormatted (Ganancia: ${Formatters.formatMoney(profitCents, currencySymbol, includeSign = true)})"
  } else {
    "Ganancia neta: ${Formatters.formatMoney(profitCents, currencySymbol, includeSign = true)}"
  }
  Text(
    text = text,
    style = MaterialTheme.typography.labelMedium,
    color = statusColor,
    fontWeight = FontWeight.SemiBold,
    modifier = modifier.testTag("sale_price_real_percent_text"),
  )
}

@Composable
fun NewSalePriceWithMarginDialog(
  productName: String,
  newCostCents: Long,
  currentSalePriceCents: Long,
  currencySymbol: String,
  isBusy: Boolean,
  confirmLabel: String = "Guardar y aplicar",
  onDismiss: () -> Unit,
  onConfirmNewPrice: (Long) -> Unit,
) {
  val suggestedPriceCents = remember(newCostCents) {
    computeSuggested30PercentSalePriceCents(newCostCents).let { suggested ->
      if (newCostCents > 0L) suggested else currentSalePriceCents
    }
  }
  var newPriceInput by remember(productName, newCostCents) {
    mutableStateOf(Formatters.centsToInputString(suggestedPriceCents))
  }
  var priceError by remember(productName, newCostCents) { mutableStateOf<String?>(null) }
  val parsedNewPrice = Formatters.parseMoneyToCents(newPriceInput)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Nuevo precio de venta") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(productName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
          text = "Nuevo costo: ${Formatters.formatMoney(newCostCents, currencySymbol)} • Precio actual: ${Formatters.formatMoney(currentSalePriceCents, currencySymbol)}",
          style = MaterialTheme.typography.bodySmall,
        )
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (newCostCents > 0L) {
            FilterChip(
              selected = parsedNewPrice == suggestedPriceCents,
              onClick = {
                newPriceInput = Formatters.centsToInputString(suggestedPriceCents)
                priceError = null
              },
              label = { Text("Sugerido +30% (${Formatters.formatMoney(suggestedPriceCents, currencySymbol)})", maxLines = 1, softWrap = false) },
              modifier = Modifier.testTag("sale_price_suggest_30_chip"),
            )
          }
          if (currentSalePriceCents != suggestedPriceCents) {
            FilterChip(
              selected = parsedNewPrice == currentSalePriceCents,
              onClick = {
                newPriceInput = Formatters.centsToInputString(currentSalePriceCents)
                priceError = null
              },
              label = { Text("Actual (${Formatters.formatMoney(currentSalePriceCents, currencySymbol)})", maxLines = 1, softWrap = false) },
            )
          }
        }
        OutlinedTextField(
          value = newPriceInput,
          onValueChange = { newPriceInput = it; priceError = null },
          label = { Text("Precio de venta editable") },
          prefix = { Text(currencySymbol) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("purchase_new_sale_price_input"),
        )
        SalePriceMarginPreview(
          costCents = newCostCents,
          saleCents = parsedNewPrice,
          currencySymbol = currencySymbol,
        )
        if (priceError != null) {
          Text(priceError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val newPrice = Formatters.parseMoneyToCents(newPriceInput)
          if (newPrice == null || newPrice < 0L) {
            priceError = "Ingresa un precio de venta válido."
          } else {
            onConfirmNewPrice(newPrice)
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("purchase_new_sale_price_save"),
      ) { Text(confirmLabel) }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductFormDialog(
  existing: ProductEntity?,
  prefillCode: String,
  existingProducts: List<ProductEntity>,
  currencySymbol: String,
  isBusy: Boolean,
  onCreateTempCameraUri: () -> Pair<Uri, File>?,
  onSaveProductImageUri: (Uri, (String) -> Unit) -> Unit,
  onSaveProductImageFile: (File, (String) -> Unit) -> Unit,
  onDismiss: () -> Unit,
  onSave: (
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
  ) -> Unit,
  availableCategories: List<String> = listOf("General"),
  onCreateCategory: (String, () -> Unit) -> Unit = { _, cb -> cb() },
  onDecodeCropBitmapFromUri: (suspend (Uri) -> Result<Bitmap>)? = null,
  onDecodeCropBitmapFromFile: (suspend (File) -> Result<Bitmap>)? = null,
  onSaveCroppedBitmap: ((Bitmap, (String) -> Unit) -> Unit)? = null,
  titleOverride: String? = null,
  confirmButtonLabel: String = "Guardar",
  activeProductsCount: Int = existingProducts.count { it.isActive },
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val nexo = LocalNexoColors.current
  val isAtProductLimit = existing == null && activeProductsCount >= NexoRepository.MAX_ACTIVE_PRODUCTS
  val formKey = existing?.id ?: -1L

  val (initialUnit, initialNotes) = remember(formKey, existing?.description) {
    ProductMetadataCodec.extractUnitAndDescription(existing?.description.orEmpty())
  }
  val isInitialDefaultUnit = remember(initialUnit) {
    ProductMetadataCodec.DEFAULT_UNITS.any { it.equals(initialUnit, ignoreCase = true) }
  }

  var code by remember(formKey, prefillCode) { mutableStateOf(existing?.code ?: prefillCode) }
  LaunchedEffect(prefillCode) {
    if (existing == null && prefillCode.isNotBlank() && code.isBlank()) {
      code = prefillCode
    }
  }
  var name by remember(formKey, prefillCode) { mutableStateOf(existing?.name ?: "") }
  var selectedUnitOption by remember(formKey, existing?.description) {
    mutableStateOf(
      if (isInitialDefaultUnit) {
        ProductMetadataCodec.DEFAULT_UNITS.first { it.equals(initialUnit, ignoreCase = true) }
      } else {
        "Otra"
      }
    )
  }
  var customUnitInput by remember(formKey, existing?.description) {
    mutableStateOf(if (isInitialDefaultUnit) "" else initialUnit)
  }
  var unitExpanded by remember { mutableStateOf(false) }

  var descriptionNotes by remember(formKey, existing?.description) { mutableStateOf(initialNotes) }
  var category by remember(formKey, prefillCode) { mutableStateOf(existing?.category?.ifBlank { "General" } ?: "General") }
  var categoryExpanded by remember { mutableStateOf(false) }
  var showQuickCategoryDialog by remember { mutableStateOf(false) }
  var extraSessionCategories by remember { mutableStateOf<List<String>>(emptyList()) }

  var costInput by remember(formKey, prefillCode) { mutableStateOf(existing?.let { Formatters.centsToInputString(it.costPriceCents) } ?: "") }
  var saleInput by remember(formKey, prefillCode) { mutableStateOf(existing?.let { Formatters.centsToInputString(it.salePriceCents) } ?: "") }
  var stockInput by remember(formKey, prefillCode) { mutableStateOf(existing?.let { Formatters.formatQuantity(it.stock) } ?: "0") }
  var minStockInput by remember(formKey, prefillCode) { mutableStateOf(existing?.let { Formatters.formatQuantity(it.minStock) } ?: "5") }
  var selectedImagePath by remember(formKey, prefillCode) { mutableStateOf(existing?.imagePath) }
  var removeExistingImage by remember(formKey, prefillCode) { mutableStateOf(false) }
  var pendingCameraFile by remember(formKey, prefillCode) { mutableStateOf<File?>(null) }
  var cropSourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var showBarcodeScanner by remember { mutableStateOf(false) }
  var errorText by remember(formKey, prefillCode) { mutableStateOf<String?>(null) }

  val categoryOptions = remember(availableCategories, existingProducts, extraSessionCategories, category) {
    (listOf("General") +
      availableCategories +
      existingProducts.map { it.category } +
      extraSessionCategories +
      listOf(category))
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinctBy { it.lowercase() }
      .sortedWith(
        compareBy<String> { !it.equals("General", ignoreCase = true) }
          .thenBy { it.lowercase() }
      )
  }

  val galleryLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      if (onDecodeCropBitmapFromUri != null && onSaveCroppedBitmap != null) {
        scope.launch {
          onDecodeCropBitmapFromUri(uri)
            .onSuccess { bmp -> cropSourceBitmap = bmp }
            .onFailure {
              onSaveProductImageUri(uri) { savedPath ->
                selectedImagePath = savedPath
                removeExistingImage = false
              }
            }
        }
      } else {
        onSaveProductImageUri(uri) { savedPath ->
          selectedImagePath = savedPath
          removeExistingImage = false
        }
      }
    }
  }

  val cameraLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.TakePicture(),
  ) { success ->
    val tempFile = pendingCameraFile
    pendingCameraFile = null
    if (success && tempFile != null) {
      if (onDecodeCropBitmapFromFile != null && onSaveCroppedBitmap != null) {
        scope.launch {
          onDecodeCropBitmapFromFile(tempFile)
            .onSuccess { bmp -> cropSourceBitmap = bmp }
            .onFailure {
              onSaveProductImageFile(tempFile) { savedPath ->
                selectedImagePath = savedPath
                removeExistingImage = false
              }
            }
        }
      } else {
        onSaveProductImageFile(tempFile) { savedPath ->
          selectedImagePath = savedPath
          removeExistingImage = false
        }
      }
    }
  }

  val cameraPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      val pair = onCreateTempCameraUri()
      if (pair != null) {
        pendingCameraFile = pair.second
        cameraLauncher.launch(pair.first)
      }
    } else {
      errorText = "Permiso de cámara denegado."
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(titleOverride ?: if (existing == null) "Nuevo Producto" else "Editar Producto") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (isAtProductLimit) {
          Card(
            colors = CardDefaults.cardColors(containerColor = nexo.warningContainer),
            border = BorderStroke(1.dp, nexo.warning.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth().testTag("product_limit_warning_banner"),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.Top,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = nexo.warning, modifier = Modifier.size(18.dp))
              Text(
                text = "Límite de ${NexoRepository.MAX_ACTIVE_PRODUCTS} productos activos alcanzado ($activeProductsCount/${NexoRepository.MAX_ACTIVE_PRODUCTS}). Archiva productos sin stock o contacta al desarrollador (+53 54344906) para la actualización Plus.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }
        // Photo picker / camera row
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          ProductThumbnail(
            imagePath = if (removeExistingImage) null else selectedImagePath,
            contentDescription = "Vista previa foto del producto",
            size = 64.dp,
          )
          Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedButton(
                onClick = {
                  galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                  )
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f).testTag("product_photo_gallery_button"),
              ) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Galería", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
              OutlinedButton(
                onClick = {
                  val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                  if (hasCam) {
                    val pair = onCreateTempCameraUri()
                    if (pair != null) {
                      pendingCameraFile = pair.second
                      cameraLauncher.launch(pair.first)
                    }
                  } else {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                  }
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f).testTag("product_photo_camera_button"),
              ) {
                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Cámara", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            }
            if (selectedImagePath != null && !removeExistingImage) {
              TextButton(
                onClick = {
                  selectedImagePath = null
                  removeExistingImage = true
                },
              ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Quitar foto")
              }
            }
          }
        }

        OutlinedTextField(
          value = code,
          onValueChange = { code = it; errorText = null },
          label = { Text("Código / SKU / Barras") },
          trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
              ClearTextButton(value = code, onClear = { code = ""; errorText = null })
              IconButton(
                onClick = { showBarcodeScanner = true },
                modifier = Modifier.testTag("product_scan_code_button"),
              ) {
                Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Escanear código de barras")
              }
            }
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("product_code_input"),
        )
        OutlinedTextField(
          value = name,
          onValueChange = { name = it; errorText = null },
          label = { Text("Nombre del producto") },
          trailingIcon = { ClearTextButton(value = name, onClear = { name = ""; errorText = null }) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("product_name_input"),
        )

        // Category Selector
        ExposedDropdownMenuBox(
          expanded = categoryExpanded,
          onExpandedChange = { categoryExpanded = !categoryExpanded },
        ) {
          OutlinedTextField(
            value = category,
            onValueChange = {},
            readOnly = true,
            label = { Text("Categoría") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
            singleLine = true,
            modifier = Modifier
              .menuAnchor(MenuAnchorType.PrimaryNotEditable)
              .fillMaxWidth()
              .testTag("product_category_input"),
          )
          ExposedDropdownMenu(
            expanded = categoryExpanded,
            onDismissRequest = { categoryExpanded = false },
          ) {
            categoryOptions.forEach { catOpt ->
              DropdownMenuItem(
                text = { Text(catOpt) },
                onClick = {
                  category = catOpt
                  categoryExpanded = false
                },
              )
            }
            HorizontalDivider()
            DropdownMenuItem(
              text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Nueva categoría...", fontWeight = FontWeight.SemiBold)
                }
              },
              onClick = {
                categoryExpanded = false
                showQuickCategoryDialog = true
              },
            )
          }
        }

        // Unit of Measure Selector
        ExposedDropdownMenuBox(
          expanded = unitExpanded,
          onExpandedChange = { unitExpanded = !unitExpanded },
        ) {
          OutlinedTextField(
            value = if (selectedUnitOption == "Otra") {
              "Otra${if (customUnitInput.isNotBlank()) " (${customUnitInput.trim()})" else ""}"
            } else {
              selectedUnitOption
            },
            onValueChange = {},
            readOnly = true,
            label = { Text("Unidad de medida") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = unitExpanded) },
            singleLine = true,
            modifier = Modifier
              .menuAnchor(MenuAnchorType.PrimaryNotEditable)
              .fillMaxWidth()
              .testTag("product_unit_selector"),
          )
          ExposedDropdownMenu(
            expanded = unitExpanded,
            onDismissRequest = { unitExpanded = false },
          ) {
            ProductMetadataCodec.DEFAULT_UNITS.forEach { unitOpt ->
              DropdownMenuItem(
                text = { Text(unitOpt) },
                onClick = {
                  selectedUnitOption = unitOpt
                  unitExpanded = false
                  errorText = null
                },
              )
            }
            HorizontalDivider()
            DropdownMenuItem(
              text = { Text("Otra (personalizada)") },
              onClick = {
                selectedUnitOption = "Otra"
                unitExpanded = false
              },
            )
          }
        }

        if (selectedUnitOption == "Otra") {
          OutlinedTextField(
            value = customUnitInput,
            onValueChange = { customUnitInput = it; errorText = null },
            label = { Text("Especifica la unidad (ej. Bolsa, Rollo)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("product_custom_unit_input"),
          )
        }

        OutlinedTextField(
          value = descriptionNotes,
          onValueChange = { descriptionNotes = it },
          label = { Text("Descripción / notas (opcional)") },
          maxLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = costInput,
            onValueChange = { costInput = it; errorText = null },
            label = { Text("Costo") },
            prefix = { Text(currencySymbol) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("product_cost_input"),
          )
          OutlinedTextField(
            value = saleInput,
            onValueChange = { saleInput = it; errorText = null },
            label = { Text("Venta") },
            prefix = { Text(currencySymbol) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("product_sale_input"),
          )
        }
        val parsedCostPreview = Formatters.parseMoneyToCents(costInput)
        val parsedSalePreview = Formatters.parseMoneyToCents(saleInput)
        if (parsedCostPreview != null && parsedCostPreview > 0L) {
          val suggested30 = computeSuggested30PercentSalePriceCents(parsedCostPreview)
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            TextButton(
              onClick = {
                saleInput = Formatters.centsToInputString(suggested30)
                errorText = null
              },
              contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            ) {
              Text("Sugerir +30%: ${Formatters.formatMoney(suggested30, currencySymbol)}")
            }
          }
        }
        if (parsedCostPreview != null && parsedSalePreview != null) {
          SalePriceMarginPreview(
            costCents = parsedCostPreview,
            saleCents = parsedSalePreview,
            currencySymbol = currencySymbol,
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (existing == null) {
            OutlinedTextField(
              value = stockInput,
              onValueChange = { stockInput = it; errorText = null },
              label = { Text("Existencias") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.weight(1f).testTag("product_stock_input"),
            )
          }
          OutlinedTextField(
            value = minStockInput,
            onValueChange = { minStockInput = it; errorText = null },
            label = { Text("Stock mínimo") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("product_min_stock_input"),
          )
        }
        if (existing != null) {
          Text(
            text = "Para modificar existencias o reponer stock usa Ajustes / Movimientos o Entradas.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (errorText != null) {
          Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cleanCode = code.trim().uppercase()
          val duplicate = existingProducts.firstOrNull {
            it.code.trim().uppercase() == cleanCode && it.id != existing?.id
          }
          val costCents = Formatters.parseMoneyToCents(costInput)
          val saleCents = Formatters.parseMoneyToCents(saleInput)
          val stock = Formatters.parseQuantity(stockInput)
          val minStock = Formatters.parseQuantity(minStockInput)
          val finalUnit = if (selectedUnitOption == "Otra") {
            customUnitInput.trim()
          } else {
            selectedUnitOption
          }
          when {
            isAtProductLimit -> errorText = "Límite de ${NexoRepository.MAX_ACTIVE_PRODUCTS} productos activos alcanzado."
            cleanCode.isEmpty() -> errorText = "Código requerido."
            duplicate != null -> errorText = "El código $cleanCode ya pertenece a ${duplicate.name}."
            name.isBlank() -> errorText = "Nombre requerido."
            finalUnit.isEmpty() -> errorText = "Indica la unidad de medida."
            costCents == null || costCents < 0L -> errorText = "Costo inválido."
            saleCents == null || saleCents < 0L -> errorText = "Precio de venta inválido."
            existing == null && (stock == null || stock < 0.0) -> errorText = "Existencia inicial inválida."
            minStock == null || minStock < 0.0 -> errorText = "Inventario mínimo inválido."
            else -> onSave(
              cleanCode,
              name,
              ProductMetadataCodec.composeDescription(finalUnit, descriptionNotes),
              category.trim().ifEmpty { "General" },
              costCents,
              saleCents,
              stock ?: existing?.stock ?: 0.0,
              minStock,
              if (removeExistingImage) null else selectedImagePath,
              !removeExistingImage,
            )
          }
        },
        enabled = !isBusy && !isAtProductLimit,
        modifier = Modifier.testTag("product_save_button"),
      ) {
        Text(confirmButtonLabel)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )

  cropSourceBitmap?.let { bmp ->
    ImageCropDialog(
      sourceBitmap = bmp,
      onDismiss = {
        cropSourceBitmap = null
        runCatching { bmp.recycle() }
      },
      onConfirmCrop = { cropped ->
        onSaveCroppedBitmap?.invoke(cropped) { savedPath ->
          selectedImagePath = savedPath
          removeExistingImage = false
          runCatching { if (cropped !== bmp) cropped.recycle() }
          runCatching { bmp.recycle() }
          cropSourceBitmap = null
        } ?: run {
          cropSourceBitmap = null
          runCatching { bmp.recycle() }
        }
      },
    )
  }

  if (showQuickCategoryDialog) {
    var newCategoryName by remember { mutableStateOf("") }
    var catErr by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { showQuickCategoryDialog = false },
      title = { Text("Nueva categoría") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = newCategoryName,
            onValueChange = { newCategoryName = it; catErr = null },
            label = { Text("Nombre de la categoría") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("quick_new_category_input"),
          )
          if (catErr != null) {
            Text(catErr!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val clean = newCategoryName.trim()
            if (clean.isEmpty()) {
              catErr = "Ingresa el nombre de la categoría."
            } else {
              onCreateCategory(clean) {
                extraSessionCategories = (extraSessionCategories + clean).distinct()
                category = clean
                showQuickCategoryDialog = false
              }
            }
          },
          modifier = Modifier.testTag("quick_new_category_confirm"),
        ) { Text("Guardar") }
      },
      dismissButton = {
        TextButton(onClick = { showQuickCategoryDialog = false }) { Text("Cancelar") }
      },
    )
  }

  if (showBarcodeScanner) {
    BarcodeScannerDialog(
      title = "Escanear Código del Producto",
      onDismiss = { showBarcodeScanner = false },
      onCodeScanned = { scanned ->
        val clean = scanned.trim().uppercase()
        val duplicate = existingProducts.firstOrNull {
          it.code.trim().uppercase() == clean && it.id != existing?.id
        }
        code = clean
        errorText = if (duplicate != null) {
          "Atención: El código $clean ya está asignado a ${duplicate.name}."
        } else {
          null
        }
        showBarcodeScanner = false
      },
    )
  }
}

@Composable
fun ManageCategoriesDialog(
  categories: List<String>,
  products: List<ProductEntity>,
  isBusy: Boolean,
  onAddCategory: (String, () -> Unit) -> Unit,
  onRenameCategory: (String, String, () -> Unit) -> Unit,
  onRemoveCategory: (String, () -> Unit) -> Unit,
  onDismiss: () -> Unit,
) {
  val nexo = LocalNexoColors.current
  var newCatInput by remember { mutableStateOf("") }
  var addError by remember { mutableStateOf<String?>(null) }
  var renamingCategory by remember { mutableStateOf<String?>(null) }
  var deletingCategory by remember { mutableStateOf<String?>(null) }

  val mergedList = remember(categories, products) {
    (listOf("General") + categories + products.map { it.category })
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinctBy { it.lowercase() }
      .sortedWith(
        compareBy<String> { !it.equals("General", ignoreCase = true) }
          .thenBy { it.lowercase() }
      )
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Categorías de productos") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = newCatInput,
            onValueChange = { newCatInput = it; addError = null },
            label = { Text("Nueva categoría") },
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("manage_category_add_input"),
          )
          Button(
            onClick = {
              val clean = newCatInput.trim()
              when {
                clean.isEmpty() -> addError = "Ingresa un nombre."
                mergedList.any { it.equals(clean, ignoreCase = true) } -> addError = "Esa categoría ya existe."
                else -> onAddCategory(clean) { newCatInput = "" }
              }
            },
            enabled = !isBusy,
            modifier = Modifier.heightIn(min = 48.dp).testTag("manage_category_add_button"),
          ) {
            Text("Crear")
          }
        }
        if (addError != null) {
          Text(addError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider()
        mergedList.forEach { cat ->
          val count = products.count { it.category.equals(cat, ignoreCase = true) }
          val isGeneral = cat.equals("General", ignoreCase = true)
          Card(
            shape = MaterialTheme.shapes.small,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            border = BorderStroke(1.dp, nexo.cardBorder),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(cat, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                  text = "$count producto(s)",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (!isGeneral) {
                IconButton(
                  onClick = { renamingCategory = cat },
                  modifier = Modifier.size(40.dp),
                ) {
                  Icon(Icons.Outlined.Edit, contentDescription = "Renombrar $cat", modifier = Modifier.size(18.dp))
                }
                IconButton(
                  onClick = { deletingCategory = cat },
                  modifier = Modifier.size(40.dp),
                ) {
                  Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar $cat", tint = nexo.loss, modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss) { Text("Listo") }
    },
  )

  renamingCategory?.let { oldCat ->
    var renamed by remember(oldCat) { mutableStateOf(oldCat) }
    var renameErr by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { renamingCategory = null },
      title = { Text("Renombrar categoría") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = renamed,
            onValueChange = { renamed = it; renameErr = null },
            label = { Text("Nuevo nombre") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (renameErr != null) {
            Text(renameErr!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val clean = renamed.trim()
            if (clean.isEmpty()) {
              renameErr = "Nombre requerido."
            } else {
              onRenameCategory(oldCat, clean) { renamingCategory = null }
            }
          },
          enabled = !isBusy,
        ) { Text("Guardar") }
      },
      dismissButton = {
        TextButton(onClick = { renamingCategory = null }) { Text("Cancelar") }
      },
    )
  }

  deletingCategory?.let { targetCat ->
    AlertDialog(
      onDismissRequest = { deletingCategory = null },
      title = { Text("Eliminar \"$targetCat\"") },
      text = {
        Text("Los productos en \"$targetCat\" pasarán automáticamente a la categoría \"General\". ¿Deseas continuar?")
      },
      confirmButton = {
        Button(
          onClick = {
            onRemoveCategory(targetCat) { deletingCategory = null }
          },
          enabled = !isBusy,
        ) { Text("Eliminar") }
      },
      dismissButton = {
        TextButton(onClick = { deletingCategory = null }) { Text("Cancelar") }
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryMovementDialog(
  product: ProductEntity,
  currencySymbol: String = "CUP ",
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (
    type: MovementType,
    qty: Double,
    reason: String,
    allowNegativeAuthorized: Boolean,
    unitCostCents: Long?,
    timestamp: Long?,
    newSalePriceCents: Long?,
  ) -> Unit,
  onVerifyAdminPassword: suspend (String) -> Boolean,
) {
  val nexo = LocalNexoColors.current
  val movementOptions = listOf(
    MovementType.ENTRY,
    MovementType.EXIT,
    MovementType.RETURN_IN,
    MovementType.RETURN_OUT,
    MovementType.LOSS,
    MovementType.DAMAGED,
    MovementType.ADJUSTMENT,
  )
  var selectedType by remember { mutableStateOf(MovementType.ENTRY) }
  var typeExpanded by remember { mutableStateOf(false) }
  var qtyInput by remember { mutableStateOf("1") }
  var reasonInput by remember { mutableStateOf("") }
  var costInput by remember { mutableStateOf(Formatters.centsToInputString(product.costPriceCents)) }
  var dateInput by remember { mutableStateOf(Formatters.formatDate(System.currentTimeMillis())) }
  var authorizeNegative by remember { mutableStateOf(false) }
  var errorText by remember { mutableStateOf<String?>(null) }

  var showAdminPrompt by remember { mutableStateOf(false) }
  var adminAuthError by remember { mutableStateOf<String?>(null) }
  var pendingNegativeSubmit by remember { mutableStateOf<Triple<MovementType, Double, String>?>(null) }
  var pendingCostChangePrompt by remember { mutableStateOf<PendingMovementDraft?>(null) }
  var pendingSalePriceDialog by remember { mutableStateOf<PendingMovementDraft?>(null) }
  val scope = rememberCoroutineScope()

  val isReasonOptional = selectedType == MovementType.ENTRY

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Movimiento: ${product.name}") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Existencias actuales: ${Formatters.formatQuantity(product.stock)}",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
        )

        ExposedDropdownMenuBox(
          expanded = typeExpanded,
          onExpandedChange = { typeExpanded = !typeExpanded },
        ) {
          OutlinedTextField(
            value = selectedType.label,
            onValueChange = {},
            readOnly = true,
            label = { Text("Tipo de movimiento") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
            modifier = Modifier
              .menuAnchor(MenuAnchorType.PrimaryNotEditable)
              .fillMaxWidth()
              .testTag("movement_type_dropdown"),
          )
          ExposedDropdownMenu(
            expanded = typeExpanded,
            onDismissRequest = { typeExpanded = false },
          ) {
            movementOptions.forEach { opt ->
              DropdownMenuItem(
                text = { Text(opt.label) },
                onClick = {
                  selectedType = opt
                  typeExpanded = false
                  errorText = null
                },
              )
            }
          }
        }

        if (selectedType == MovementType.ENTRY) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.Top,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Outlined.Info, contentDescription = null, tint = nexo.mediumBlue, modifier = Modifier.size(18.dp))
              Text(
                text = "Solo suma unidades al inventario y actualiza el costo promedio; no descuenta efectivo de caja. Para compras pagadas usa Finanzas.",
                style = MaterialTheme.typography.bodySmall,
              )
            }
          }
        }

        OutlinedTextField(
          value = qtyInput,
          onValueChange = { qtyInput = it; errorText = null },
          label = {
            Text(
              if (selectedType == MovementType.ADJUSTMENT) "Cantidad (+ entrada o - salida)" else "Cantidad"
            )
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("movement_qty_input"),
        )

        OutlinedTextField(
          value = reasonInput,
          onValueChange = { reasonInput = it; errorText = null },
          label = { Text(if (isReasonOptional) "Motivo (opcional)" else "Motivo obligatorio") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("movement_reason_input"),
        )

        if (selectedType in listOf(MovementType.ENTRY, MovementType.RETURN_IN, MovementType.PURCHASE)) {
          OutlinedTextField(
            value = costInput,
            onValueChange = { costInput = it; errorText = null },
            label = { Text("Costo unitario de la entrada") },
            prefix = { Text(currencySymbol) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("movement_cost_input"),
          )
        }

        OutlinedTextField(
          value = dateInput,
          onValueChange = { dateInput = it; errorText = null },
          label = { Text("Fecha (dd/MM/yyyy)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Autorizar stock negativo (requiere PIN)",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
          )
          Switch(checked = authorizeNegative, onCheckedChange = { authorizeNegative = it })
        }

        if (errorText != null) {
          Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val qty = Formatters.parseQuantity(qtyInput)
          if (qty == null || (selectedType != MovementType.ADJUSTMENT && qty <= 0.0) || qty == 0.0) {
            errorText = "Ingresa una cantidad válida."
            return@Button
          }
          if (!isReasonOptional && reasonInput.isBlank()) {
            errorText = "El motivo es obligatorio."
            return@Button
          }
          val resolvedReason = if (isReasonOptional && reasonInput.isBlank()) {
            "Entrada manual de inventario"
          } else {
            reasonInput.trim()
          }
          val incoming = selectedType in listOf(MovementType.ENTRY, MovementType.RETURN_IN, MovementType.PURCHASE)
          val cost = if (incoming) Formatters.parseMoneyToCents(costInput) else null
          val dateMs = runCatching {
            SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).parse(dateInput)?.time
          }.getOrNull()
          if (incoming && (cost == null || cost < 0L)) {
            errorText = "Costo unitario inválido."
            return@Button
          }
          if (dateMs == null) {
            errorText = "Fecha inválida. Usa dd/MM/yyyy."
            return@Button
          }
          val delta = when (selectedType) {
            MovementType.ENTRY, MovementType.RETURN_IN, MovementType.PURCHASE -> kotlin.math.abs(qty)
            MovementType.ADJUSTMENT -> qty
            else -> -kotlin.math.abs(qty)
          }
          val resulting = product.stock + delta
          if (resulting < -0.0001) {
            if (!authorizeNegative) {
              errorText = "No se permiten existencias negativas sin autorización expresa."
              return@Button
            }
            pendingNegativeSubmit = Triple(selectedType, qty, resolvedReason)
            adminAuthError = null
            showAdminPrompt = true
          } else if (incoming && cost != null && cost != product.costPriceCents) {
            pendingCostChangePrompt = PendingMovementDraft(selectedType, qty, resolvedReason, cost, dateMs)
          } else {
            onConfirm(selectedType, qty, resolvedReason, false, cost, dateMs, null)
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("movement_apply_button"),
      ) {
        Text("Aplicar")
      }
    },
    dismissButton = {
      OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )

  pendingCostChangePrompt?.let { draft ->
    AlertDialog(
      onDismissRequest = { pendingCostChangePrompt = null },
      title = { Text("El costo unitario cambió") },
      text = {
        Text(
          "El costo de ${product.name} cambió de ${Formatters.formatMoney(product.costPriceCents, currencySymbol)} " +
            "a ${Formatters.formatMoney(draft.unitCostCents, currencySymbol)}.\n\n" +
            "¿Deseas actualizar también el precio de venta (actual: ${Formatters.formatMoney(product.salePriceCents, currencySymbol)}) " +
            "con sugerencia de +30% sobre el nuevo costo?",
        )
      },
      confirmButton = {
        Button(
          onClick = {
            pendingCostChangePrompt = null
            pendingSalePriceDialog = draft
          },
          modifier = Modifier.testTag("movement_update_sale_price_yes"),
        ) { Text("Actualizar precio") }
      },
      dismissButton = {
        TextButton(
          onClick = {
            pendingCostChangePrompt = null
            onConfirm(draft.type, draft.qty, draft.reason, false, draft.unitCostCents, draft.dateMs, null)
          },
          modifier = Modifier.testTag("movement_update_sale_price_keep"),
        ) { Text("Mantener precio") }
      },
    )
  }

  pendingSalePriceDialog?.let { draft ->
    NewSalePriceWithMarginDialog(
      productName = product.name,
      newCostCents = draft.unitCostCents,
      currentSalePriceCents = product.salePriceCents,
      currencySymbol = currencySymbol,
      isBusy = isBusy,
      confirmLabel = "Guardar y aplicar",
      onDismiss = { pendingSalePriceDialog = null },
      onConfirmNewPrice = { newSalePriceCents ->
        pendingSalePriceDialog = null
        onConfirm(draft.type, draft.qty, draft.reason, false, draft.unitCostCents, draft.dateMs, newSalePriceCents)
      },
    )
  }

  if (showAdminPrompt && pendingNegativeSubmit != null) {
    AdminAuthDialog(
      title = "Autorización Expresa Requerida",
      description = "El inventario de ${product.name} quedará en negativo. Ingresa la contraseña o PIN del administrador.",
      errorText = adminAuthError,
      onDismiss = { showAdminPrompt = false },
      onConfirmPassword = { pwd ->
        scope.launch {
          if (onVerifyAdminPassword(pwd)) {
            showAdminPrompt = false
            val (t, q, r) = pendingNegativeSubmit!!
            val incomingNegative = t in listOf(MovementType.ENTRY, MovementType.RETURN_IN, MovementType.PURCHASE)
            val costNegative = if (incomingNegative) Formatters.parseMoneyToCents(costInput) else null
            val dateNegative = runCatching {
              SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).parse(dateInput)?.time
            }.getOrNull()
            onConfirm(t, q, r, true, costNegative, dateNegative, null)
          } else {
            adminAuthError = "Contraseña o PIN incorrecto."
          }
        }
      },
    )
  }
}

private data class PendingMovementDraft(
  val type: MovementType,
  val qty: Double,
  val reason: String,
  val unitCostCents: Long,
  val dateMs: Long,
)
