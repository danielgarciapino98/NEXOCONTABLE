package com.example.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.core.LegalContent
import com.example.core.TicketPrinter
import com.example.core.LicenseReserveState
import com.example.core.LicenseStatus
import com.example.core.SUPPORTED_CURRENCIES
import com.example.core.SUPPORTED_DATE_FORMATS
import com.example.data.backup.BackupPreview
import com.example.data.local.PrinterTextEncoding
import com.example.ui.NexoAppState
import com.example.ui.components.AdminAuthDialog
import com.example.ui.components.NexoLogoImage
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalNexoColors
import kotlinx.coroutines.launch

@Composable
fun ManagementScreen(
  state: NexoAppState,
  isBusy: Boolean,
  initialSubTab: Int,
  pendingBackupPreview: BackupPreview?,
  onOpenReports: () -> Unit,
  onExportBackup: (Context, Uri) -> Unit,
  onInspectBackup: (Context, Uri) -> Unit,
  onCancelBackupRestore: () -> Unit,
  onConfirmBackupRestore: () -> Unit,
  reserve: LicenseReserveState,
  onRequestLicenseCode: ((Int) -> Unit) -> Unit,
  onActivateLicenseCode: (Int, String, () -> Unit) -> Unit,
  printerMac: String?,
  printerPaperWidthMm: Int = 58,
  printerEncoding: PrinterTextEncoding = PrinterTextEncoding.PC858,
  onSelectPrinter: (String?, () -> Unit) -> Unit,
  onSelectPrinterPaperWidthMm: (Int) -> Unit = {},
  onSelectPrinterEncoding: (PrinterTextEncoding) -> Unit = {},
  onPrintTestTicket: () -> Unit,
  systemNotificationsEnabled: Boolean = true,
  onToggleSystemNotifications: (Boolean, Context) -> Unit = { _, _ -> },
  onSaveSettings: (
    businessName: String,
    ownerName: String,
    currencyCode: String,
    currencySymbol: String,
    dateFormatPattern: String,
    reportHeaderInfo: String,
    reportFooterNote: String,
    inventoryValuationMethod: String,
  ) -> Unit,
  onChangePassword: (currentPwd: String, newPwd: String, onDone: () -> Unit) -> Unit,
  onVerifyAdminPassword: suspend (String) -> Boolean,
  onCreateSeller: (displayName: String, username: String, password: String, onDone: () -> Unit) -> Unit = { _, _, _, cb -> cb() },
  onSetUserActive: (userId: Long, active: Boolean) -> Unit = { _, _ -> },
  onResetUserPassword: (userId: Long, newPassword: String, onDone: () -> Unit) -> Unit = { _, _, cb -> cb() },
  onLogout: () -> Unit,
) {
  var selectedTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab.coerceIn(0, 3)) }

  Column(modifier = Modifier.fillMaxSize()) {
    TabRow(selectedTabIndex = selectedTab) {
      Tab(
        selected = selectedTab == 0,
        onClick = { selectedTab = 0 },
        text = { Text("Respaldo", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.testTag("mgmt_tab_backup"),
      )
      Tab(
        selected = selectedTab == 1,
        onClick = { selectedTab = 1 },
        text = { Text("Licencia", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.testTag("mgmt_tab_license"),
      )
      Tab(
        selected = selectedTab == 2,
        onClick = { selectedTab = 2 },
        text = { Text("Config.", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.testTag("mgmt_tab_settings"),
      )
      Tab(
        selected = selectedTab == 3,
        onClick = { selectedTab = 3 },
        text = { Text("Usuarios", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.testTag("mgmt_tab_users"),
      )
    }

    when (selectedTab) {
      0 -> BackupAndReportsTab(
        state = state,
        isBusy = isBusy,
        pendingBackupPreview = pendingBackupPreview,
        onOpenReports = onOpenReports,
        onExportBackup = onExportBackup,
        onInspectBackup = onInspectBackup,
        onCancelBackupRestore = onCancelBackupRestore,
        onConfirmBackupRestore = onConfirmBackupRestore,
        onVerifyAdminPassword = onVerifyAdminPassword,
      )
      1 -> LicenseTab(
        state = state,
        isBusy = isBusy,
        reserve = reserve,
        onRequestLicenseCode = onRequestLicenseCode,
        onActivateLicenseCode = onActivateLicenseCode,
      )
      2 -> SettingsTab(
        state = state,
        isBusy = isBusy,
        onOpenLicenseTab = { selectedTab = 1 },
        printerMac = printerMac,
        printerPaperWidthMm = printerPaperWidthMm,
        printerEncoding = printerEncoding,
        onSelectPrinter = onSelectPrinter,
        onSelectPrinterPaperWidthMm = onSelectPrinterPaperWidthMm,
        onSelectPrinterEncoding = onSelectPrinterEncoding,
        onPrintTestTicket = onPrintTestTicket,
        systemNotificationsEnabled = systemNotificationsEnabled,
        onToggleSystemNotifications = onToggleSystemNotifications,
        onSaveSettings = onSaveSettings,
        onChangePassword = onChangePassword,
        onLogout = onLogout,
      )
      3 -> UsersManagementTab(
        state = state,
        isBusy = isBusy,
        onCreateSeller = onCreateSeller,
        onSetUserActive = onSetUserActive,
        onResetUserPassword = onResetUserPassword,
      )
    }
  }
}

@Composable
private fun BackupAndReportsTab(
  state: NexoAppState,
  isBusy: Boolean,
  pendingBackupPreview: BackupPreview?,
  onOpenReports: () -> Unit,
  onExportBackup: (Context, Uri) -> Unit,
  onInspectBackup: (Context, Uri) -> Unit,
  onCancelBackupRestore: () -> Unit,
  onConfirmBackupRestore: () -> Unit,
  onVerifyAdminPassword: suspend (String) -> Boolean,
) {
  val nexo = LocalNexoColors.current
  val context = LocalContext.current
  val df = state.config?.dateFormatPattern ?: "dd/MM/yyyy"
  val scope = rememberCoroutineScope()

  var showRestoreAdminGate by remember { mutableStateOf(false) }
  var restoreAuthError by remember { mutableStateOf<String?>(null) }

  val createBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/zip"),
  ) { uri ->
    if (uri != null) onExportBackup(context, uri)
  }

  val openBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) onInspectBackup(context, uri)
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Quick entry to Reports & PDF
    item {
      Card(
        onClick = onOpenReports,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = nexo.navy),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Outlined.Assessment, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
          Spacer(Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Informes y Exportación PDF",
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
            )
            Text(
              text = "8 informes completos con gráficos, fechas y exportación PDF.",
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFFCBD5E1),
            )
          }
        }
      }
    }

    // Backups Section
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Backup, contentDescription = null, tint = nexo.mediumBlue)
            Spacer(Modifier.width(8.dp))
            Text("Copias de Seguridad Locales", style = MaterialTheme.typography.titleMedium)
          }
          Text(
            text = "Genera una copia completa verificada con suma SHA-256 en la carpeta que elijas (Descargas, tarjeta SD o USB). Para restaurar, la aplicación valida primero la integridad del archivo antes de tocar tus datos actuales.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Button(
            onClick = {
              val datePart = Formatters.formatDate(System.currentTimeMillis(), "yyyy-MM-dd")
              createBackupLauncher.launch("NexoContable_Respaldo_$datePart.zip")
            },
            enabled = !isBusy,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("export_backup_button"),
          ) {
            Icon(Icons.Outlined.Backup, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Crear copia de seguridad completa", textAlign = TextAlign.Center)
          }

          OutlinedButton(
            onClick = { openBackupLauncher.launch(arrayOf("application/zip", "application/json", "*/*")) },
            enabled = !isBusy,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("restore_backup_button"),
          ) {
            Icon(Icons.Outlined.Restore, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Restaurar desde archivo", textAlign = TextAlign.Center)
          }
        }
      }
    }
  }

  pendingBackupPreview?.let { preview ->
    AlertDialog(
      onDismissRequest = onCancelBackupRestore,
      icon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = nexo.profit) },
      title = { Text("Copia Verificada (SHA-256 OK)") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "El archivo superó la verificación de integridad. Revisa su contenido antes de reemplazar los datos actuales:",
            style = MaterialTheme.typography.bodySmall,
          )
          Text("Negocio: ${preview.businessName}", style = MaterialTheme.typography.titleSmall)
          Text("Fecha de copia: ${Formatters.formatDateTime(preview.exportedAt, df)}", style = MaterialTheme.typography.bodySmall)
          Text("Productos: ${preview.productsCount} • Ventas: ${preview.salesCount}", style = MaterialTheme.typography.bodySmall)
          Text("Compras: ${preview.purchasesCount} • Gastos: ${preview.expensesCount}", style = MaterialTheme.typography.bodySmall)
          Text("Cuentas cobro: ${preview.accountsCount} • Cuadres: ${preview.auditsCount}", style = MaterialTheme.typography.bodySmall)
          Spacer(Modifier.height(4.dp))
          Text(
            text = "Advertencia: Restaurar sobrescribirá los registros actuales del dispositivo.",
            style = MaterialTheme.typography.labelMedium,
            color = nexo.loss,
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            restoreAuthError = null
            showRestoreAdminGate = true
          },
          modifier = Modifier.testTag("confirm_restore_preview_button"),
        ) {
          Text("Continuar y autorizar")
        }
      },
      dismissButton = {
        TextButton(onClick = onCancelBackupRestore) { Text("Cancelar") }
      },
    )
  }

  if (showRestoreAdminGate) {
    AdminAuthDialog(
      title = "Confirmar Restauración",
      description = "Ingresa la contraseña o PIN del administrador actual para sobrescribir la base de datos.",
      errorText = restoreAuthError,
      onDismiss = { showRestoreAdminGate = false },
      onConfirmPassword = { pwd ->
        scope.launch {
          if (onVerifyAdminPassword(pwd)) {
            showRestoreAdminGate = false
            onConfirmBackupRestore()
          } else {
            restoreAuthError = "Contraseña o PIN incorrecto."
          }
        }
      },
    )
  }
}

@Composable
private fun LicenseTab(
  state: NexoAppState,
  isBusy: Boolean,
  reserve: LicenseReserveState,
  onRequestLicenseCode: ((Int) -> Unit) -> Unit,
  onActivateLicenseCode: (Int, String, () -> Unit) -> Unit,
) {
  val nexo = LocalNexoColors.current
  val context = LocalContext.current
  val config = state.config
  val df = config?.dateFormatPattern ?: "dd/MM/yyyy"

  var pastedCode by remember { mutableStateOf("") }
  var requestedNumber by remember { mutableIntStateOf(0) }
  var whatsappError by remember { mutableStateOf(false) }

  LaunchedEffect(reserve.requestedNumber) {
    reserve.requestedNumber?.let { number ->
      requestedNumber = number
      pastedCode = ""
    }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("mgmt_license_list"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              NexoLogoImage(size = 38.dp)
              Spacer(Modifier.width(10.dp))
              Text("Estado de Licencia", style = MaterialTheme.typography.titleLarge)
            }
            when (val lic = state.licenseStatus) {
              is LicenseStatus.Active -> StatusPill("Activa", Color(0xFF064E3B), nexo.profitContainer)
              is LicenseStatus.Trial -> StatusPill("Evaluación", nexo.navy, Color(0xFFDBEAFE))
              is LicenseStatus.Expired -> StatusPill("Vencida", nexo.loss, nexo.lossContainer)
            }
          }

          when (val lic = state.licenseStatus) {
            is LicenseStatus.Active -> {
              Text("Código ID: ${lic.payload.licenseId}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text("Plan: ${lic.payload.plan} • Renovación: ${lic.renewalStatusLabel}", style = MaterialTheme.typography.bodySmall)
              Text("Activación: ${Formatters.formatDate(lic.activatedAt, df)}", style = MaterialTheme.typography.bodySmall)
              Text("Vencimiento: ${Formatters.formatDate(lic.payload.expiresAt, df)} • Días restantes: ${lic.daysRemaining}", style = MaterialTheme.typography.bodySmall)
            }
            is LicenseStatus.Trial -> {
              Text(
                text = "Período de evaluación local (${lic.daysRemaining} días restantes).",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
              )
              Text("Inicio: ${Formatters.formatDate(lic.startedAt, df)} • Estado: ${lic.renewalStatusLabel}", style = MaterialTheme.typography.bodySmall)
              Text(
                text = "Vence el: ${Formatters.formatDate(lic.expiresAt, df)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            is LicenseStatus.Expired -> {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = nexo.loss)
                Spacer(Modifier.width(6.dp))
                Text(
                  text = "Tu licencia venció el ${Formatters.formatDate(lic.expiredAt, df)}.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = nexo.loss,
                  fontWeight = FontWeight.SemiBold,
                )
              }
              Text("Estado: ${lic.renewalStatusLabel}", style = MaterialTheme.typography.bodySmall, color = nexo.loss)
              Text(
                text = "Tus datos permanecen intactos. Puedes consultar tus registros, ver informes y exportar copias de seguridad en cualquier momento.",
                style = MaterialTheme.typography.bodySmall,
              )
            }
          }
        }
      }
    }

    // Reserva local de códigos
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Reserva de Códigos", style = MaterialTheme.typography.titleSmall)
          Text(
            text = "Disponibles: ${reserve.availableCount} de ${reserve.totalCodes} • Usados: ${reserve.usedCount}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "La reserva viene incluida en la aplicación. Nunca se muestran códigos completos y no se incluyen en copias de seguridad.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    // Activación / renovación mensual
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Key, contentDescription = null, tint = nexo.mediumBlue)
            Spacer(Modifier.width(8.dp))
            Text("Activar o Renovar Licencia", style = MaterialTheme.typography.titleMedium)
          }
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
            )
            OutlinedButton(
              onClick = { whatsappError = !openWhatsAppWithCode(context, requestedNumber) },
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("license_whatsapp_button"),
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
              modifier = Modifier.fillMaxWidth().testTag("license_token_input"),
            )
            Button(
              onClick = {
                onActivateLicenseCode(requestedNumber, pastedCode) {
                  pastedCode = ""
                  requestedNumber = 0
                }
              },
              enabled = !isBusy && pastedCode.length == 16,
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("activate_license_button"),
            ) {
              Text("Activar por un mes")
            }
          } else {
            Text(
              text = "Solicita un número de código aleatorio. Cada mes se usará uno distinto.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
              onClick = { onRequestLicenseCode { requestedNumber = it } },
              enabled = !isBusy && reserve.hasAvailableCodes,
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("request_license_code_button"),
            ) {
              Text("Solicitar código")
            }
            if (!reserve.hasAvailableCodes) {
              Text(
                text = "No quedan códigos disponibles en esta instalación.",
                style = MaterialTheme.typography.bodySmall,
                color = nexo.loss,
              )
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Shield, contentDescription = null, tint = nexo.profit, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
              text = "Cada código solo puede usarse una vez en este dispositivo. La licencia es mensual: contacta al propietario para obtener el código de la línea solicitada.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsTab(
  state: NexoAppState,
  isBusy: Boolean,
  onOpenLicenseTab: () -> Unit,
  printerMac: String?,
  printerPaperWidthMm: Int,
  printerEncoding: PrinterTextEncoding,
  onSelectPrinter: (String?, () -> Unit) -> Unit,
  onSelectPrinterPaperWidthMm: (Int) -> Unit,
  onSelectPrinterEncoding: (PrinterTextEncoding) -> Unit,
  onPrintTestTicket: () -> Unit,
  systemNotificationsEnabled: Boolean,
  onToggleSystemNotifications: (Boolean, Context) -> Unit,
  onSaveSettings: (String, String, String, String, String, String, String, String) -> Unit,
  onChangePassword: (String, String, () -> Unit) -> Unit,
  onLogout: () -> Unit,
) {
  val nexo = LocalNexoColors.current
  val config = state.config ?: return
  val context = LocalContext.current
  val btPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  var hasNotifPermission by remember {
    mutableStateOf(com.example.core.NexoNotificationHelper.hasPermission(context))
  }
  val notifPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasNotifPermission = granted
    if (granted) {
      onToggleSystemNotifications(true, context)
    }
  }

  fun bondedPrinters(): List<Pair<String, String>> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
    ) {
      btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
      return emptyList()
    }
    return runCatching {
      BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.map { it.address to (it.name ?: it.address) } ?: emptyList()
    }.getOrDefault(emptyList())
  }

  var businessName by remember(config.businessName) { mutableStateOf(config.businessName) }
  var ownerName by remember(config.ownerName) { mutableStateOf(config.ownerName) }
  var selectedCurrency by remember(config.currencyCode) {
    mutableStateOf(
      SUPPORTED_CURRENCIES.firstOrNull { it.code == config.currencyCode }
        ?: SUPPORTED_CURRENCIES.first()
    )
  }
  var currencyExpanded by remember { mutableStateOf(false) }
  var selectedDateFormat by remember(config.dateFormatPattern) { mutableStateOf(config.dateFormatPattern) }
  var dateFmtExpanded by remember { mutableStateOf(false) }
  var reportHeader by remember(config.reportHeaderInfo) { mutableStateOf(config.reportHeaderInfo) }
  var reportFooter by remember(config.reportFooterNote) { mutableStateOf(config.reportFooterNote) }
  var valuationMethod by remember(config.inventoryValuationMethod) {
    mutableStateOf(config.inventoryValuationMethod)
  }
  var valuationExpanded by remember { mutableStateOf(false) }

  var showPasswordDialog by remember { mutableStateOf(false) }
  var showCurrencyWarningDialog by remember { mutableStateOf(false) }
  var showLegalDialog by remember { mutableStateOf(false) }
  var showTestPreview by remember { mutableStateOf(false) }
  var legalTab by remember { mutableIntStateOf(0) }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Prominent License Link Card inside Settings
    item {
      Card(
        onClick = onOpenLicenseTab,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, nexo.mediumBlue.copy(alpha = 0.35f)),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(Icons.Outlined.Key, contentDescription = null, tint = nexo.mediumBlue)
            Spacer(Modifier.width(10.dp))
            Column {
              Text("Licencia del Programa", style = MaterialTheme.typography.titleSmall)
              Text(
                text = state.licenseStatus.renewalStatusLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Spacer(Modifier.width(8.dp))
          Text("Ver / Activar", style = MaterialTheme.typography.labelLarge, color = nexo.mediumBlue, maxLines = 1)
        }
      }
    }
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Settings, contentDescription = null, tint = nexo.mediumBlue)
            Spacer(Modifier.width(8.dp))
            Text("Configuración del Negocio", style = MaterialTheme.typography.titleMedium)
          }

          OutlinedTextField(
            value = businessName,
            onValueChange = { businessName = it },
            label = { Text("Nombre del negocio") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("settings_business_name"),
          )
          OutlinedTextField(
            value = ownerName,
            onValueChange = { ownerName = it },
            label = { Text("Propietario") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("settings_owner_name"),
          )

          ExposedDropdownMenuBox(
            expanded = currencyExpanded,
            onExpandedChange = { currencyExpanded = !currencyExpanded },
          ) {
            OutlinedTextField(
              value = selectedCurrency.label,
              onValueChange = {},
              readOnly = true,
              label = { Text("Moneda del negocio") },
              trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = currencyExpanded) },
              modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = currencyExpanded, onDismissRequest = { currencyExpanded = false }) {
              SUPPORTED_CURRENCIES.forEach { option ->
                DropdownMenuItem(
                  text = { Text(option.label) },
                  onClick = { selectedCurrency = option; currencyExpanded = false },
                )
              }
            }
          }

          ExposedDropdownMenuBox(
            expanded = dateFmtExpanded,
            onExpandedChange = { dateFmtExpanded = !dateFmtExpanded },
          ) {
            OutlinedTextField(
              value = selectedDateFormat,
              onValueChange = {},
              readOnly = true,
              label = { Text("Formato de fecha") },
              trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dateFmtExpanded) },
              modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = dateFmtExpanded, onDismissRequest = { dateFmtExpanded = false }) {
              SUPPORTED_DATE_FORMATS.forEach { fmt ->
                DropdownMenuItem(
                  text = { Text(fmt) },
                  onClick = { selectedDateFormat = fmt; dateFmtExpanded = false },
                )
              }
            }
          }

          Text("Método de valoración de mercancía", style = MaterialTheme.typography.labelMedium)
          ExposedDropdownMenuBox(
            expanded = valuationExpanded,
            onExpandedChange = { valuationExpanded = !valuationExpanded },
          ) {
            OutlinedTextField(
              value = if (valuationMethod == "COST_PRICE") "Costo de compra" else "Precio de venta",
              onValueChange = {},
              readOnly = true,
              label = { Text("Valoración") },
              trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = valuationExpanded) },
              modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = valuationExpanded, onDismissRequest = { valuationExpanded = false }) {
              listOf("SALE_PRICE" to "Precio de venta", "COST_PRICE" to "Costo de compra").forEach { (value, label) ->
                DropdownMenuItem(
                  text = { Text(label) },
                  onClick = { valuationMethod = value; valuationExpanded = false },
                  modifier = Modifier.testTag("valuation_$value"),
                )
              }
            }
          }

          OutlinedTextField(
            value = reportHeader,
            onValueChange = { reportHeader = it },
            label = { Text("Dirección / teléfono en comprobantes e informes") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = reportFooter,
            onValueChange = { reportFooter = it },
            label = { Text("Mensaje pie de comprobante") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )

          Button(
            onClick = {
              val currencyChanged = selectedCurrency.code != config.currencyCode
              if (currencyChanged && state.hasMovements) {
                showCurrencyWarningDialog = true
              } else {
                onSaveSettings(
                  businessName,
                  ownerName,
                  selectedCurrency.code,
                  selectedCurrency.symbol,
                  selectedDateFormat,
                  reportHeader,
                  reportFooter,
                  valuationMethod,
                )
              }
            },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_save_button"),
          ) {
            Text("Guardar configuración")
          }
        }
      }
    }

    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Seguridad y Sesión", style = MaterialTheme.typography.titleMedium)
          OutlinedButton(
            onClick = { showPasswordDialog = true },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) {
            Icon(Icons.Outlined.Lock, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Cambiar contraseña / PIN administrador", textAlign = TextAlign.Center)
          }
          OutlinedButton(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_logout_button"),
          ) {
            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, tint = nexo.loss)
            Spacer(Modifier.width(8.dp))
            Text("Cerrar sesión", color = nexo.loss)
          }
        }
      }
    }

    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Icon(Icons.Outlined.Notifications, contentDescription = null, tint = nexo.mediumBlue)
              Spacer(Modifier.width(8.dp))
              Column {
                Text("Notificaciones del sistema", style = MaterialTheme.typography.titleMedium)
                Text(
                  text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                    "Requiere permiso de notificaciones de Android"
                  } else if (systemNotificationsEnabled) {
                    "Avisos activos para licencia y stock 0 / bajo"
                  } else {
                    "Avisos en la barra del teléfono desactivados"
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Spacer(Modifier.width(8.dp))
            Switch(
              checked = systemNotificationsEnabled && hasNotifPermission,
              onCheckedChange = { checked ->
                if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                  notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                  onToggleSystemNotifications(checked, context)
                }
              },
              modifier = Modifier.testTag("settings_notifications_switch"),
            )
          }
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
            OutlinedButton(
              onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_notifications_permission_btn"),
            ) {
              Text("Conceder permiso de notificaciones")
            }
          }
        }
      }
    }

    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Impresora de ticket", style = MaterialTheme.typography.titleMedium)
          Text(
            text = if (printerMac.isNullOrBlank()) "No hay impresora seleccionada." else "Impresora: $printerMac",
            style = MaterialTheme.typography.bodySmall,
          )
          Text("Ancho del papel térmico:", style = MaterialTheme.typography.labelMedium)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = printerPaperWidthMm < 80,
              onClick = { onSelectPrinterPaperWidthMm(58) },
              label = { Text("58 mm (32 col.)") },
              modifier = Modifier.testTag("printer_width_58"),
            )
            FilterChip(
              selected = printerPaperWidthMm >= 80,
              onClick = { onSelectPrinterPaperWidthMm(80) },
              label = { Text("80 mm (48 col.)") },
              modifier = Modifier.testTag("printer_width_80"),
            )
          }
          Text("Codificación (tildes y ñ):", style = MaterialTheme.typography.labelMedium)
          Text(
            text = "Pulsa 'Imprimir ticket de prueba': probará PC850, PC858, W1252, UTF-8 y ASCII en el mismo papel para elegir la que mejor imprima.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            PrinterTextEncoding.entries.forEach { enc ->
              FilterChip(
                selected = printerEncoding == enc,
                onClick = { onSelectPrinterEncoding(enc) },
                label = { Text(enc.label, maxLines = 1, softWrap = false) },
                modifier = Modifier.testTag("printer_encoding_${enc.name.lowercase()}"),
              )
            }
          }
          val printers = bondedPrinters()
          if (printers.isEmpty()) {
            Text(
              text = "No hay dispositivos vinculados. Empareja la Mr Boss desde Ajustes > Bluetooth de Android.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            printers.forEach { (mac, name) ->
              OutlinedButton(
                onClick = { onSelectPrinter(mac) {} },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
              ) {
                Text(
                  text = if (mac == printerMac) "$name (seleccionada)" else name,
                  textAlign = TextAlign.Center,
                )
              }
            }
          }
          OutlinedButton(
            onClick = { onSelectPrinter(null) {} },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          ) {
            Text("Desvincular impresora", textAlign = TextAlign.Center)
          }
          Button(
            onClick = {
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
              ) {
                btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
              } else {
                showTestPreview = true
              }
            },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = !isBusy,
          ) {
            Text(
              text = "Imprimir ticket de prueba ($printerPaperWidthMm mm)",
              textAlign = TextAlign.Center,
            )
          }
        }
      }
    }

    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Información legal", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Nexo Contable — Software de gestión para pequeños negocios.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedButton(
            onClick = { legalTab = 0; showLegalDialog = true },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_about_button"),
          ) {
            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Sobre nosotros")
          }
          OutlinedButton(
            onClick = { legalTab = 1; showLegalDialog = true },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_privacy_button"),
          ) {
            Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Política de privacidad")
          }
          Text(
            text = "Contacto y soporte: +53 54344906",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }

  if (showPasswordDialog) {
    var currentPwd by remember { mutableStateOf("") }
    var newPwd by remember { mutableStateOf("") }
    var confirmPwd by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
      onDismissRequest = { showPasswordDialog = false },
      title = { Text("Cambiar Contraseña / PIN") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = currentPwd,
            onValueChange = { currentPwd = it; err = null },
            label = { Text("Contraseña actual") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = newPwd,
            onValueChange = { newPwd = it; err = null },
            label = { Text("Nueva contraseña / PIN (mín. 4)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = confirmPwd,
            onValueChange = { confirmPwd = it; err = null },
            label = { Text("Confirmar nueva contraseña") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (err != null) Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      },
      confirmButton = {
        Button(
          onClick = {
            when {
              newPwd.length < 4 -> err = "Mínimo 4 caracteres."
              newPwd != confirmPwd -> err = "Las nuevas contraseñas no coinciden."
              else -> onChangePassword(currentPwd, newPwd) { showPasswordDialog = false }
            }
          },
          enabled = !isBusy,
        ) { Text("Actualizar") }
      },
      dismissButton = { TextButton(onClick = { showPasswordDialog = false }) { Text("Cancelar") } },
    )
  }

  if (showCurrencyWarningDialog) {
    AlertDialog(
      onDismissRequest = { showCurrencyWarningDialog = false },
      icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = nexo.warning) },
      title = { Text("Cambio de Moneda Principal") },
      text = {
        Text(
          "Ya existen movimientos registrados en ${config.currencyCode}. Cambiar la moneda principal a ${selectedCurrency.code} NO realizará conversiones automáticas ni alterará los importes históricos; aplicará solo como moneda principal actual y en nuevas operaciones. ¿Deseas continuar?"
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showCurrencyWarningDialog = false
            onSaveSettings(
              businessName,
              ownerName,
              selectedCurrency.code,
              selectedCurrency.symbol,
              selectedDateFormat,
              reportHeader,
              reportFooter,
              valuationMethod,
            )
          },
          modifier = Modifier.testTag("confirm_currency_change_button"),
        ) {
          Text("Cambiar moneda")
        }
      },
      dismissButton = {
        TextButton(onClick = { showCurrencyWarningDialog = false }) { Text("Cancelar") }
      },
    )
  }

  if (showLegalDialog) {
    val legalTabs = listOf("Sobre nosotros", "Privacidad", "Derechos", "Uso", "Contacto")
    val legalText = when (legalTab) {
      0 -> LegalContent.ABOUT
      1 -> LegalContent.PRIVACY
      2 -> LegalContent.COPYRIGHT
      3 -> LegalContent.TERMS
      else -> LegalContent.CONTACT
    }
    AlertDialog(
      onDismissRequest = { showLegalDialog = false },
      icon = { Icon(Icons.Outlined.Info, contentDescription = null, tint = nexo.mediumBlue) },
      title = { Text("Nexo Contable — Información legal") },
      text = {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 260.dp, max = 440.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          ScrollableTabRow(selectedTabIndex = legalTab, edgePadding = 8.dp) {
            legalTabs.forEachIndexed { index, label ->
              Tab(
                selected = legalTab == index,
                onClick = { legalTab = index },
                text = { Text(label, maxLines = 1) },
              )
            }
          }
          Text(
            text = legalText,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f)
              .verticalScroll(rememberScrollState()),
          )
        }
      },
      confirmButton = { TextButton(onClick = { showLegalDialog = false }) { Text("Cerrar") } },
    )
  }

  if (showTestPreview) {
    AlertDialog(
      onDismissRequest = { showTestPreview = false },
      title = { Text("Ticket de prueba ($printerPaperWidthMm mm)") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "Se imprimirán líneas con PC850, PC858, W1252, UTF-8 y ASCII. Selecciona arriba la tabla donde 'áéíóú ñÑ' salgan nítidas.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = TicketPrinter.testPreview(config, printerPaperWidthMm),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
          )
        }
      },
      confirmButton = {
        TextButton(onClick = {
          showTestPreview = false
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
          ) {
            btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
          } else {
            onPrintTestTicket()
          }
        }) { Text("Imprimir") }
      },
      dismissButton = { TextButton(onClick = { showTestPreview = false }) { Text("Cancelar") } },
    )
  }
}

@Composable
private fun UsersManagementTab(
  state: NexoAppState,
  isBusy: Boolean,
  onCreateSeller: (displayName: String, username: String, password: String, onDone: () -> Unit) -> Unit,
  onSetUserActive: (userId: Long, active: Boolean) -> Unit,
  onResetUserPassword: (userId: Long, newPassword: String, onDone: () -> Unit) -> Unit,
) {
  val nexo = LocalNexoColors.current
  var showNewSellerDialog by remember { mutableStateOf(false) }
  var resetTarget by remember { mutableStateOf<com.example.data.local.UserAccountEntity?>(null) }

  LazyColumn(
    modifier = Modifier.fillMaxSize().testTag("mgmt_users_list"),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, nexo.cardBorder),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.PersonAdd, contentDescription = null, tint = nexo.mediumBlue)
            Spacer(Modifier.width(8.dp))
            Text("Cuentas de Vendedores", style = MaterialTheme.typography.titleMedium)
          }
          Text(
            text = "Los vendedores pueden abrir turno, vender, aplicar corte rápido, procesar devoluciones y registrar gastos del turno, sin ver costos, ganancias ni cerrar turno.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = { showNewSellerDialog = true },
            enabled = !isBusy && state.licenseStatus.canWrite,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("users_new_seller_button"),
          ) {
            Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Crear vendedor")
          }
        }
      }
    }

    state.users.forEach { user ->
      val isAdmin = user.role.equals("ADMIN", ignoreCase = true)
      item(key = user.id) {
        Card(
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, nexo.cardBorder),
          modifier = Modifier.testTag("user_card_${user.username}"),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = user.displayName,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "Usuario: ${user.username}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(
                  text = if (isAdmin) "Administrador" else "Vendedor",
                  color = if (isAdmin) Color(0xFF064E3B) else nexo.navy,
                  containerColor = if (isAdmin) nexo.profitContainer else Color(0xFFE0E7FF),
                )
                StatusPill(
                  text = if (user.isActive) "Activo" else "Inactivo",
                  color = if (user.isActive) nexo.profit else nexo.loss,
                  containerColor = if (user.isActive) nexo.profitContainer else nexo.lossContainer,
                )
              }
            }
            if (!isAdmin) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedButton(
                  onClick = { onSetUserActive(user.id, !user.isActive) },
                  enabled = !isBusy,
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("user_toggle_active_${user.username}"),
                ) {
                  Text(if (user.isActive) "Desactivar" else "Reactivar", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                  onClick = { resetTarget = user },
                  enabled = !isBusy,
                  modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("user_reset_password_${user.username}"),
                ) {
                  Text("Cambiar PIN", maxLines = 1, softWrap = false)
                }
              }
            }
          }
        }
      }
    }
  }

  if (showNewSellerDialog) {
    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
      onDismissRequest = { showNewSellerDialog = false },
      title = { Text("Crear Vendedor") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it; err = null },
            label = { Text("Nombre del vendedor") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("seller_display_name_input"),
          )
          OutlinedTextField(
            value = username,
            onValueChange = { username = it; err = null },
            label = { Text("Usuario de acceso") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("seller_username_input"),
          )
          OutlinedTextField(
            value = password,
            onValueChange = { password = it; err = null },
            label = { Text("Contraseña o PIN (mín. 4)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("seller_password_input"),
          )
          OutlinedTextField(
            value = confirmPassword,
            onValueChange = { confirmPassword = it; err = null },
            label = { Text("Confirmar contraseña o PIN") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("seller_confirm_password_input"),
          )
          if (err != null) {
            Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            when {
              displayName.isBlank() -> err = "Ingresa el nombre del vendedor."
              username.trim().length < 3 -> err = "El usuario debe tener al menos 3 caracteres."
              password.length < 4 -> err = "La contraseña o PIN debe tener al menos 4 caracteres."
              password != confirmPassword -> err = "Las contraseñas no coinciden."
              else -> onCreateSeller(displayName, username, password) { showNewSellerDialog = false }
            }
          },
          enabled = !isBusy,
          modifier = Modifier.testTag("seller_save_button"),
        ) { Text("Crear") }
      },
      dismissButton = { TextButton(onClick = { showNewSellerDialog = false }) { Text("Cancelar") } },
    )
  }

  resetTarget?.let { target ->
    var newPwd by remember(target.id) { mutableStateOf("") }
    var confirmPwd by remember(target.id) { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
      onDismissRequest = { resetTarget = null },
      title = { Text("Cambiar PIN: ${target.displayName}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = newPwd,
            onValueChange = { newPwd = it; err = null },
            label = { Text("Nueva contraseña / PIN (mín. 4)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("reset_password_input"),
          )
          OutlinedTextField(
            value = confirmPwd,
            onValueChange = { confirmPwd = it; err = null },
            label = { Text("Confirmar contraseña / PIN") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (err != null) {
            Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            when {
              newPwd.length < 4 -> err = "Mínimo 4 caracteres."
              newPwd != confirmPwd -> err = "Las contraseñas no coinciden."
              else -> onResetUserPassword(target.id, newPwd) { resetTarget = null }
            }
          },
          enabled = !isBusy,
          modifier = Modifier.testTag("reset_password_confirm_button"),
        ) { Text("Guardar") }
      },
      dismissButton = { TextButton(onClick = { resetTarget = null }) { Text("Cancelar") } },
    )
  }
}
