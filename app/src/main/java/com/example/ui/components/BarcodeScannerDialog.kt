package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.ShoppingCartCheckout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.Formatters
import com.example.data.local.ProductEntity
import com.example.ui.SaleCartEntry
import com.example.ui.theme.LocalNexoColors
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

private val BARCODE_FORMATS = intArrayOf(
  Barcode.FORMAT_EAN_8,
  Barcode.FORMAT_EAN_13,
  Barcode.FORMAT_UPC_A,
  Barcode.FORMAT_UPC_E,
  Barcode.FORMAT_CODE_128,
  Barcode.FORMAT_CODE_39,
  Barcode.FORMAT_CODE_93,
  Barcode.FORMAT_ITF,
  Barcode.FORMAT_CODABAR,
  Barcode.FORMAT_QR_CODE,
  Barcode.FORMAT_DATA_MATRIX,
  Barcode.FORMAT_PDF417,
  Barcode.FORMAT_AZTEC,
)

@Composable
fun BarcodeScannerDialog(
  title: String = "Escanear Código de Barras / QR",
  onDismiss: () -> Unit,
  onCodeScanned: (String) -> Unit,
  continuousPosMode: Boolean = false,
  products: List<ProductEntity> = emptyList(),
  cart: List<SaleCartEntry> = emptyList(),
  currencySymbol: String = "CUP ",
  onAddScannedToCart: (ProductEntity, Double) -> Boolean = { _, _ -> false },
  onCreateMissingProduct: (String) -> Unit = {},
) {
  val context = LocalContext.current
  val nexo = LocalNexoColors.current
  var hasPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    )
  }
  var permissionRequested by remember { mutableStateOf(false) }
  var manualCode by remember { mutableStateOf("") }
  var cameraError by remember { mutableStateOf<String?>(null) }
  var torchEnabled by remember { mutableStateOf(false) }
  var zoomRatio by remember { mutableFloatStateOf(1f) }

  var lastScannedCode by remember { mutableStateOf<String?>(null) }
  var flashTick by remember { mutableIntStateOf(0) }
  var isFlashing by remember { mutableStateOf(false) }
  var posQtyInput by remember { mutableStateOf("1") }
  var statusFeedback by remember { mutableStateOf<String?>(null) }

  val toneGenerator = remember {
    runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 85) }.getOrNull()
  }
  DisposableEffect(toneGenerator) {
    onDispose { toneGenerator?.release() }
  }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasPermission = granted
    permissionRequested = true
  }

  LaunchedEffect(Unit) {
    if (!hasPermission && !permissionRequested) {
      permissionLauncher.launch(Manifest.permission.CAMERA)
    }
  }

  LaunchedEffect(flashTick) {
    if (flashTick > 0) {
      isFlashing = true
      delay(450L)
      isFlashing = false
    }
  }

  LaunchedEffect(statusFeedback) {
    if (statusFeedback != null) {
      delay(2500L)
      statusFeedback = null
    }
  }

  val handleDetectedCode: (String) -> Unit = { scannedRaw ->
    val clean = scannedRaw.trim()
    if (clean.isNotEmpty()) {
      runCatching {
        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
      }
      flashTick += 1
      if (continuousPosMode) {
        lastScannedCode = clean
        posQtyInput = "1"
        statusFeedback = null
      }
      onCodeScanned(clean)
    }
  }

  val scannedProduct = remember(lastScannedCode, products) {
    val code = lastScannedCode ?: return@remember null
    products.firstOrNull { it.code.equals(code, ignoreCase = true) }
  }
  val inCartQty = remember(scannedProduct, cart) {
    val p = scannedProduct ?: return@remember 0.0
    cart.firstOrNull { it.product.id == p.id }?.quantity ?: 0.0
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (continuousPosMode && cart.isNotEmpty()) {
          StatusPill(
            text = "${cart.size} en carrito",
            color = nexo.profit,
            containerColor = nexo.profitContainer,
          )
        }
      }
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (hasPermission && cameraError == null) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(230.dp)
              .clip(RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
          ) {
            MlKitCameraView(
              continuousMode = continuousPosMode,
              torchEnabled = torchEnabled,
              zoomRatio = zoomRatio,
              onScanned = handleDetectedCode,
              onError = { cameraError = it },
            )
            ReticleOverlay(isFlashing = isFlashing)
            IconButton(
              onClick = { torchEnabled = !torchEnabled },
              modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .testTag("scanner_torch_button"),
            ) {
              Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.55f),
              ) {
                Icon(
                  imageVector = if (torchEnabled) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                  contentDescription = if (torchEnabled) "Apagar linterna" else "Encender linterna",
                  tint = Color.White,
                  modifier = Modifier.padding(6.dp),
                )
              }
            }
            Surface(
              shape = RoundedCornerShape(18.dp),
              color = Color.Black.copy(alpha = 0.55f),
              modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp),
            ) {
              TextButton(
                onClick = {
                  zoomRatio = if (zoomRatio >= 2f) 1f else zoomRatio + 0.5f
                },
                modifier = Modifier.testTag("scanner_zoom_button"),
              ) {
                Text(
                  text = if (zoomRatio % 1f == 0f) "Zoom ${zoomRatio.toInt()}x" else "Zoom ${zoomRatio}x",
                  color = Color.White,
                  style = MaterialTheme.typography.labelSmall,
                )
              }
            }
          }
          Text(
            text = "Coloca el código dentro de la retícula. Toca la pantalla para enfocar. " +
              "Lee EAN-8/13, UPC-A/E, Code 128/39/93, ITF, Codabar, QR, Data Matrix, PDF417 y Aztec. " +
              "Funciona 100% sin conexión.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.QrCodeScanner,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
              )
              Text(
                text = cameraError
                  ?: "Se requiere permiso de cámara para escanear códigos automáticamente.",
                style = MaterialTheme.typography.bodySmall,
              )
              if (!hasPermission) {
                val activity = context as? Activity
                val permanentlyDenied = permissionRequested && activity != null &&
                  !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
                if (permanentlyDenied) {
                  OutlinedButton(onClick = {
                    runCatching {
                      val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                      ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                      context.startActivity(intent)
                    }
                  }) {
                    Text("Abrir ajustes de permisos")
                  }
                } else {
                  OutlinedButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Conceder permiso de cámara")
                  }
                }
              }
            }
          }
        }

        if (continuousPosMode && lastScannedCode != null) {
          val codeNow = lastScannedCode!!
          if (scannedProduct != null) {
            val availableRemaining = (scannedProduct.stock - inCartQty).coerceAtLeast(0.0)
            val isExhausted = scannedProduct.stock <= 0.0 || availableRemaining <= 0.0001
            Card(
              shape = MaterialTheme.shapes.medium,
              colors = CardDefaults.cardColors(
                containerColor = if (isExhausted) nexo.lossContainer else nexo.profitContainer.copy(alpha = 0.5f),
              ),
              border = BorderStroke(1.dp, if (isExhausted) nexo.loss else nexo.profit),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = scannedProduct.name,
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "${scannedProduct.code} • ${Formatters.formatMoney(scannedProduct.salePriceCents, currencySymbol)}",
                      style = MaterialTheme.typography.bodySmall,
                    )
                  }
                  StatusPill(
                    text = if (scannedProduct.stock <= 0.0) "Agotado" else "Disp: ${Formatters.formatQuantity(availableRemaining)}",
                    color = if (isExhausted) nexo.loss else nexo.profit,
                    containerColor = MaterialTheme.colorScheme.surface,
                  )
                }

                if (inCartQty > 0.0) {
                  Text(
                    text = "Ya en carrito: ${Formatters.formatQuantity(inCartQty)} uds.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                }

                if (isExhausted) {
                  Text(
                    text = if (scannedProduct.stock <= 0.0) {
                      "Producto agotado. Reponlo en Inventario antes de vender."
                    } else {
                      "Ya agregaste todo el stock disponible al carrito."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = nexo.loss,
                    fontWeight = FontWeight.Medium,
                  )
                } else {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    val curQty = posQtyInput.replace(",", ".").toDoubleOrNull() ?: 1.0
                    IconButton(
                      onClick = {
                        val next = (curQty - 1.0).coerceAtLeast(1.0)
                        posQtyInput = Formatters.formatQuantity(next)
                      },
                      modifier = Modifier.size(36.dp),
                    ) {
                      Icon(Icons.Outlined.Remove, contentDescription = "Restar cantidad")
                    }
                    OutlinedTextField(
                      value = posQtyInput,
                      onValueChange = { posQtyInput = it; statusFeedback = null },
                      label = { Text("Cant.") },
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                      singleLine = true,
                      modifier = Modifier.weight(1f).testTag("pos_scanner_qty_input"),
                    )
                    IconButton(
                      onClick = {
                        val next = (curQty + 1.0).coerceAtMost(availableRemaining)
                        posQtyInput = Formatters.formatQuantity(next)
                      },
                      modifier = Modifier.size(36.dp),
                    ) {
                      Icon(Icons.Outlined.Add, contentDescription = "Sumar cantidad")
                    }
                  }

                  Button(
                    onClick = {
                      val qty = Formatters.parseQuantity(posQtyInput)
                      if (qty == null || qty <= 0.0) {
                        statusFeedback = "Ingresa una cantidad válida mayor a cero."
                      } else if (qty > availableRemaining + 0.0001) {
                        statusFeedback = "Supera las existencias disponibles (${Formatters.formatQuantity(availableRemaining)})."
                      } else if (onAddScannedToCart(scannedProduct, qty)) {
                        statusFeedback = "Añadido: ${Formatters.formatQuantity(qty)}x ${scannedProduct.name}"
                        posQtyInput = "1"
                        lastScannedCode = null
                      }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("pos_scanner_add_to_cart_button"),
                  ) {
                    Icon(Icons.Outlined.ShoppingCartCheckout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Añadir al carrito")
                  }
                }
              }
            }
          } else {
            Card(
              shape = MaterialTheme.shapes.medium,
              colors = CardDefaults.cardColors(containerColor = nexo.warningContainer),
              border = BorderStroke(1.dp, nexo.warning),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = "Código no encontrado: $codeNow",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = "Este código aún no está asignado a ningún producto.",
                  style = MaterialTheme.typography.bodySmall,
                )
                Button(
                  onClick = { onCreateMissingProduct(codeNow) },
                  modifier = Modifier.fillMaxWidth().testTag("pos_scanner_create_product_button"),
                ) {
                  Icon(Icons.Outlined.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Crear producto")
                }
              }
            }
          }
        }

        if (statusFeedback != null) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = nexo.profitContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = nexo.profit, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(statusFeedback!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
            }
          }
        }

        if (!hasPermission || cameraError != null) {
          OutlinedTextField(
            value = manualCode,
            onValueChange = { manualCode = it },
            label = { Text("O ingresa el código manualmente") },
            trailingIcon = { ClearTextButton(value = manualCode, onClear = { manualCode = "" }) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("scanner_manual_code_input"),
          )
          if (manualCode.isNotBlank()) {
            Button(
              onClick = {
                val typed = manualCode.trim()
                if (continuousPosMode) manualCode = ""
                handleDetectedCode(typed)
              },
              modifier = Modifier.fillMaxWidth().testTag("scanner_manual_submit_button"),
            ) {
              Text(if (continuousPosMode) "Buscar código" else "Usar código", fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(if (continuousPosMode) "Listo" else "Cerrar")
      }
    },
  )
}

@Composable
private fun ReticleOverlay(isFlashing: Boolean) {
  val color = if (isFlashing) Color(0xFF34D399) else Color.White.copy(alpha = 0.9f)
  Canvas(modifier = Modifier.fillMaxSize(0.86f)) {
    val w = size.width
    val h = size.height
    val corner = 28.dp.toPx()
    val stroke = Stroke(width = 3.dp.toPx())
    // Esquinas
    drawLine(color, Offset(0f, corner), Offset(0f, 0f), stroke.width)
    drawLine(color, Offset(0f, 0f), Offset(corner, 0f), stroke.width)
    drawLine(color, Offset(w - corner, 0f), Offset(w, 0f), stroke.width)
    drawLine(color, Offset(w, 0f), Offset(w, corner), stroke.width)
    drawLine(color, Offset(0f, h - corner), Offset(0f, h), stroke.width)
    drawLine(color, Offset(0f, h), Offset(corner, h), stroke.width)
    drawLine(color, Offset(w - corner, h), Offset(w, h), stroke.width)
    drawLine(color, Offset(w, h), Offset(w, h - corner), stroke.width)
    // Cruz central
    drawLine(color, Offset(w / 2f - 16.dp.toPx(), h / 2f), Offset(w / 2f + 16.dp.toPx(), h / 2f), stroke.width)
    drawLine(color, Offset(w / 2f, h / 2f - 16.dp.toPx()), Offset(w / 2f, h / 2f + 16.dp.toPx()), stroke.width)
  }
}

@Composable
private fun MlKitCameraView(
  continuousMode: Boolean,
  torchEnabled: Boolean,
  zoomRatio: Float,
  onScanned: (String) -> Unit,
  onError: (String) -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scanner: BarcodeScanner = remember {
    val options = BarcodeScannerOptions.Builder()
      .setBarcodeFormats(
        BARCODE_FORMATS.first(),
        *BARCODE_FORMATS.copyOfRange(1, BARCODE_FORMATS.size),
      )
      .build()
    BarcodeScanning.getClient(options)
  }
  val lastCodeRef = remember { AtomicReference<String?>(null) }
  val lastCodeTimeRef = remember { AtomicLong(0L) }
  val deliveredSingle = remember { AtomicBoolean(false) }
  var boundCamera by remember { mutableStateOf<Camera?>(null) }

  val previewView = remember {
    PreviewView(context).apply {
      implementationMode = PreviewView.ImplementationMode.COMPATIBLE
      setOnTouchListener { view, event ->
        if (event.action == android.view.MotionEvent.ACTION_UP) {
          boundCamera?.let { cam ->
            val point = meteringPointFactory.createPoint(event.x, event.y)
            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF)
              .setAutoCancelDuration(3, TimeUnit.SECONDS)
              .build()
            runCatching { cam.cameraControl.startFocusAndMetering(action) }
          }
          view.performClick()
        }
        true
      }
    }
  }

  LaunchedEffect(boundCamera, torchEnabled) {
    boundCamera?.let { cam ->
      if (cam.cameraInfo.hasFlashUnit()) {
        runCatching { cam.cameraControl.enableTorch(torchEnabled) }
      }
    }
  }

  LaunchedEffect(boundCamera, zoomRatio) {
    val cam = boundCamera ?: return@LaunchedEffect
    runCatching { cam.cameraControl.setZoomRatio(zoomRatio.coerceIn(1f, 2f)) }
  }

  LaunchedEffect(boundCamera) {
    val cam = boundCamera ?: return@LaunchedEffect
    while (true) {
      delay(2500L)
      runCatching {
        val point = previewView.meteringPointFactory.createPoint(
          (previewView.width / 2f).coerceAtLeast(1f),
          (previewView.height / 2f).coerceAtLeast(1f),
        )
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF)
          .setAutoCancelDuration(2, TimeUnit.SECONDS)
          .build()
        cam.cameraControl.startFocusAndMetering(action)
      }
    }
  }

  DisposableEffect(lifecycleOwner) {
    val executor = Executors.newSingleThreadExecutor()
    val future = ProcessCameraProvider.getInstance(context)
    var provider: ProcessCameraProvider? = null
    future.addListener(
      {
        try {
          val p = future.get()
          provider = p
          val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
          }
          val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
          analysis.setAnalyzer(executor) { proxy ->
            val mediaImage = proxy.image
            if (mediaImage == null) {
              proxy.close()
              return@setAnalyzer
            }
            val image = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
            scanner.process(image)
              .addOnSuccessListener { barcodes ->
                val value = barcodes.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf { v -> v.isNotBlank() } }
                if (!value.isNullOrBlank()) {
                  val now = System.currentTimeMillis()
                  if (continuousMode) {
                    val prev = lastCodeRef.get()
                    if (value != prev || now - lastCodeTimeRef.get() >= 1500L) {
                      lastCodeRef.set(value)
                      lastCodeTimeRef.set(now)
                      ContextCompat.getMainExecutor(context).execute { onScanned(value) }
                    }
                  } else if (deliveredSingle.compareAndSet(false, true)) {
                    ContextCompat.getMainExecutor(context).execute { onScanned(value) }
                  }
                }
              }
              .addOnFailureListener { /* frames sin código: se ignoran */ }
              .addOnCompleteListener { proxy.close() }
          }

          p.unbindAll()
          val camera = p.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_BACK_CAMERA,
            preview,
            analysis,
          )
          boundCamera = camera
          if (camera.cameraInfo.hasFlashUnit() && torchEnabled) {
            runCatching { camera.cameraControl.enableTorch(true) }
          }
        } catch (e: Exception) {
          onError("No se pudo iniciar la cámara: ${e.message ?: "no disponible"}")
        }
      },
      ContextCompat.getMainExecutor(context),
    )
    onDispose {
      runCatching {
        if (boundCamera?.cameraInfo?.torchState?.value == TorchState.ON) {
          boundCamera?.cameraControl?.enableTorch(false)
        }
        provider?.unbindAll()
        scanner.close()
      }
      boundCamera = null
      executor.shutdownNow()
    }
  }

  AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}
