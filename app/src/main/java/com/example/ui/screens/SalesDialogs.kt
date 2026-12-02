package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Share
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.Formatters
import com.example.data.local.CashDenominationEntity
import com.example.data.local.PaymentAccountEntity
import com.example.data.local.PaymentMethod
import com.example.data.local.SaleWithItems
import com.example.data.repository.SaleReturnLine
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalNexoColors
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutSaleDialog(
  subtotalCents: Long,
  currencySymbol: String,
  paymentAccounts: List<PaymentAccountEntity>,
  cashDenominations: List<CashDenominationEntity> = emptyList(),
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (
    discountCents: Long,
    method: PaymentMethod,
    amountPaidCents: Long,
    notes: String,
    customerName: String,
    paymentAccountId: Long?,
  ) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val hasTransfermovilAccounts = remember(paymentAccounts) {
    paymentAccounts.any { it.supportsTransfermovil }
  }
  val methods = remember(hasTransfermovilAccounts) {
    if (hasTransfermovilAccounts) {
      listOf(
        PaymentMethod.CASH,
        PaymentMethod.TRANSFERMOVIL,
        PaymentMethod.CARD,
      )
    } else {
      listOf(
        PaymentMethod.CASH,
        PaymentMethod.TRANSFER,
        PaymentMethod.CARD,
      )
    }
  }
  var selectedMethod by remember { mutableStateOf(PaymentMethod.CASH) }
  var discountInput by remember { mutableStateOf("0.00") }
  var paidInput by remember { mutableStateOf(Formatters.centsToInputString(subtotalCents)) }
  var customerName by remember { mutableStateOf("") }
  var notes by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }
  var showCashCounterDialog by remember { mutableStateOf(false) }

  val eligibleAccounts = remember(paymentAccounts, selectedMethod) {
    when (selectedMethod) {
      PaymentMethod.TRANSFERMOVIL -> paymentAccounts.filter { it.supportsTransfermovil }
      PaymentMethod.TRANSFER -> paymentAccounts.filter { it.supportsTransfer }
      else -> emptyList()
    }
  }
  var selectedAccount by remember(selectedMethod, eligibleAccounts) {
    mutableStateOf(eligibleAccounts.firstOrNull())
  }
  var accountExpanded by remember { mutableStateOf(false) }

  val discountCents = Formatters.parseMoneyToCents(discountInput) ?: 0L
  val totalCents = (subtotalCents - discountCents).coerceAtLeast(0L)
  val paidCents = if (selectedMethod == PaymentMethod.CASH) {
    Formatters.parseMoneyToCents(paidInput) ?: 0L
  } else {
    totalCents
  }
  val changeCents = (paidCents - totalCents).coerceAtLeast(0L)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Confirmar Cobro") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = customerName,
          onValueChange = { customerName = it },
          label = { Text("Cliente (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("checkout_customer_input"),
        )

        Text(
          text = "Subtotal: ${Formatters.formatMoney(subtotalCents, currencySymbol)}",
          style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
          value = discountInput,
          onValueChange = { discountInput = it; errorText = null },
          label = { Text("Descuento") },
          prefix = { Text(currencySymbol) },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("checkout_discount_input"),
        )
        Text(
          text = "TOTAL A COBRAR: ${Formatters.formatMoney(totalCents, currencySymbol)}",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )

        Text("Método de pago:", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .testTag("checkout_payment_methods_row"),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          methods.forEach { method ->
            FilterChip(
              selected = selectedMethod == method,
              onClick = { selectedMethod = method; errorText = null },
              label = { Text(method.label) },
              modifier = Modifier.testTag("checkout_method_${method.name.lowercase()}"),
            )
          }
        }

        if (selectedMethod == PaymentMethod.CASH) {
          OutlinedTextField(
            value = paidInput,
            onValueChange = { paidInput = it; errorText = null },
            label = { Text("Efectivo recibido") },
            prefix = { Text(currencySymbol) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("checkout_paid_input"),
          )
          if (cashDenominations.isNotEmpty()) {
            OutlinedButton(
              onClick = { showCashCounterDialog = true },
              modifier = Modifier.fillMaxWidth().testTag("checkout_count_cash_button"),
            ) {
              Icon(Icons.Outlined.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Contar billetes y monedas")
            }
          }
          Text(
            text = "Cambio a entregar: ${Formatters.formatMoney(changeCents, currencySymbol)}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (paidCents >= totalCents) nexo.profit else nexo.loss,
          )
        }

        if (selectedMethod == PaymentMethod.TRANSFER || selectedMethod == PaymentMethod.TRANSFERMOVIL) {
          if (eligibleAccounts.isEmpty()) {
            Surface(
              shape = MaterialTheme.shapes.small,
              color = nexo.warningContainer,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "No hay cuentas configuradas para ${selectedMethod.label}. Puedes registrar una cuenta y su QR original en Finanzas > Cuentas bancarias y QR.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(10.dp),
              )
            }
          } else {
            ExposedDropdownMenuBox(
              expanded = accountExpanded,
              onExpandedChange = { accountExpanded = !accountExpanded },
            ) {
              OutlinedTextField(
                value = selectedAccount?.let { "${it.bankName} • ****${it.lastFourDigits} (${it.holderName})" } ?: "Seleccionar cuenta",
                onValueChange = {},
                readOnly = true,
                label = { Text("Cuenta destino") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = accountExpanded) },
                modifier = Modifier
                  .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                  .fillMaxWidth(),
              )
              ExposedDropdownMenu(expanded = accountExpanded, onDismissRequest = { accountExpanded = false }) {
                eligibleAccounts.forEach { acc ->
                  DropdownMenuItem(
                    text = { Text("${acc.bankName} • ****${acc.lastFourDigits} (${acc.holderName})") },
                    onClick = {
                      selectedAccount = acc
                      accountExpanded = false
                    },
                  )
                }
              }
            }
          }

          if (selectedMethod == PaymentMethod.TRANSFERMOVIL) {
            val acc = selectedAccount
            val qrFile = remember(acc?.qrImagePath) {
              acc?.qrImagePath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
            }
            Card(
              shape = MaterialTheme.shapes.medium,
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
              border = BorderStroke(1.dp, nexo.mediumBlue.copy(alpha = 0.35f)),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = "Cobro por Transfermóvil (QR Estático Original)",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "Importe exacto a pagar: ${Formatters.formatMoney(totalCents, currencySymbol)}",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = nexo.profit,
                )
                if (qrFile != null) {
                  AsyncImage(
                    model = qrFile,
                    contentDescription = "Código QR estático original de Transfermóvil",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                      .size(188.dp)
                      .clip(RoundedCornerShape(10.dp))
                      .background(Color.White)
                      .padding(6.dp),
                  )
                } else {
                  Box(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                  ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                      Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(40.dp))
                      Text(
                        text = "Esta cuenta aún no tiene imagen QR cargada.",
                        style = MaterialTheme.typography.bodySmall,
                      )
                    }
                  }
                }
                if (acc != null) {
                  Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                  ) {
                    Text(
                      text = "Titular: ${acc.holderName}",
                      style = MaterialTheme.typography.bodySmall,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                      text = "Banco: ${acc.bankName} (${acc.currencyCode})",
                      style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                      text = "Tarjeta / Cuenta: ${acc.accountOrCardNumber}",
                      style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.primary,
                    )
                    if (acc.phoneNumber.isNotBlank()) {
                      Text(
                        text = "Teléfono a confirmar: ${acc.phoneNumber}",
                        style = MaterialTheme.typography.bodySmall,
                      )
                    }
                  }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = nexo.warning, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(
                    text = "Verifica manualmente en tu teléfono que recibiste la transferencia antes de confirmar.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }

        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it },
          label = { Text("Nota / referencia (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        if (errorText != null) {
          Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val parsedDiscount = Formatters.parseMoneyToCents(discountInput)
          if (parsedDiscount == null || parsedDiscount < 0L || parsedDiscount > subtotalCents) {
            errorText = "Descuento inválido."
            return@Button
          }
          val finalTotal = subtotalCents - parsedDiscount
          val parsedPaid = if (selectedMethod == PaymentMethod.CASH) {
            Formatters.parseMoneyToCents(paidInput)
          } else {
            finalTotal
          }
          if (parsedPaid == null || parsedPaid < finalTotal) {
            errorText = "El monto recibido debe cubrir el total."
            return@Button
          }
          onConfirm(
            parsedDiscount,
            selectedMethod,
            parsedPaid,
            notes,
            customerName,
            selectedAccount?.id,
          )
        },
        enabled = !isBusy,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier.heightIn(min = 44.dp).testTag("checkout_confirm_button"),
      ) {
        Text(
          text = if (selectedMethod == PaymentMethod.TRANSFERMOVIL) "Confirmar cobro" else "Confirmar venta",
          maxLines = 1,
          softWrap = false,
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )

  if (showCashCounterDialog) {
    CheckoutCashCounterDialog(
      totalToPayCents = totalCents,
      currencySymbol = currencySymbol,
      denominations = cashDenominations,
      onDismiss = { showCashCounterDialog = false },
      onApplyTotal = { countedCents ->
        paidInput = Formatters.centsToInputString(countedCents)
        errorText = null
        showCashCounterDialog = false
      },
    )
  }
}

@Composable
private fun CheckoutCashCounterDialog(
  totalToPayCents: Long,
  currencySymbol: String,
  denominations: List<CashDenominationEntity>,
  onDismiss: () -> Unit,
  onApplyTotal: (Long) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val counts = remember { mutableStateMapOf<Long, Int>() }
  val countedTotalCents = denominations.sumOf { d ->
    val qty = counts[d.id] ?: 0
    d.valueCents * qty.toLong()
  }
  val diffCents = countedTotalCents - totalToPayCents

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Contar Billetes y Monedas") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Total a cobrar: ${Formatters.formatMoney(totalToPayCents, currencySymbol)}",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
        denominations.distinctBy { it.id }.forEach { denom ->
          val qty = counts[denom.id] ?: 0
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(denom.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text(
                text = Formatters.formatMoney(denom.valueCents * qty.toLong(), currencySymbol),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = { if (qty > 0) counts[denom.id] = qty - 1 },
              modifier = Modifier.size(36.dp).testTag("pos_denom_minus_${denom.valueCents}"),
            ) {
              Icon(Icons.Outlined.Remove, contentDescription = "Restar")
            }
            OutlinedTextField(
              value = if (qty == 0) "" else qty.toString(),
              onValueChange = { raw ->
                counts[denom.id] = (raw.filter { it.isDigit() }.toIntOrNull() ?: 0).coerceIn(0, 99_999)
              },
              placeholder = { Text("0") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              modifier = Modifier.width(64.dp).testTag("pos_denom_input_${denom.valueCents}"),
            )
            IconButton(
              onClick = { counts[denom.id] = qty + 1 },
              modifier = Modifier.size(36.dp).testTag("pos_denom_plus_${denom.valueCents}"),
            ) {
              Icon(Icons.Outlined.Add, contentDescription = "Sumar")
            }
          }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Total contado:", style = MaterialTheme.typography.titleSmall)
          Text(
            text = Formatters.formatMoney(countedTotalCents, currencySymbol),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(if (diffCents >= 0L) "Cambio a entregar:" else "Faltante:", style = MaterialTheme.typography.titleSmall)
          Text(
            text = Formatters.formatMoney(kotlin.math.abs(diffCents), currencySymbol),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (diffCents >= 0L) nexo.profit else nexo.loss,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onApplyTotal(countedTotalCents) },
        modifier = Modifier.testTag("pos_cash_counter_apply_button"),
      ) {
        Text("Aplicar conteo")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@Composable
fun SaleReceiptDialog(
  saleWithItems: SaleWithItems,
  currencySymbol: String,
  dateFormat: String,
  businessName: String,
  onDismiss: () -> Unit,
  onSharePdf: () -> Unit,
  onPrintPdf: () -> Unit,
  onPrintTicket: () -> Unit,
  canRecordReturn: Boolean = false,
  onRequestReturn: () -> Unit = {},
) {
  val nexo = LocalNexoColors.current
  val s = saleWithItems.sale
  val sym = s.currencySymbol.ifBlank { currencySymbol }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Comprobante ${s.receiptNumber}", modifier = Modifier.weight(1f))
        if (s.hasReturns) {
          StatusPill(
            text = if (s.isFullyReturned) "Devuelta" else "Dev. parcial",
            color = nexo.loss,
            containerColor = nexo.lossContainer,
          )
        }
      }
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(businessName, style = MaterialTheme.typography.titleMedium)
        Text(
          text = "Fecha: ${Formatters.formatDateTime(s.timestamp, dateFormat)} • Pago: ${s.paymentMethod}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (s.customerName.isNotBlank()) {
          Text("Cliente: ${s.customerName}", style = MaterialTheme.typography.bodySmall)
        }
        if (s.paymentAccountLabel.isNotBlank()) {
          Text("Cuenta destino: ${s.paymentAccountLabel}", style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        saleWithItems.items.forEach { item ->
          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "${Formatters.formatQuantity(item.quantity)}x ${item.productNameSnapshot}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
              )
              Text(
                text = Formatters.formatMoney(item.lineTotalCents, sym),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
              )
            }
            if (item.returnedQuantity > 0.0001) {
              Text(
                text = "  • Devuelto: ${Formatters.formatQuantity(item.returnedQuantity)} de ${Formatters.formatQuantity(item.quantity)}",
                style = MaterialTheme.typography.labelSmall,
                color = nexo.loss,
              )
            }
          }
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Subtotal", style = MaterialTheme.typography.bodySmall)
          Text(Formatters.formatMoney(s.subtotalCents, sym), style = MaterialTheme.typography.bodySmall)
        }
        if (s.discountCents > 0L) {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Descuento", style = MaterialTheme.typography.bodySmall)
            Text("-${Formatters.formatMoney(s.discountCents, sym)}", style = MaterialTheme.typography.bodySmall)
          }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(if (s.hasReturns) "Total original" else "Total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(Formatters.formatMoney(s.totalCents, sym), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (s.hasReturns) {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Devuelto al cliente", style = MaterialTheme.typography.bodySmall, color = nexo.loss)
            Text("-${Formatters.formatMoney(s.returnedCents, sym)}", style = MaterialTheme.typography.bodySmall, color = nexo.loss, fontWeight = FontWeight.SemiBold)
          }
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("TOTAL NETO", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(Formatters.formatMoney(s.netTotalCents, sym), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
          }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Recibido / Cambio", style = MaterialTheme.typography.bodySmall)
          Text(
            "${Formatters.formatMoney(s.amountPaidCents, sym)} / ${Formatters.formatMoney(s.changeCents, sym)}",
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Text(
          text = "Ganancia bruta neta: ${Formatters.formatMoney(s.netGrossProfitCents, sym)}",
          style = MaterialTheme.typography.labelSmall,
          color = if (s.netGrossProfitCents >= 0L) nexo.profit else nexo.loss,
        )
        if (s.returnNotes.isNotBlank()) {
          HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
          Text("Historial de devoluciones:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = nexo.loss)
          Text(s.returnNotes, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = onSharePdf,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Compartir", maxLines = 1, softWrap = false)
          }
          OutlinedButton(
            onClick = onPrintPdf,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
          ) {
            Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("PDF", maxLines = 1, softWrap = false)
          }
        }
        OutlinedButton(
          onClick = onPrintTicket,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
          Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Imprimir ticket (Bluetooth)", textAlign = TextAlign.Center)
        }
        if (canRecordReturn && !s.isFullyReturned) {
          OutlinedButton(
            onClick = onRequestReturn,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("sale_receipt_return_button"),
          ) {
            Icon(Icons.Outlined.Replay, contentDescription = null, tint = nexo.loss, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Registrar devolución", color = nexo.loss, fontWeight = FontWeight.SemiBold)
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss) { Text("Cerrar") }
    },
  )
}

@Composable
fun SaleReturnDialog(
  saleWithItems: SaleWithItems,
  currencySymbol: String,
  isShiftOpen: Boolean,
  shiftCashAvailableCents: Long,
  shiftTransferAvailableCents: Long,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConfirmReturn: (List<SaleReturnLine>, PaymentMethod, String) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val s = saleWithItems.sale
  val sym = s.currencySymbol.ifBlank { currencySymbol }
  val returnableItems = remember(saleWithItems) {
    saleWithItems.items.filter { it.remainingReturnableQuantity > 0.0001 }
  }

  val qtyInputs = remember(saleWithItems.sale.id) {
    mutableStateMapOf<Long, String>().apply {
      returnableItems.forEach { put(it.id, "0") }
    }
  }
  val restockFlags = remember(saleWithItems.sale.id) {
    mutableStateMapOf<Long, Boolean>().apply {
      returnableItems.forEach { put(it.id, true) }
    }
  }
  val defaultMethod = remember(s.paymentMethod) {
    if (s.paymentMethod == PaymentMethod.TRANSFER.label || s.paymentMethod == PaymentMethod.TRANSFERMOVIL.label) {
      PaymentMethod.TRANSFER
    } else {
      PaymentMethod.CASH
    }
  }
  var refundMethod by remember(saleWithItems.sale.id) { mutableStateOf(defaultMethod) }
  var reasonInput by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }

  val parsedSelections = returnableItems.mapNotNull { item ->
    val q = Formatters.parseQuantity(qtyInputs[item.id] ?: "0") ?: 0.0
    if (q > 0.0001) Triple(item, q, restockFlags[item.id] ?: true) else null
  }
  val allRemainingSelected = returnableItems.isNotEmpty() && returnableItems.all { item ->
    val q = Formatters.parseQuantity(qtyInputs[item.id] ?: "0") ?: 0.0
    abs(q - item.remainingReturnableQuantity) < 0.0001
  }
  val estimatedRefundCents = if (allRemainingSelected) {
    s.netTotalCents
  } else {
    val rawSub = parsedSelections.sumOf { (item, q, _) ->
      if (abs(q - item.quantity) < 0.0001) item.lineTotalCents else (item.unitPriceCents.toDouble() * q).roundToLong()
    }
    val ratio = if (s.subtotalCents > 0L) s.totalCents.toDouble() / s.subtotalCents.toDouble() else 1.0
    (rawSub.toDouble() * ratio).roundToLong().coerceIn(0L, s.netTotalCents)
  }

  val availForSelected = if (refundMethod == PaymentMethod.CASH) shiftCashAvailableCents else shiftTransferAvailableCents
  val ownerOverflow = (estimatedRefundCents - availForSelected).coerceAtLeast(0L)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Devolución ${s.receiptNumber}") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (!isShiftOpen) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = nexo.lossContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Abre un turno en Inicio antes de registrar una devolución y reembolsar dinero.",
              style = MaterialTheme.typography.bodySmall,
              color = nexo.loss,
              modifier = Modifier.padding(10.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Productos a devolver:", style = MaterialTheme.typography.labelLarge)
          TextButton(
            onClick = {
              returnableItems.forEach { item ->
                qtyInputs[item.id] = Formatters.formatQuantity(item.remainingReturnableQuantity)
              }
              errorText = null
            },
            modifier = Modifier.testTag("sale_return_all_button"),
          ) {
            Text("Devolver todo")
          }
        }

        returnableItems.forEach { item ->
          val curStr = qtyInputs[item.id] ?: "0"
          val curQty = Formatters.parseQuantity(curStr) ?: 0.0
          val maxQty = item.remainingReturnableQuantity
          val restock = restockFlags[item.id] ?: true

          Card(
            shape = MaterialTheme.shapes.small,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            border = BorderStroke(1.dp, nexo.cardBorder),
          ) {
            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(item.productNameSnapshot, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
              Text(
                text = "Disponible p/ devolver: ${Formatters.formatQuantity(maxQty)} • Precio u.: ${Formatters.formatMoney(item.unitPriceCents, sym)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                IconButton(
                  onClick = {
                    val next = (curQty - 1.0).coerceAtLeast(0.0)
                    qtyInputs[item.id] = Formatters.formatQuantity(next)
                    errorText = null
                  },
                  modifier = Modifier.size(36.dp),
                ) { Icon(Icons.Outlined.Remove, contentDescription = "Restar") }
                OutlinedTextField(
                  value = curStr,
                  onValueChange = { qtyInputs[item.id] = it; errorText = null },
                  label = { Text("Cant.") },
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  singleLine = true,
                  modifier = Modifier.weight(1f).testTag("sale_return_qty_${item.id}"),
                )
                IconButton(
                  onClick = {
                    val next = (curQty + 1.0).coerceAtMost(maxQty)
                    qtyInputs[item.id] = Formatters.formatQuantity(next)
                    errorText = null
                  },
                  modifier = Modifier.size(36.dp),
                ) { Icon(Icons.Outlined.Add, contentDescription = "Sumar") }
              }
              if (curQty > 0.0001) {
                Row(
                  modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  FilterChip(
                    selected = restock,
                    onClick = { restockFlags[item.id] = true },
                    label = { Text("Vuelve al stock") },
                    modifier = Modifier.testTag("sale_return_restock_${item.id}"),
                  )
                  FilterChip(
                    selected = !restock,
                    onClick = { restockFlags[item.id] = false },
                    label = { Text("Defectuosa (no vuelve)") },
                    modifier = Modifier.testTag("sale_return_defective_${item.id}"),
                  )
                }
              }
            }
          }
        }

        HorizontalDivider()
        Text("Canal del reembolso:", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          listOf(PaymentMethod.CASH, PaymentMethod.TRANSFER).forEach { method ->
            FilterChip(
              selected = refundMethod == method,
              onClick = { refundMethod = method; errorText = null },
              label = { Text(method.label) },
              modifier = Modifier.testTag("sale_return_method_${method.name.lowercase()}"),
            )
          }
        }

        Text(
          text = "Total a devolver al cliente: ${Formatters.formatMoney(estimatedRefundCents, sym)}",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = nexo.loss,
        )

        if (isShiftOpen && estimatedRefundCents > 0L && ownerOverflow > 0L) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = nexo.warningContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Saldo disponible en ${refundMethod.label}: ${Formatters.formatMoney(availForSelected, sym)}. " +
                "Se descontará ese monto y el resto (${Formatters.formatMoney(ownerOverflow, sym)}) se cubrirá desde Capital+.",
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(8.dp),
            )
          }
        }

        OutlinedTextField(
          value = reasonInput,
          onValueChange = { reasonInput = it },
          label = { Text("Motivo de la devolución (opcional)") },
          placeholder = { Text("Ej. Producto dañado, cambio de opinión...") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("sale_return_reason_input"),
        )

        if (errorText != null) {
          Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (!isShiftOpen) {
            errorText = "Abre un turno antes de confirmar la devolución."
            return@Button
          }
          val lines = mutableListOf<SaleReturnLine>()
          for (item in returnableItems) {
            val raw = qtyInputs[item.id] ?: "0"
            val q = Formatters.parseQuantity(raw)
            if (q == null || q < 0.0) {
              errorText = "Cantidad inválida para ${item.productNameSnapshot}."
              return@Button
            }
            if (q > item.remainingReturnableQuantity + 0.0001) {
              errorText = "${item.productNameSnapshot} supera lo disponible (${Formatters.formatQuantity(item.remainingReturnableQuantity)})."
              return@Button
            }
            if (q > 0.0001) {
              lines += SaleReturnLine(
                saleItemId = item.id,
                quantity = q,
                restockToSellable = restockFlags[item.id] ?: true,
              )
            }
          }
          if (lines.isEmpty()) {
            errorText = "Selecciona al menos un producto con cantidad mayor a cero."
            return@Button
          }
          onConfirmReturn(lines, refundMethod, reasonInput)
        },
        enabled = !isBusy && isShiftOpen,
        modifier = Modifier.testTag("sale_return_confirm_button"),
      ) {
        Text("Confirmar devolución")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
