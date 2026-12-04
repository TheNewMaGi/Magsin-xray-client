package com.magsin.vpn.ui.servers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.magsin.vpn.domain.model.ServerConfig
import com.magsin.vpn.ui.components.CountryBadge
import com.magsin.vpn.ui.components.IconBubble
import com.magsin.vpn.ui.components.MagsinPrimaryButton
import com.magsin.vpn.ui.components.PillLabel
import com.magsin.vpn.ui.i18n.strings
import com.magsin.vpn.ui.theme.MagsinAccent
import com.magsin.vpn.ui.theme.MagsinAccentLight
import com.magsin.vpn.ui.theme.MagsinAccentSecondary
import com.magsin.vpn.ui.theme.MagsinBorder
import com.magsin.vpn.ui.theme.MagsinCardElevated
import com.magsin.vpn.ui.theme.MagsinDanger
import com.magsin.vpn.ui.theme.MagsinSuccess
import com.magsin.vpn.ui.theme.MagsinSurface
import com.magsin.vpn.ui.theme.MagsinText
import com.magsin.vpn.ui.theme.MagsinTextSecondary

@Composable
fun ServersScreen(
    viewModel: ServersViewModel = hiltViewModel(),
) {
    val s = strings
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(14.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = s.serversTitle,
                    color = MagsinText,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (state.servers.isEmpty()) {
                        s.serversEmpty
                    } else {
                        s.serversLoaded(state.servers.size)
                    },
                    color = MagsinTextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state.measuring || state.refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MagsinAccentSecondary,
                    strokeWidth = 2.dp,
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        if (state.error != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(MagsinDanger.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                    .border(1.dp, MagsinDanger.copy(alpha = 0.26f), RoundedCornerShape(18.dp))
                    .padding(15.dp),
            ) {
                Text(
                    text = state.error!!,
                    color = MagsinDanger,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                AutoRow(
                    selected = state.autoSelect,
                    onClick = viewModel::selectAuto,
                )
            }

            items(state.servers, key = { it.id }) { server ->
                ServerRow(
                    server = server,
                    selected = !state.autoSelect && state.selectedId == server.id,
                    onClick = { viewModel.select(server.id) },
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Latency only: re-probes the servers already loaded, without
        // downloading the subscription again.
        RepingRow(
            measuring = state.measuring,
            enabled = state.servers.isNotEmpty() && !state.refreshing,
            onClick = viewModel::measureLatencies,
        )

        Spacer(Modifier.height(10.dp))

        MagsinPrimaryButton(
            text = s.refreshSubscription,
            onClick = viewModel::refresh,
            loading = state.refreshing,
        )

        Spacer(Modifier.height(16.dp))
    }
}

private val RowShape = RoundedCornerShape(20.dp)

/** Secondary action: measure the ping again, keeping the current configs. */
@Composable
private fun RepingRow(measuring: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val s = strings
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RowShape)
            .background(MagsinSurface)
            .border(1.dp, MagsinBorder, RowShape)
            .clickable(enabled = enabled && !measuring, onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (measuring) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = MagsinAccentSecondary,
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                tint = if (enabled) MagsinAccentSecondary else MagsinTextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(Modifier.size(10.dp))

        Text(
            text = if (measuring) s.repingInProgress else s.repingServers,
            color = if (enabled) MagsinText else MagsinTextSecondary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * Selected rows get a soft accent wash plus an accent border, so the active
 * choice reads at a glance instead of relying on a text label alone.
 */
@Composable
private fun RowBackground(selected: Boolean): Brush =
    if (selected) {
        Brush.horizontalGradient(
            listOf(
                MagsinAccent.copy(alpha = 0.22f),
                MagsinAccentSecondary.copy(alpha = 0.08f),
            ),
        )
    } else {
        Brush.linearGradient(listOf(MagsinSurface, MagsinSurface))
    }

@Composable
private fun AutoRow(selected: Boolean, onClick: () -> Unit) {
    val s = strings
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RowShape)
            .background(RowBackground(selected))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MagsinAccent else MagsinBorder,
                shape = RowShape,
            )
            .clickable(onClick = onClick)
            .padding(15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBubble(icon = Icons.Filled.AutoAwesome, tint = MagsinAccentLight)
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = s.autoTitle,
                color = MagsinText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = s.autoSubtitle,
                color = MagsinTextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (selected) {
            PillLabel(text = s.active, color = MagsinAccentLight)
        }
    }
}

@Composable
private fun ServerRow(
    server: ServerConfig,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val s = strings
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RowShape)
            .background(RowBackground(selected))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MagsinAccent else MagsinBorder,
                shape = RowShape,
            )
            .clickable(onClick = onClick)
            .padding(13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CountryBadge(server.countryCode)
        Spacer(Modifier.size(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = server.name,
                color = MagsinText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = server.protocolLabel,
                color = MagsinTextSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        val ping = server.pingMs
        Text(
            text = if (ping != null) "${s.digits(ping)} ${s.ms}" else "—",
            color = when {
                ping == null -> MagsinTextSecondary
                ping < 80 -> MagsinSuccess
                ping < 150 -> MagsinText
                else -> MagsinDanger
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
        )

        if (selected) {
            Spacer(Modifier.size(8.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MagsinAccent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = com.magsin.vpn.ui.theme.MagsinOnAccent,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
