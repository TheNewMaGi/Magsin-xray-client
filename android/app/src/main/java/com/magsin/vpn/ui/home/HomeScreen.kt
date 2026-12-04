package com.magsin.vpn.ui.home

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.magsin.vpn.data.repo.AppUpdate
import com.magsin.vpn.data.repo.UsageForecast
import com.magsin.vpn.domain.model.ConnectionState
import com.magsin.vpn.domain.model.ServerConfig
import com.magsin.vpn.ui.components.CountryBadge
import com.magsin.vpn.ui.components.GradientCard
import com.magsin.vpn.ui.components.MagsinCard
import com.magsin.vpn.ui.components.MagsinLogo
import com.magsin.vpn.ui.components.PillLabel
import com.magsin.vpn.ui.components.SectionLabel
import com.magsin.vpn.ui.components.SpeedTile
import com.magsin.vpn.ui.components.UsageBar
import com.magsin.vpn.ui.components.VerticalRule
import com.magsin.vpn.ui.i18n.strings
import com.magsin.vpn.ui.theme.MagsinAccent
import com.magsin.vpn.ui.theme.MagsinAccentLight
import com.magsin.vpn.ui.theme.MagsinAccentSecondary
import com.magsin.vpn.ui.theme.MagsinBorder
import com.magsin.vpn.ui.theme.MagsinCardElevated
import com.magsin.vpn.ui.theme.MagsinDanger
import com.magsin.vpn.ui.theme.MagsinGlow
import com.magsin.vpn.ui.theme.MagsinOnAccent
import com.magsin.vpn.ui.theme.MagsinSuccess
import com.magsin.vpn.ui.theme.MagsinSurface
import com.magsin.vpn.ui.theme.MagsinText
import com.magsin.vpn.ui.theme.MagsinTextSecondary
import com.magsin.vpn.ui.util.Formats
import com.magsin.vpn.vpn.TrafficSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

@Composable
fun HomeScreen(
    onOpenServers: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val s = strings
    val subscription by viewModel.subscription.collectAsStateWithLifecycle()
    val server by viewModel.currentServer.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val subscriptionError by viewModel.subscriptionError.collectAsStateWithLifecycle()
    val forecast by viewModel.forecast.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()

    var permissionDenied by remember { mutableStateOf(false) }
    var pendingServer by remember { mutableStateOf<ServerConfig?>(null) }

    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current

    // VpnService.prepare() must be launched from an Activity for the consent
    // dialog; the service itself cannot request it.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.connect(pendingServer)
        } else {
            permissionDenied = true
        }
        pendingServer = null
    }

    fun onToggle() {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        permissionDenied = false
        when (connectionState) {
            is ConnectionState.Connected, is ConnectionState.Connecting ->
                viewModel.disconnect()

            else -> {
                if (subscription?.canConnect == false) return
                val target = server ?: return
                val prepareIntent = VpnService.prepare(context)
                if (prepareIntent != null) {
                    pendingServer = target
                    permissionLauncher.launch(prepareIntent)
                } else {
                    viewModel.connect(target)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(10.dp))

        // --- header -------------------------------------------------------
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MagsinLogo(size = 40.dp)
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Magsin",
                    color = MagsinText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = subscription?.username ?: s.noAccount,
                    color = MagsinTextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            StatusPill(state = connectionState)
        }

        // A newer build exists: older APKs never learn about parser fixes.
        update?.let { available ->
            Spacer(Modifier.height(12.dp))
            UpdateBanner(
                update = available,
                onOpen = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(available.url)))
                    }
                },
                onDismiss = viewModel::dismissUpdate,
            )
        }

        // A failed /me used to leave Home silently empty: say what went wrong
        // and let the user retry from here.
        subscriptionError?.let { error ->
            Spacer(Modifier.height(14.dp))
            SubscriptionErrorCard(message = error.message, onRetry = viewModel::refresh)
        }

        // --- hero ---------------------------------------------------------
        ConnectionHero(
            state = connectionState,
            enabled = subscription?.canConnect != false && server != null,
            onClick = ::onToggle,
        )

        val status = statusText(
            connectionState,
            subscription?.canConnect != false,
            subscription?.blockReason,
        )
        Text(
            text = status.text,
            modifier = Modifier.fillMaxWidth(),
            color = status.color,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = server?.name ?: s.noServerSelected,
            modifier = Modifier.fillMaxWidth(),
            color = MagsinTextSecondary,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
        )

        // Failover is not an error - the tunnel is up on another config.
        notice?.let { moved ->
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MagsinAccent.copy(alpha = 0.12f))
                    .border(1.dp, MagsinAccent.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                    .clickable { viewModel.clearNotice() }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = s.switchedTo(moved.to),
                    color = MagsinAccentLight,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        val errorText = lastError?.let { s.vpnError(it.code, it.detail) }
            ?: if (permissionDenied) s.vpnPermissionError else null
        if (errorText != null) {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MagsinDanger.copy(alpha = 0.10f))
                    .border(1.dp, MagsinDanger.copy(alpha = 0.26f), RoundedCornerShape(18.dp))
                    .padding(15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MagsinDanger),
                )
                Spacer(Modifier.size(10.dp))
                Text(
                    text = errorText,
                    color = MagsinDanger,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // --- traffic of this session --------------------------------------
        SessionTrafficCard(traffic = viewModel.traffic)

        Spacer(Modifier.height(14.dp))

        // --- current server ----------------------------------------------
        ServerCard(server = server, onClick = onOpenServers)

        Spacer(Modifier.height(14.dp))

        // --- usage --------------------------------------------------------
        UsageCard(
            used = subscription?.usedBytes,
            limit = subscription?.limitBytes,
            fraction = subscription?.usageFraction,
            daysLeft = subscription?.daysLeft,
            forecast = forecast,
        )

        Spacer(Modifier.height(28.dp))
    }
}

private data class StatusStyle(val text: String, val color: Color)

@Composable
private fun statusText(
    state: ConnectionState,
    canConnect: Boolean,
    blockReason: String?,
): StatusStyle {
    val s = strings
    return when {
        !canConnect && blockReason != null ->
            StatusStyle(s.blockReason(blockReason), MagsinDanger)

        state is ConnectionState.Connected -> StatusStyle(s.statusConnected, MagsinSuccess)
        state is ConnectionState.Connecting -> StatusStyle(s.statusConnecting, MagsinAccentLight)
        state is ConnectionState.Disconnecting -> StatusStyle(s.statusDisconnecting, MagsinTextSecondary)
        else -> StatusStyle(s.statusDisconnected, MagsinTextSecondary)
    }
}

/** Small pill at the top right showing live tunnel state. */
@Composable
private fun StatusPill(state: ConnectionState) {
    val s = strings
    val connected = state is ConnectionState.Connected
    val busy = state is ConnectionState.Connecting || state is ConnectionState.Disconnecting

    val dot by animateColorAsState(
        targetValue = when {
            connected -> MagsinSuccess
            busy -> MagsinAccentSecondary
            else -> MagsinTextSecondary
        },
        label = "dot",
    )

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (connected) MagsinSuccess.copy(alpha = 0.12f) else MagsinSurface,
            )
            .border(
                1.dp,
                if (connected) MagsinSuccess.copy(alpha = 0.35f) else MagsinBorder,
                CircleShape,
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = when {
                connected -> s.badgeConnected
                state is ConnectionState.Connecting -> s.statusConnecting
                state is ConnectionState.Disconnecting -> s.statusDisconnecting
                else -> s.statusDisconnected
            },
            color = if (connected) MagsinSuccess else MagsinTextSecondary,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/**
 * The main control: ambient glow, a slow sweep ring while connected, a
 * breathing button and the elapsed time inside the circle.
 */
@Composable
private fun ConnectionHero(
    state: ConnectionState,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val connected = state is ConnectionState.Connected
    val busy = state is ConnectionState.Connecting || state is ConnectionState.Disconnecting

    val transition = rememberInfiniteTransition(label = "hero")
    val ringAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart),
        label = "ringAngle",
    )
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )

    val ringColor by animateColorAsState(
        targetValue = when {
            connected -> MagsinSuccess
            busy -> MagsinAccentSecondary
            enabled -> MagsinAccent
            else -> MagsinBorder
        },
        label = "ringColor",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(286.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Soft halo behind everything.
        Box(
            modifier = Modifier
                .size(272.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            MagsinGlow.copy(alpha = if (connected) 0.42f else 0.22f),
                            Color.Transparent,
                        ),
                    ),
                    CircleShape,
                ),
        )

        // Rotating gradient ring; only when the tunnel is actually up.
        if (connected) {
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .graphicsLayer { rotationZ = ringAngle }
                    .border(
                        BorderStroke(
                            2.dp,
                            Brush.sweepGradient(
                                listOf(
                                    Color.Transparent,
                                    MagsinAccent.copy(alpha = 0.9f),
                                    MagsinAccentSecondary,
                                    Color.Transparent,
                                ),
                            ),
                        ),
                        CircleShape,
                    ),
            )
        }

        Box(
            modifier = Modifier
                .size(224.dp)
                .border(1.dp, ringColor.copy(alpha = 0.30f), CircleShape),
        )

        Box(
            modifier = Modifier
                .size(196.dp)
                .scale(if (connected) pulse else 1f)
                .clip(CircleShape)
                .background(
                    if (connected) {
                        Brush.linearGradient(
                            listOf(MagsinAccent, MagsinAccent.copy(alpha = 0.85f), MagsinAccentSecondary),
                        )
                    } else {
                        Brush.linearGradient(listOf(MagsinCardElevated, MagsinSurface))
                    },
                )
                .border(BorderStroke(1.dp, ringColor.copy(alpha = 0.45f)), CircleShape)
                .clickable(
                    enabled = enabled && !busy,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(44.dp),
                        color = MagsinAccentSecondary,
                        strokeWidth = 3.dp,
                    )
                } else {
                    Icon(
                        imageVector = if (connected) Icons.Filled.Check else Icons.Filled.PowerSettingsNew,
                        contentDescription = null,
                        tint = if (connected) MagsinOnAccent else MagsinTextSecondary,
                        modifier = Modifier.size(if (connected) 44.dp else 54.dp),
                    )
                    if (connected) {
                        Spacer(Modifier.height(8.dp))
                        ConnectedTimer(state)
                    }
                }
            }
        }
    }
}

/** Elapsed connection time, ticking once a second while connected. */
@Composable
private fun ConnectedTimer(state: ConnectionState) {
    if (state !is ConnectionState.Connected) return

    val s = strings
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(state) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    val elapsed = ((now - state.sinceMillis) / 1000).coerceAtLeast(0)

    Text(
        text = s.digits(Formats.duration(elapsed)),
        color = MagsinOnAccent.copy(alpha = 0.92f),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
    )
}

/**
 * Totals for the current connection. The live per-second rates stay in the
 * ongoing notification; here the cumulative numbers are more useful.
 */
/** Explains why the subscription is empty and offers a retry. */
@Composable
private fun SubscriptionErrorCard(message: String, onRetry: () -> Unit) {
    val s = strings
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MagsinDanger.copy(alpha = 0.10f))
            .border(1.dp, MagsinDanger.copy(alpha = 0.26f), RoundedCornerShape(18.dp))
            .padding(horizontal = 15.dp, vertical = 12.dp),
    ) {
        Text(
            text = s.subscriptionLoadFailed,
            color = MagsinDanger,
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = message,
            color = MagsinDanger,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(2.dp))
        TextButton(
            onClick = onRetry,
            contentPadding = PaddingValues(0.dp),
        ) {
            Text(
                text = s.retry,
                color = MagsinDanger,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun SessionTrafficCard(traffic: StateFlow<TrafficSnapshot>) {
    val s = strings
    val snapshot by traffic.collectAsStateWithLifecycle()

    Column {
        SectionLabel(text = s.sessionTraffic, modifier = Modifier.padding(bottom = 8.dp))
        GradientCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpeedTile(
                    icon = Icons.Filled.ArrowDownward,
                    label = s.download,
                    value = s.digits(Formats.bytes(snapshot.sessionDownloadBytes)),
                    unit = "",
                    tint = MagsinAccentSecondary,
                    modifier = Modifier.weight(1f),
                )
                VerticalRule(height = 40.dp)
                SpeedTile(
                    icon = Icons.Filled.ArrowUpward,
                    label = s.upload,
                    value = s.digits(Formats.bytes(snapshot.sessionUploadBytes)),
                    unit = "",
                    tint = MagsinAccentLight,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun ServerCard(server: ServerConfig?, onClick: () -> Unit) {
    val s = strings
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MagsinSurface)
            .border(1.dp, MagsinBorder, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CountryBadge(server?.countryCode.orEmpty())
        Spacer(Modifier.size(13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = s.currentServer,
                color = MagsinTextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = server?.name ?: s.noServerSelected,
                color = MagsinText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (server != null) {
                Text(
                    text = server.protocolLabel,
                    color = MagsinAccentLight,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MagsinAccent.copy(alpha = 0.12f))
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = s.change,
                color = MagsinAccentLight,
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(Modifier.size(2.dp))
            // AutoMirrored: points at the reading direction on both RTL and LTR.
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MagsinAccentLight,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun UsageCard(
    used: Long?,
    limit: Long?,
    fraction: Float?,
    daysLeft: Int?,
    forecast: UsageForecast?,
) {
    val s = strings

    MagsinCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = s.usage,
                color = MagsinTextSecondary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = s.dataSize(used),
                color = MagsinText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = " / " + s.dataSize(limit),
                color = MagsinTextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Spacer(Modifier.height(12.dp))
        UsageBar(fraction = fraction)

        // Burn-down: "about N days left at this rate" is what a user actually
        // wants to know, and it needs a couple of days of samples.
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                forecast?.daysLeft != null && forecast.daysLeft >= 0 ->
                    s.forecastDays(forecast.daysLeft)
                forecast?.dailyBytes != null && forecast.dailyBytes > 0 -> s.forecastPending
                else -> s.forecastPending
            },
            color = MagsinTextSecondary,
            style = MaterialTheme.typography.bodySmall,
        )

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            PillLabel(
                text = if (daysLeft != null) s.daysLeft(daysLeft) else s.noExpiry,
                color = if ((daysLeft ?: 99) <= 7) MagsinDanger else MagsinSuccess,
            )
            PillLabel(
                text = s.percent(fraction),
                color = MagsinAccentLight,
            )
        }
    }
}

/** "A new version is available" - dismissible, opens the published APK. */
@Composable
private fun UpdateBanner(
    update: AppUpdate,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
) {
    val s = strings
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MagsinAccent.copy(alpha = 0.12f))
            .border(1.dp, MagsinAccent.copy(alpha = 0.30f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = s.updateAvailable,
                color = MagsinText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = s.updateVersion(update.versionName),
                color = MagsinTextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        TextButton(onClick = onOpen) {
            Text(
                text = s.updateAction,
                color = MagsinAccentLight,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        TextButton(onClick = onDismiss) {
            Text(text = s.updateLater, color = MagsinTextSecondary)
        }
    }
}
