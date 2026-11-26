package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.Formatters
import com.example.core.SUPPORTED_CURRENCIES
import com.example.ui.AuthGateState
import com.example.ui.components.NexoLogoImage
import com.example.ui.theme.LocalNexoColors
import com.example.ui.theme.MediumBlue
import com.example.ui.theme.NavyDark

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
  authState: AuthGateState,
  isBusy: Boolean,
  onSetupBusiness: (
    businessName: String,
    ownerName: String,
    username: String,
    password: String,
    currencyCode: String,
    currencySymbol: String,
    initialCashCents: Long,
  ) -> Unit,
  onLogin: (username: String, password: String) -> Unit,
) {
  val nexo = LocalNexoColors.current
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.verticalGradient(
          colors = listOf(NavyDark, Color(0xFF14365C), MaterialTheme.colorScheme.background),
          startY = 0f,
          endY = 720f,
        )
      )
      .imePadding(),
    contentAlignment = Alignment.Center,
  ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 520.dp)
          .verticalScroll(rememberScrollState())
          .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Spacer(Modifier.height(12.dp))
        NexoLogoImage(size = 76.dp)
        Spacer(Modifier.height(12.dp))
        Text(
          text = "Nexo Contable",
          style = MaterialTheme.typography.headlineMedium,
          color = Color.White,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "Control claro para tu negocio",
          style = MaterialTheme.typography.bodyMedium,
          color = Color(0xFFCBD5E1),
        )
        Spacer(Modifier.height(20.dp))

        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        ) {
          Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            when (authState) {
              AuthGateState.NeedsSetup -> {
                var businessName by remember { mutableStateOf("") }
                var ownerName by remember { mutableStateOf("") }
                var username by remember { mutableStateOf("admin") }
                var password by remember { mutableStateOf("") }
                var confirmPassword by remember { mutableStateOf("") }
                var initialCash by remember { mutableStateOf("0.00") }
                var showPassword by remember { mutableStateOf(false) }
                var selectedCurrency by remember { mutableStateOf(SUPPORTED_CURRENCIES.first()) }
                var currencyExpanded by remember { mutableStateOf(false) }
                var localError by remember { mutableStateOf<String?>(null) }

                Text(
                  text = "Configuración Inicial del Negocio",
                  style = MaterialTheme.typography.titleLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "Todos tus datos se guardarán de forma privada y 100% sin conexión en este dispositivo.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                  value = businessName,
                  onValueChange = { businessName = it; localError = null },
                  label = { Text("Nombre del negocio") },
                  leadingIcon = { Icon(Icons.Outlined.Storefront, contentDescription = null) },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("setup_business_name"),
                )

                OutlinedTextField(
                  value = ownerName,
                  onValueChange = { ownerName = it; localError = null },
                  label = { Text("Nombre del propietario / administrador") },
                  leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("setup_owner_name"),
                )

                OutlinedTextField(
                  value = username,
                  onValueChange = { username = it; localError = null },
                  label = { Text("Usuario administrador") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("setup_username"),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  ExposedDropdownMenuBox(
                    expanded = currencyExpanded,
                    onExpandedChange = { currencyExpanded = !currencyExpanded },
                    modifier = Modifier.weight(1.35f),
                  ) {
                    OutlinedTextField(
                      value = selectedCurrency.label,
                      onValueChange = {},
                      readOnly = true,
                      label = { Text("Moneda") },
                      trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = currencyExpanded) },
                      modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth(),
                    )
                    ExposedDropdownMenu(
                      expanded = currencyExpanded,
                      onDismissRequest = { currencyExpanded = false },
                    ) {
                      SUPPORTED_CURRENCIES.forEach { option ->
                        DropdownMenuItem(
                          text = { Text(option.label) },
                          onClick = {
                            selectedCurrency = option
                            currencyExpanded = false
                          },
                        )
                      }
                    }
                  }

                  OutlinedTextField(
                    value = initialCash,
                    onValueChange = { initialCash = it; localError = null },
                    label = { Text("Caja inicial") },
                    prefix = { Text(selectedCurrency.symbol) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("setup_initial_cash"),
                  )
                }

                OutlinedTextField(
                  value = password,
                  onValueChange = { password = it; localError = null },
                  label = { Text("Contraseña o PIN (mín. 4 caracteres)") },
                  leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                  trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                      Icon(
                        if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = "Mostrar contraseña",
                      )
                    }
                  },
                  visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("setup_password"),
                )

                OutlinedTextField(
                  value = confirmPassword,
                  onValueChange = { confirmPassword = it; localError = null },
                  label = { Text("Confirmar contraseña o PIN") },
                  leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                  visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("setup_confirm_password"),
                )

                if (localError != null) {
                  Text(
                    text = localError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                  )
                }

                Button(
                  onClick = {
                    val cashCents = Formatters.parseMoneyToCents(initialCash)
                    when {
                      businessName.isBlank() -> localError = "Ingresa el nombre del negocio."
                      ownerName.isBlank() -> localError = "Ingresa el propietario."
                      username.trim().length < 3 -> localError = "Usuario mínimo de 3 caracteres."
                      password.length < 4 -> localError = "Contraseña o PIN mínimo de 4 caracteres."
                      password != confirmPassword -> localError = "Las contraseñas no coinciden."
                      cashCents == null || cashCents < 0L -> localError = "Saldo inicial de caja inválido."
                      else -> onSetupBusiness(
                        businessName,
                        ownerName,
                        username,
                        password,
                        selectedCurrency.code,
                        selectedCurrency.symbol,
                        cashCents,
                      )
                    }
                  },
                  enabled = !isBusy,
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("setup_submit_button"),
                ) {
                  Text("Crear negocio y acceder")
                }
              }

              is AuthGateState.NeedsLogin -> {
                var username by remember(authState.usernameHint) { mutableStateOf(authState.usernameHint) }
                var password by remember { mutableStateOf("") }
                var showPassword by remember { mutableStateOf(false) }

                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(Icons.Outlined.Storefront, contentDescription = null, tint = MediumBlue)
                    Spacer(Modifier.width(10.dp))
                    Column {
                      Text(
                        text = authState.businessName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                      )
                      Text(
                        text = "Administrador: ${authState.ownerName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }

                Text(
                  text = "Inicio de Sesión Local",
                  style = MaterialTheme.typography.titleLarge,
                )

                OutlinedTextField(
                  value = username,
                  onValueChange = { username = it },
                  label = { Text("Usuario administrador") },
                  leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("login_username"),
                )

                OutlinedTextField(
                  value = password,
                  onValueChange = { password = it },
                  label = { Text("Contraseña o PIN") },
                  leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                  trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                      Icon(
                        if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = "Mostrar contraseña",
                      )
                    }
                  },
                  visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth().testTag("login_password"),
                )

                Button(
                  onClick = { onLogin(username, password) },
                  enabled = !isBusy,
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("login_submit_button"),
                ) {
                  Text("Iniciar sesión")
                }
              }

              else -> Unit
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = null,
                tint = nexo.profit,
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = "100% sin conexión • Cifrado PBKDF2 local",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
}
