package com.magsin.vpn.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

/** Corners are 14-18dp across the app, per the Magsin design. */
private val MagsinShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Wraps the tree with the Magsin palette, Material scheme and typography.
 * [darkTheme] is decided by the caller (system setting or explicit choice), so
 * every screen follows the same source of truth.
 */
@Composable
fun MagsinTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val p = if (darkTheme) MagsinDarkPalette else MagsinLightPalette

    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            primaryContainer = p.cardElevated,
            onPrimaryContainer = p.text,
            secondary = p.accentLight,
            onSecondary = p.onAccent,
            tertiary = p.accentSecondary,
            onTertiary = p.onAccent,
            background = p.background,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.cardElevated,
            onSurfaceVariant = p.textSecondary,
            outline = p.border,
            outlineVariant = p.borderStrong,
            error = p.danger,
            onError = p.onAccent,
        )
    } else {
        lightColorScheme(
            primary = p.accent,
            onPrimary = p.onAccent,
            primaryContainer = p.cardElevated,
            onPrimaryContainer = p.text,
            secondary = p.accentLight,
            onSecondary = p.onAccent,
            tertiary = p.accentSecondary,
            onTertiary = p.onAccent,
            background = p.background,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.cardElevated,
            onSurfaceVariant = p.textSecondary,
            outline = p.border,
            outlineVariant = p.borderStrong,
            error = p.danger,
            onError = p.onAccent,
        )
    }

    CompositionLocalProvider(LocalMagsinPalette provides p) {
        MaterialTheme(
            colorScheme = scheme,
            typography = MagsinTypography,
            shapes = MagsinShapes,
            content = content,
        )
    }
}
