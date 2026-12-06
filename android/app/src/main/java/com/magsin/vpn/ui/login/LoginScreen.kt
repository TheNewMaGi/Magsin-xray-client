package com.magsin.vpn.ui.login

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.magsin.vpn.ui.components.MagsinLogo
import com.magsin.vpn.ui.components.mirrorInRtl
import com.magsin.vpn.ui.components.MagsinPrimaryButton
import com.magsin.vpn.ui.i18n.strings
import com.magsin.vpn.ui.theme.MagsinAccentLight
import com.magsin.vpn.ui.theme.MagsinBackground
import com.magsin.vpn.ui.theme.MagsinBackgroundTop
import com.magsin.vpn.ui.theme.MagsinBorder
import com.magsin.vpn.ui.theme.MagsinDanger
import com.magsin.vpn.ui.theme.MagsinSurface
import com.magsin.vpn.ui.theme.MagsinText
import com.magsin.vpn.ui.theme.MagsinTextSecondary

@Composable
fun LoginScreen(
    onLoggedIn: () -> Unit,
    supportUrl: String = "https://t.me/magsin_support",
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val s = strings
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var passwordVisible by remember { mutableStateOf(false) }

    LaunchedEffect(state.loggedIn) {
        if (state.loggedIn) onLoggedIn()
    }

    LaunchedEffect(state.inviteReward) {
        val reward = state.inviteReward ?: return@LaunchedEffect
        Toast.makeText(
            context,
            s.inviteReward(
                gb = reward.bonusGb,
                reactivated = reward.reactivated,
                renewDays = reward.renewDays,
                stillBlocked = reward.stillBlocked,
                unlimited = reward.unlimited,
            ),
            Toast.LENGTH_LONG,
        ).show()
    }

    LaunchedEffect(state.inviteError) {
        val message = state.inviteError ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(MagsinBackgroundTop, MagsinBackground)),
            )
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(28.dp))
        MagsinLogo(size = 90.dp)
        Spacer(Modifier.height(22.dp))

        Text(
            text = s.loginTitle,
            color = MagsinText,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = s.loginSubtitle,
            color = MagsinTextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(34.dp))

        OutlinedTextField(
            value = state.username,
            onValueChange = viewModel::onUsernameChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(s.loginUsername, color = MagsinTextSecondary) },
            singleLine = true,
            enabled = !state.loading,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Next,
            ),
            shape = RoundedCornerShape(16.dp),
            colors = magsinFieldColors(),
        )

        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = state.password,
            onValueChange = viewModel::onPasswordChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(s.loginPassword, color = MagsinTextSecondary) },
            singleLine = true,
            enabled = !state.loading,
            visualTransformation = if (passwordVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        imageVector = if (passwordVisible) {
                            Icons.Filled.VisibilityOff
                        } else {
                            Icons.Filled.Visibility
                        },
                        contentDescription = null,
                        tint = MagsinTextSecondary,
                        // The slashed eye has a direction; mirror it in RTL.
                        modifier = Modifier.mirrorInRtl(),
                    )
                }
            },
            shape = RoundedCornerShape(16.dp),
            colors = magsinFieldColors(),
        )

        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = state.inviteCode,
            onValueChange = viewModel::onInviteCodeChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(s.loginInviteLabel, color = MagsinTextSecondary) },
            supportingText = { Text(s.loginInviteHint, color = MagsinTextSecondary) },
            singleLine = true,
            enabled = !state.loading,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            shape = RoundedCornerShape(16.dp),
            colors = magsinFieldColors(),
        )

        if (state.error != null) {
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = MagsinDanger.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(16.dp),
                    )
                    .padding(horizontal = 15.dp, vertical = 13.dp),
            ) {
                Text(
                    text = state.error!!,
                    color = MagsinDanger,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        MagsinPrimaryButton(
            text = s.loginButton,
            onClick = viewModel::submit,
            enabled = state.canSubmit,
            loading = state.loading,
        )

        Spacer(Modifier.height(26.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = s.loginNoAccount,
                color = MagsinTextSecondary,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(supportUrl)))
                }
            }) {
                Text(
                    text = s.loginContactSupport,
                    color = MagsinAccentLight,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun magsinFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MagsinText,
    unfocusedTextColor = MagsinText,
    focusedContainerColor = MagsinSurface,
    unfocusedContainerColor = MagsinSurface,
    focusedBorderColor = MagsinAccentLight,
    unfocusedBorderColor = MagsinBorder,
    cursorColor = MagsinAccentLight,
    disabledContainerColor = MagsinSurface,
    disabledBorderColor = MagsinBorder,
    disabledTextColor = MagsinTextSecondary,
    focusedLabelColor = MagsinAccentLight,
    unfocusedLabelColor = MagsinTextSecondary,
)
