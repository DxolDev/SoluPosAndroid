package com.solupos.consultor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme(
    primary = Blue800,
    onPrimary = White,
    primaryContainer = Blue100,
    onPrimaryContainer = Blue900,
)

/** Siempre en modo claro: el quiosco debe verse igual en cualquier equipo. */
@Composable
fun ConsultorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = Typography,
        content = content
    )
}
