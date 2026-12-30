@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.household

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.BrandWordmark
import com.nuvio.tv.ui.screens.account.InputField
import com.nuvio.tv.ui.screens.settings.PaneButton
import com.nuvio.tv.ui.theme.NuvioTheme

@Composable
fun HouseholdSignIn(
    busy: Boolean,
    error: String?,
    demo: Boolean,
    onSubmit: (String, String) -> Unit
) {
    // Keep typed credentials out of saved instance state.
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val userFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val buttonFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val usernameLabel = stringResource(R.string.servers_username)
    val passwordLabel = stringResource(R.string.servers_password)
    val submit: () -> Unit = {
        if (!busy) {
            keyboard?.hide()
            onSubmit(username, password)
        }
    }

    LaunchedEffect(busy, error) {
        if (!busy) {
            withFrameNanos { }
            if (!error.isNullOrBlank() && username.isNotBlank()) passwordFocus.requestFocus()
            else userFocus.requestFocus()
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(NuvioTheme.colors.Background).imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = NuvioTheme.spacing.xl)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = NuvioTheme.spacing.xl)
                .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(20.dp))
                .padding(NuvioTheme.spacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            BrandWordmark(
                modifier = Modifier.height(72.dp),
                contentDescription = stringResource(R.string.app_name)
            )
            if (demo) {
                Text(
                    text = stringResource(R.string.household_demo_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
            InputField(
                value = username,
                onValueChange = { if (!busy) username = it },
                placeholder = usernameLabel,
                imeAction = ImeAction.Next,
                onImeAction = { if (!busy) passwordFocus.requestFocus() },
                modifier = Modifier.fillMaxWidth().focusRequester(userFocus)
                    .verticalFocus(down = passwordFocus)
                    .semantics { contentDescription = usernameLabel }
            )
            InputField(
                value = password,
                onValueChange = { if (!busy) password = it },
                placeholder = passwordLabel,
                keyboardType = KeyboardType.Password,
                isPassword = true,
                imeAction = ImeAction.Done,
                onImeAction = submit,
                modifier = Modifier.fillMaxWidth().focusRequester(passwordFocus)
                    .verticalFocus(up = userFocus, down = buttonFocus)
                    .semantics { contentDescription = passwordLabel }
            )
            if (!busy && !error.isNullOrBlank()) {
                Text(
                    text = error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = NuvioTheme.colors.Error,
                    textAlign = TextAlign.Center
                )
            }
            PaneButton(
                onClick = submit,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().focusRequester(buttonFocus)
                    .verticalFocus(up = passwordFocus),
                shape = ButtonDefaults.shape(RoundedCornerShape(50)),
                colors = ButtonDefaults.colors(
                    containerColor = NuvioTheme.colors.Secondary,
                    focusedContainerColor = NuvioTheme.colors.SecondaryVariant,
                    contentColor = NuvioTheme.colors.OnSecondary,
                    focusedContentColor = NuvioTheme.colors.OnSecondaryVariant
                )
            ) {
                Text(
                    text = stringResource(if (busy) R.string.auth_email_signing_in else R.string.auth_signin_title),
                    modifier = Modifier.padding(vertical = NuvioTheme.spacing.xs),
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

// Route up/down before a focused text editor can consume remote navigation.
private fun Modifier.verticalFocus(up: FocusRequester? = null, down: FocusRequester? = null) =
    onPreviewKeyEvent {
        val target = when (it.key) {
            Key.DirectionUp -> up
            Key.DirectionDown -> down
            else -> null
        } ?: return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyDown) target.requestFocus()
        true
    }
