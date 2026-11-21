package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class NexoSemanticColors(
  val navy: Color,
  val mediumBlue: Color,
  val profit: Color,
  val profitContainer: Color,
  val loss: Color,
  val lossContainer: Color,
  val warning: Color,
  val warningContainer: Color,
  val cardBorder: Color,
)

val LocalNexoColors = staticCompositionLocalOf {
  NexoSemanticColors(
    navy = NavyDark,
    mediumBlue = MediumBlue,
    profit = ProfitGreen,
    profitContainer = ProfitGreenContainer,
    loss = LossRed,
    lossContainer = LossRedContainer,
    warning = WarningAmber,
    warningContainer = WarningAmberContainer,
    cardBorder = LightOutlineVariant,
  )
}

private val LightColorScheme = lightColorScheme(
  primary = MediumBlue,
  onPrimary = Color.White,
  primaryContainer = SkyBlueSoft,
  onPrimaryContainer = NavyDark,
  secondary = NavyDark,
  onSecondary = Color.White,
  secondaryContainer = LightSurfaceVariant,
  onSecondaryContainer = NavyDark,
  tertiary = ProfitGreen,
  onTertiary = Color.White,
  tertiaryContainer = ProfitGreenContainer,
  onTertiaryContainer = Color(0xFF064E3B),
  background = LightCanvas,
  onBackground = SlateTextPrimary,
  surface = LightCard,
  onSurface = SlateTextPrimary,
  surfaceVariant = LightSurfaceVariant,
  onSurfaceVariant = SlateTextSecondary,
  outline = LightOutline,
  outlineVariant = LightOutlineVariant,
  error = LossRed,
  onError = Color.White,
  errorContainer = LossRedContainer,
  onErrorContainer = Color(0xFF7F1D1D),
)

private val DarkColorScheme = darkColorScheme(
  primary = Color(0xFF60A5FA),
  onPrimary = NavyDeep,
  primaryContainer = Color(0xFF1E3A8A),
  onPrimaryContainer = SkyBlueSoft,
  secondary = Color(0xFF93C5FD),
  onSecondary = NavyDeep,
  secondaryContainer = DarkSurfaceVariant,
  onSecondaryContainer = DarkTextPrimary,
  tertiary = ProfitGreenDark,
  onTertiary = Color(0xFF022C22),
  tertiaryContainer = ProfitGreenContainerDark,
  onTertiaryContainer = ProfitGreenContainer,
  background = DarkCanvas,
  onBackground = DarkTextPrimary,
  surface = DarkCard,
  onSurface = DarkTextPrimary,
  surfaceVariant = DarkSurfaceVariant,
  onSurfaceVariant = DarkTextSecondary,
  outline = DarkOutline,
  outlineVariant = Color(0xFF243B53),
  error = LossRedDark,
  onError = Color(0xFF450A0A),
  errorContainer = LossRedContainerDark,
  onErrorContainer = LossRedContainer,
)

private val NexoShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp),
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(14.dp),
  large = RoundedCornerShape(18.dp),
  extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun NexoContableTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  val semanticColors = if (darkTheme) {
    NexoSemanticColors(
      navy = NavySurfaceDark,
      mediumBlue = Color(0xFF60A5FA),
      profit = ProfitGreenDark,
      profitContainer = ProfitGreenContainerDark,
      loss = LossRedDark,
      lossContainer = LossRedContainerDark,
      warning = WarningAmberDark,
      warningContainer = WarningAmberContainerDark,
      cardBorder = Color(0xFF243B53),
    )
  } else {
    NexoSemanticColors(
      navy = NavyDark,
      mediumBlue = MediumBlue,
      profit = ProfitGreen,
      profitContainer = ProfitGreenContainer,
      loss = LossRed,
      lossContainer = LossRedContainer,
      warning = WarningAmber,
      warningContainer = WarningAmberContainer,
      cardBorder = LightOutlineVariant,
    )
  }

  CompositionLocalProvider(LocalNexoColors provides semanticColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = NexoTypography,
      shapes = NexoShapes,
      content = content,
    )
  }
}
