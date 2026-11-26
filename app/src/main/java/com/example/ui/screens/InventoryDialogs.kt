package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.example.data.local.MovementType
import com.example.data.local.ProductEntity
import com.example.ui.components.AdminAuthDialog
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.ClearTextButton
import com.example.ui.components.ProductThumbnail
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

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
) {
  val context = LocalContext.current
  val formKey = existing?.id ?: -1L
  var code by remember(formKey, prefillCode) { mutableStateOf(existing?.code ?: prefillCode) }
  var name by remember(formKey, prefillCode) { mutableStateOf(existing?.name ?: "") }
  var description by remember(formKey, prefillCode) { mutableStateOf(existing?.description ?: "") }
  var category by remember(formKey, prefillCode) { mutableStateOf(existing?.category ?: "General") }
  var costInput by remember(formKey, prefillCode) { mutableStateOf(existing?.let { Formatters.centsToInputString(it.costPriceCents) } ?: "") }
  var saleInput by remember(formKey, prefillCode) { mutableStateOf(existing?.let { Formatters.centsToInputString(it.salePriceCents) } ?: "") }
  var stockInput by remember(formKey, prefillCode) { mutableStateOf(existing?.let { Formatters.formatQuantity(it.stock) } ?: "0") }
  var minStockInput by remember(formKey, prefillCode) { mutableStateOf(existing?.let { Formatters.formatQuantity(it.minStock) } ?: "5") }
  var selectedImagePath by remember(formKey, prefillCode) { mutableStateOf(existing?.imagePath) }
  var removeExistingImage by remember(formKey, prefillCode) { mutableStateOf(false) }
  var pendingCameraFile by remember(formKey, prefillCode) { mutableStateOf<File?>(null) }
  var showBarcodeScanner by remember { mutableStateOf(false) }
  var errorText by remember(formKey, prefillCode) { mutableStateOf<String?>(null) }

  val galleryLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      onSaveProductImageUri(uri) { savedPath ->
        selectedImagePath = savedPath
        removeExistingImage = false
      }
    }
  }

  val cameraLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.TakePicture(),
  ) { success ->
    val tempFile = pendingCameraFile
    pendingCameraFile = null
    if (success && tempFile != null) {
      onSaveProductImageFile(tempFile) { savedPath ->
        selectedImagePath = savedPath
        removeExistingImage = false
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
    title = { Text(if (existing == null) "Nuevo Producto" else "Editar Producto") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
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
        OutlinedTextField(
          value = category,
          onValueChange = { category = it },
          label = { Text("Categoría") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("product_category_input"),
        )
        OutlinedTextField(
          value = description,
          onValueChange = { description = it },
          label = { Text("Descripción (opcional)") },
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
            text = "Para modificar existencias o reponer stock usa Ajustes / Movimientos o Compras.",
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
          when {
            cleanCode.isEmpty() -> errorText = "Código requerido."
            duplicate != null -> errorText = "El código $cleanCode ya pertenece a ${duplicate.name}."
            name.isBlank() -> errorText = "Nombre requerido."
            costCents == null || costCents < 0L -> errorText = "Costo inválido."
            saleCents == null || saleCents < 0L -> errorText = "Precio de venta inválido."
            existing == null && (stock == null || stock < 0.0) -> errorText = "Existencia inicial inválida."
            minStock == null || minStock < 0.0 -> errorText = "Inventario mínimo inválido."
            else -> onSave(
              cleanCode,
              name,
              description,
              category,
              costCents,
              saleCents,
              stock ?: existing?.stock ?: 0.0,
              minStock,
              if (removeExistingImage) null else selectedImagePath,
              !removeExistingImage,
            )
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("product_save_button"),
      ) {
        Text("Guardar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryMovementDialog(
  product: ProductEntity,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (
    type: MovementType,
    qty: Double,
    reason: String,
    allowNegativeAuthorized: Boolean,
    unitCostCents: Long?,
    timestamp: Long?,
  ) -> Unit,
  onVerifyAdminPassword: suspend (String) -> Boolean,
) {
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
  val scope = rememberCoroutineScope()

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
              .fillMaxWidth(),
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
                },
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
          modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
          value = reasonInput,
          onValueChange = { reasonInput = it; errorText = null },
          label = { Text("Motivo obligatorio") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        if (selectedType in listOf(MovementType.ENTRY, MovementType.RETURN_IN, MovementType.PURCHASE)) {
          OutlinedTextField(
            value = costInput,
            onValueChange = { costInput = it; errorText = null },
            label = { Text("Costo unitario de la entrada") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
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
          if (reasonInput.isBlank()) {
            errorText = "El motivo es obligatorio."
            return@Button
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
            pendingNegativeSubmit = Triple(selectedType, qty, reasonInput)
            adminAuthError = null
            showAdminPrompt = true
          } else {
            onConfirm(selectedType, qty, reasonInput, false, cost, dateMs)
          }
        },
        enabled = !isBusy,
      ) {
        Text("Aplicar")
      }
    },
    dismissButton = {
      OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )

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
            onConfirm(t, q, r, true, costNegative, dateNegative)
          } else {
            adminAuthError = "Contraseña o PIN incorrecto."
          }
        }
      },
    )
  }
}
