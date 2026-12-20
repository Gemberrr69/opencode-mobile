package dev.blazelight.p4oc.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.blazelight.p4oc.R
import dev.blazelight.p4oc.core.connect.ConnectLink
import dev.blazelight.p4oc.core.connect.ConnectLinks
import dev.blazelight.p4oc.core.local.TermuxLocalServer
import dev.blazelight.p4oc.core.security.CredentialStore
import dev.blazelight.p4oc.ui.theme.ChatShapes
import dev.blazelight.p4oc.ui.theme.LocalOpenCodeTheme
import dev.blazelight.p4oc.ui.theme.Sizing
import dev.blazelight.p4oc.ui.theme.Spacing
import dev.blazelight.p4oc.ui.theme.TuiCodeFontSize
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * "Run on this phone": starts OpenCode inside Termux and connects to it, so no computer is needed.
 * A collapsible guide covers the one-time Termux setup.
 */
@Composable
@Suppress("FunctionNaming", "LongMethod")
fun LocalServerPanel(enabled: Boolean, modifier: Modifier = Modifier) {
    val theme = LocalOpenCodeTheme.current
    val context = LocalContext.current
    val credentialStore: CredentialStore = koinInject()
    val scope = rememberCoroutineScope()
    var starting by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var guideExpanded by rememberSaveable { mutableStateOf(false) }
    val textStarting = stringResource(R.string.local_server_starting)
    val textName = stringResource(R.string.local_server_name)
    val textWrongPassword = stringResource(R.string.local_server_wrong_password)
    val textTimedOut = stringResource(R.string.local_server_timed_out)
    val textNotAllowed = stringResource(R.string.local_server_not_allowed)
    val textPermissionDenied = stringResource(R.string.local_server_permission_denied)
    val textInstallTermuxFirst = stringResource(R.string.local_server_install_termux_first)

    fun startServer() {
        starting = true
        statusIsError = false
        status = textStarting
        scope.launch {
            val password = credentialStore.getOrCreateLocalServerPassword()
            val result = TermuxLocalServer.start(context, password)
            starting = false
            when (result) {
                TermuxLocalServer.StartResult.Started -> {
                    status = null
                    ConnectLinks.offer(
                        ConnectLink(
                            url = TermuxLocalServer.URL,
                            username = TermuxLocalServer.USERNAME,
                            password = password,
                            name = textName,
                        )
                    )
                }
                TermuxLocalServer.StartResult.WrongPassword -> {
                    statusIsError = true
                    status = textWrongPassword
                }
                TermuxLocalServer.StartResult.TimedOut -> {
                    statusIsError = true
                    guideExpanded = true
                    status = textTimedOut
                }
                TermuxLocalServer.StartResult.NotAllowed -> {
                    statusIsError = true
                    guideExpanded = true
                    status = textNotAllowed
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startServer()
        } else {
            statusIsError = true
            status = textPermissionDenied
        }
    }

    fun onStartClick() {
        when {
            !TermuxLocalServer.isTermuxInstalled(context) -> {
                guideExpanded = true
                statusIsError = true
                status = textInstallTermuxFirst
            }
            !TermuxLocalServer.hasRunCommandPermission(context) ->
                permissionLauncher.launch(TermuxLocalServer.PERMISSION_RUN_COMMAND)
            else -> startServer()
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(Sizing.buttonHeightLg)
                .background(theme.background, ChatShapes.card)
                .border(Sizing.strokeMd, theme.accent, ChatShapes.card)
                .clickable(enabled = enabled && !starting, role = Role.Button, onClick = { onStartClick() })
                .testTag("local_server_button"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(
                    if (starting) R.string.local_server_starting_short else R.string.local_server_start
                ).uppercase(),
                color = theme.accent,
                fontWeight = FontWeight.SemiBold,
                fontSize = TuiCodeFontSize.xxl,
                letterSpacing = 0.5.sp,
            )
        }
        status?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = if (statusIsError) theme.error else theme.textMuted,
            )
        }
        Text(
            text = (if (guideExpanded) "▾ " else "▸ ") + stringResource(R.string.local_server_guide_toggle),
            style = MaterialTheme.typography.bodySmall,
            color = theme.textMuted,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { guideExpanded = !guideExpanded }
                .padding(vertical = Spacing.xs)
                .testTag("local_server_guide_toggle"),
        )
        if (guideExpanded) {
            LocalServerGuide(context)
        }
    }
}

@Composable
@Suppress("FunctionNaming", "LongMethod")
private fun LocalServerGuide(context: Context) {
    val theme = LocalOpenCodeTheme.current
    val termuxInstalled = TermuxLocalServer.isTermuxInstalled(context)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(theme.backgroundElement, ChatShapes.card)
            .border(Sizing.strokeMd, theme.backgroundPanel, ChatShapes.card)
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = stringResource(R.string.local_server_guide_intro),
            style = MaterialTheme.typography.bodySmall,
            color = theme.textMuted,
        )
        Text(
            text = (if (termuxInstalled) "✓ " else "1. ") + stringResource(R.string.local_server_step_install),
            style = MaterialTheme.typography.bodyMedium,
            color = theme.text,
        )
        if (!termuxInstalled) {
            TuiOutlinedButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(TermuxLocalServer.TERMUX_DOWNLOAD_URL))
                    )
                }
            }) {
                Text(stringResource(R.string.local_server_download_termux))
            }
        }
        Text(
            text = "2. " + stringResource(R.string.local_server_step_setup),
            style = MaterialTheme.typography.bodyMedium,
            color = theme.text,
        )
        Text(
            text = TermuxLocalServer.SETUP_COMMAND,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = theme.textMuted,
            modifier = Modifier
                .fillMaxWidth()
                .background(theme.background, ChatShapes.card)
                .padding(Spacing.sm),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            TuiOutlinedButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("OpenCode setup", TermuxLocalServer.SETUP_COMMAND))
                Toast.makeText(context, R.string.local_server_copied, Toast.LENGTH_SHORT).show()
            }) {
                Text(stringResource(R.string.local_server_copy))
            }
            TuiOutlinedButton(
                onClick = { TermuxLocalServer.openTermux(context) },
                enabled = termuxInstalled,
            ) {
                Text(stringResource(R.string.local_server_open_termux))
            }
        }
        Text(
            text = "3. " + stringResource(R.string.local_server_step_start),
            style = MaterialTheme.typography.bodyMedium,
            color = theme.text,
        )
        Text(
            text = stringResource(R.string.local_server_guide_notes),
            style = MaterialTheme.typography.bodySmall,
            color = theme.textMuted,
        )
    }
}
