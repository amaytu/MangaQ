package br.com.scanbr.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ScanColors {
    val Background = Color(0xFF0F1115)
    val Surface = Color(0xFF181B21)
    val SurfaceHigh = Color(0xFF22262E)
    val Border = Color(0xFF262A33)
    val Text = Color(0xFFECEDEF)
    val TextMuted = Color(0xFFA3A8B2)
    val TextFaint = Color(0xFF7D838E)
    val Accent = Color(0xFFFF7A45)
    val OnAccent = Color(0xFF1A0E08)
}

private val colors = darkColorScheme(
    primary = ScanColors.Accent,
    onPrimary = ScanColors.OnAccent,
    background = ScanColors.Background,
    onBackground = ScanColors.Text,
    surface = ScanColors.Surface,
    onSurface = ScanColors.Text,
    surfaceVariant = ScanColors.SurfaceHigh,
    onSurfaceVariant = ScanColors.TextMuted,
    outline = ScanColors.Border,
    secondaryContainer = ScanColors.SurfaceHigh,
    onSecondaryContainer = ScanColors.Text,
)

private val typography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun ScanTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
