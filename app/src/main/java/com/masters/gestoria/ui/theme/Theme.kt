package com.masters.gestoria.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// GestorIA by MASTER S — tema rojo, como el Gestor Rojo original.
private val Rojo = Color(0xFFB00020)
private val RojoOscuro = Color(0xFF7F0013)
private val RojoClaro = Color(0xFFFFEBEE)

private val LightColors = lightColorScheme(
    primary = Rojo,
    onPrimary = Color.White,
    primaryContainer = RojoClaro,
    onPrimaryContainer = RojoOscuro,
    secondary = RojoOscuro,
    background = Color.White,
    surface = Color.White
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFF8A80),
    onPrimary = RojoOscuro,
    primaryContainer = RojoOscuro,
    onPrimaryContainer = RojoClaro,
    secondary = Color(0xFFFF8A80)
)

@Composable
fun GestorIATheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}
