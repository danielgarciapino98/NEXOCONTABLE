package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.Formatters
import com.example.data.local.PaymentAccountEntity
import com.example.data.repository.InventoryAuditDraftLine
import com.example.ui.NexoAppState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalNexoColors
import java.io.File
import kotlin.math.abs

@Composable
fun InventoryAuditTab(
  state: NexoAppState,
  isBusy: Boolean,
  onBuildDraft: () -> List<InventoryAuditDraftLine>,
  onSaveAudit: (lines: List<InventoryAuditDraftLine>, applyAdjustments: Boolean, notes: String, onDone: () -> Unit) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val canWrite = state.licenseStatus.canWrite

  val baseDraft = remember(state.products, state.movements) {
    onBuildDraft().distinctBy { it.productId }
  }
  val physicalInputs = remember { mutableStateMapOf<Long, String>() }
  LaunchedEffect(baseDraft) {
    val activeIds = baseDraft.mapTo(HashSet()) { it.productId }
    val staleKeys = physicalInputs.keys.filter { it !in activeIds }
    staleKeys.forEach { physicalInputs.remove(it) }
    baseDraft.forEach { line ->
      if (!physicalInputs.containsKey(line.productId)) {
        physicalInputs[line.productId] = Formatters.formatQuantity(line.expectedStock)
      }
    }
  }
  var applyAdjustments by remember { mutableStateOf(false) }
  var notes by remember { mutableStateOf("") }

  val resolvedLines = baseDraft.map { line ->
    val typed = physicalInputs[line.productId]?.replace(",", ".")?.toDoubleOrNull()
    val safeTyped = typed?.takeIf { it.isFinite() } ?: line.expectedStock
    line.copy(actualStock = safeTyped.coerceAtLeast(0.0))
  }
  val discrepancyCount = resolvedLines.count { abs(it.difference) > 0.0001 }

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("inventory_audit_list"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = nexo.navy),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Cuadre Físico de Inventario", style = MaterialTheme.typography.titleMedium, color = Color.White)
          Text(
            text = "Productos revisados: ${resolvedLines.size}  •  Diferencias detectadas: $discrepancyCount",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFCBD5E1),
          )
        }
      }
    }

    if (resolvedLines.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.FactCheck,
          title = "Sin productos en inventario",
          description = "Registra productos en Inventario para ejecutar un cuadre físico.",
        )
      }
    } else {
      items(resolvedLines, key = { "inv_line_${it.productId}" }) { line ->
        val diff = line.difference
        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(
            1.dp,
            if (abs(diff) > 0.0001) nexo.warning else nexo.cardBorder,
          ),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("${line.code} • ${line.name}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
              if (abs(diff) > 0.0001) {
                StatusPill(
                  text = "Dif: ${if (diff > 0) "+" else ""}${Formatters.formatQuantity(diff)}",
                  color = if (diff < 0) nexo.loss else nexo.mediumBlue,
                  containerColor = if (diff < 0) nexo.lossContainer else Color(0xFFDBEAFE),
                )
              }
            }
            Text(
              text = "Inicial: ${Formatters.formatQuantity(line.initialStock)}  •  Compras: +${Formatters.formatQuantity(line.purchasesQty)}  •  Devol. ent.: +${Formatters.formatQuantity(line.returnsInQty)}  •  Otras ent.: +${Formatters.formatQuantity(line.otherEntriesQty)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "Ventas: -${Formatters.formatQuantity(line.salesQty)}  •  Devol. sal.: -${Formatters.formatQuantity(line.returnsOutQty)}  •  Pérd./Otras sal.: -${Formatters.formatQuantity(line.otherExitsQty)}  •  Ajustes: ${if (line.adjustments >= 0) "+" else ""}${Formatters.formatQuantity(line.adjustments)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "Stock esperado: ${Formatters.formatQuantity(line.expectedStock)}",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.primary,
            )
            OutlinedTextField(
              value = physicalInputs[line.productId] ?: "",
              onValueChange = { physicalInputs[line.productId] = it },
              label = { Text("Conteo físico real") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("inv_audit_actual_${line.code}"),
            )
          }
        }
      }

      if (canWrite) {
        item {
          Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Aplicar ajustes documentados para igualar stock real (no altera ventas históricas)",
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f),
                )
                Switch(checked = applyAdjustments, onCheckedChange = { applyAdjustments = it })
              }
              OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notas / motivo del cuadre (opcional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
              Button(
                onClick = {
                  onSaveAudit(resolvedLines, applyAdjustments, notes) {
                    notes = ""
                  }
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_inventory_audit_button"),
              ) {
                Icon(Icons.Outlined.Save, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Guardar Cuadre de Inventario")
              }
            }
          }
        }
      }
    }

    item {
      Text("Historial de Cuadres de Inventario", style = MaterialTheme.typography.titleMedium)
    }

    if (state.inventoryAudits.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.FactCheck,
          title = "Sin auditorías de inventario",
          description = "Los conteos físicos guardados aparecerán aquí.",
        )
      }
    } else {
      val uniqueInvAudits = state.inventoryAudits.distinctBy { it.audit.id }
      items(uniqueInvAudits, key = { "inv_audit_${it.audit.id}" }) { item ->
        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(Formatters.formatDateTime(item.audit.auditDate, df), style = MaterialTheme.typography.titleSmall)
              StatusPill(
                text = "${item.audit.discrepanciesCount} diferencias",
                color = if (item.audit.discrepanciesCount > 0) nexo.warning else nexo.profit,
                containerColor = if (item.audit.discrepanciesCount > 0) nexo.warningContainer else nexo.profitContainer,
              )
            }
            Text(
              text = "${item.audit.totalProductsCount} productos auditados • Por: ${item.audit.performedBy}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.audit.notes.isNotBlank()) {
              Text("Obs.: ${item.audit.notes}", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }
  }
}

@Composable
fun PaymentAccountsTab(
  state: NexoAppState,
  isBusy: Boolean,
  onSaveQrImageUri: (Uri, (String) -> Unit) -> Unit,
  onSavePaymentAccount: (
    existingId: Long?,
    holderName: String,
    bankName: String,
    accountOrCardNumber: String,
    phoneNumber: String,
    currencyCode: String,
    qrImagePath: String?,
    supportsTransfer: Boolean,
    supportsTransfermovil: Boolean,
    keepExistingQrWhenNull: Boolean,
    onDone: () -> Unit,
  ) -> Unit,
  onDeletePaymentAccount: (Long) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val canWrite = state.licenseStatus.canWrite
  var editingAccount by remember { mutableStateOf<PaymentAccountEntity?>(null) }
  var pendingDeleteAccount by remember { mutableStateOf<Long?>(null) }
  var showCreateDialog by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (canWrite) {
      item {
        Button(
          onClick = { showCreateDialog = true },
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("add_payment_account_button"),
        ) {
          Icon(Icons.Outlined.Add, contentDescription = null)
          Spacer(Modifier.width(6.dp))
          Text("Nueva Cuenta / Tarjeta Transfermóvil")
        }
      }
    }

    if (state.paymentAccounts.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.AccountBalance,
          title = "Sin cuentas configuradas",
          description = "Agrega tus tarjetas o cuentas bancarias y sube el código QR estático original de Transfermóvil para cobrar rápido sin conexión.",
        )
      }
    } else {
      val uniqueAccounts = state.paymentAccounts.distinctBy { it.id }
      items(uniqueAccounts, key = { "payment_account_${it.id}" }) { acc ->
        val qrFile = remember(acc.qrImagePath) {
          acc.qrImagePath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
        }
        Card(
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (qrFile != null) {
              AsyncImage(
                model = qrFile,
                contentDescription = "QR de ${acc.holderName}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .size(64.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .background(Color.White)
                  .padding(4.dp),
              )
              Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text("${acc.bankName} • ****${acc.lastFourDigits}", style = MaterialTheme.typography.titleSmall)
              Text("Titular: ${acc.holderName}", style = MaterialTheme.typography.bodySmall)
              Text(
                text = listOfNotNull(
                  acc.currencyCode,
                  if (acc.supportsTransfermovil) "Transfermóvil" else null,
                  if (acc.supportsTransfer) "Transferencia" else null,
                  acc.phoneNumber.takeIf { it.isNotBlank() }?.let { "Tel: $it" },
                ).joinToString(" • "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (canWrite) {
              IconButton(onClick = { editingAccount = acc }) {
                Icon(Icons.Outlined.Edit, contentDescription = "Editar cuenta")
              }
              IconButton(onClick = { pendingDeleteAccount = acc.id }) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar cuenta", tint = nexo.loss)
              }
            }
          }
        }
      }
    }
  }

  if (showCreateDialog || editingAccount != null) {
    key(editingAccount?.id ?: 0L) {
    PaymentAccountFormDialog(
      existing = editingAccount,
      defaultCurrency = state.config?.currencyCode ?: "CUP",
      isBusy = isBusy,
      onSaveQrImageUri = onSaveQrImageUri,
      onDismiss = {
        showCreateDialog = false
        editingAccount = null
      },
      onSave = { holder, bank, number, phone, currency, qrPath, transfer, transfermovil, keepQr ->
        onSavePaymentAccount(
          editingAccount?.id,
          holder,
          bank,
          number,
          phone,
          currency,
          qrPath,
          transfer,
          transfermovil,
          keepQr,
        ) {
          showCreateDialog = false
          editingAccount = null
        }
      },
    )
    }
  }

  pendingDeleteAccount?.let { id ->
    AlertDialog(
      onDismissRequest = { pendingDeleteAccount = null },
      title = { Text("Eliminar cuenta de cobro") },
      text = { Text("¿Seguro que quieres eliminar esta cuenta o tarjeta? El historial de ventas no se modificará.") },
      confirmButton = {
        TextButton(onClick = {
          onDeletePaymentAccount(id)
          pendingDeleteAccount = null
        }) { Text("Eliminar") }
      },
      dismissButton = { TextButton(onClick = { pendingDeleteAccount = null }) { Text("Cancelar") } },
    )
  }
}

@Composable
private fun PaymentAccountFormDialog(
  existing: PaymentAccountEntity?,
  defaultCurrency: String,
  isBusy: Boolean,
  onSaveQrImageUri: (Uri, (String) -> Unit) -> Unit,
  onDismiss: () -> Unit,
  onSave: (
    holder: String,
    bank: String,
    number: String,
    phone: String,
    currency: String,
    qrPath: String?,
    transfer: Boolean,
    transfermovil: Boolean,
    keepQr: Boolean,
  ) -> Unit,
) {
  var holderName by remember { mutableStateOf(existing?.holderName ?: "") }
  var bankName by remember { mutableStateOf(existing?.bankName ?: "BPA") }
  var accountNumber by remember { mutableStateOf(existing?.accountOrCardNumber ?: "") }
  var phoneNumber by remember { mutableStateOf(existing?.phoneNumber ?: "") }
  var currencyCode by remember { mutableStateOf(existing?.currencyCode ?: defaultCurrency) }
  var supportsTransfer by remember { mutableStateOf(existing?.supportsTransfer ?: true) }
  var supportsTransfermovil by remember { mutableStateOf(existing?.supportsTransfermovil ?: true) }
  var selectedQrPath by remember { mutableStateOf(existing?.qrImagePath) }
  var removeQr by remember { mutableStateOf(false) }
  var errorText by remember { mutableStateOf<String?>(null) }

  val qrLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      onSaveQrImageUri(uri) { savedPath ->
        selectedQrPath = savedPath
        removeQr = false
      }
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (existing == null) "Nueva Cuenta de Cobro" else "Editar Cuenta de Cobro") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = holderName,
          onValueChange = { holderName = it; errorText = null },
          label = { Text("Titular de la cuenta / tarjeta") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("account_holder_input"),
        )
        OutlinedTextField(
          value = bankName,
          onValueChange = { bankName = it; errorText = null },
          label = { Text("Banco (BPA, BANDEC, Metropolitano...)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("account_bank_input"),
        )
        OutlinedTextField(
          value = accountNumber,
          onValueChange = { accountNumber = it; errorText = null },
          label = { Text("Número de tarjeta o cuenta") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("account_number_input"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = phoneNumber,
            onValueChange = { phoneNumber = it },
            label = { Text("Teléfono (opc.)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            modifier = Modifier.weight(1.2f),
          )
          OutlinedTextField(
            value = currencyCode,
            onValueChange = { currencyCode = it.uppercase() },
            label = { Text("Moneda") },
            singleLine = true,
            modifier = Modifier.weight(0.8f),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Habilitar Transfermóvil", style = MaterialTheme.typography.bodySmall)
          Switch(checked = supportsTransfermovil, onCheckedChange = { supportsTransfermovil = it })
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Habilitar Transferencia", style = MaterialTheme.typography.bodySmall)
          Switch(checked = supportsTransfer, onCheckedChange = { supportsTransfer = it })
        }

        val previewFile = remember(selectedQrPath, removeQr) {
          if (removeQr || selectedQrPath.isNullOrBlank()) null
          else File(selectedQrPath!!).takeIf { it.exists() && it.isFile }
        }
        if (previewFile != null) {
          AsyncImage(
            model = previewFile,
            contentDescription = "Vista previa QR original",
            contentScale = ContentScale.Fit,
            modifier = Modifier
              .size(120.dp)
              .align(Alignment.CenterHorizontally)
              .clip(RoundedCornerShape(8.dp))
              .background(Color.White)
              .padding(4.dp),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = {
              qrLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).testTag("account_import_qr_button"),
          ) {
            Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Subir QR Transfermóvil", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
          if (previewFile != null) {
            TextButton(onClick = { selectedQrPath = null; removeQr = true }) {
              Text("Quitar QR")
            }
          }
        }

        if (errorText != null) {
          Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          when {
            holderName.isBlank() -> errorText = "Indica el titular."
            bankName.isBlank() -> errorText = "Indica el banco."
            accountNumber.trim().length < 4 -> errorText = "Ingresa al menos 4 dígitos."
            else -> onSave(
              holderName,
              bankName,
              accountNumber,
              phoneNumber,
              currencyCode,
              if (removeQr) null else selectedQrPath,
              supportsTransfer,
              supportsTransfermovil,
              !removeQr,
            )
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("account_save_button"),
      ) {
        Text("Guardar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
