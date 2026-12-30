package com.mustafadroid.app.ui

import android.graphics.Color.TRANSPARENT
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mustafadroid.app.R
import com.mustafadroid.app.core.Kind
import com.mustafadroid.app.engine.Engine

/** Hat haritası renkleri. Sarı lamba yalnız "açık", "seçili" ve "çalışıyor" demektir. */
class Palette(
    val ground: Color, val surface: Color, val sunken: Color, val ink: Color, val muted: Color, val off: Color,
    /** Üst tabela; iki temada da koyudur. */
    val panel: Color, val onPanel: Color, val onPanelMuted: Color,
    val lamp: Color, val onLamp: Color,
    val trigger: Color, val constraint: Color, val action: Color, val element: Color, val onKind: Color, val error: Color,
)

private val light = Palette(
    ground = Color(0xFFECE9F4), surface = Color(0xFFFFFFFF), sunken = Color(0xFFDED9EB), ink = Color(0xFF2A1F3D), muted = Color(0xFF675C7C), off = Color(0xFFB4ABC8),
    panel = Color(0xFF2A1F3D), onPanel = Color(0xFFF6F2FD), onPanelMuted = Color(0xFFBFB3D6), lamp = Color(0xFFFFC42E), onLamp = Color(0xFF2A1F3D),
    trigger = Color(0xFFD3352B), constraint = Color(0xFF157F4C), action = Color(0xFF1F5FD6), element = Color(0xFF7A3FC8), onKind = Color.White, error = Color(0xFFB3204A))
private val dark = Palette(
    ground = Color(0xFF1B1427), surface = Color(0xFF2A2039), sunken = Color(0xFF3B2F4F), ink = Color(0xFFF3EEFC), muted = Color(0xFFB5A9CB), off = Color(0xFF64567E),
    panel = Color(0xFF35284D), onPanel = Color(0xFFF6F2FD), onPanelMuted = Color(0xFFC6BADD), lamp = Color(0xFFFFC42E), onLamp = Color(0xFF2A1F3D),
    trigger = Color(0xFFFF7D6E), constraint = Color(0xFF63D69B), action = Color(0xFF8AB4FF), element = Color(0xFFC9A4FF), onKind = Color(0xFF1B1427), error = Color(0xFFFF8FA9))

private val LocalPalette = staticCompositionLocalOf { light }
val palette: Palette @Composable @ReadOnlyComposable get() = LocalPalette.current

val Kind.color: Color @Composable @ReadOnlyComposable get() = when (this) {
    Kind.TRIGGER -> palette.trigger; Kind.CONSTRAINT -> palette.constraint; Kind.ACTION -> palette.action; Kind.ELEMENT -> palette.element
}

private val sign = FontFamily(Font(R.font.national_park_bold, FontWeight.Bold))
private val plain = FontFamily(Font(R.font.barlow_medium, FontWeight.Medium), Font(R.font.barlow_semibold, FontWeight.SemiBold))
private fun sign(size: Double, line: Int) = TextStyle(fontFamily = sign, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = line.sp)
private fun plain(size: Double, line: Int, weight: FontWeight = FontWeight.Medium) = TextStyle(fontFamily = plain, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val type = Typography(
    displaySmall = sign(34.0, 38), headlineMedium = sign(28.0, 32), headlineSmall = sign(24.0, 28),
    titleLarge = sign(21.0, 26), titleMedium = sign(18.0, 23), titleSmall = sign(16.0, 20),
    bodyLarge = plain(17.0, 23), bodyMedium = plain(15.5, 21), bodySmall = plain(14.0, 19),
    labelLarge = plain(15.5, 20, FontWeight.SemiBold), labelMedium = plain(13.0, 17, FontWeight.SemiBold), labelSmall = plain(12.0, 16, FontWeight.SemiBold))

private val shapes = Shapes(extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(26.dp))

private fun Palette.scheme(isDark: Boolean) = (if (isDark) darkColorScheme() else lightColorScheme()).copy(
    primary = ink, onPrimary = ground, primaryContainer = sunken, onPrimaryContainer = ink, inversePrimary = lamp,
    secondary = muted, onSecondary = ground, secondaryContainer = lamp, onSecondaryContainer = onLamp,
    tertiary = action, onTertiary = onKind, tertiaryContainer = sunken, onTertiaryContainer = ink,
    background = ground, onBackground = ink, surface = ground, onSurface = ink, surfaceVariant = sunken, onSurfaceVariant = muted, surfaceTint = Color.Transparent,
    inverseSurface = panel, inverseOnSurface = onPanel, error = error, onError = onKind, errorContainer = surface, onErrorContainer = error,
    outline = off, outlineVariant = sunken, surfaceBright = surface, surfaceDim = ground,
    surfaceContainerLowest = surface, surfaceContainerLow = surface, surfaceContainer = surface, surfaceContainerHigh = surface, surfaceContainerHighest = sunken)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val isDark = isDark()
    val p = if (isDark) dark else light
    val activity = LocalActivity.current as? ComponentActivity
    // Üst tabela hep koyu olduğu için durum çubuğu simgeleri hep açık renktir.
    LaunchedEffect(isDark) { activity?.enableEdgeToEdge(SystemBarStyle.dark(TRANSPARENT), if (isDark) SystemBarStyle.dark(TRANSPARENT) else SystemBarStyle.light(TRANSPARENT, 0x802A1F3D.toInt())) }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(remember(isDark) { p.scheme(isDark) }, shapes, type) { Surface(color = p.ground) { LayerHost(content) } }
    }
}

/** Uygulama ayarındaki tema; seçilmemişse telefonunki. */
@Composable
fun isDark(): Boolean {
    val settings by Engine.store.settings.collectAsStateWithLifecycle()
    return when (settings["theme"]) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
}
