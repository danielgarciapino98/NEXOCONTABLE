package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.DashboardPeriod
import com.example.core.Formatters
import com.example.core.LicenseStatus
import com.example.core.NexoNotificationHelper
import com.example.core.TicketPrinter
import com.example.data.local.CashMovementType
import com.example.data.local.PaymentMethod
import com.example.data.local.WorkShiftEntity
import org.json.JSONArray
import org.json.JSONObject
import com.example.ui.AuthGateState
import com.example.ui.NexoAppState
import com.example.ui.NexoViewModel
import com.example.ui.components.AutoShrinkSingleLineText
import com.example.ui.components.BarChartDatum
import com.example.ui.components.DonutSegment
import com.example.ui.components.ClearTextButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiCard
import com.example.ui.components.LicenseStatusBanner
import com.example.ui.components.NativeBarChart
import com.example.ui.components.NativeDonutBreakdownCard
import com.example.ui.components.NexoLogoImage
import com.example.ui.components.StatusPill
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalNexoColors

private data class RecentOperationItem(
  val title: String,
  val subtitle: String,
  val amountFormatted: String,
  val color: Color,
  val timestamp: Long,
)

@Composable
fun DashboardScreen(
  state: NexoAppState,
  period: DashboardPeriod,
  activeShift: WorkShiftEntity?,
  workShifts: List<WorkShiftEntity>,
  onOpenShift: (openingCashCents: Long, notes: String, onDone: () -> Unit) -> Unit,
  onCloseShiftRequested: () -> Unit,
  onSelectPeriod: (DashboardPeriod) -> Unit,
  onNavigateToLowStock: () -> Unit,
  onNavigateToOutOfStock: () -> Unit = onNavigateToLowStock,
  onNavigateToReports: () -> Unit,
  onNavigateToLicense: () -> Unit,
  onLogout: () -> Unit,
  onMarkAlertsSeen: (Set<Long>, Set<Long>, String?) -> Unit = { _, _, _ -> },
  onDismissLicenseAlert: (String, Context) -> Unit = { _, _ -> },
  onDismissOutOfStockAlert: (Set<Long>, Context) -> Unit = { _, _ -> },
  onDismissLowStockAlert: (Set<Long>, Context) -> Unit = { _, _ -> },
  onDismissAllAlerts: (Set<Long>, Set<Long>, String?, Context) -> Unit = { _, _, _, _ -> },
  onEnableSystemNotifications: (Boolean, Context) -> Unit = { _, _ -> },
  onNavigateToSales: () -> Unit = {},
  onNavigateToExpenses: () -> Unit = {},
) {
  val nexo = LocalNexoColors.current
  val context = LocalContext.current
  val config = state.config ?: return
  val sym = config.currencySymbol
  val df = config.dateFormatPattern
  val authAccount = state.authState as? AuthGateState.Authenticated
  val activeUser = authAccount?.username ?: config.ownerName
  val activeDisplayName = authAccount?.displayName?.ifBlank { activeUser } ?: config.ownerName
  val roleLabel = if (state.isSeller) "Vendedor" else "Administrador"
  var showOpenShift by remember { mutableStateOf(false) }
  var showAlertsDialog by remember { mutableStateOf(false) }
  var notifPermissionTick by remember { mutableStateOf(0) }
  val notifPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { granted ->
    notifPermissionTick++
    if (granted) {
      onEnableSystemNotifications(true, context)
    }
  }

  val (fromMs, toMs) = remember(period) { Formatters.rangeForPeriod(period) }

  val periodSales = remember(state.sales, fromMs, toMs) {
    state.sales.filter { it.sale.timestamp in fromMs..toMs }
  }
  val periodPurchases = remember(state.purchases, fromMs, toMs) {
    state.purchases.filter { it.purchase.purchaseDate in fromMs..toMs }
  }
  val periodExpenses = remember(state.expenses, fromMs, toMs) {
    state.expenses.filter { it.expenseDate in fromMs..toMs }
  }

  val salesTotal = remember(periodSales) { periodSales.sumOf { it.sale.netTotalCents } }
  val grossProfit = remember(periodSales) { periodSales.sumOf { it.sale.netGrossProfitCents } }
  val purchasesTotal = remember(periodPurchases) { periodPurchases.sumOf { it.purchase.totalCents } }
  val expensesTotal = remember(periodExpenses) { periodExpenses.sumOf { it.amountCents } }
  val estimatedProfit = grossProfit - expensesTotal
  val availableCash = state.cashSummary.availableBalanceCents
  val physicalCash = state.cashSummary.physicalCashBalanceCents
  val digitalAndBank = state.cashSummary.digitalAndBankBalanceCents
  val accountsPayableAll = remember(state.purchases) {
    state.purchases.filter { !it.purchase.isPaid }.sumOf { it.purchase.totalCents }
  }

  val productSnapshot = remember(state.products) {
    val outOfStock = mutableListOf<com.example.data.local.ProductEntity>()
    val lowStockOnly = mutableListOf<com.example.data.local.ProductEntity>()
    var costTotal = 0L
    for (p in state.products) {
      costTotal += (p.stock.coerceAtLeast(0.0) * p.costPriceCents.toDouble()).toLong()
      if (p.stock <= 0.0) {
        outOfStock += p
      } else if (p.stock <= p.minStock) {
        lowStockOnly += p
      }
    }
    outOfStock.sortBy { it.name.lowercase() }
    lowStockOnly.sortBy { it.name.lowercase() }
    Triple(outOfStock.toList(), lowStockOnly.toList(), costTotal)
  }
  val outOfStockProducts = productSnapshot.first
  val lowStockOnlyProducts = productSnapshot.second
  val inventoryCostTotal = productSnapshot.third
  val activeLicenseTier = NexoViewModel.activeLicenseAlertTier(state.licenseStatus)
  val licenseAlert: Pair<String, String>? = when (val lic = state.licenseStatus) {
    is LicenseStatus.Expired -> "Licencia vencida" to "El sistema está en modo solo lectura. Activa una licencia para continuar operando."
    is LicenseStatus.Trial -> if (lic.daysRemaining <= 5) {
      "Evaluación por vencer" to "Quedan ${lic.daysRemaining} días de evaluación."
    } else null
    is LicenseStatus.Active -> if (lic.daysRemaining <= 7) {
      "Licencia por vencer" to "Tu licencia vence en ${lic.daysRemaining} días. Renuévala a tiempo."
    } else null
  }
  val activeOutIds = remember(outOfStockProducts) { outOfStockProducts.map { it.id }.toSet() }
  val activeLowIds = remember(lowStockOnlyProducts) { lowStockOnlyProducts.map { it.id }.toSet() }
  val alertPrefs = state.alertPrefsState
  val visibleOutProducts = remember(outOfStockProducts, alertPrefs.dismissedOutOfStockIds) {
    outOfStockProducts.filter { it.id !in alertPrefs.dismissedOutOfStockIds }
  }
  val visibleLowProducts = remember(lowStockOnlyProducts, alertPrefs.dismissedLowStockAlertIds) {
    lowStockOnlyProducts.filter { it.id !in alertPrefs.dismissedLowStockAlertIds }
  }
  val showLicenseAlertCard = !state.isSeller && licenseAlert != null && alertPrefs.dismissedLicenseTier != activeLicenseTier
  val showOutAlertCard = visibleOutProducts.isNotEmpty()
  val showLowAlertCard = visibleLowProducts.isNotEmpty()
  val visibleAlertCount = (if (showLicenseAlertCard) 1 else 0) +
    (if (showOutAlertCard) 1 else 0) +
    (if (showLowAlertCard) 1 else 0)
  val unreadAlertCount = (
    if (showLicenseAlertCard && activeLicenseTier != null && alertPrefs.seenLicenseTier != activeLicenseTier) 1 else 0
    ) + (
    if (showOutAlertCard && visibleOutProducts.any { it.id !in alertPrefs.seenOutOfStockIds }) 1 else 0
    ) + (
    if (showLowAlertCard && visibleLowProducts.any { it.id !in alertPrefs.seenLowStockAlertIds }) 1 else 0
    )

  val expensePalette = listOf(
    nexo.loss,
    nexo.warning,
    nexo.mediumBlue,
    MaterialTheme.colorScheme.tertiary,
    Color(0xFF7C3AED),
    Color(0xFF0D9488),
    Color(0xFF64748B),
  )

  val expenseSegments = remember(periodExpenses, sym) {
    periodExpenses.groupBy { it.category }
      .entries
      .map { (cat, list) -> cat to list.sumOf { it.amountCents } }
      .sortedByDescending { it.second }
      .mapIndexed { idx, (cat, total) ->
        DonutSegment(
          label = cat,
          value = total,
          color = expensePalette[idx % expensePalette.size],
          formattedValue = Formatters.formatMoney(total, sym),
        )
      }
  }

  val recentOps = remember(state.sales, state.purchases, state.expenses, sym, df) {
    val ops = mutableListOf<RecentOperationItem>()
    state.sales.take(6).forEach { s ->
      val retTag = when {
        s.sale.isFullyReturned -> " • Devuelta"
        s.sale.hasReturns -> " • Dev. parcial"
        else -> ""
      }
      ops.add(
        RecentOperationItem(
          title = "Venta ${s.sale.receiptNumber}$retTag",
          subtitle = "${s.items.size} prod. • ${s.sale.paymentMethod} • ${Formatters.formatDateTime(s.sale.timestamp, df)}",
          amountFormatted = Formatters.formatMoney(s.sale.netTotalCents, sym, includeSign = true),
          color = if (s.sale.isFullyReturned) nexo.warning else nexo.profit,
          timestamp = s.sale.timestamp,
        )
      )
    }
    state.purchases.take(5).forEach { p ->
      ops.add(
        RecentOperationItem(
          title = "Compra ${p.purchase.invoiceNumber}",
          subtitle = "${p.purchase.supplierName} • ${Formatters.formatDate(p.purchase.purchaseDate, df)}",
          amountFormatted = "-${Formatters.formatMoney(p.purchase.totalCents, sym)}",
          color = nexo.mediumBlue,
          timestamp = p.purchase.createdAt,
        )
      )
    }
    state.expenses.take(5).forEach { e ->
      ops.add(
        RecentOperationItem(
          title = "Gasto: ${e.concept}",
          subtitle = "${e.category} • ${Formatters.formatDate(e.expenseDate, df)}",
          amountFormatted = "-${Formatters.formatMoney(e.amountCents, sym)}",
          color = nexo.loss,
          timestamp = e.createdAt,
        )
      )
    }
    ops.sortedByDescending { it.timestamp }.take(10)
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Top Brand + Business Header (two-tier layout so business name & user stay fully legible)
    item {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = nexo.navy,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.weight(1f),
            ) {
              NexoLogoImage(size = 34.dp)
              Spacer(Modifier.width(8.dp))
              Text(
                text = "Nexo Contable",
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFFBFDBFE),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Spacer(Modifier.width(6.dp))
              StatusPill(
                text = roleLabel,
                color = if (state.isSeller) Color(0xFF0F172A) else Color(0xFF064E3B),
                containerColor = if (state.isSeller) Color(0xFFFDE68A) else nexo.profitContainer,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(
                onClick = {
                  onMarkAlertsSeen(activeOutIds, activeLowIds, activeLicenseTier)
                  showAlertsDialog = true
                },
                modifier = Modifier.testTag("dashboard_alerts_bell"),
              ) {
                BadgedBox(
                  badge = {
                    if (unreadAlertCount > 0) {
                      Badge(
                        containerColor = if (visibleOutProducts.isNotEmpty() || (!state.isSeller && state.licenseStatus is LicenseStatus.Expired)) {
                          nexo.loss
                        } else {
                          nexo.warning
                        },
                        contentColor = Color.White,
                        modifier = Modifier.testTag("dashboard_alerts_badge"),
                      ) {
                        Text(unreadAlertCount.toString())
                      }
                    }
                  },
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Notifications,
                    contentDescription = if (unreadAlertCount > 0) {
                      "Alertas importantes ($unreadAlertCount sin leer)"
                    } else {
                      "Alertas importantes"
                    },
                    tint = Color.White,
                  )
                }
              }
              if (!state.isSeller) {
                IconButton(
                  onClick = onNavigateToReports,
                  modifier = Modifier.testTag("dashboard_reports_button"),
                ) {
                  Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                    contentDescription = "Informes y PDF",
                    tint = Color.White,
                  )
                }
              }
              IconButton(
                onClick = onLogout,
                modifier = Modifier.testTag("dashboard_logout_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Outlined.Logout,
                  contentDescription = "Cerrar sesión",
                  tint = Color.White,
                )
              }
            }
          }

          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = config.businessName,
              style = MaterialTheme.typography.titleLarge,
              color = Color.White,
              fontWeight = FontWeight.Bold,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("dashboard_business_name"),
            )
            val userDisplay = if (activeDisplayName.equals(activeUser, ignoreCase = true)) {
              activeUser
            } else {
              "$activeDisplayName ($activeUser)"
            }
            Text(
              text = "Usuario: $userDisplay • ${config.currencyCode}",
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFFE2E8F0),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("dashboard_active_user"),
            )
          }

          if (!state.isSeller) {
            val (licText, licTextColor, licContainerColor) = when (val lic = state.licenseStatus) {
              is LicenseStatus.Active -> Triple(
                "Licencia activa (${lic.daysRemaining} días restantes)",
                Color(0xFF064E3B),
                nexo.profitContainer,
              )
              is LicenseStatus.Trial -> Triple(
                "Evaluación local (${lic.daysRemaining} días restantes)",
                Color(0xFF0D253F),
                Color(0xFFDBEAFE),
              )
              is LicenseStatus.Expired -> Triple(
                "Licencia vencida • Solo lectura",
                nexo.loss,
                nexo.lossContainer,
              )
            }
            Surface(
              onClick = onNavigateToLicense,
              shape = MaterialTheme.shapes.small,
              color = licContainerColor,
              modifier = Modifier.fillMaxWidth().testTag("dashboard_license_pill"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    tint = licTextColor,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(Modifier.width(8.dp))
                  AutoShrinkSingleLineText(
                    text = licText,
                    style = MaterialTheme.typography.labelLarge,
                    color = licTextColor,
                    fontWeight = FontWeight.SemiBold,
                    minFontSize = 11.sp,
                  )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                  text = "Gestionar",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = licTextColor,
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
          }
        }
      }
    }

    // Compact Work Shift Card directly below top header
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        modifier = Modifier.testTag("dashboard_shift_card"),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Turno de trabajo", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            StatusPill(
              text = if (activeShift != null) "Abierto" else "Cerrado",
              color = if (activeShift != null) nexo.profit else MaterialTheme.colorScheme.onSurfaceVariant,
              containerColor = if (activeShift != null) nexo.profitContainer else MaterialTheme.colorScheme.surface,
            )
          }
          if (activeShift != null) {
            Text(
              text = if (state.isSeller) {
                "Turno #${activeShift.id} • ${Formatters.formatDateTime(activeShift.openedAt, df)}"
              } else {
                "Turno #${activeShift.id} • ${Formatters.formatDateTime(activeShift.openedAt, df)} • Fondo: ${Formatters.formatMoney(activeShift.openingCashCents, sym)}"
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!state.isSeller && state.licenseStatus.canWrite) {
              Button(
                onClick = onCloseShiftRequested,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("dashboard_close_shift_button"),
              ) { Text("Cerrar turno", maxLines = 1, softWrap = false) }
            }
          } else {
            Text(
              text = "Abre un turno para registrar ventas y gastos.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val hasClosedHistory = !state.isSeller && workShifts.any { it.closedAt != null }
            if (state.licenseStatus.canWrite || hasClosedHistory) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (state.licenseStatus.canWrite) {
                  Button(
                    onClick = { showOpenShift = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dashboard_open_shift_button"),
                  ) { Text("Abrir turno", maxLines = 1, softWrap = false) }
                }
                if (hasClosedHistory) {
                  OutlinedButton(
                    onClick = onCloseShiftRequested,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dashboard_shift_history_button"),
                  ) { Text("Historial", maxLines = 1, softWrap = false) }
                }
              }
            }
          }
        }
      }
    }

    if (!state.isSeller) {
      item {
        LicenseStatusBanner(
          licenseStatus = state.licenseStatus,
          onNavigateToLicense = onNavigateToLicense,
        )
      }
    }

    if (state.isSeller) {
      val shiftSalesCount = activeShift?.let { sh -> state.sales.count { it.sale.shiftId == sh.id } } ?: 0
      val shiftExpensesCount = activeShift?.let { sh -> state.expenses.count { it.shiftId == sh.id } } ?: 0
      item {
        Card(
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
          modifier = Modifier.testTag("seller_home_summary_card"),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Operaciones del turno", style = MaterialTheme.typography.titleMedium)
            Text(
              text = if (activeShift != null) {
                "$shiftSalesCount ventas y $shiftExpensesCount gastos registrados en el turno actual."
              } else {
                "Abre un turno arriba para comenzar a vender o registrar gastos."
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Button(
                onClick = onNavigateToSales,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("seller_quick_sales_button"),
              ) {
                Icon(Icons.Outlined.PointOfSale, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Ir a Ventas", maxLines = 1, softWrap = false)
              }
              OutlinedButton(
                onClick = onNavigateToExpenses,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("seller_quick_expenses_button"),
              ) {
                Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Gastos", maxLines = 1, softWrap = false)
              }
            }
          }
        }
      }
    } else {

    // Period Filter Chips
    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Resumen:",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onBackground,
        )
        DashboardPeriod.entries.forEach { option ->
          FilterChip(
            selected = period == option,
            onClick = { onSelectPeriod(option) },
            label = { Text(option.label, maxLines = 1) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = nexo.mediumBlue,
              selectedLabelColor = Color.White,
            ),
            modifier = Modifier.testTag("period_chip_${option.name.lowercase()}"),
          )
        }
      }
    }

    // Main Financial KPIs
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          KpiCard(
            title = "Ventas (${period.label})",
            value = Formatters.formatMoney(salesTotal, sym),
            subtitle = "${periodSales.size} operaciones",
            icon = Icons.Outlined.PointOfSale,
            accentColor = nexo.mediumBlue,
            modifier = Modifier.weight(1f),
          )
          KpiCard(
            title = "Ganancia estimada",
            value = Formatters.formatMoney(estimatedProfit, sym),
            subtitle = "Bruta ${Formatters.formatMoney(grossProfit, sym)} - gastos",
            icon = Icons.AutoMirrored.Outlined.TrendingUp,
            accentColor = if (estimatedProfit >= 0L) nexo.profit else nexo.loss,
            modifier = Modifier.weight(1f),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          KpiCard(
            title = "Compras (${period.label})",
            value = Formatters.formatMoney(purchasesTotal, sym),
            subtitle = "${periodPurchases.size} registros",
            icon = Icons.Outlined.ShoppingBag,
            accentColor = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.weight(1f),
          )
          KpiCard(
            title = "Gastos (${period.label})",
            value = Formatters.formatMoney(expensesTotal, sym),
            subtitle = "${periodExpenses.size} egresos",
            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
            accentColor = nexo.loss,
            modifier = Modifier.weight(1f),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          KpiCard(
            title = "Dinero disponible",
            value = Formatters.formatMoney(availableCash, sym),
            subtitle = "Físico ${Formatters.formatMoney(physicalCash, sym)} • Bancos ${Formatters.formatMoney(digitalAndBank, sym)}",
            icon = Icons.Outlined.AccountBalanceWallet,
            accentColor = if (availableCash >= 0L) nexo.profit else nexo.loss,
            modifier = Modifier.weight(1f).testTag("dashboard_cash_kpi"),
          )
          KpiCard(
            title = "Productos (${state.products.size}/550)",
            value = Formatters.formatMoney(inventoryCostTotal, sym),
            subtitle = "Valor en almacén (costo)",
            icon = Icons.Outlined.Inventory2,
            accentColor = nexo.mediumBlue,
            modifier = Modifier.weight(1f).clickable {
              onNavigateToLowStock()
            },
          )
        }
        if (digitalAndBank != 0L || accountsPayableAll > 0L) {
          Card(
            shape = MaterialTheme.shapes.small,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, nexo.cardBorder),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.Top,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  "Efectivo físico",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                AutoShrinkSingleLineText(
                  text = Formatters.formatMoney(physicalCash, sym),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = if (physicalCash >= 0L) nexo.profit else nexo.loss,
                  minFontSize = 9.sp,
                )
              }
              Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                  "Bancos / TM",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                AutoShrinkSingleLineText(
                  text = Formatters.formatMoney(digitalAndBank, sym),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = nexo.mediumBlue,
                  minFontSize = 9.sp,
                )
              }
              if (accountsPayableAll > 0L) {
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                  Text(
                    "Por pagar",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  AutoShrinkSingleLineText(
                    text = Formatters.formatMoney(accountsPayableAll, sym),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = nexo.loss,
                    minFontSize = 9.sp,
                  )
                }
              }
            }
          }
        }
      }
    }

    // Native Canvas Charts
    item {
      NativeBarChart(
        title = "Balance Operativo (${period.label})",
        data = listOf(
          BarChartDatum("Ventas", salesTotal, nexo.mediumBlue, Formatters.formatMoney(salesTotal, sym)),
          BarChartDatum("Compras", purchasesTotal, MaterialTheme.colorScheme.tertiary, Formatters.formatMoney(purchasesTotal, sym)),
          BarChartDatum("Gastos", expensesTotal, nexo.loss, Formatters.formatMoney(expensesTotal, sym)),
          BarChartDatum(
            "Ganancia",
            estimatedProfit.coerceAtLeast(0L),
            nexo.profit,
            Formatters.formatMoney(estimatedProfit, sym),
          ),
        ),
      )
    }

    item {
      NativeDonutBreakdownCard(
        title = "Gastos por Categoría (${period.label})",
        segments = expenseSegments,
      )
    }

    // Recent Operations
    item {
      Text(
        text = "Últimas Operaciones",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
      )
    }

    if (recentOps.isEmpty()) {
      item {
        EmptyStateCard(
          icon = Icons.AutoMirrored.Outlined.ReceiptLong,
          title = "Sin operaciones aún",
          description = "Agrega productos en Inventario y registra tu primera venta, compra o gasto.",
        )
      }
    } else {
      items(recentOps) { op ->
        Card(
          shape = MaterialTheme.shapes.small,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = op.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = op.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(Modifier.width(8.dp))
            Text(
              text = op.amountFormatted,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = op.color,
            )
          }
        }
      }
    }
    } // end else (Admin dashboard)

    item {
      HorizontalDivider(modifier = Modifier.padding(top = 6.dp))
      Text(
        text = "Herramienta de control interno administrativo. No constituye un sistema de contabilidad fiscal oficial.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
      )
    }
  }

  if (showOpenShift) {
    var cashInput by remember(showOpenShift) {
      mutableStateOf("0")
    }
    var notesInput by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { showOpenShift = false },
      title = { Text("Abrir turno") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = cashInput,
            onValueChange = { cashInput = it; error = null },
            label = { Text("Efectivo inicial (opcional)") },
            prefix = { Text(sym) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = notesInput,
            onValueChange = { notesInput = it },
            label = { Text("Observaciones (opcional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      },
      confirmButton = {
        Button(onClick = {
          val amount = Formatters.parseMoneyToCents(cashInput)
          if (amount == null || amount < 0L) error = "Monto inválido."
          else onOpenShift(amount, notesInput) { showOpenShift = false }
        }) { Text("Abrir turno") }
      },
      dismissButton = { TextButton(onClick = { showOpenShift = false }) { Text("Cancelar") } },
    )
  }

  if (showAlertsDialog) {
    val hasSysNotifPerm = remember(notifPermissionTick) {
      NexoNotificationHelper.hasPermission(context)
    }
    AlertDialog(
      onDismissRequest = { showAlertsDialog = false },
      modifier = Modifier.testTag("dashboard_alerts_dialog"),
      title = { Text("Alertas importantes") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (visibleAlertCount == 0) {
            Text(
              text = "Todo en orden. No hay alertas pendientes por revisar.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (showLicenseAlertCard && licenseAlert != null && activeLicenseTier != null) {
            Card(
              onClick = {
                showAlertsDialog = false
                onNavigateToLicense()
              },
              colors = CardDefaults.cardColors(containerColor = nexo.lossContainer),
              border = BorderStroke(1.dp, nexo.loss.copy(alpha = 0.4f)),
              modifier = Modifier.fillMaxWidth().testTag("alert_item_license"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.Top,
              ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(licenseAlert.first, style = MaterialTheme.typography.titleSmall, color = nexo.loss, fontWeight = FontWeight.Bold)
                  Text(licenseAlert.second, style = MaterialTheme.typography.bodySmall)
                  Text("Toca para gestionar licencia", style = MaterialTheme.typography.labelSmall, color = nexo.mediumBlue)
                }
                IconButton(
                  onClick = { onDismissLicenseAlert(activeLicenseTier, context) },
                  modifier = Modifier.size(36.dp).testTag("alert_dismiss_license"),
                ) {
                  Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar alerta de licencia", tint = nexo.loss, modifier = Modifier.size(18.dp))
                }
              }
            }
          }
          if (showOutAlertCard) {
            Card(
              onClick = {
                if (!state.isSeller) {
                  showAlertsDialog = false
                  onNavigateToOutOfStock()
                }
              },
              colors = CardDefaults.cardColors(containerColor = nexo.lossContainer),
              border = BorderStroke(1.dp, nexo.loss.copy(alpha = 0.4f)),
              modifier = Modifier.fillMaxWidth().testTag("alert_item_out_of_stock"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.Top,
              ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    text = "${visibleOutProducts.size} productos agotados (stock 0)",
                    style = MaterialTheme.typography.titleSmall,
                    color = nexo.loss,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = visibleOutProducts.take(4).joinToString(", ") { it.name } +
                      if (visibleOutProducts.size > 4) " y ${visibleOutProducts.size - 4} más" else "",
                    style = MaterialTheme.typography.bodySmall,
                  )
                  if (!state.isSeller) {
                    Text("Toca para ver agotados en Inventario", style = MaterialTheme.typography.labelSmall, color = nexo.mediumBlue)
                  }
                }
                IconButton(
                  onClick = { onDismissOutOfStockAlert(activeOutIds, context) },
                  modifier = Modifier.size(36.dp).testTag("alert_dismiss_out_of_stock"),
                ) {
                  Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar alerta de agotados", tint = nexo.loss, modifier = Modifier.size(18.dp))
                }
              }
            }
          }
          if (showLowAlertCard) {
            Card(
              onClick = {
                if (!state.isSeller) {
                  showAlertsDialog = false
                  onNavigateToLowStock()
                }
              },
              colors = CardDefaults.cardColors(containerColor = nexo.warningContainer),
              border = BorderStroke(1.dp, nexo.warning.copy(alpha = 0.4f)),
              modifier = Modifier.fillMaxWidth().testTag("alert_item_low_stock"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.Top,
              ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    text = "${visibleLowProducts.size} productos con stock bajo",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = visibleLowProducts.take(4).joinToString(", ") { "${it.name} (${Formatters.formatQuantity(it.stock)})" } +
                      if (visibleLowProducts.size > 4) " y ${visibleLowProducts.size - 4} más" else "",
                    style = MaterialTheme.typography.bodySmall,
                  )
                  if (!state.isSeller) {
                    Text("Toca para revisar en Inventario", style = MaterialTheme.typography.labelSmall, color = nexo.mediumBlue)
                  }
                }
                IconButton(
                  onClick = { onDismissLowStockAlert(activeLowIds, context) },
                  modifier = Modifier.size(36.dp).testTag("alert_dismiss_low_stock"),
                ) {
                  Icon(Icons.Outlined.DeleteOutline, contentDescription = "Eliminar alerta de stock bajo", tint = nexo.loss, modifier = Modifier.size(18.dp))
                }
              }
            }
          }
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasSysNotifPerm) {
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
              border = BorderStroke(1.dp, nexo.mediumBlue.copy(alpha = 0.4f)),
              modifier = Modifier.fillMaxWidth().testTag("alert_enable_system_notifications_card"),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = nexo.mediumBlue, modifier = Modifier.size(18.dp))
                  Text(
                    text = "Recibe estos avisos en tu teléfono",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                  )
                }
                Text(
                  text = "Activa las notificaciones del sistema para enterarte al instante si un producto se agota o vence la licencia.",
                  style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(
                  onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                  modifier = Modifier.fillMaxWidth().testTag("alert_grant_notifications_button"),
                ) {
                  Text("Permitir notificaciones")
                }
              }
            }
          }
        }
      },
      dismissButton = {
        if (visibleAlertCount > 0) {
          TextButton(
            onClick = { onDismissAllAlerts(activeOutIds, activeLowIds, activeLicenseTier, context) },
            modifier = Modifier.testTag("alert_dismiss_all_button"),
          ) {
            Text("Limpiar todo", color = nexo.loss)
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showAlertsDialog = false }) { Text("Cerrar") }
      },
    )
  }

}