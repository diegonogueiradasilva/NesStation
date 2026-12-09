package com.nesstation.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// -----------------------------------------------------------------------------
// NesStation palette — derived from a soft pixel sky + grass + frosted glass.
// Inspired by Pico-8 / Analogue Pocket UI.
// -----------------------------------------------------------------------------

private val Sky = Color(0xFFB7D7F2)
private val SkyDeep = Color(0xFF8DB8E0)
private val Grass = Color(0xFF7BB36A)
private val GrassDeep = Color(0xFF4F8C4A)
private val Cloud = Color(0xFFF5F7FB)
private val Accent = Color(0xFFE74C3C)     // NES red
private val Accent2 = Color(0xFF8E44AD)    // NES purple
private val Surface = Color(0xFFF1F4FA)
private val OnSurface = Color(0xFF1E2A3A)

private val LightColors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD8D3),
    onPrimaryContainer = Color(0xFF410006),
    secondary = Accent2,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEADDFF),
    onSecondaryContainer = Color(0xFF21005D),
    background = Sky,
    onBackground = OnSurface,
    surface = Surface,
    onSurface = OnSurface,
    surfaceVariant = Color(0xFFE0E5EE),
    onSurfaceVariant = Color(0xFF404A5C),
    outline = Color(0xFF6E7585),
    error = Color(0xFFB3261E)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB4A9),
    onPrimary = Color(0xFF690002),
    primaryContainer = Color(0xFF930009),
    onPrimaryContainer = Color(0xFFFFDAD4),
    secondary = Color(0xFFCFBCFF),
    onSecondary = Color(0xFF371E73),
    background = Color(0xFF0F1622),
    onBackground = Color(0xFFE6EAF2),
    surface = Color(0xFF182030),
    onSurface = Color(0xFFE6EAF2),
    surfaceVariant = Color(0xFF222B3D),
    onSurfaceVariant = Color(0xFFC2C7D3),
    outline = Color(0xFF8C93A3),
    error = Color(0xFFFFB4AB)
)
// v6: AMOLED - preto puro (0xFF000000) em fundo e superficie. Textos em
// branco/cinza bem claro para manter contraste legivel; nada de cinza
// escuro sobre preto. Acentos mantidos, mas clareados para ler no preto.
private val AmoledColors = darkColorScheme(
    primary = Color(0xFFFFB4A9),
    onPrimary = Color(0xFF690002),
    primaryContainer = Color(0xFF930009),
    onPrimaryContainer = Color(0xFFFFDAD4),
    secondary = Color(0xFFCFBCFF),
    onSecondary = Color(0xFF371E73),
    secondaryContainer = Color(0xFF1E1B2E),
    onSecondaryContainer = Color(0xFFEADDFF),
    tertiary = Color(0xFF7DD8C3),
    onTertiary = Color(0xFF00382E),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF121212),
    onSurfaceVariant = Color(0xFFC9C9C9),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFF3A3A3A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFF2F2F2),
    inverseOnSurface = Color(0xFF000000),
    inversePrimary = Color(0xFFB3261E),
    scrim = Color(0xFF000000)
)

// v7: Moderno - visual novo escuro e moderno: fundo ardosia azulado,
// acentos ciano + violeta (em vez do vermelho NES do tema atual). Textos
// em branco/cinza bem claro, com contraste alto em todas as superficies.
private val ModernColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF082F49),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFFA78BFA),
    onSecondary = Color(0xFF2E1065),
    secondaryContainer = Color(0xFF3B2A6B),
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF022C22),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF131C2E),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF64748B),
    outlineVariant = Color(0xFF334155),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    inverseSurface = Color(0xFFF1F5F9),
    inverseOnSurface = Color(0xFF0B1220),
    inversePrimary = Color(0xFF0284C7),
    scrim = Color(0xFF000000)
)

// v7: Moderno AMOLED - os mesmos acentos modernos (ciano + violeta), mas
// com fundo e superficie em preto puro (0xFF000000), como o AMOLED da v6:
// economiza bateria em telas OLED e mantem os textos legiveis (branco e
// cinza bem claro, nada de cinza escuro sobre preto).
private val ModernAmoledColors = darkColorScheme(
    primary = Color(0xFF7DD3FC),
    onPrimary = Color(0xFF082F49),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFFC4B5FD),
    onSecondary = Color(0xFF2E1065),
    secondaryContainer = Color(0xFF1E1B2E),
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = Color(0xFF6EE7B7),
    onTertiary = Color(0xFF022C22),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF0A0A0A),
    onSurfaceVariant = Color(0xFFD4D4D4),
    outline = Color(0xFF8A8A8A),
    outlineVariant = Color(0xFF3A3A3A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFF5F5F5),
    inverseOnSurface = Color(0xFF000000),
    inversePrimary = Color(0xFF0284C7),
    scrim = Color(0xFF000000)
)

// Valores salvos em SettingsRepository.theme (system/light/dark/amoled).
object AppThemeMode {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
    const val AMOLED = "amoled"
    // v7: dois temas novos (mesmo padrao da v6: valor salvo em
    // SettingsRepository.theme e aplicado no app inteiro via NesTheme).
    const val MODERN = "modern"
    const val MODERN_AMOLED = "modern_amoled"
}


private val Pixel = FontFamily.Monospace

private val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.Bold, fontSize = 40.sp),
    titleLarge = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
    bodyLarge = TextStyle(fontFamily = Pixel, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = Pixel, fontSize = 14.sp),
    labelLarge = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontFamily = Pixel, fontSize = 12.sp)
)

@Composable
fun NesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoled: Boolean = false,
    themeMode: String? = null,
    content: @Composable () -> Unit
) {
    // v7: themeMode (valor salvo em SettingsRepository.theme) tem
    // prioridade; "system"/null/desconhecido cai no comportamento da v6
    // (parametros darkTheme/amoled calculados pelo chamador).
    val colors = when (themeMode) {
        AppThemeMode.MODERN -> ModernColors
        AppThemeMode.MODERN_AMOLED -> ModernAmoledColors
        AppThemeMode.AMOLED -> AmoledColors
        AppThemeMode.DARK -> DarkColors
        AppThemeMode.LIGHT -> LightColors
        else -> when {
            amoled -> AmoledColors
            darkTheme -> DarkColors
            else -> LightColors
        }
    }
    MaterialTheme(
        colorScheme = colors,
        typography = AppTypography,
        content = content
    )
}
