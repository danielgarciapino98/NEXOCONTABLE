package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.AppUpdateUiState
import com.example.ui.theme.LocalNexoColors
import java.util.Locale

@Composable
fun AppUpdateDialog(
  updateState: AppUpdateUiState,
  onStartDownload: () -> Unit,
  onCancelDownload: () -> Unit,
  onPostpone: () -> Unit,
  onOpenInstallPermissionSettings: () -> Unit,
  onLaunchInstaller: (String) -> Unit,
) {
  if (updateState is AppUpdateUiState.Idle) return
  val nexo = LocalNexoColors.current

  when (updateState) {
    AppUpdateUiState.Idle -> Unit

    is AppUpdateUiState.Available -> {
      val release = updateState.release
      AlertDialog(
        onDismissRequest = onPostpone,
        modifier = Modifier.testTag("app_update_dialog"),
        icon = {
          Icon(
            imageVector = Icons.Outlined.SystemUpdate,
            contentDescription = null,
            tint = nexo.mediumBlue,
            modifier = Modifier.size(32.dp),
          )
        },
        title = {
          Text(
            text = "¿Desea actualizar NEXOCONTABLE?",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        },
        text = {
          Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "Hay una nueva versión disponible en GitHub.",
              style = MaterialTheme.typography.bodyMedium,
            )
            Card(
              shape = MaterialTheme.shapes.small,
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
              border = BorderStroke(1.dp, nexo.mediumBlue.copy(alpha = 0.35f)),
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = "${release.releaseTitle} (código ${release.versionCode})",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = "Versión instalada: ${BuildConfig.VERSION_NAME} (código ${BuildConfig.VERSION_CODE})",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (release.expectedSizeBytes > 0L) {
                  Text(
                    text = "Archivo: ${release.apkName} • ${formatMegabytes(release.expectedSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
            if (release.releaseNotes.isNotBlank()) {
              Text(
                text = release.releaseNotes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = "Tus productos, ventas, turnos y configuraciones se mantendrán intactos.",
              style = MaterialTheme.typography.labelMedium,
              color = nexo.profit,
              fontWeight = FontWeight.SemiBold,
            )
          }
        },
        confirmButton = {
          Button(
            onClick = onStartDownload,
            modifier = Modifier.heightIn(min = 48.dp).testTag("app_update_confirm_button"),
          ) {
            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Actualizar")
          }
        },
        dismissButton = {
          TextButton(
            onClick = onPostpone,
            modifier = Modifier.heightIn(min = 48.dp).testTag("app_update_later_button"),
          ) {
            Text("Más tarde")
          }
        },
      )
    }

    is AppUpdateUiState.Downloading -> {
      val total = updateState.totalBytes.takeIf { it > 0L } ?: updateState.release.expectedSizeBytes
      val hasTotal = total > 0L
      val fraction = if (hasTotal) {
        (updateState.bytesDownloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
      } else {
        0f
      }
      val pct = (fraction * 100f).toInt()
      AlertDialog(
        onDismissRequest = {},
        modifier = Modifier.testTag("app_update_dialog"),
        title = { Text("Descargando actualización...") },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = "${updateState.release.releaseTitle} (${updateState.release.apkName})",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
            if (hasTotal) {
              LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().testTag("app_update_progress_bar"),
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "${formatMegabytes(updateState.bytesDownloaded)} / ${formatMegabytes(total)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = "$pct%",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                )
              }
            } else {
              LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().testTag("app_update_progress_bar"),
              )
              Text(
                text = "Descargado: ${formatMegabytes(updateState.bytesDownloaded)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = "Verificando integridad del paquete antes de abrir el instalador...",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        confirmButton = {},
        dismissButton = {
          TextButton(
            onClick = onCancelDownload,
            modifier = Modifier.heightIn(min = 48.dp).testTag("app_update_cancel_download_button"),
          ) {
            Text("Cancelar", color = nexo.loss)
          }
        },
      )
    }

    is AppUpdateUiState.NeedsInstallPermission -> {
      AlertDialog(
        onDismissRequest = onPostpone,
        modifier = Modifier.testTag("app_update_dialog"),
        icon = {
          Icon(Icons.Outlined.Security, contentDescription = null, tint = nexo.warning, modifier = Modifier.size(32.dp))
        },
        title = { Text("Permiso para instalar") },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "La actualización se descargó y verificó correctamente.",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Para abrir el instalador oficial de Android, autoriza «Instalar aplicaciones desconocidas» para Nexo Contable en la siguiente pantalla.",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        },
        confirmButton = {
          Button(
            onClick = onOpenInstallPermissionSettings,
            modifier = Modifier.heightIn(min = 48.dp).testTag("app_update_permission_button"),
          ) {
            Text("Permitir e instalar")
          }
        },
        dismissButton = {
          TextButton(
            onClick = onPostpone,
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text("Después")
          }
        },
      )
    }

    is AppUpdateUiState.ReadyToInstall -> {
      AlertDialog(
        onDismissRequest = onPostpone,
        modifier = Modifier.testTag("app_update_dialog"),
        icon = {
          Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = nexo.profit, modifier = Modifier.size(32.dp))
        },
        title = { Text("Actualización lista") },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "${updateState.release.releaseTitle} verificada correctamente.",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Pulsa «Instalar ahora» para confirmar la instalación en el instalador oficial de Android.",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        },
        confirmButton = {
          Button(
            onClick = { onLaunchInstaller(updateState.apkFilePath) },
            modifier = Modifier.heightIn(min = 48.dp).testTag("app_update_install_button"),
          ) {
            Text("Instalar ahora")
          }
        },
        dismissButton = {
          TextButton(
            onClick = onPostpone,
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text("Cerrar")
          }
        },
      )
    }

    is AppUpdateUiState.Error -> {
      AlertDialog(
        onDismissRequest = onPostpone,
        modifier = Modifier.testTag("app_update_dialog"),
        icon = {
          Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = nexo.loss, modifier = Modifier.size(32.dp))
        },
        title = { Text("No se pudo completar la descarga") },
        text = {
          Text(
            text = updateState.message,
            style = MaterialTheme.typography.bodySmall,
          )
        },
        confirmButton = {
          Button(
            onClick = onStartDownload,
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text("Reintentar")
          }
        },
        dismissButton = {
          OutlinedButton(
            onClick = onPostpone,
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text("Cerrar")
          }
        },
      )
    }
  }
}

private fun formatMegabytes(bytes: Long): String {
  val mb = bytes.toDouble() / (1024.0 * 1024.0)
  return String.format(Locale.US, "%.1f MB", mb)
}
