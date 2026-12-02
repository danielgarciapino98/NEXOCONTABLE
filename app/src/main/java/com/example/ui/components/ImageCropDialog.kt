package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dialogo interactivo para encuadrar y redimensionar (1:1) la fotografia de un producto
 * mediante arrastre y zoom antes de guardarla en almacenamiento interno.
 */
@Composable
fun ImageCropDialog(
  sourceBitmap: Bitmap,
  onDismiss: () -> Unit,
  onConfirmCrop: (Bitmap) -> Unit,
) {
  val imageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }
  var scale by remember(sourceBitmap) { mutableFloatStateOf(1f) }
  var offsetX by remember(sourceBitmap) { mutableFloatStateOf(0f) }
  var offsetY by remember(sourceBitmap) { mutableFloatStateOf(0f) }
  var boxSizePx by remember(sourceBitmap) { mutableStateOf(0f) }

  fun clampOffset(x: Float, y: Float, currentScale: Float, viewportPx: Float): Pair<Float, Float> {
    if (viewportPx <= 0f) return 0f to 0f
    val baseScale = max(
      viewportPx / sourceBitmap.width.toFloat(),
      viewportPx / sourceBitmap.height.toFloat(),
    )
    val drawnWidth = sourceBitmap.width * baseScale * currentScale
    val drawnHeight = sourceBitmap.height * baseScale * currentScale
    val maxPanX = ((drawnWidth - viewportPx) / 2f).coerceAtLeast(0f)
    val maxPanY = ((drawnHeight - viewportPx) / 2f).coerceAtLeast(0f)
    return x.coerceIn(-maxPanX, maxPanX) to y.coerceIn(-maxPanY, maxPanY)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Recortar y ajustar imagen", fontWeight = FontWeight.Bold) },
    text = {
      Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = "Arrastra la imagen o usa el control de zoom para encuadrarla dentro del recuadro.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        BoxWithConstraints(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
          contentAlignment = Alignment.Center,
        ) {
          val sideDp = minOf(maxWidth, 270.dp)
          val sidePx = with(LocalDensity.current) { sideDp.toPx() }
          boxSizePx = sidePx

          Box(
            modifier = Modifier
              .size(sideDp)
              .clip(RoundedCornerShape(12.dp))
              .background(Color(0xFF0F172A))
              .pointerInput(sourceBitmap, sidePx) {
                detectTransformGestures { _, pan, zoom, _ ->
                  val newScale = (scale * zoom).coerceIn(1f, 4f)
                  val (cx, cy) = clampOffset(
                    x = offsetX + pan.x,
                    y = offsetY + pan.y,
                    currentScale = newScale,
                    viewportPx = sidePx,
                  )
                  scale = newScale
                  offsetX = cx
                  offsetY = cy
                }
              },
            contentAlignment = Alignment.Center,
          ) {
            Canvas(
              modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                  scaleX = scale
                  scaleY = scale
                  translationX = offsetX
                  translationY = offsetY
                },
            ) {
              val baseScale = max(
                size.width / sourceBitmap.width.toFloat(),
                size.height / sourceBitmap.height.toFloat(),
              )
              val drawW = (sourceBitmap.width * baseScale).roundToInt().coerceAtLeast(1)
              val drawH = (sourceBitmap.height * baseScale).roundToInt().coerceAtLeast(1)
              val left = ((size.width - drawW) / 2f).roundToInt()
              val top = ((size.height - drawH) / 2f).roundToInt()
              drawImage(
                image = imageBitmap,
                dstOffset = IntOffset(left, top),
                dstSize = IntSize(drawW, drawH),
              )
            }

            // Grid guide inside square frame
            Canvas(modifier = Modifier.fillMaxSize()) {
              val border = Stroke(width = 2.dp.toPx())
              drawRect(color = Color.White.copy(alpha = 0.85f), style = border)
              val thirdW = size.width / 3f
              val thirdH = size.height / 3f
              val gridColor = Color.White.copy(alpha = 0.28f)
              drawLine(gridColor, Offset(thirdW, 0f), Offset(thirdW, size.height), 1.dp.toPx())
              drawLine(gridColor, Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height), 1.dp.toPx())
              drawLine(gridColor, Offset(0f, thirdH), Offset(size.width, thirdH), 1.dp.toPx())
              drawLine(gridColor, Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f), 1.dp.toPx())
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(Icons.Outlined.ZoomIn, contentDescription = "Zoom", modifier = Modifier.size(20.dp))
          Slider(
            value = scale,
            onValueChange = { nextScale ->
              val (cx, cy) = clampOffset(offsetX, offsetY, nextScale, boxSizePx)
              scale = nextScale
              offsetX = cx
              offsetY = cy
            },
            valueRange = 1f..4f,
            modifier = Modifier.weight(1f).testTag("crop_zoom_slider"),
          )
          IconButton(
            onClick = {
              scale = 1f
              offsetX = 0f
              offsetY = 0f
            },
            modifier = Modifier.size(40.dp).testTag("crop_reset_button"),
          ) {
            Icon(Icons.Outlined.RestartAlt, contentDescription = "Restablecer encuadre")
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cropped = cropSquareBitmap(
            source = sourceBitmap,
            viewportPx = boxSizePx.coerceAtLeast(1f),
            scale = scale,
            offsetX = offsetX,
            offsetY = offsetY,
          )
          onConfirmCrop(cropped)
        },
        modifier = Modifier.testTag("crop_confirm_button"),
      ) {
        Text("Aplicar imagen")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

internal fun cropSquareBitmap(
  source: Bitmap,
  viewportPx: Float,
  scale: Float,
  offsetX: Float,
  offsetY: Float,
): Bitmap {
  val w = source.width.toFloat()
  val h = source.height.toFloat()
  val baseScale = max(viewportPx / w, viewportPx / h)
  val totalScale = (baseScale * scale).coerceAtLeast(0.0001f)

  val centerXOnScreen = viewportPx / 2f + offsetX
  val centerYOnScreen = viewportPx / 2f + offsetY
  val cropSideInBitmap = min(w, viewportPx / totalScale).coerceAtMost(min(w, h))

  val leftInBitmap = (w / 2f + (0f - centerXOnScreen) / totalScale)
    .coerceIn(0f, (w - cropSideInBitmap).coerceAtLeast(0f))
  val topInBitmap = (h / 2f + (0f - centerYOnScreen) / totalScale)
    .coerceIn(0f, (h - cropSideInBitmap).coerceAtLeast(0f))

  val x = leftInBitmap.roundToInt().coerceIn(0, (source.width - 1).coerceAtLeast(0))
  val y = topInBitmap.roundToInt().coerceIn(0, (source.height - 1).coerceAtLeast(0))
  val side = cropSideInBitmap.roundToInt()
    .coerceIn(1, min(source.width - x, source.height - y).coerceAtLeast(1))

  return Bitmap.createBitmap(source, x, y, side, side)
}
