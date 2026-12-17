package com.slaccounting.shared.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val PrussianBlue = Color(0xFF0B2540)
val PrussianLight = Color(0xFF163A5F)
val CeruleanBlue = Color(0xFF1E6B9E)
val SkyAccent = Color(0xFF0EA5E9)
val AliceBlue = Color(0xFFEFF6FF)
val SurfaceBg = Color(0xFFF4F7FB)
val CardBorder = Color(0xFFE2E8F0)
val TextMuted = Color(0xFF64748B)
val JasmineGold = Color(0xFFFACC15)
val EmeraldSuccess = Color(0xFF10B981)
val AmberWarn = Color(0xFFF59E0B)
val RoseError = Color(0xFFE11D48)

private val LightColors = lightColorScheme(
    primary = PrussianBlue,
    onPrimary = Color.White,
    secondary = CeruleanBlue,
    onSecondary = Color.White,
    tertiary = JasmineGold,
    background = SurfaceBg,
    onBackground = PrussianBlue,
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = AliceBlue,
    onSurfaceVariant = TextMuted,
    outline = CardBorder,
    error = RoseError
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp)
)

@Composable
fun SLAccountingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = AppTypography,
        content = content
    )
}
