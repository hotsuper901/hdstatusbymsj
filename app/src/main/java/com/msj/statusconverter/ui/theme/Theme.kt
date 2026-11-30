package com.msj.statusconverter.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// M.S.J Status Converter palette — WhatsApp-flavoured dark.
val WhatsAppGreen = Color(0xFF25D366)
val TealDark = Color(0xFF075E54)
val MintAccent = Color(0xFF34D399)
val InkBackground = Color(0xFF0B1220)
val PanelSurface = Color(0xFF141C2B)
val PanelSurfaceHigh = Color(0xFF1C2740)
val OutlineDim = Color(0xFF33415E)

private val DarkColors = darkColorScheme(
    primary = WhatsAppGreen,
    onPrimary = Color(0xFF052E1D),
    primaryContainer = Color(0xFF0B3D28),
    onPrimaryContainer = Color(0xFFA9F5CE),
    secondary = MintAccent,
    onSecondary = Color(0xFF052E1D),
    secondaryContainer = Color(0xFF123B33),
    onSecondaryContainer = Color(0xFFB4F0DC),
    background = InkBackground,
    onBackground = Color(0xFFE6EDF5),
    surface = PanelSurface,
    onSurface = Color(0xFFE6EDF5),
    surfaceVariant = PanelSurfaceHigh,
    onSurfaceVariant = Color(0xFF9BA8BC),
    outline = OutlineDim,
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0005),
    errorContainer = Color(0xFF3A1018),
    onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun MsjTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content,
    )
}
