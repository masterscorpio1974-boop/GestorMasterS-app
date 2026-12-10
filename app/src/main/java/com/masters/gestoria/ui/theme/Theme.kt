package com.masters.gestoria.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// GestorIA by MASTER S — tema oscuro rojo/negro, como el Gestor Rojo
// original. La Fase 1 quedó pálida (tema claro); en la Fase 2 la app es
// oscura siempre: fondo negro, acentos rojos, texto blanco.
private val Rojo = Color(0xFFE10600)
private val RojoClaro = Color(0xFFFF6B5E)
private val RojoOscuro = Color(0xFF7F0013)
private val Negro = Color(0xFF0B0B0D)
private val Superficie = Color(0xFF16161A)
private val SuperficieVariante = Color(0xFF232328)
private val Blanco = Color(0xFFF5F5F5)
private val GrisTexto = Color(0xFFBDBDC2)

private val GestorColors = darkColorScheme(
    primary = Rojo,
    onPrimary = Color.White,
    primaryContainer = RojoOscuro,
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = RojoClaro,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF3D0A08),
    onSecondaryContainer = RojoClaro,
    tertiary = RojoClaro,
    background = Negro,
    onBackground = Blanco,
    surface = Superficie,
    onSurface = Blanco,
    surfaceVariant = SuperficieVariante,
    onSurfaceVariant = GrisTexto,
    error = Color(0xFFFF5252),
    onError = Color.White,
    outline = Color(0xFF4A4A52)
)

@Composable
fun GestorIATheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GestorColors,
        content = content
    )
}
