package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Size
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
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
import androidx.camera.core.TorchState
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.Formatters
import com.example.data.local.ProductEntity
import com.example.ui.SaleCartEntry
import com.example.ui.theme.LocalNexoColors
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Pure offline ZXing barcode + QR decoder that rotates CameraX YUV luminance planes
 * properly for portrait/landscape 1D barcodes (EAN-13, EAN-8, UPC-A, UPC-E, CODE-128, CODE-39, ITF)
 * and QR codes, retrying central bands and GlobalHistogramBinarizer for challenging lighting.
 */
object BarcodeDecoder {
  val SUPPORTED_FORMATS = listOf(
    BarcodeFormat.EAN_13,
    BarcodeFormat.EAN_8,
    BarcodeFormat.UPC_A,
    BarcodeFormat.UPC_E,
    BarcodeFormat.CODE_128,
    BarcodeFormat.CODE_39,
    BarcodeFormat.ITF,
    BarcodeFormat.QR_CODE,
  )

  fun createReader(): MultiFormatReader = MultiFormatReader().apply {
    setHints(
      mapOf(
        DecodeHintType.POSSIBLE_FORMATS to SUPPORTED_FORMATS,
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.ALSO_INVERTED to true,
      )
    )
  }

  fun extractCompactLuminance(
    planeData: ByteArray,
    rowStride: Int,
    width: Int,
    height: Int,
  ): ByteArray {
    if (width <= 0 || height <= 0) return ByteArray(0)
    if (rowStride == width && planeData.size >= width * height) {
      return planeData.copyOf(width * height)
    }
    val out = ByteArray(width * height)
    val safeWidth = width.coerceAtMost(rowStride.coerceAtLeast(width))
    for (row in 0 until height) {
      val srcOffset = row * rowStride
      if (srcOffset >= planeData.size) break
      val copyLen = safeWidth.coerceAtMost(planeData.size - srcOffset)
      System.arraycopy(planeData, srcOffset, out, row * width, copyLen)
    }
    return out
  }

  fun rotateYuv90CW(data: ByteArray, width: Int, height: Int): ByteArray {
    val out = ByteArray(width * height)
    for (y in 0 until height) {
      val rowStart = y * width
      val targetCol = height - 1 - y
      for (x in 0 until width) {
        out[x * height + targetCol] = data[rowStart + x]
      }
    }
    return out
  }

  fun rotateYuv270CW(data: ByteArray, width: Int, height: Int): ByteArray {
    val out = ByteArray(width * height)
    for (y in 0 until height) {
      val rowStart = y * width
      for (x in 0 until width) {
        out[(width - 1 - x) * height + y] = data[rowStart + x]
      }
    }
    return out
  }

  fun rotateYuv180(data: ByteArray): ByteArray {
    val out = ByteArray(data.size)
    val last = data.size - 1
    for (i in data.indices) {
      out[last - i] = data[i]
    }
    return out
  }

  fun decodeYuvLuminance(
    yuvBytes: ByteArray,
    width: Int,
    height: Int,
    rotationDegrees: Int,
    rowStride: Int = width,
    reader: MultiFormatReader = createReader(),
  ): String? {
    if (width <= 0 || height <= 0 || yuvBytes.isEmpty()) return null
    val compact = extractCompactLuminance(yuvBytes, rowStride, width, height)
    val normalizedRot = ((rotationDegrees % 360) + 360) % 360

    val primary: Triple<ByteArray, Int, Int>
    val secondary: Triple<ByteArray, Int, Int>
    when (normalizedRot) {
      90 -> {
        primary = Triple(rotateYuv90CW(compact, width, height), height, width)
        secondary = Triple(compact, width, height)
      }
      270 -> {
        primary = Triple(rotateYuv270CW(compact, width, height), height, width)
        secondary = Triple(compact, width, height)
      }
      180 -> {
        primary = Triple(rotateYuv180(compact), width, height)
        secondary = Triple(rotateYuv90CW(compact, width, height), height, width)
      }
      else -> {
        primary = Triple(compact, width, height)
        secondary = Triple(rotateYuv90CW(compact, width, height), height, width)
      }
    }

    val candidates = listOf(primary, secondary)
    for ((bytes, w, h) in candidates) {
      // 1. Central horizontal scan band (dramatically improves 1D barcode edge contrast)
      val bandTop = (h * 0.22f).toInt().coerceIn(0, (h - 2).coerceAtLeast(0))
      val bandHeight = (h * 0.56f).toInt().coerceIn(1, h - bandTop)
      decodeLuminanceRegion(bytes, w, h, 0, bandTop, w, bandHeight, reader)?.let { return it }

      // 2. Full frame fallback (covers QR & off-center barcodes)
      decodeLuminanceRegion(bytes, w, h, 0, 0, w, h, reader)?.let { return it }
    }
    return null
  }

  private fun decodeLuminanceRegion(
    data: ByteArray,
    dataWidth: Int,
    dataHeight: Int,
    left: Int,
    top: Int,
    cropWidth: Int,
    cropHeight: Int,
    reader: MultiFormatReader,
  ): String? {
    val source = PlanarYUVLuminanceSource(
      data,
      dataWidth,
      dataHeight,
      left,
      top,
      cropWidth,
      cropHeight,
      false,
    )
    val hybridResult = runCatching {
      reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
    }.getOrNull()
    reader.reset()
    if (hybridResult != null && hybridResult.text.isNotBlank()) {
      return hybridResult.text.trim()
    }

    val globalResult = runCatching {
      reader.decodeWithState(BinaryBitmap(GlobalHistogramBinarizer(source)))
    }.getOrNull()
    reader.reset()
    return globalResult?.text?.trim()?.takeIf { it.isNotBlank() }
  }

  fun decodeArgbPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
    reader: MultiFormatReader = createReader(),
  ): String? {
    val source = RGBLuminanceSource(width, height, pixels)
    val hybrid = runCatching {
      reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
    }.getOrNull()
    reader.reset()
    if (hybrid != null && hybrid.text.isNotBlank()) return hybrid.text.trim()

    val global = runCatching {
      reader.decodeWithState(BinaryBitmap(GlobalHistogramBinarizer(source)))
    }.getOrNull()
    reader.reset()
    return global?.text?.trim()?.takeIf { it.isNotBlank() }
  }
}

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

  // Continuous POS mode state
  var lastScannedCode by remember { mutableStateOf<String?>(null) }
  var flashTick by remember { mutableIntStateOf(0) }
  var isFlashing by remember { mutableStateOf(false) }
  var posQtyInput by remember { mutableStateOf("1") }
  var statusFeedback by remember { mutableStateOf<String?>(null) }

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

  val handleDetectedCode: (String) -> Unit = { scannedRaw ->
    val clean = scannedRaw.trim()
    if (clean.isNotEmpty()) {
      playScanBeep()
      flashTick += 1
      if (continuousPosMode) {
        lastScannedCode = clean
        posQtyInput = "1"
        statusFeedback = null
        onCodeScanned(clean)
      } else {
        onCodeScanned(clean)
      }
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
              .height(210.dp)
              .clip(RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
          ) {
            OfflineCameraBarcodeView(
              continuousMode = continuousPosMode,
              torchEnabled = torchEnabled,
              onScanned = handleDetectedCode,
              onError = { cameraError = it },
            )
            Surface(
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(
                width = if (isFlashing) 4.dp else 2.dp,
                color = if (isFlashing) Color(0xFF34D399) else Color(0xFF10B981),
              ),
              color = if (isFlashing) Color(0xFF10B981).copy(alpha = 0.18f) else Color.Transparent,
              modifier = Modifier
                .fillMaxWidth(0.82f)
                .height(96.dp),
            ) {}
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
          }
          Text(
            text = "Apunta a códigos 1D (EAN/UPC/Code128) o QR. Toca la pantalla para enfocar (100% sin conexión).",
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
                OutlinedButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                  Text("Conceder permiso de cámara")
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
                    color = nexo.navy,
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
                      }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("pos_scanner_add_to_cart_button"),
                  ) {
                    Icon(Icons.Outlined.ShoppingCartCheckout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Añadir al carrito")
                  }
                }

                if (statusFeedback != null) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = nexo.profit, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(statusFeedback!!, style = MaterialTheme.typography.labelSmall, color = nexo.navy)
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

        OutlinedTextField(
          value = manualCode,
          onValueChange = { manualCode = it },
          label = { Text("O ingresa el código manualmente") },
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
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(if (continuousPosMode) "Listo" else "Cerrar")
      }
    },
  )
}

private fun playScanBeep() {
  runCatching {
    val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 85)
    tg.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
  }
}

@Composable
private fun OfflineCameraBarcodeView(
  continuousMode: Boolean,
  torchEnabled: Boolean,
  onScanned: (String) -> Unit,
  onError: (String) -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
  val deliveredSingle = remember { AtomicBoolean(false) }
  val lastCodeRef = remember { AtomicReference<String?>(null) }
  val lastCodeTimeRef = remember { AtomicLong(0L) }
  var boundCamera by remember { mutableStateOf<Camera?>(null) }

  val reader = remember { BarcodeDecoder.createReader() }

  val previewView = remember {
    PreviewView(context).apply {
      implementationMode = PreviewView.ImplementationMode.COMPATIBLE
      setOnTouchListener { view, event ->
        if (event.action == MotionEvent.ACTION_UP) {
          val cam = boundCamera
          if (cam != null) {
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

  // Gentle periodic center autofocus to keep 1D barcode lines sharp
  LaunchedEffect(boundCamera) {
    val cam = boundCamera ?: return@LaunchedEffect
    while (true) {
      delay(2500L)
      runCatching {
        val centerPoint = previewView.meteringPointFactory.createPoint(
          (previewView.width / 2f).coerceAtLeast(1f),
          (previewView.height / 2f).coerceAtLeast(1f),
        )
        val action = FocusMeteringAction.Builder(centerPoint, FocusMeteringAction.FLAG_AF)
          .setAutoCancelDuration(2, TimeUnit.SECONDS)
          .build()
        cam.cameraControl.startFocusAndMetering(action)
      }
    }
  }

  DisposableEffect(lifecycleOwner, continuousMode) {
    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
    var cameraProvider: ProcessCameraProvider? = null

    cameraProviderFuture.addListener(
      {
        try {
          val provider = cameraProviderFuture.get()
          cameraProvider = provider

          val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
          }

          val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetResolution(Size(1280, 720))
            .build()

          imageAnalysis.setAnalyzer(analyzerExecutor) { imageProxy ->
            decodeBarcodeProxy(imageProxy, reader) { code ->
              val now = System.currentTimeMillis()
              if (continuousMode) {
                val prevCode = lastCodeRef.get()
                val elapsed = now - lastCodeTimeRef.get()
                if (code != prevCode || elapsed >= 1500L) {
                  lastCodeRef.set(code)
                  lastCodeTimeRef.set(now)
                  ContextCompat.getMainExecutor(context).execute {
                    onScanned(code)
                  }
                }
              } else if (deliveredSingle.compareAndSet(false, true)) {
                ContextCompat.getMainExecutor(context).execute {
                  onScanned(code)
                }
              }
            }
          }

          provider.unbindAll()
          val camera = provider.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_BACK_CAMERA,
            preview,
            imageAnalysis,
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
        cameraProvider?.unbindAll()
      }
      boundCamera = null
      analyzerExecutor.shutdownNow()
    }
  }

  AndroidView(
    factory = { previewView },
    modifier = Modifier.fillMaxSize(),
  )
}

private fun decodeBarcodeProxy(
  imageProxy: ImageProxy,
  reader: MultiFormatReader,
  onDecoded: (String) -> Unit,
) {
  try {
    val plane = imageProxy.planes.firstOrNull() ?: return
    val buffer = plane.buffer
    val data = ByteArray(buffer.remaining())
    buffer.get(data)
    val decoded = BarcodeDecoder.decodeYuvLuminance(
      yuvBytes = data,
      width = imageProxy.width,
      height = imageProxy.height,
      rotationDegrees = imageProxy.imageInfo.rotationDegrees,
      rowStride = plane.rowStride,
      reader = reader,
    )
    if (!decoded.isNullOrBlank()) {
      onDecoded(decoded)
    }
  } catch (_: Exception) {
    // Ignore non-barcode frames
  } finally {
    reader.reset()
    imageProxy.close()
  }
}
