package com.loveyoursong.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Paleta do Love Your Song (mesma família visual do LRC Studio). */
object C {
    val Bg = Color(0xFF090E19)
    val BgDeep = Color(0xFF060A12)
    val Sidebar = Color(0xFF0B1220)
    val Surface = Color(0xFF111A2B)
    val SurfaceSoft = Color(0xFF0F1828)
    val SurfaceHover = Color(0xFF17243C)
    val Field = Color(0xFF0B1220)
    val Border = Color(0xFF1F2E46)
    val BorderStrong = Color(0xFF2E4262)
    val Text = Color(0xFFF5F1E8)
    val TextSoft = Color(0xFFC9D2E3)
    val Muted = Color(0xFF8A99B3)
    val Faint = Color(0xFF5F6F8C)
    val Accent = Color(0xFFFFB454)
    val AccentHover = Color(0xFFFFC372)
    val AccentPressed = Color(0xFFE39A3B)
    val AccentDeep = Color(0xFFF28B45)
    val AccentInk = Color(0xFF1B1305)
    val Mint = Color(0xFF5AD8B5)
    val MintSoft = Color(0xFF8FE8CE)
    val Danger = Color(0xFFFF7B7B)
    val Info = Color(0xFF7DB7FF)
}

val SerifFamily = FontFamily.Serif

val AppColors = darkColorScheme(
    primary = C.Accent,
    onPrimary = C.AccentInk,
    primaryContainer = C.AccentDeep,
    onPrimaryContainer = C.AccentInk,
    secondary = C.Mint,
    onSecondary = Color(0xFF06251D),
    background = C.Bg,
    onBackground = C.Text,
    surface = C.Surface,
    onSurface = C.Text,
    surfaceVariant = C.SurfaceSoft,
    onSurfaceVariant = C.TextSoft,
    outline = C.Border,
    outlineVariant = C.Border,
    error = C.Danger,
    onError = C.AccentInk,
    scrim = Color(0xCC03060C),
)

val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = SerifFamily, fontWeight = FontWeight.Bold, fontSize = 44.sp, color = C.Text),
    headlineLarge = TextStyle(fontFamily = SerifFamily, fontWeight = FontWeight.Bold, fontSize = 32.sp, color = C.Text),
    headlineMedium = TextStyle(fontFamily = SerifFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = C.Text),
    headlineSmall = TextStyle(fontFamily = SerifFamily, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = C.Text),
    titleLarge = TextStyle(fontFamily = SerifFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = C.Text),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = C.Text),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = C.Text),
    bodyLarge = TextStyle(fontSize = 15.sp, color = C.Text, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, color = C.TextSoft, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, color = C.Muted, lineHeight = 17.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = C.Text),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, color = C.TextSoft),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.4.sp, color = C.Muted),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColors,
        typography = AppTypography,
        content = content,
    )
}
