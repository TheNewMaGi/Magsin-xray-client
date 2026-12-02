package com.magsin.vpn.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * One palette for the whole app. Screens refer to the named colours below
 * (`MagsinText`, `MagsinSurface`, ...) instead of hard-coded values, so a
 * single [MagsinPalette] swap repaints everything for light or dark mode.
 *
 * Two accents are kept on purpose: [accent] (violet) carries the brand and
 * [accentSecondary] (cyan in dark, sky in light) is only used inside gradients,
 * which is what gives the surfaces their depth without loud colours.
 */
data class MagsinPalette(
    val isDark: Boolean,
    val background: Color,
    val backgroundTop: Color,
    val surface: Color,
    val cardElevated: Color,
    val accent: Color,
    val accentLight: Color,
    val accentSecondary: Color,
    /** Content drawn on top of a filled accent surface. */
    val onAccent: Color,
    val text: Color,
    val textSecondary: Color,
    val border: Color,
    val borderStrong: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    /** Soft halo used behind the connect button. */
    val glow: Color,
)

val MagsinDarkPalette = MagsinPalette(
    isDark = true,
    background = Color(0xFF05060F),
    backgroundTop = Color(0xFF0B1024),
    surface = Color(0xFF0F1428),
    cardElevated = Color(0xFF161C36),
    accent = Color(0xFF7B5CFA),
    accentLight = Color(0xFFA994FF),
    accentSecondary = Color(0xFF22D3EE),
    onAccent = Color(0xFFFFFFFF),
    text = Color(0xFFF6F4FF),
    textSecondary = Color(0xFF9C9BC4),
    border = Color(0xFF1B2140),
    borderStrong = Color(0xFF2A3157),
    success = Color(0xFF3DDC97),
    warning = Color(0xFFFFC14D),
    danger = Color(0xFFFF6B81),
    glow = Color(0xFF7B5CFA),
)

val MagsinLightPalette = MagsinPalette(
    isDark = false,
    background = Color(0xFFF7F5FF),
    backgroundTop = Color(0xFFEBE6FF),
    surface = Color(0xFFFFFFFF),
    cardElevated = Color(0xFFF2EEFF),
    accent = Color(0xFF6D4AFF),
    accentLight = Color(0xFF5B3FE0),
    accentSecondary = Color(0xFF0EA5E9),
    onAccent = Color(0xFFFFFFFF),
    text = Color(0xFF14102A),
    textSecondary = Color(0xFF605B80),
    border = Color(0xFFE6E1F7),
    borderStrong = Color(0xFFD3CCF0),
    success = Color(0xFF118C5B),
    warning = Color(0xFFB45309),
    danger = Color(0xFFDC2626),
    glow = Color(0xFF8B7BFF),
)

val LocalMagsinPalette = staticCompositionLocalOf { MagsinDarkPalette }

/** Palette accessors. Compose reads the active palette at composition time. */

val MagsinBackground: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.background

val MagsinBackgroundTop: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.backgroundTop

val MagsinSurface: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.surface

val MagsinCardElevated: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.cardElevated

val MagsinAccent: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.accent

val MagsinAccentLight: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.accentLight

val MagsinAccentSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.accentSecondary

val MagsinOnAccent: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.onAccent

val MagsinText: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.text

val MagsinTextSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.textSecondary

val MagsinBorder: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.border

val MagsinBorderStrong: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.borderStrong

val MagsinSuccess: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.success

val MagsinWarning: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.warning

val MagsinDanger: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.danger

val MagsinGlow: Color
    @Composable @ReadOnlyComposable get() = LocalMagsinPalette.current.glow
