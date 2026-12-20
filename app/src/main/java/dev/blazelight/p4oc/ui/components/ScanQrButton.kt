package dev.blazelight.p4oc.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RectangleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.blazelight.p4oc.R
import dev.blazelight.p4oc.core.connect.QrScanner
import dev.blazelight.p4oc.ui.theme.LocalOpenCodeTheme
import dev.blazelight.p4oc.ui.theme.Sizing
import dev.blazelight.p4oc.ui.theme.TuiCodeFontSize

/** Outlined button that opens the QR scanner; a scanned server link connects automatically. */
@Composable
fun scanQrButton(enabled: Boolean, modifier: Modifier = Modifier) {
    val theme = LocalOpenCodeTheme.current
    val context = LocalContext.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(Sizing.buttonHeightLg)
            .background(theme.background, RectangleShape)
            .border(1.dp, theme.primary, RectangleShape)
            .clickable(enabled = enabled, role = Role.Button) { QrScanner.scan(context) }
            .testTag("scan_qr_button"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.qr_scan).uppercase(),
            color = theme.primary,
            fontWeight = FontWeight.SemiBold,
            fontSize = TuiCodeFontSize.xxl,
            letterSpacing = 0.5.sp,
        )
    }
}
