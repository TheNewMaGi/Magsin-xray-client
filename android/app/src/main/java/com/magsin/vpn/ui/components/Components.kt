package com.magsin.vpn.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.magsin.vpn.ui.theme.MagsinAccent
import com.magsin.vpn.ui.theme.MagsinAccentLight
import com.magsin.vpn.ui.theme.MagsinAccentSecondary
import com.magsin.vpn.ui.theme.MagsinBorder
import com.magsin.vpn.ui.theme.MagsinCardElevated
import com.magsin.vpn.ui.theme.MagsinOnAccent
import com.magsin.vpn.ui.theme.MagsinSurface
import com.magsin.vpn.ui.theme.MagsinText
import com.magsin.vpn.ui.theme.MagsinTextSecondary

/** Mirrors a directional icon by hand when the vector has no AutoMirrored twin. */
@Composable
fun Modifier.mirrorInRtl(): Modifier =
    if (LocalLayoutDirection.current == LayoutDirection.Rtl) scale(-1f, 1f) else this

/** Magsin mark: a rounded violet/cyan square with an "M". */
@Composable
fun MagsinLogo(size: Dp = 72.dp, cornerRadius: Dp = 20.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(MagsinAccent, MagsinAccentSecondary),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "M",
            color = MagsinOnAccent,
            fontSize = (size.value * 0.48f).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** Standard surface used across the screens. */
@Composable
fun MagsinCard(
    modifier: Modifier = Modifier,
    background: Color = MagsinSurface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(background)
            .border(1.dp, MagsinBorder, RoundedCornerShape(22.dp))
            .padding(18.dp),
        content = content,
    )
}

/**
 * Card with a soft two-stop surface and a gradient hairline, used for the
 * primary panels so they read as lit from above instead of flat.
 */
@Composable
fun GradientCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(MagsinCardElevated.copy(alpha = 0.92f), MagsinSurface),
                ),
            )
            .border(
                BorderStroke(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            MagsinAccent.copy(alpha = 0.55f),
                            MagsinAccentSecondary.copy(alpha = 0.28f),
                            MagsinBorder,
                        ),
                    ),
                ),
                shape,
            )
            .padding(18.dp),
        content = content,
    )
}

@Composable
fun MagsinPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        MagsinAccent,
                        MagsinAccent.copy(alpha = 0.92f),
                        MagsinAccentSecondary.copy(alpha = 0.78f),
                    ),
                ),
            )
            .clickable(enabled = enabled && !loading, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = MagsinOnAccent,
                strokeWidth = 2.dp,
            )
        } else {
            Text(
                text = text,
                color = MagsinOnAccent,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** Small "DE" style country badge. */
@Composable
fun CountryBadge(code: String, modifier: Modifier = Modifier, size: Dp = 46.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(15.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        MagsinAccent.copy(alpha = 0.24f),
                        MagsinAccentSecondary.copy(alpha = 0.12f),
                    ),
                ),
            )
            .border(1.dp, MagsinAccent.copy(alpha = 0.26f), RoundedCornerShape(15.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = code.ifBlank { "••" },
            color = MagsinAccentLight,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            color = MagsinText,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = label,
            color = MagsinTextSecondary,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Download/upload tile: arrow icon, big number, unit and caption. */
@Composable
fun SpeedTile(
    icon: ImageVector,
    label: String,
    value: String,
    unit: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.size(10.dp))
        Column {
            Text(
                text = label,
                color = MagsinTextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    color = MagsinText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                if (unit.isNotBlank()) {
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = unit,
                        color = MagsinTextSecondary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
            }
        }
    }
}

/** Horizontal usage bar; [fraction] is 0f..1f, or null for unlimited. */
@Composable
fun UsageBar(
    fraction: Float?,
    modifier: Modifier = Modifier,
    track: Color = MagsinBorder,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(track),
    ) {
        val width = (fraction ?: 0f).coerceIn(0f, 1f)
        if (width > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(width)
                    .height(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(MagsinAccent, MagsinAccentSecondary),
                        ),
                    ),
            )
        }
    }
}

/** Uppercase caption above a block of content. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = MagsinTextSecondary,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
    )
}

/** Small rounded label, e.g. "12 days left" or "68%". */
@Composable
fun PillLabel(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.28f), CircleShape)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.size(5.dp))
        }
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** Rounded icon bubble used in list rows. */
@Composable
fun IconBubble(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(13.dp))
            .background(tint.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(vertical = 8.dp),
        color = MagsinText,
        style = MaterialTheme.typography.headlineLarge,
        textAlign = TextAlign.Start,
    )
}

/** Spacer helper so rows do not repeat the same width wiring. */
@Composable
fun HSpacer(width: Dp) = Spacer(Modifier.size(width))

/** Vertical divider used between the two speed tiles. */
@Composable
fun VerticalRule(modifier: Modifier = Modifier, height: Dp = 38.dp) {
    Box(
        modifier = modifier
            .size(width = 1.dp, height = height)
            .background(MagsinBorder),
    )
}

/** Row used by settings lists: icon, title/subtitle and a trailing slot. */
@Composable
fun SettingsRow(
    icon: ImageVector,
    title: String,
    tint: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        IconBubble(icon = icon, tint = tint, size = 36.dp)
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (enabled) MagsinText else MagsinTextSecondary,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Start,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = MagsinTextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Start,
                )
            }
        }
        trailing()
    }
}
