package com.navigationlocker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Identidad "calma y control". No usamos los colores dinámicos del teléfono (Material You):
 * cambiarían el significado de los estados (verde = protegido, ámbar = pendiente, rojo = fallo).
 * Contrastes comprobados sobre su fondo: texto secundario ≥ 4.5:1, colores de estado ≥ 4.5:1.
 */

private object Brand {
    val Background = Color(0xFFF4F7FA)
    val Surface = Color(0xFFFFFFFF)
    val Text = Color(0xFF15263B)
    val TextSecondary = Color(0xFF526174)
    val Navy = Color(0xFF18324B)
    val Teal = Color(0xFF087E78)
    val Amber = Color(0xFF9A5B00)
    val Red = Color(0xFFB42318)
    val Border = Color(0xFFDCE4EC)

    // Tema oscuro: superficies azul carbón, acentos aclarados para mantener el contraste.
    val DarkBackground = Color(0xFF0E1822)
    val DarkSurface = Color(0xFF15222F)
    val DarkSurfaceHigh = Color(0xFF1C2B3A)
    val DarkText = Color(0xFFE6EDF4)
    val DarkTextSecondary = Color(0xFFA9B6C5)
    val DarkNavy = Color(0xFFA9C7E6)
    val DarkTeal = Color(0xFF5CCFC5)
    val DarkAmber = Color(0xFFE8B04F)
    val DarkRed = Color(0xFFFF9B8F)
    val DarkBorder = Color(0xFF2B3B4E)
}

private val LightScheme: ColorScheme = lightColorScheme(
    primary = Brand.Navy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6F0),
    onPrimaryContainer = Color(0xFF0E1F30),
    secondary = Brand.Teal,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDF1EF),
    onSecondaryContainer = Color(0xFF04403C),
    tertiary = Brand.Amber,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCEFD9),
    onTertiaryContainer = Color(0xFF5A3500),
    error = Brand.Red,
    onError = Color.White,
    errorContainer = Color(0xFFFDE8E6),
    onErrorContainer = Color(0xFF7A140C),
    background = Brand.Background,
    onBackground = Brand.Text,
    surface = Brand.Surface,
    onSurface = Brand.Text,
    surfaceVariant = Color(0xFFE8EDF2),
    onSurfaceVariant = Brand.TextSecondary,
    surfaceTint = Brand.Navy,
    outline = Color(0xFF7D8A99),
    outlineVariant = Brand.Border,
    surfaceBright = Brand.Surface,
    surfaceDim = Color(0xFFE3E9EF),
    surfaceContainerLowest = Brand.Surface,
    surfaceContainerLow = Color(0xFFF9FBFC),
    surfaceContainer = Brand.Background,
    surfaceContainerHigh = Color(0xFFEDF1F5),
    surfaceContainerHighest = Color(0xFFE8EDF2),
)

private val DarkScheme: ColorScheme = darkColorScheme(
    primary = Brand.DarkNavy,
    onPrimary = Color(0xFF0E2236),
    primaryContainer = Color(0xFF233A52),
    onPrimaryContainer = Color(0xFFD6E4F2),
    secondary = Brand.DarkTeal,
    onSecondary = Color(0xFF00302D),
    secondaryContainer = Color(0xFF0F3D3A),
    onSecondaryContainer = Color(0xFFB7EEE8),
    tertiary = Brand.DarkAmber,
    onTertiary = Color(0xFF3A2400),
    tertiaryContainer = Color(0xFF3D2A08),
    onTertiaryContainer = Color(0xFFF7D9A6),
    error = Brand.DarkRed,
    onError = Color(0xFF5C0D07),
    errorContainer = Color(0xFF4A1612),
    onErrorContainer = Color(0xFFFFDAD5),
    background = Brand.DarkBackground,
    onBackground = Brand.DarkText,
    surface = Brand.DarkSurface,
    onSurface = Brand.DarkText,
    surfaceVariant = Brand.DarkSurfaceHigh,
    onSurfaceVariant = Brand.DarkTextSecondary,
    surfaceTint = Brand.DarkNavy,
    outline = Color(0xFF7A8899),
    outlineVariant = Brand.DarkBorder,
    surfaceBright = Color(0xFF243444),
    surfaceDim = Brand.DarkBackground,
    surfaceContainerLowest = Color(0xFF0A131C),
    surfaceContainerLow = Brand.DarkSurface,
    surfaceContainer = Brand.DarkSurface,
    surfaceContainerHigh = Brand.DarkSurfaceHigh,
    surfaceContainerHighest = Color(0xFF243444),
)

/** Colores con significado. Siempre se acompañan de texto e icono: nunca son la única señal. */
@Immutable
data class StatusTone(val accent: Color, val container: Color, val onContainer: Color)

@Immutable
data class StatusColors(
    /** Protección lista o activa. */
    val ok: StatusTone,
    /** Pendiente o en comprobación. */
    val pending: StatusTone,
    /** Fallo real que deja el bloqueo inoperante, o emergencia. */
    val error: StatusTone,
    /** Informativo / desactivado. */
    val neutral: StatusTone,
)

private val LightStatus = StatusColors(
    ok = StatusTone(Brand.Teal, Color(0xFFE2F3F1), Color(0xFF04403C)),
    pending = StatusTone(Brand.Amber, Color(0xFFFCF0DC), Color(0xFF5A3500)),
    error = StatusTone(Brand.Red, Color(0xFFFDE8E6), Color(0xFF7A140C)),
    neutral = StatusTone(Brand.Navy, Color(0xFFE6ECF2), Color(0xFF15263B)),
)

private val DarkStatus = StatusColors(
    ok = StatusTone(Brand.DarkTeal, Color(0xFF0F3936), Color(0xFFB7EEE8)),
    pending = StatusTone(Brand.DarkAmber, Color(0xFF3A2908), Color(0xFFF7D9A6)),
    error = StatusTone(Brand.DarkRed, Color(0xFF4A1612), Color(0xFFFFDAD5)),
    neutral = StatusTone(Brand.DarkNavy, Color(0xFF1F3044), Color(0xFFD6E4F2)),
)

private val LocalStatusColors = staticCompositionLocalOf { LightStatus }

object AppTheme {
    val status: StatusColors
        @Composable @ReadOnlyComposable get() = LocalStatusColors.current
}

@Composable
fun NavigationLockerTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalStatusColors provides if (darkTheme) DarkStatus else LightStatus) {
        MaterialTheme(colorScheme = if (darkTheme) DarkScheme else LightScheme, content = content)
    }
}
