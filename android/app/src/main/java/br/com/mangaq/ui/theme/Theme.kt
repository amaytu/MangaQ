package br.com.mangaq.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import br.com.mangaq.R

/**
 * Identidade visual do Tana (棚, "estante").
 * Livraria de quadrinhos independente à noite: fundos de nanquim e carvão quente,
 * texto cor de papel e um único destaque em azul. Sem laranja, sem neon, sem preto puro.
 */
object AppColors {
    /** Nanquim — fundo de todas as telas. */
    val Background = Color(0xFF14171E)
    /** Carvão — cards, barras e folhas. */
    val Surface = Color(0xFF212733)
    /** Carvão claro — chips, campos e placeholders de capa. */
    val SurfaceHigh = Color(0xFF2A3140)
    val Border = Color(0xFF303849)
    /** Papel — texto principal (nunca branco puro). */
    val Text = Color(0xFFE9E4DE)
    val TextMuted = Color(0xFFADA8A1)
    val TextFaint = Color(0xFF858079)
    /** Azul Tana — único destaque (botões, seleção, progresso). */
    val Accent = Color(0xFF5B7BF6)
    /** Texto sobre o azul: nanquim (contraste 5:1). */
    val OnAccent = Color(0xFF14171E)
    /** Fundo do leitor: quase preto, nunca #000000. */
    val ReaderBackground = Color(0xFF0E1015)
    val Error = Color(0xFFE5867E)
}

/** Plus Jakarta Sans — títulos e marca. */
val Jakarta = FontFamily(
    Font(R.font.jakarta_semibold, FontWeight.SemiBold),
    Font(R.font.jakarta_bold, FontWeight.Bold),
    Font(R.font.jakarta_extrabold, FontWeight.ExtraBold),
)

/** Inter — textos e interface. */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

/** Space Mono — números: capítulos, páginas, contadores, datas. */
val SpaceMono = FontFamily(
    Font(R.font.spacemono_regular, FontWeight.Normal),
    Font(R.font.spacemono_bold, FontWeight.Bold),
)

/** Estilos extras fora da escala do Material. */
object AppType {
    val mono = TextStyle(fontFamily = SpaceMono, fontSize = 12.sp, letterSpacing = 0.sp)
    val monoSmall = TextStyle(fontFamily = SpaceMono, fontSize = 11.sp, letterSpacing = 0.sp)
    val monoLarge = TextStyle(fontFamily = SpaceMono, fontWeight = FontWeight.Bold, fontSize = 20.sp)
    val brand = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = (-0.5).sp)
}

private val colors = darkColorScheme(
    primary = AppColors.Accent,
    onPrimary = AppColors.OnAccent,
    primaryContainer = AppColors.Accent.copy(alpha = 0.18f),
    onPrimaryContainer = AppColors.Text,
    secondary = AppColors.Accent,
    onSecondary = AppColors.OnAccent,
    secondaryContainer = AppColors.SurfaceHigh,
    onSecondaryContainer = AppColors.Text,
    background = AppColors.Background,
    onBackground = AppColors.Text,
    surface = AppColors.Background,
    onSurface = AppColors.Text,
    surfaceVariant = AppColors.SurfaceHigh,
    onSurfaceVariant = AppColors.TextMuted,
    surfaceContainer = AppColors.Surface,
    surfaceContainerHigh = AppColors.Surface,
    surfaceContainerHighest = AppColors.SurfaceHigh,
    surfaceContainerLow = AppColors.Surface,
    outline = AppColors.Border,
    outlineVariant = AppColors.Border,
    error = AppColors.Error,
)

private val typography = Typography(
    displaySmall = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleLarge = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Bold, fontSize = 17.sp),
    titleSmall = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    bodyLarge = TextStyle(fontFamily = Inter, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Inter, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Inter, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
)

@Composable
fun MangaQTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
