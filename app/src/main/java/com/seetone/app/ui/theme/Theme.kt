package com.seetone.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class AppThemeOption(val id: String, val isDark: Boolean) {
    DARK("dark", true),
    LIGHT("light", false);

    fun toggled(): AppThemeOption = if (this == DARK) LIGHT else DARK

    companion object {
        fun fromId(id: String?): AppThemeOption = when (id?.lowercase()) {
            "light" -> LIGHT
            else -> DARK
        }
    }
}

data class SeeTonePalette(
    val option: AppThemeOption,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val surfaceHighlight: Color,
    val border: Color,
    val divider: Color,
    val accent: Color,
    val accentDim: Color,
    val onAccent: Color,
    val amber: Color,
    val amberDim: Color,
    val success: Color,
    val danger: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val smbBadge: Color,
    val driveBadge: Color,
    val localBadge: Color,
    val radioBadge: Color
)

/**
 * Dark theme derived from dark.jpg:
 * #000000 (pure black), #253242 (deep slate-navy), #3E6A8D (steel sapphire blue),
 * #B6C4D1 (cool silver-blue), #D9D5CC (warm champagne stone), #E6EDF5 (crisp ice-white).
 */
private val SeeToneDarkPalette = SeeTonePalette(
    option = AppThemeOption.DARK,
    background = Color(0xFF000000),
    surface = Color(0xFF141C25),
    surfaceVariant = Color(0xFF1E2936),
    surfaceHighlight = Color(0xFF253242),
    border = Color(0xFF3E6A8D),
    divider = Color(0xFF3E6A8D),
    accent = Color(0xFF3E6A8D),
    accentDim = Color(0xFF1C2E3F),
    onAccent = Color(0xFFE6EDF5),
    amber = Color(0xFFD9D5CC),
    amberDim = Color(0xFF2E2D29),
    success = Color(0xFF7CB8A8),
    danger = Color(0xFFE07A7A),
    textPrimary = Color(0xFFE6EDF5),
    textSecondary = Color(0xFFB6C4D1),
    textMuted = Color(0xFF8397AA),
    smbBadge = Color(0xFFB6C4D1),
    driveBadge = Color(0xFFD9D5CC),
    localBadge = Color(0xFFD9D5CC),
    radioBadge = Color(0xFF3E6A8D)
)

/**
 * Light theme derived from light.png:
 * #E2DBC8 (warm parchment cream), #E5E4E4 (soft pearl stone), #9E7870 (dusty rose-taupe),
 * #560505 (deep oxblood burgundy), #400C0C (espresso wine).
 */
private val SeeToneLightPalette = SeeTonePalette(
    option = AppThemeOption.LIGHT,
    background = Color(0xFFE2DBC8),
    surface = Color(0xFFE5E4E4),
    surfaceVariant = Color(0xFFD9D1BC),
    surfaceHighlight = Color(0xFFD6C9BF),
    border = Color(0xFF9E7870),
    divider = Color(0xFF9E7870),
    accent = Color(0xFF560505),
    accentDim = Color(0xFFDFCBC4),
    onAccent = Color(0xFFE5E4E4),
    amber = Color(0xFF560505),
    amberDim = Color(0xFFDFCBC4),
    success = Color(0xFF3B634E),
    danger = Color(0xFF560505),
    textPrimary = Color(0xFF400C0C),
    textSecondary = Color(0xFF560505),
    textMuted = Color(0xFF9E7870),
    smbBadge = Color(0xFF7D534B),
    driveBadge = Color(0xFF3B634E),
    localBadge = Color(0xFF560505),
    radioBadge = Color(0xFF560505)
)

fun paletteFor(option: AppThemeOption): SeeTonePalette = when (option) {
    AppThemeOption.DARK -> SeeToneDarkPalette
    AppThemeOption.LIGHT -> SeeToneLightPalette
}

val LocalSeeTonePalette = staticCompositionLocalOf { SeeToneDarkPalette }

object SeeToneColors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.surface
    val SurfaceVariant: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.surfaceVariant
    val SurfaceHighlight: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.surfaceHighlight
    val Border: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.border
    val Divider: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.divider
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.accent
    val AccentDim: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.accentDim
    val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.onAccent
    val Amber: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.amber
    val AmberDim: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.amberDim
    val Success: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.success
    val Danger: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.danger
    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.textMuted
    val SmbBadge: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.smbBadge
    val DriveBadge: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.driveBadge
    val LocalBadge: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.localBadge
    val RadioBadge: Color @Composable @ReadOnlyComposable get() = LocalSeeTonePalette.current.radioBadge
}

@Composable
fun SeeToneTheme(
    themeOption: AppThemeOption = AppThemeOption.DARK,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(themeOption)
    val colorScheme = if (themeOption.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentDim,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.amber,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.amberDim,
            onSecondaryContainer = palette.textPrimary,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            outlineVariant = palette.divider,
            error = palette.danger,
            onError = palette.onAccent
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentDim,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.amber,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.amberDim,
            onSecondaryContainer = palette.textPrimary,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            outlineVariant = palette.divider,
            error = palette.danger,
            onError = palette.onAccent
        )
    }

    CompositionLocalProvider(LocalSeeTonePalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
