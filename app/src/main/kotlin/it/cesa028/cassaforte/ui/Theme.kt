package it.cesa028.cassaforte.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

/** Design token in stile iOS: sfondo raggruppato, celle bianche/grafite, blu di sistema. I testi secondari e gli accenti
 *  sono un filo più scuri di quelli di Apple per restare sopra il contrasto 4.5:1. */
data class Tokens(
    val dark: Boolean,
    val bg: Color, val surf: Color, val surf2: Color, val surf3: Color, val border: Color,
    val text: Color, val text2: Color, val muted: Color,
    val accent: Color, val onAccent: Color, val accentText: Color, val accentSoft: Color,
    val ok: Color, val err: Color, val warn: Color, val errBg: Color, val warnBg: Color,
    val fill: Color, val bar: Color, val tabIdle: Color,
    // vetro: tinta delle superfici e della barra, bagliore interno, bordo di luce (chiaro / spento / chiaro)
    val glassTint: Color, val barGlass: Color, val glassGlow: Color, val rimHi: Color, val rimLo: Color, val rimHi2: Color,
)

val LightTokens = Tokens(
    dark = false, bg = Color(0xFFF2F2F7), surf = Color(0xFFFFFFFF), surf2 = Color(0xFFF2F2F7), surf3 = Color(0xFFE5E5EA), border = Color(0xFFD8D8DC),
    text = Color(0xFF000000), text2 = Color(0xFF3A3A3C), muted = Color(0xFF6C6C70),
    accent = Color(0xFF007AFF), onAccent = Color.White, accentText = Color(0xFF0066D6), accentSoft = Color(0x1F007AFF),
    ok = Color(0xFF1F7A3A), err = Color(0xFFD70015), warn = Color(0xFFB25000), errBg = Color(0xFFFFEDEE), warnBg = Color(0x1AB25000),
    fill = Color(0xFFE3E3E8), bar = Color(0xF7F9F9F9), tabIdle = Color(0xFF6E6E73),
    glassTint = Color(0xB3FFFFFF), barGlass = Color(0xB8F9F9FB), glassGlow = Color(0x8CFFFFFF),
    rimHi = Color(0xFFFFFFFF), rimLo = Color(0x12000000), rimHi2 = Color(0xCCFFFFFF),
)

val DarkTokens = Tokens(
    dark = true, bg = Color(0xFF121214), surf = Color(0xFF212124), surf2 = Color(0xFF2C2C2E), surf3 = Color(0xFF3A3A3C), border = Color(0xFF38383A),
    text = Color(0xFFFFFFFF), text2 = Color(0xFFD1D1D6), muted = Color(0xFF98989F),
    accent = Color(0xFF0A84FF), onAccent = Color.White, accentText = Color(0xFF4DA3FF), accentSoft = Color(0x330A84FF),
    ok = Color(0xFF30D158), err = Color(0xFFFF453A), warn = Color(0xFFFF9F0A), errBg = Color(0xFF3B1F21), warnBg = Color(0x1AFF9F0A),
    fill = Color(0xFF232326), bar = Color(0xF71A1A1D), tabIdle = Color(0xFF8D8D93),
    glassTint = Color(0x14FFFFFF), barGlass = Color(0xB31C1C1F), glassGlow = Color(0x10FFFFFF),
    rimHi = Color(0x4DFFFFFF), rimLo = Color(0x0AFFFFFF), rimHi2 = Color(0x29FFFFFF),
)

val LocalTokens = staticCompositionLocalOf { LightTokens }
val T: Tokens @Composable get() = LocalTokens.current

// Spaziature su griglia da 4 dp, raggi coerenti
object Sp { val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp; val s5 = 20.dp; val s6 = 24.dp }
object Rad { val sm = 8.dp; val md = 12.dp; val lg = 16.dp; val card = 16.dp }

private val Sans = FontFamily.SansSerif
val Mono = FontFamily.Monospace

// Scala tipografica di iOS: titolo grande 34, titolo 28, intestazione 17, corpo 17, sottotitolo 15, nota 13
private val Type = Typography(
    headlineLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 41.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontSize = 17.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 10.sp),
)

@Composable
fun CassaforteTheme(pref: String, content: @Composable () -> Unit) {
    val dark = when (pref) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val t = if (dark) DarkTokens else LightTokens
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = t.accent, onPrimary = t.onAccent, background = t.bg, onBackground = t.text,
        surface = t.surf, onSurface = t.text, surfaceVariant = t.surf2, onSurfaceVariant = t.muted,
        outline = t.border, outlineVariant = t.border, error = t.err, onError = Color.White,
        secondaryContainer = t.accentSoft, onSecondaryContainer = t.accentText,
        surfaceContainer = t.surf, surfaceContainerHigh = t.surf, surfaceContainerHighest = t.surf2,
        surfaceContainerLow = t.surf, surfaceContainerLowest = t.bg, inverseSurface = t.surf3, inverseOnSurface = t.text,
    )
    CompositionLocalProvider(LocalTokens provides t) {
        MaterialTheme(colorScheme = scheme, typography = Type,
            shapes = Shapes(small = RoundedCornerShape(Rad.sm), medium = RoundedCornerShape(Rad.md), large = RoundedCornerShape(Rad.lg)),
            content = content)
    }
}
