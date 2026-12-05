package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ValoriaColorScheme = darkColorScheme(
    primary = ValoriaTurquoise,
    secondary = ValoriaMeadowGreen,
    tertiary = ValoriaSunGold,
    background = ValoriaDeepTeal,
    surface = ValoriaAzure,
    onPrimary = ValoriaCreamText,
    onBackground = ValoriaCreamText,
    onSurface = ValoriaCreamText,
)

@Composable
fun ValoriaTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = ValoriaColorScheme,
        typography = Typography,
        content = content,
    )
}
