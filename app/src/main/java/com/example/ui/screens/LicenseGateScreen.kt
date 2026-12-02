package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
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
  onRequestLicenseCode: ((Int) -> Unit) -> Unit,
  onActivateLicenseCode: (Int, String, () -> Unit) -> Unit,
  onContinueReadOnly: () -> Unit,
) {
  val nexo = LocalNexoColors.current
  val context = LocalContext.current
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"

  var pastedCode by remember { mutableStateOf("") }
  var requestedNumber by remember { mutableIntStateOf(0) }
  var whatsappError by remember { mutableStateOf(false) }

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
            text = "Tus datos siguen intactos. Solicita un número de código, contacta al propietario para que te lo proporcione y pégalo para renovar un mes. También puedes entrar en modo lectura.",
            style = MaterialTheme.typography.bodySmall,
          )

          Text(
            text = "Códigos disponibles: ${reserve.availableCount} de ${reserve.totalCodes}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
          )

          if (requestedNumber > 0) {
            Text("Número de código solicitado", style = MaterialTheme.typography.labelMedium)
            Text(
              text = requestedNumber.toString(),
              style = MaterialTheme.typography.displaySmall.copy(fontFamily = JetBrainsMonoFamily),
              color = nexo.mediumBlue,
            )
            Text(
              text = "Contacta al propietario para que te envíe el código de esta línea: +53 54344906",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
              onClick = {
                whatsappError = !openWhatsAppWithCode(context, requestedNumber)
              },
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("license_gate_whatsapp_button"),
            ) {
              Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text("Contactar por WhatsApp", textAlign = TextAlign.Center)
            }
            if (whatsappError) {
              Text(
                text = "No se pudo abrir WhatsApp. Número: +53 54344906",
                style = MaterialTheme.typography.labelSmall,
                color = nexo.loss,
              )
            }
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
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("license_gate_consult_button"),
          ) {
            Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              text = "Consultar y Exportar Datos (Solo Lectura)",
              textAlign = TextAlign.Center,
            )
          }
        }
      }
    }
  }
}

/** Abre WhatsApp con un mensaje listo que incluye el número de código solicitado. */
internal fun openWhatsAppWithCode(context: Context, number: Int): Boolean {
  val message = "Hola, necesito el código N.º $number para renovar mi licencia de Nexo Contable."
  val url = "https://wa.me/5354344906?text=" + Uri.encode(message)
  val direct = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  val openedDirect = runCatching {
    context.startActivity(direct)
    true
  }.getOrDefault(false)
  if (openedDirect) return true

  val fallback = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, "$message\nWhatsApp: +53 54344906")
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  return runCatching {
    context.startActivity(
      Intent.createChooser(fallback, "Contactar por WhatsApp").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      },
    )
    true
  }.getOrDefault(false)
}
