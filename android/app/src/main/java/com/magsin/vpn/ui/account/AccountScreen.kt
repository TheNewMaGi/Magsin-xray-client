package com.magsin.vpn.ui.account

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Redeem
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.magsin.vpn.data.prefs.AppLanguage
import com.magsin.vpn.data.prefs.ThemeMode
import com.magsin.vpn.vpn.FragmentMode
import com.magsin.vpn.ui.components.GradientCard
import com.magsin.vpn.ui.components.IconBubble
import com.magsin.vpn.ui.components.PillLabel
import com.magsin.vpn.ui.components.SectionLabel
import com.magsin.vpn.ui.components.UsageBar
import com.magsin.vpn.ui.i18n.strings
import com.magsin.vpn.ui.theme.MagsinAccent
import com.magsin.vpn.ui.theme.MagsinAccentLight
import com.magsin.vpn.ui.theme.MagsinAccentSecondary
import com.magsin.vpn.ui.theme.MagsinBorder
import com.magsin.vpn.ui.theme.MagsinCardElevated
import com.magsin.vpn.ui.theme.MagsinDanger
import com.magsin.vpn.ui.theme.MagsinOnAccent
import com.magsin.vpn.ui.theme.MagsinSuccess
import com.magsin.vpn.ui.theme.MagsinSurface
import com.magsin.vpn.ui.theme.MagsinText
import com.magsin.vpn.ui.theme.MagsinTextSecondary

@Composable
fun AccountScreen(
    onLoggedOut: () -> Unit,
    supportUrl: String = "https://t.me/magsin_support",
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val s = strings
    val subscription by viewModel.subscription.collectAsStateWithLifecycle()
    val splitTunneling by viewModel.splitTunneling.collectAsStateWithLifecycle()
    val splitPackages by viewModel.splitPackages.collectAsStateWithLifecycle()
    val killSwitch by viewModel.killSwitch.collectAsStateWithLifecycle()
    val autoReconnect by viewModel.autoReconnect.collectAsStateWithLifecycle()
    val reportState by viewModel.reportState.collectAsStateWithLifecycle()
    val invite by viewModel.invite.collectAsStateWithLifecycle()
    val inviteError by viewModel.inviteError.collectAsStateWithLifecycle()
    val inviteRedeem by viewModel.inviteRedeem.collectAsStateWithLifecycle()
    val pendingInviteCode by viewModel.pendingInviteCode.collectAsStateWithLifecycle()

    val blockIpv6 by viewModel.blockIpv6.collectAsStateWithLifecycle()
    val fragmentMode by viewModel.fragmentMode.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.loadInvite()
    }

    LaunchedEffect(reportState.done) {
        if (reportState.done) {
            Toast.makeText(
                context,
                if (reportState.sent) s.supportSent else s.supportSendFailed,
                Toast.LENGTH_SHORT,
            ).show()
            viewModel.resetReportState()
        }
    }

    var showLogoutDialog by remember { mutableStateOf(false) }
    var showSplitDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showInviteDialog by remember { mutableStateOf(false) }
    val passwordState by viewModel.passwordState.collectAsStateWithLifecycle()

    // An invite link while signed in: open the form with the code already in it.
    LaunchedEffect(pendingInviteCode) {
        if (pendingInviteCode != null) {
            viewModel.resetInviteRedeemState()
            showInviteDialog = true
        }
    }

    val username = viewModel.username() ?: s.noAccount

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(14.dp))
        Text(
            text = s.accountTitle,
            color = MagsinText,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
        )

        Spacer(Modifier.height(16.dp))

        // --- profile + plan ------------------------------------------------
        GradientCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(listOf(MagsinAccent, MagsinAccentSecondary)),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = username.take(1).uppercase(),
                        color = MagsinOnAccent,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.size(13.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = username,
                        color = MagsinText,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = subscription?.planNote ?: s.noPlan,
                        color = MagsinTextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                PillLabel(
                    text = if (subscription?.canConnect != false) s.activeSub else s.inactiveSub,
                    color = if (subscription?.canConnect != false) MagsinSuccess else MagsinDanger,
                )
            }

            Spacer(Modifier.height(18.dp))
            UsageBar(fraction = subscription?.usageFraction)
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = buildString {
                        append(s.dataSize(subscription?.usedBytes))
                        append(" / ")
                        append(s.dataSize(subscription?.limitBytes))
                    },
                    color = MagsinTextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = subscription?.daysLeft?.let { s.expiresIn(it) } ?: s.noExpiry,
                    color = MagsinTextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // --- invite friends ------------------------------------------------
        SectionLabel(text = s.sectionInvite)
        Spacer(Modifier.height(8.dp))

        val inviteCode = invite?.code
        val bonusGb = invite?.bonusGb ?: 3

        SettingsGroup {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    text = s.inviteTitle,
                    color = MagsinTextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = inviteCode ?: "—",
                        color = MagsinText,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 4.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (inviteCode != null) {
                        PillLabel(text = s.inviteBonus(bonusGb), color = MagsinAccentSecondary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = s.inviteHint(bonusGb),
                    color = MagsinTextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (invite != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = s.inviteStats(invite!!.invites, invite!!.earnedGb),
                        color = MagsinAccentLight,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (inviteError != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = inviteError!!,
                        color = MagsinDanger,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.ContentCopy,
                title = s.inviteCopy,
                tint = MagsinAccentLight,
                onClick = {
                    if (inviteCode != null) {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Magsin invite", inviteCode))
                        Toast.makeText(context, s.inviteCopied, Toast.LENGTH_SHORT).show()
                    }
                },
                trailing = {},
            )
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.Share,
                title = s.inviteShare,
                tint = MagsinAccentSecondary,
                onClick = {
                    val info = invite
                    if (info != null) {
                        val text = info.link
                            ?.let { s.inviteShareText(info.code, it, info.bonusGb) }
                            ?: s.inviteShareCode(info.code, info.bonusGb)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(send, s.inviteShare))
                        }
                    }
                },
                trailing = {
                    Text(
                        text = s.inviteShareAction,
                        color = MagsinAccentLight,
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
            )
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.Redeem,
                title = s.inviteHaveCode,
                subtitle = s.inviteRedeemHint,
                tint = MagsinAccentLight,
                onClick = {
                    viewModel.resetInviteRedeemState()
                    showInviteDialog = true
                },
                trailing = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MagsinTextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }

        Spacer(Modifier.height(20.dp))

        // --- security & network -------------------------------------------
        SectionLabel(text = s.sectionSecurity)
        Spacer(Modifier.height(8.dp))

        SettingsGroup {
            SettingRow(
                icon = Icons.Filled.Shield,
                title = s.settingProtocol,
                enabled = false,
                tint = MagsinTextSecondary,
                trailing = { ValueText(s.comingSoon) },
            )
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.Security,
                title = s.killSwitch,
                subtitle = s.killSwitchHint,
                tint = MagsinAccentLight,
                trailing = {
                    MagsinSwitch(checked = killSwitch, onCheckedChange = viewModel::setKillSwitch)
                },
            )
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.Security,
                title = s.blockIpv6Title,
                subtitle = s.blockIpv6Hint,
                tint = MagsinAccentLight,
                trailing = {
                    MagsinSwitch(checked = blockIpv6, onCheckedChange = viewModel::setBlockIpv6)
                },
            )
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.Shield,
                title = s.fragmentTitle,
                subtitle = s.fragmentHint,
                tint = MagsinAccentLight,
                trailing = {},
            )
            Spacer(Modifier.height(2.dp))
            SegmentedControl(
                options = listOf(
                    s.fragmentOff to (fragmentMode == FragmentMode.OFF),
                    s.fragmentLight to (fragmentMode == FragmentMode.LIGHT),
                    s.fragmentMedium to (fragmentMode == FragmentMode.MEDIUM),
                    s.fragmentStrong to (fragmentMode == FragmentMode.STRONG),
                ),
                onSelect = { index ->
                    viewModel.setFragmentMode(
                        when (index) {
                            1 -> FragmentMode.LIGHT
                            2 -> FragmentMode.MEDIUM
                            3 -> FragmentMode.STRONG
                            else -> FragmentMode.OFF
                        },
                    )
                },
            )
            Spacer(Modifier.height(14.dp))
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.Refresh,
                title = s.autoReconnect,
                subtitle = s.autoReconnectHint,
                tint = MagsinAccentLight,
                trailing = {
                    MagsinSwitch(checked = autoReconnect, onCheckedChange = viewModel::setAutoReconnect)
                },
            )
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.Lock,
                title = s.settingSplit,
                subtitle = if (splitPackages.isEmpty()) {
                    s.splitEmpty
                } else {
                    s.splitCount(splitPackages.size)
                },
                tint = MagsinAccentLight,
                onClick = { showSplitDialog = true },
                trailing = {
                    MagsinSwitch(checked = splitTunneling, onCheckedChange = viewModel::setSplitTunneling)
                },
            )
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.Password,
                title = s.changePassword,
                tint = MagsinAccentLight,
                onClick = {
                    viewModel.resetPasswordState()
                    showPasswordDialog = true
                },
                trailing = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MagsinTextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }

        Spacer(Modifier.height(18.dp))

        // --- appearance & language ---------------------------------------
        SectionLabel(text = s.sectionAppearance)
        Spacer(Modifier.height(8.dp))

        SettingsGroup {
            SettingRow(
                icon = Icons.Filled.DarkMode,
                title = s.settingTheme,
                tint = MagsinAccentLight,
                trailing = {},
            )
            Spacer(Modifier.height(2.dp))
            SegmentedControl(
                options = listOf(
                    s.themeSystem to (themeMode == ThemeMode.SYSTEM),
                    s.themeLight to (themeMode == ThemeMode.LIGHT),
                    s.themeDark to (themeMode == ThemeMode.DARK),
                ),
                onSelect = { index ->
                    viewModel.setThemeMode(
                        when (index) {
                            0 -> ThemeMode.SYSTEM
                            1 -> ThemeMode.LIGHT
                            else -> ThemeMode.DARK
                        },
                    )
                },
            )
            Spacer(Modifier.height(14.dp))

            GroupDivider()

            SettingRow(
                icon = Icons.Filled.Language,
                title = s.settingLanguage,
                tint = MagsinAccentLight,
                trailing = {},
            )
            Spacer(Modifier.height(2.dp))
            SegmentedControl(
                options = listOf(
                    s.persianName to (language == AppLanguage.FA),
                    s.englishName to (language == AppLanguage.EN),
                ),
                onSelect = { index ->
                    viewModel.setLanguage(if (index == 0) AppLanguage.FA else AppLanguage.EN)
                },
            )
            Spacer(Modifier.height(14.dp))
        }

        Spacer(Modifier.height(18.dp))

        // --- support ------------------------------------------------------
        SectionLabel(text = s.sectionSupport)
        Spacer(Modifier.height(8.dp))

        SettingsGroup {
            if (update != null) {
                SettingRow(
                    icon = Icons.Filled.SystemUpdateAlt,
                    title = s.updateAvailable,
                    subtitle = s.updateVersion(update!!.versionName),
                    tint = MagsinAccentLight,
                    onClick = {
                        val url = update?.url
                        if (!url.isNullOrBlank()) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }
                    },
                    trailing = {
                        Text(
                            text = s.updateAction,
                            color = MagsinAccentLight,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                )
                GroupDivider()
            }
            SettingRow(
                icon = Icons.Filled.BugReport,
                title = s.diagnostics,
                subtitle = s.diagnosticsHint,
                tint = MagsinAccentSecondary,
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, viewModel.diagnosticsReport())
                    }
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(send, s.diagnosticsShare),
                        )
                    }
                },
                trailing = {
                    Text(
                        text = s.diagnosticsShare,
                        color = MagsinAccentLight,
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
            )
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.Send,
                title = s.supportSend,
                subtitle = s.supportSendHint,
                tint = MagsinAccentSecondary,
                onClick = viewModel::sendReportToSupport,
                trailing = {
                    Text(
                        text = if (reportState.sending) s.supportSending else s.supportSendAction,
                        color = MagsinAccentLight,
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
            )
            GroupDivider()
            SettingRow(
                icon = Icons.Filled.SupportAgent,
                title = s.support,
                tint = MagsinAccentSecondary,
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(supportUrl)))
                    }
                },
                trailing = {
                    Text(
                        text = s.contact,
                        color = MagsinAccentLight,
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
            )
        }

        Spacer(Modifier.height(20.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MagsinDanger.copy(alpha = 0.09f))
                .border(1.dp, MagsinDanger.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
                .clickable { showLogoutDialog = true }
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Logout,
                contentDescription = null,
                tint = MagsinDanger,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = s.logout,
                color = MagsinDanger,
                style = MaterialTheme.typography.labelLarge,
            )
        }

        Spacer(Modifier.height(28.dp))
    }

    if (showSplitDialog) {
        SplitTunnelDialog(onDismiss = { showSplitDialog = false })
    }

    if (showInviteDialog) {
        RedeemInviteDialog(
            state = inviteRedeem,
            initialCode = pendingInviteCode.orEmpty(),
            onSubmit = viewModel::redeemInvite,
            onDismiss = {
                showInviteDialog = false
                viewModel.resetInviteRedeemState()
                viewModel.clearPendingInviteCode()
            },
        )
    }

    if (showPasswordDialog) {
        ChangePasswordDialog(
            state = passwordState,
            onSubmit = { current, next -> viewModel.changePassword(current, next) },
            onDismiss = {
                showPasswordDialog = false
                viewModel.resetPasswordState()
            },
        )
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            containerColor = MagsinCardElevated,
            title = {
                Text(
                    text = s.logoutTitle,
                    color = MagsinText,
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = s.logoutText,
                    color = MagsinTextSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutDialog = false
                    viewModel.logout(onLoggedOut)
                }) {
                    Text(s.logoutConfirm, color = MagsinDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) {
                    Text(s.cancel, color = MagsinTextSecondary)
                }
            },
        )
    }
}

/** Old/new/confirm form; the backend verifies the current password itself. */
@Composable
private fun ChangePasswordDialog(
    state: PasswordChangeState,
    onSubmit: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = strings
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    fun submit() {
        val problem = when {
            next.length < MIN_PASSWORD_LENGTH -> s.passwordTooShort
            next != confirm -> s.passwordMismatch
            current.isBlank() -> s.passwordFailed
            else -> null
        }
        localError = problem
        if (problem == null) onSubmit(current, next)
    }

    AlertDialog(
        onDismissRequest = { if (!state.submitting) onDismiss() },
        containerColor = MagsinCardElevated,
        title = {
            Text(
                text = s.changePassword,
                color = MagsinText,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            if (state.success) {
                Text(
                    text = s.passwordChanged,
                    color = MagsinSuccess,
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Column {
                    PasswordField(
                        label = s.currentPassword,
                        value = current,
                        enabled = !state.submitting,
                        onValueChange = { current = it },
                    )
                    Spacer(Modifier.height(10.dp))
                    PasswordField(
                        label = s.newPassword,
                        value = next,
                        enabled = !state.submitting,
                        onValueChange = { next = it },
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = s.passwordHint,
                        color = MagsinTextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(10.dp))
                    PasswordField(
                        label = s.confirmNewPassword,
                        value = confirm,
                        enabled = !state.submitting,
                        onValueChange = { confirm = it },
                    )

                    val error = localError ?: state.error
                    if (error != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = error,
                            color = MagsinDanger,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (state.success) {
                TextButton(onClick = onDismiss) {
                    Text(s.ok, color = MagsinAccentLight)
                }
            } else {
                TextButton(onClick = ::submit, enabled = !state.submitting) {
                    Text(
                        text = if (state.submitting) "…" else s.savePassword,
                        color = MagsinAccentLight,
                    )
                }
            }
        },
        dismissButton = {
            if (!state.success) {
                TextButton(onClick = onDismiss) {
                    Text(s.cancel, color = MagsinTextSecondary)
                }
            }
        },
    )
}

@Composable
private fun PasswordField(
    label: String,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = PasswordVisualTransformation(),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MagsinAccent,
            unfocusedBorderColor = MagsinBorder,
            focusedLabelColor = MagsinAccentLight,
            unfocusedLabelColor = MagsinTextSecondary,
            focusedTextColor = MagsinText,
            unfocusedTextColor = MagsinText,
            cursorColor = MagsinAccentLight,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** "I was invited" form: one code, one reward, validated on the server. */
@Composable
private fun RedeemInviteDialog(
    state: InviteRedeemState,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
    initialCode: String = "",
) {
    val s = strings
    var code by remember(initialCode) { mutableStateOf(initialCode) }

    AlertDialog(
        onDismissRequest = { if (!state.submitting) onDismiss() },
        containerColor = MagsinCardElevated,
        title = {
            Text(
                text = s.inviteRedeemTitle,
                color = MagsinText,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            if (state.reward != null) {
                val reward = state.reward!!
                Text(
                    text = s.inviteReward(
                        gb = reward.bonusGb,
                        reactivated = reward.reactivated,
                        renewDays = reward.renewDays,
                        stillBlocked = reward.stillBlocked,
                        unlimited = reward.unlimited,
                    ),
                    color = if (reward.stillBlocked) MagsinDanger else MagsinSuccess,
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Column {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { value ->
                            code = value.uppercase().filter { it.isLetterOrDigit() }.take(16)
                        },
                        label = { Text(s.inviteCodeField) },
                        singleLine = true,
                        enabled = !state.submitting,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MagsinAccent,
                            unfocusedBorderColor = MagsinBorder,
                            focusedLabelColor = MagsinAccentLight,
                            unfocusedLabelColor = MagsinTextSecondary,
                            focusedTextColor = MagsinText,
                            unfocusedTextColor = MagsinText,
                            cursorColor = MagsinAccentLight,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = s.inviteRedeemHint,
                        color = MagsinTextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    val error = state.error
                    if (error != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = error,
                            color = MagsinDanger,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (state.reward != null) {
                TextButton(onClick = onDismiss) {
                    Text(s.ok, color = MagsinAccentLight)
                }
            } else {
                TextButton(
                    onClick = { onSubmit(code) },
                    enabled = code.length >= 4 && !state.submitting,
                ) {
                    Text(
                        text = if (state.submitting) "…" else s.inviteRedeem,
                        color = MagsinAccentLight,
                    )
                }
            }
        },
        dismissButton = {
            if (state.reward == null) {
                TextButton(onClick = onDismiss) {
                    Text(s.cancel, color = MagsinTextSecondary)
                }
            }
        },
    )
}

/** BCrypt cost is irrelevant here; PocketBase enforces the same minimum. */
private const val MIN_PASSWORD_LENGTH = 8

/** Rounded container that groups related settings rows. */
@Composable
private fun SettingsGroup(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MagsinSurface)
            .border(1.dp, MagsinBorder, RoundedCornerShape(22.dp))
            .padding(vertical = 4.dp),
        content = content,
    )
}

@Composable
private fun GroupDivider() {
    HorizontalDivider(
        color = MagsinBorder,
        modifier = Modifier.padding(start = 64.dp),
    )
}

/** A row of pill options; the selected one is filled with the accent colour. */
@Composable
private fun SegmentedControl(
    options: List<Pair<String, Boolean>>,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { index, (label, selected) ->
            val background by animateColorAsState(
                targetValue = if (selected) MagsinAccent else MagsinCardElevated,
                label = "segBackground",
            )
            val contentColor by animateColorAsState(
                targetValue = if (selected) MagsinOnAccent else MagsinTextSecondary,
                label = "segContent",
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(background)
                    .border(
                        1.dp,
                        if (selected) MagsinAccent else MagsinBorder,
                        RoundedCornerShape(14.dp),
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.size(5.dp))
                }
                Text(
                    text = label,
                    color = contentColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun SettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    tint: androidx.compose.ui.graphics.Color,
    trailing: @Composable () -> Unit,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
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

@Composable
private fun MagsinSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MagsinText,
            checkedTrackColor = MagsinAccent,
            uncheckedThumbColor = MagsinTextSecondary,
            uncheckedTrackColor = MagsinCardElevated,
            uncheckedBorderColor = MagsinBorder,
        ),
    )
}

@Composable
private fun ValueText(text: String) {
    Text(
        text = text,
        color = MagsinTextSecondary,
        style = MaterialTheme.typography.labelMedium,
    )
}
