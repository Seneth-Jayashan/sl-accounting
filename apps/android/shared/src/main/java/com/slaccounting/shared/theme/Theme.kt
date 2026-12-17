package com.slaccounting.shared.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val PrussianBlue = Color(0xFF0B2540)
val CeruleanBlue = Color(0xFF1E6B9E)
val AliceBlue = Color(0xFFF1F5F9)
val JasmineGold = Color(0xFFFACC15)
val EmeraldSuccess = Color(0xFF10B981)
val RoseError = Color(0xFFE11D48)

private val LightColors = lightColorScheme(
    primary = PrussianBlue,
    onPrimary = Color.White,
    secondary = CeruleanBlue,
    onSecondary = Color.White,
    tertiary = JasmineGold,
    background = Color(0xFFF8FAFC),
    onBackground = PrussianBlue,
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = AliceBlue,
    error = RoseError
)

@Composable
fun SLAccountingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}

