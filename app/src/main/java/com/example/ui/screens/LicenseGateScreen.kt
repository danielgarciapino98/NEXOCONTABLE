package com.example.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.core.ImportSummary
import com.example.core.LicenseReserveState
import com.example.core.LicenseStatus
import com.example.ui.NexoAppState
import com.example.ui.components.NexoLogoImage
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalNexoColors

@Composable
fun LicenseGateScreen(
  state: NexoAppState,
  expiredStatus: LicenseStatus.Expired,
  isBusy: Boolean,
  reserve: LicenseReserveState,
  onImportLicenseCodes: (Context, Uri, (ImportSummary) -> Unit) -> Unit,
  onRequestLicenseCode: ((Int) -> Unit) -> Unit,
  onActivateLicenseCode: (Int, String, () -> Unit) -> Unit,
  onContinueReadOnly: () -> Unit,
) {
  val nexo = LocalNexoColors.current
  val context = LocalContext.current
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"

  var pastedCode by remember { mutableStateOf("") }
  var requestedNumber by remember { mutableIntStateOf(0) }
  var importFeedback by remember { mutableStateOf<String?>(null) }

  val importLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      onImportLicenseCodes(context, uri) { summary ->
        importFeedback = "Reserva importada: ${summary.validCodes} códigos válidos."
      }
    }
  }

  LaunchedEffect(reserve.requestedNumber) {
    val number = reserve.requestedNumber
    if (number != null) {
      requestedNumber = number
      pastedCode = ""
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      NexoLogoImage(size = 68.dp)
      Text(
        text = state.config?.businessName ?: "Nexo Contable",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
      )

      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.loss.copy(alpha = 0.5f)),
      ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.LockClock, contentDescription = null, tint = nexo.loss, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Column {
              Text(
                text = if (expiredStatus.wasTrial) "Período de Evaluación Finalizado" else "Licencia Mensual Vencida",
                style = MaterialTheme.typography.titleMedium,
                color = nexo.loss,
              )
              Text(
                text = "Venció el ${Formatters.formatDate(expiredStatus.expiredAt, df)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Text(
            text = "Tus datos siguen intactos. Solicita un número de código, copia esa línea de tu archivo privado y pega el código para renovar un mes. También puedes entrar en modo lectura.",
            style = MaterialTheme.typography.bodySmall,
          )

          Text(
            text = if (reserve.imported) {
              "Códigos disponibles: ${reserve.availableCount} de ${reserve.totalCodes}"
            } else {
              "Importa primero el archivo privado de códigos."
            },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
          )

          OutlinedButton(
            onClick = { importLauncher.launch(arrayOf("*/*")) },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(46.dp).testTag("license_gate_import_button"),
          ) {
            Text("Importar archivo de códigos")
          }
          if (importFeedback != null) {
            Text(importFeedback!!, style = MaterialTheme.typography.labelSmall, color = nexo.profit)
          }

          if (requestedNumber > 0) {
            Text("Número de código solicitado", style = MaterialTheme.typography.labelMedium)
            Text(
              text = requestedNumber.toString(),
              style = MaterialTheme.typography.displaySmall.copy(fontFamily = JetBrainsMonoFamily),
              color = nexo.mediumBlue,
            )
            OutlinedTextField(
              value = pastedCode,
              onValueChange = { pastedCode = it.uppercase().take(16) },
              label = { Text("Código de 16 caracteres") },
              placeholder = { Text("Pega el código de la línea indicada") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("license_gate_token_input"),
            )
            Button(
              onClick = {
                onActivateLicenseCode(requestedNumber, pastedCode) {
                  pastedCode = ""
                  requestedNumber = 0
                }
              },
              enabled = !isBusy && pastedCode.length == 16,
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("license_gate_activate_button"),
            ) {
              Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Activar por un mes")
            }
          } else {
            Button(
              onClick = { onRequestLicenseCode { requestedNumber = it } },
              enabled = !isBusy && reserve.hasAvailableCodes,
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("license_gate_request_button"),
            ) {
              Text("Solicitar código aleatorio")
            }
            if (!reserve.hasAvailableCodes) {
              Text(
                text = "No quedan códigos disponibles. Comunica al propietario para renovar la reserva.",
                style = MaterialTheme.typography.bodySmall,
                color = nexo.loss,
              )
            }
          }

          OutlinedButton(
            onClick = onContinueReadOnly,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("license_gate_consult_button"),
          ) {
            Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Consultar y Exportar Datos (Solo Lectura)")
          }
        }
      }
    }
  }
}
