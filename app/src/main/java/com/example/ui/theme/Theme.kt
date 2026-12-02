package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VaultDarkColorScheme = darkColorScheme(
    primary = EmeraldCipher,
    onPrimary = VaultObsidian,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldGlow,
    secondary = CyberCyan,
    onSecondary = VaultObsidian,
    secondaryContainer = CyberCyanContainer,
    onSecondaryContainer = CyberCyan,
    tertiary = AmberAlert,
    onTertiary = VaultObsidian,
    tertiaryContainer = AmberAlertContainer,
    onTertiaryContainer = AmberAlert,
    error = CrimsonBurn,
    onError = VaultTextPrimary,
    errorContainer = CrimsonBurnContainer,
    onErrorContainer = CrimsonBurn,
    background = VaultObsidian,
    onBackground = VaultTextPrimary,
    surface = VaultCharcoal,
    onSurface = VaultTextPrimary,
    surfaceVariant = VaultSlate,
    onSurfaceVariant = VaultTextSecondary,
    surfaceContainerLowest = VaultObsidian,
    surfaceContainerLow = VaultCharcoal,
    surfaceContainer = VaultSlate,
    surfaceContainerHigh = VaultSlateElevated,
    outline = VaultBorder,
    outlineVariant = VaultSlateElevated
)

private val VaultShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CipherLinkTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VaultDarkColorScheme,
        typography = CipherLinkTypography,
        shapes = VaultShapes,
        content = content
    )
}
