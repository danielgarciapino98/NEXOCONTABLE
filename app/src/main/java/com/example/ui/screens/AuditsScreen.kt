package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.data.local.CashDenominationEntity
import com.example.data.repository.CashAuditSnapshot
import com.example.data.repository.InventoryAuditDraftLine
import com.example.ui.NexoAppState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalNexoColors
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditsScreen(
  state: NexoAppState,
  isBusy: Boolean,
  initialTab: Int = 0,
  onBack: () -> Unit,
  onComputeCashSnapshot: () -> CashAuditSnapshot,
  onSaveCashDenomination: (existingId: Long?, currencyCode: String, valueCents: Long, label: String, isCoin: Boolean, onDone: () -> Unit) -> Unit,
  onDeleteCashDenomination: (Long) -> Unit,
  onSaveCashAudit: (snapshot: CashAuditSnapshot, countedCashCents: Long, breakdownJson: String, notes: String, onDone: () -> Unit) -> Unit,
  onBuildInventoryAuditDraft: () -> List<InventoryAuditDraftLine>,
  onSaveInventoryAudit: (lines: List<InventoryAuditDraftLine>, applyAdjustments: Boolean, notes: String, onDone: () -> Unit) -> Unit,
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
  BackHandler(onBack = onBack)

  var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }

  Scaffold(
    contentWindowInsets = WindowInsets(0),
    topBar = {
      TopAppBar(
        title = { Text("Cuadres y Cuentas de Cobro") },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("audits_back_button")) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver")
          }
        },
      )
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
          text = { Text("Caja") },
          modifier = Modifier.testTag("audits_tab_cash"),
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          text = { Text("Inventario") },
          modifier = Modifier.testTag("audits_tab_inventory"),
        )
        Tab(
          selected = selectedTab == 2,
          onClick = { selectedTab = 2 },
          text = { Text("Cuentas") },
          modifier = Modifier.testTag("audits_tab_accounts"),
        )
      }

      when (selectedTab) {
        0 -> CashAuditTab(
          state = state,
          isBusy = isBusy,
          onComputeCashSnapshot = onComputeCashSnapshot,
          onSaveCashDenomination = onSaveCashDenomination,
          onDeleteCashDenomination = onDeleteCashDenomination,
          onSaveCashAudit = onSaveCashAudit,
        )
        1 -> InventoryAuditTab(
          state = state,
          isBusy = isBusy,
          onBuildDraft = onBuildInventoryAuditDraft,
          onSaveAudit = onSaveInventoryAudit,
        )
        2 -> PaymentAccountsTab(
          state = state,
          isBusy = isBusy,
          onSaveQrImageUri = onSaveQrImageUri,
          onSavePaymentAccount = onSavePaymentAccount,
          onDeletePaymentAccount = onDeletePaymentAccount,
        )
      }
    }
  }
}

@Composable
private fun CashAuditTab(
  state: NexoAppState,
  isBusy: Boolean,
  onComputeCashSnapshot: () -> CashAuditSnapshot,
  onSaveCashDenomination: (Long?, String, Long, String, Boolean, () -> Unit) -> Unit,
  onDeleteCashDenomination: (Long) -> Unit,
  onSaveCashAudit: (CashAuditSnapshot, Long, String, String, () -> Unit) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val config = state.config ?: return
  val sym = config.currencySymbol
  val curCode = config.currencyCode
  val df = config.dateFormatPattern
  val canWrite = state.licenseStatus.canWrite

  val snapshot = remember(
    state.sales,
    state.purchases,
    state.expenses,
    state.cashMovements,
    state.config?.initialCashBalanceCents,
  ) {
    onComputeCashSnapshot()
  }
  val activeDenoms = remember(state.cashDenominations, curCode) {
    state.cashDenominations
      .filter { it.currencyCode.equals(curCode, ignoreCase = true) }
      .ifEmpty { state.cashDenominations }
      .distinctBy { it.id }
  }

  val counts = remember { mutableStateMapOf<Long, Int>() }
  var notes by remember { mutableStateOf("") }
  var showManageDenominations by remember { mutableStateOf(false) }

  val countedTotalCents = activeDenoms.sumOf { d ->
    val qty = counts[d.id] ?: 0
    d.valueCents * qty.toLong()
  }
  val diffCents = countedTotalCents - snapshot.expectedPhysicalCashCents

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("audits_cash_list"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = nexo.navy),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Cuadre de Caja ($curCode)",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
          )
          AuditRow("Saldo inicial", Formatters.formatMoney(snapshot.openingBalanceCents, sym), Color.White)
          AuditRow("(+) Ventas en efectivo", Formatters.formatMoney(snapshot.cashSalesCents, sym), nexo.profitContainer)
          AuditRow("(+) Otras entradas", Formatters.formatMoney(snapshot.otherInflowsCents, sym), nexo.profitContainer)
          AuditRow("(-) Gastos en efectivo", Formatters.formatMoney(snapshot.cashExpensesCents, sym), Color(0xFFFCA5A5))
          AuditRow("(-) Compras en efectivo", Formatters.formatMoney(snapshot.cashPurchasePaymentsCents, sym), Color(0xFFFCA5A5))
          AuditRow("(-) Otras salidas", Formatters.formatMoney(snapshot.otherOutflowsCents, sym), Color(0xFFFCA5A5))
          HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
          AuditRow(
            "Efectivo esperado en caja",
            Formatters.formatMoney(snapshot.expectedPhysicalCashCents, sym),
            Color.White,
            bold = true,
          )
          Spacer(Modifier.height(4.dp))
          AuditRow("Ventas Transferencia", Formatters.formatMoney(snapshot.transferSalesCents, sym), Color(0xFFBFDBFE))
          AuditRow("Ventas Transfermóvil", Formatters.formatMoney(snapshot.transfermovilSalesCents, sym), Color(0xFFBFDBFE))
          AuditRow("Ventas Tarjeta / Otros", Formatters.formatMoney(snapshot.otherPaymentSalesCents, sym), Color(0xFFBFDBFE))
        }
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Contador de Billetes y Monedas",
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.weight(1f),
        )
        if (canWrite) {
          Spacer(Modifier.width(8.dp))
          OutlinedButton(
            onClick = { showManageDenominations = true },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            modifier = Modifier
              .height(36.dp)
              .testTag("manage_denominations_button"),
          ) {
            Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Configurar", style = MaterialTheme.typography.labelMedium, maxLines = 1)
          }
        }
      }
    }

    if (activeDenoms.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.Calculate,
          title = "Sin denominaciones para $curCode",
          description = "Toca Configurar para añadir billetes o monedas.",
        )
      }
    } else {
      items(activeDenoms, key = { "denom_${it.id}" }) { denom ->
        val qty = counts[denom.id] ?: 0
        val lineTotal = denom.valueCents * qty.toLong()
        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(denom.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
              Text(
                text = (if (denom.isCoin) "Moneda" else "Billete") + " • Subtotal: ${Formatters.formatMoney(lineTotal, sym)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = { if (qty > 0) counts[denom.id] = qty - 1 },
              modifier = Modifier.size(40.dp).testTag("denom_minus_${denom.valueCents}"),
            ) {
              Icon(Icons.Outlined.Remove, contentDescription = "Restar")
            }
            OutlinedTextField(
              value = if (qty == 0) "" else qty.toString(),
              onValueChange = { raw ->
                val parsed = raw.filter { it.isDigit() }.toIntOrNull() ?: 0
                counts[denom.id] = parsed.coerceIn(0, 99_999)
              },
              placeholder = { Text("0") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              modifier = Modifier.width(68.dp).testTag("denom_input_${denom.valueCents}"),
            )
            IconButton(
              onClick = { counts[denom.id] = qty + 1 },
              modifier = Modifier.size(40.dp).testTag("denom_plus_${denom.valueCents}"),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = "Sumar")
            }
          }
        }
      }
    }

    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Total contado:", style = MaterialTheme.typography.titleMedium)
            Text(
              text = Formatters.formatMoney(countedTotalCents, sym),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = nexo.navy,
            )
          }
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Diferencia:", style = MaterialTheme.typography.titleSmall)
            val label = when {
              diffCents == 0L -> "Cuadrado (${Formatters.formatMoney(0L, sym)})"
              diffCents > 0L -> "Sobrante ${Formatters.formatMoney(diffCents, sym, includeSign = true)}"
              else -> "Faltante ${Formatters.formatMoney(diffCents, sym)}"
            }
            Text(
              text = label,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = when {
                diffCents == 0L -> nexo.profit
                diffCents > 0L -> nexo.mediumBlue
                else -> nexo.loss
              },
            )
          }

          OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Observaciones del cuadre (opcional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )

          if (canWrite) {
            Button(
              onClick = {
                val breakdownArr = JSONArray().apply {
                  activeDenoms.forEach { d ->
                    val q = counts[d.id] ?: 0
                    if (q > 0) {
                      put(
                        JSONObject().apply {
                          put("label", d.label)
                          put("valueCents", d.valueCents)
                          put("qty", q)
                        }
                      )
                    }
                  }
                }
                onSaveCashAudit(snapshot, countedTotalCents, breakdownArr.toString(), notes) {
                  counts.clear()
                  notes = ""
                }
              },
              enabled = !isBusy,
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_cash_audit_button"),
            ) {
              Icon(Icons.Outlined.Save, contentDescription = null)
              Spacer(Modifier.width(6.dp))
              Text("Guardar Cuadre de Caja")
            }
          }
        }
      }
    }

    item {
      Text("Historial de Cuadres de Caja", style = MaterialTheme.typography.titleMedium)
    }

    if (state.cashAudits.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.Outlined.Calculate,
          title = "Sin cuadres guardados",
          description = "Guarda cada cierre o arqueo de caja para auditar diferencias históricas.",
        )
      }
    } else {
      val uniqueCashAudits = state.cashAudits.distinctBy { it.id }
      items(uniqueCashAudits, key = { "cash_audit_${it.id}" }) { audit ->
        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(
                text = Formatters.formatDateTime(audit.auditDate, df),
                style = MaterialTheme.typography.titleSmall,
              )
              StatusPill(
                text = if (audit.differenceCents == 0L) "Cuadrado" else Formatters.formatMoney(audit.differenceCents, sym, includeSign = true),
                color = if (audit.differenceCents < 0L) nexo.loss else nexo.profit,
                containerColor = if (audit.differenceCents < 0L) nexo.lossContainer else nexo.profitContainer,
              )
            }
            Text(
              text = "Esperado: ${Formatters.formatMoney(audit.expectedCashCents, sym)} • Contado: ${Formatters.formatMoney(audit.countedCashCents, sym)} • Por: ${audit.performedBy}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (audit.notes.isNotBlank()) {
              Text("Obs.: ${audit.notes}", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }
  }

  if (showManageDenominations) {
    ManageDenominationsDialog(
      currencyCode = curCode,
      denominations = activeDenoms,
      isBusy = isBusy,
      onDismiss = { showManageDenominations = false },
      onSave = onSaveCashDenomination,
      onDelete = onDeleteCashDenomination,
    )
  }
}

@Composable
private fun AuditRow(label: String, value: String, color: Color, bold: Boolean = false) {
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = Color(0xFFCBD5E1),
      fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodySmall,
      color = color,
      fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
    )
  }
}

@Composable
private fun ManageDenominationsDialog(
  currencyCode: String,
  denominations: List<CashDenominationEntity>,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onSave: (Long?, String, Long, String, Boolean, () -> Unit) -> Unit,
  onDelete: (Long) -> Unit,
) {
  var editing by remember { mutableStateOf<CashDenominationEntity?>(null) }
  var valueInput by remember { mutableStateOf("") }
  var labelInput by remember { mutableStateOf("") }
  var isCoin by remember { mutableStateOf(false) }
  var err by remember { mutableStateOf<String?>(null) }
  var pendingDeleteDenom by remember { mutableStateOf<Long?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Denominaciones ($currencyCode)") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = valueInput,
          onValueChange = { valueInput = it; err = null },
          label = { Text("Valor nominal (ej. 500 o 0.50)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("denom_manage_value_input"),
        )
        OutlinedTextField(
          value = labelInput,
          onValueChange = { labelInput = it },
          label = { Text("Etiqueta (ej. 500 $currencyCode)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Es moneda", style = MaterialTheme.typography.bodySmall)
          Switch(checked = isCoin, onCheckedChange = { isCoin = it })
        }
        Button(
          onClick = {
            val cents = Formatters.parseMoneyToCents(valueInput)
            if (cents == null || cents <= 0L) {
              err = "Ingresa un valor válido mayor a cero."
            } else {
              onSave(editing?.id, currencyCode, cents, labelInput, isCoin) {
                editing = null
                valueInput = ""
                labelInput = ""
                isCoin = false
              }
            }
          },
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth().testTag("denom_manage_save_button"),
        ) {
          Text(if (editing == null) "Agregar denominación" else "Actualizar denominación")
        }
        if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)

        HorizontalDivider()
        denominations.forEach { denom ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${denom.label} (${if (denom.isCoin) "Moneda" else "Billete"})",
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = {
                editing = denom
                valueInput = Formatters.centsToInputString(denom.valueCents)
                labelInput = denom.label
                isCoin = denom.isCoin
              },
              modifier = Modifier.size(36.dp),
            ) {
              Icon(Icons.Outlined.Edit, contentDescription = "Editar")
            }
            IconButton(
              onClick = { pendingDeleteDenom = denom.id },
              modifier = Modifier.size(36.dp),
            ) {
              Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar")
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Cerrar") }
    },
  )

  pendingDeleteDenom?.let { id ->
    AlertDialog(
      onDismissRequest = { pendingDeleteDenom = null },
      title = { Text("Eliminar denominación") },
      text = { Text("¿Seguro que quieres eliminar esta denominación? El historial de cuadres no se modificará.") },
      confirmButton = {
        TextButton(onClick = {
          onDelete(id)
          pendingDeleteDenom = null
        }) { Text("Eliminar") }
      },
      dismissButton = { TextButton(onClick = { pendingDeleteDenom = null }) { Text("Cancelar") } },
    )
  }
}
