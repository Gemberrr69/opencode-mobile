package dev.blazelight.p4oc.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blazelight.p4oc.R
import dev.blazelight.p4oc.data.accounts.AccountMethod
import dev.blazelight.p4oc.data.accounts.ProviderAccount
import dev.blazelight.p4oc.ui.components.TuiAlertDialog
import dev.blazelight.p4oc.ui.components.TuiButton
import dev.blazelight.p4oc.ui.components.TuiCard
import dev.blazelight.p4oc.ui.components.TuiIconButton
import dev.blazelight.p4oc.ui.components.TuiLoadingScreen
import dev.blazelight.p4oc.ui.components.TuiOutlinedButton
import dev.blazelight.p4oc.ui.components.TuiTextButton
import dev.blazelight.p4oc.ui.components.TuiTextField
import dev.blazelight.p4oc.ui.components.TuiTopBar
import dev.blazelight.p4oc.ui.theme.LocalOpenCodeTheme
import dev.blazelight.p4oc.ui.theme.Sizing
import dev.blazelight.p4oc.ui.theme.Spacing

/**
 * Settings → Accounts: sign in to AI providers on the connected server, like `opencode auth login`
 * on a computer. Browser sign-ins open in the phone's browser; API keys are pasted.
 */
@Composable
@Suppress("FunctionNaming", "LongMethod")
fun AccountsScreen(
    viewModel: AccountsViewModel,
    onNavigateBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val theme = LocalOpenCodeTheme.current

    state.keyDialog?.let { dialog ->
        KeyDialog(
            providerName = dialog.providerName,
            saving = dialog.saving,
            error = state.actionError?.let { errorText(it.message, it.detail) },
            onSave = viewModel::submitKey,
            onDismiss = viewModel::dismissKeyDialog,
        )
    }
    state.oauthDialog?.let { dialog ->
        OAuthDialog(
            dialog = dialog,
            error = state.actionError?.let { errorText(it.message, it.detail) },
            onSubmit = viewModel::submitOAuth,
            onCancel = viewModel::cancelOAuth,
        )
    }

    Scaffold(
        containerColor = theme.background,
        topBar = {
            TuiTopBar(
                title = stringResource(R.string.accounts_title),
                onNavigateBack = onNavigateBack,
                actions = {
                    TuiIconButton(onClick = viewModel::load) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.refresh),
                            modifier = Modifier.size(Sizing.iconAction),
                        )
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.isLoading -> TuiLoadingScreen(modifier = Modifier.padding(padding))
            state.loadError != null -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.md, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val error = checkNotNull(state.loadError)
                Text(text = errorText(error.message, error.detail), color = theme.error)
                TuiButton(onClick = viewModel::load) { Text(stringResource(R.string.retry)) }
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                item {
                    Text(
                        text = stringResource(R.string.accounts_intro),
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.textMuted,
                    )
                }
                state.signedIn?.let { name ->
                    item {
                        Text(
                            text = stringResource(R.string.accounts_signed_in, name),
                            style = MaterialTheme.typography.bodyMedium,
                            color = theme.success,
                        )
                    }
                }
                if (state.keyDialog == null && state.oauthDialog == null) {
                    state.actionError?.let { error ->
                        item { Text(text = errorText(error.message, error.detail), color = theme.error) }
                    }
                }
                item {
                    TuiTextField(
                        value = state.query,
                        onValueChange = viewModel::setQuery,
                        placeholder = stringResource(R.string.accounts_search),
                        modifier = Modifier.testTag("accounts_search"),
                    )
                }
                items(state.visibleAccounts, key = { it.id }) { account ->
                    AccountCard(
                        account = account,
                        canDisconnect = state.canDisconnect,
                        onKey = { viewModel.openKeyDialog(account) },
                        onOAuth = { method -> viewModel.startOAuth(account, method) },
                        onDisconnect = { connection -> viewModel.disconnect(account, connection) },
                    )
                }
            }
        }
    }
}

@Composable
private fun errorText(message: Int, detail: String?): String =
    stringResource(message) + (detail?.let { "\n$it" } ?: "")

@OptIn(ExperimentalLayoutApi::class)
@Composable
@Suppress("FunctionNaming", "LongMethod")
private fun AccountCard(
    account: ProviderAccount,
    canDisconnect: Boolean,
    onKey: () -> Unit,
    onOAuth: (AccountMethod.OAuth) -> Unit,
    onDisconnect: (dev.blazelight.p4oc.data.accounts.AccountConnection) -> Unit,
) {
    val theme = LocalOpenCodeTheme.current
    TuiCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = (if (account.isConnected) "● " else "○ ") + account.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (account.isConnected) theme.success else theme.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            account.connections.forEach { connection ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when {
                            connection.needsSignInAgain -> stringResource(R.string.accounts_needs_sign_in)
                            connection.label.isNotBlank() -> connection.label
                            else -> stringResource(R.string.accounts_connected)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (connection.needsSignInAgain) theme.warning else theme.textMuted,
                        modifier = Modifier.weight(1f),
                    )
                    if (canDisconnect && connection.credentialId != null) {
                        TuiTextButton(onClick = { onDisconnect(connection) }) {
                            Text(stringResource(R.string.accounts_sign_out), color = theme.error)
                        }
                    }
                }
            }
            if (account.methods.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    account.methods.forEach { method ->
                        TuiOutlinedButton(onClick = {
                            when (method) {
                                is AccountMethod.Key -> onKey()
                                is AccountMethod.OAuth -> onOAuth(method)
                            }
                        }) {
                            Text(
                                text = method.label.ifBlank {
                                    stringResource(
                                        if (method is AccountMethod.Key) R.string.accounts_api_key else R.string.accounts_sign_in
                                    )
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
@Suppress("FunctionNaming")
private fun KeyDialog(
    providerName: String,
    saving: Boolean,
    error: String?,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var key by remember { mutableStateOf("") }
    TuiAlertDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.accounts_key_title, providerName),
        confirmButton = {
            TuiButton(onClick = { onSave(key) }, enabled = !saving && key.isNotBlank()) {
                Text(stringResource(R.string.accounts_save))
            }
        },
        dismissButton = {
            TuiTextButton(onClick = onDismiss) { Text(stringResource(R.string.button_cancel)) }
        },
    ) {
        Text(stringResource(R.string.accounts_key_hint))
        TuiTextField(
            value = key,
            onValueChange = { key = it },
            label = stringResource(R.string.accounts_api_key),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.testTag("accounts_key_field"),
        )
        error?.let { Text(it, color = LocalOpenCodeTheme.current.error) }
    }
}

@Composable
@Suppress("FunctionNaming", "LongMethod")
private fun OAuthDialog(
    dialog: AccountOAuthDialog,
    error: String?,
    onSubmit: (String?) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val theme = LocalOpenCodeTheme.current
    val attempt = dialog.attempt
    var code by remember(attempt) { mutableStateOf("") }
    val showsCodeField = attempt.needsCode || attempt.acceptsPastedRedirect

    // Open the provider's sign-in page right away; the button below opens it again.
    LaunchedEffect(attempt) { openUrl(context, attempt.url) }

    TuiAlertDialog(
        onDismissRequest = onCancel,
        title = stringResource(R.string.accounts_oauth_title, dialog.providerName),
        confirmButton = {
            when {
                attempt.needsCode || (attempt.acceptsPastedRedirect && code.isNotBlank()) ->
                    TuiButton(onClick = { onSubmit(code) }, enabled = !dialog.submitting && code.isNotBlank()) {
                        Text(stringResource(R.string.accounts_continue))
                    }
                !dialog.waitsForBrowser ->
                    TuiButton(onClick = { onSubmit(null) }, enabled = !dialog.submitting) {
                        Text(stringResource(R.string.accounts_signed_in_confirm))
                    }
                else -> TuiOutlinedButton(onClick = { openUrl(context, attempt.url) }) {
                    Text(stringResource(R.string.provider_auth_open_browser))
                }
            }
        },
        dismissButton = {
            TuiTextButton(onClick = onCancel) { Text(stringResource(R.string.button_cancel)) }
        },
    ) {
        attempt.notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (attempt.instructions.isNotBlank()) Text(attempt.instructions)
        if (dialog.waitsForBrowser) {
            Text(
                text = stringResource(R.string.accounts_waiting_browser),
                style = MaterialTheme.typography.bodySmall,
                color = theme.textMuted,
            )
        } else {
            TuiTextButton(onClick = { openUrl(context, attempt.url) }) {
                Text(stringResource(R.string.provider_auth_open_browser))
            }
        }
        if (showsCodeField) {
            TuiTextField(
                value = code,
                onValueChange = { code = it },
                label = stringResource(
                    if (attempt.needsCode) R.string.provider_auth_code else R.string.accounts_paste_redirect
                ),
                modifier = Modifier.testTag("accounts_oauth_code"),
            )
        }
        error?.let { Text(it, color = theme.error) }
    }
}

private fun openUrl(context: Context, url: String) {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
    if (!uri.scheme.equals("https", ignoreCase = true) && !uri.scheme.equals("http", ignoreCase = true)) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
