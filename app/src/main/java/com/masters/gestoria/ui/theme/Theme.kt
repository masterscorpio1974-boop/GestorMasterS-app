package com.masters.gestoria.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// GestorIA by MASTER S — tema rojo oscuro, como el Gestor Rojo original.
// Fase 2 Parte 1: siempre oscuro, nada de rosa pálido.
private val Rojo = Color(0xFFE53935)
private val RojoBrillante = Color(0xFFFF5252)
private val RojoOscuro = Color(0xFF7F0013)
private val RojoContenedor = Color(0xFF4A0000)
private val Fondo = Color(0xFF0A0A0A)
private val Superficie = Color(0xFF141414)
private val SuperficieVariante = Color(0xFF1F1F1F)

private val DarkColors = darkColorScheme(
    primary = Rojo,
    onPrimary = Color.White,
    primaryContainer = RojoContenedor,
    onPrimaryContainer = Color(0xFFFFCDD2),
    secondary = RojoBrillante,
    onSecondary = Color.Black,
    secondaryContainer = RojoOscuro,
    onSecondaryContainer = Color(0xFFFFCDD2),
    background = Fondo,
    onBackground = Color.White,
    surface = Superficie,
    onSurface = Color.White,
    surfaceVariant = SuperficieVariante,
    onSurfaceVariant = Color(0xFFE0E0E0),
    error = Color(0xFFFF5252)
)

@Composable
fun GestorIATheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content
    )
}
