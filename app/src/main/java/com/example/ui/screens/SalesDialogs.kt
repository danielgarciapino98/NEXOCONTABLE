package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Remove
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
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.Formatters
import com.example.data.local.CashDenominationEntity
import com.example.data.local.PaymentAccountEntity
import com.example.data.local.PaymentMethod
import com.example.data.local.SaleWithItems
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalNexoColors
import java.io.File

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
        modifier = Modifier.testTag("checkout_confirm_button"),
      ) {
        Text(
          text = if (selectedMethod == PaymentMethod.TRANSFERMOVIL) "Confirmar cobro" else "Confirmar venta",
          maxLines = 1,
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
) {
  val nexo = LocalNexoColors.current
  val s = saleWithItems.sale
  val sym = s.currencySymbol.ifBlank { currencySymbol }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Comprobante ${s.receiptNumber}") },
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
          Text("Total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(Formatters.formatMoney(s.totalCents, sym), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Recibido / Cambio", style = MaterialTheme.typography.bodySmall)
          Text(
            "${Formatters.formatMoney(s.amountPaidCents, sym)} / ${Formatters.formatMoney(s.changeCents, sym)}",
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Text(
          text = "Ganancia bruta operación: ${Formatters.formatMoney(s.grossProfitCents, sym)}",
          style = MaterialTheme.typography.labelSmall,
          color = if (s.grossProfitCents >= 0L) nexo.profit else nexo.loss,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = onSharePdf,
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Compartir")
          }
          OutlinedButton(
            onClick = onPrintPdf,
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("PDF")
          }
        }
        OutlinedButton(
          onClick = onPrintTicket,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text("Imprimir ticket (Bluetooth)")
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss) { Text("Cerrar") }
    },
  )
}
