package dev.blazelight.p4oc.core.connect

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanIntentResult
import com.journeyapps.barcodescanner.ScanOptions
import dev.blazelight.p4oc.R
import dev.blazelight.p4oc.core.log.AppLog

/**
 * QR scanning with the scanner built into the app (ZXing). It used to go through Google Play
 * services' code scanner, which closed the app on some phones; this one only needs the camera,
 * whose permission it asks for itself.
 */
object QrScanner {
    private const val TAG = "QrScanner"

    /** Returns a function that opens the scanner; a valid server link is handed to [ConnectLinks]. */
    @Composable
    fun rememberScanner(): () -> Unit {
        val context = LocalContext.current
        val prompt = androidx.compose.ui.res.stringResource(R.string.qr_scan_prompt)
        val launcher = rememberLauncherForActivityResult(ScanContract()) { result ->
            handleResult(context, result)
        }
        return {
            val options = ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt(prompt)
                .setBeepEnabled(false)
                .setOrientationLocked(false)
            try {
                launcher.launch(options)
            } catch (e: ActivityNotFoundException) {
                AppLog.w(TAG, "QR scanner unavailable", e)
                Toast.makeText(context, R.string.qr_scanner_unavailable, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun handleResult(context: Context, result: ScanIntentResult) {
        val contents = result.contents ?: return // cancelled or camera refused
        val link = ConnectLinks.parse(contents)
        if (link == null) {
            Toast.makeText(context, R.string.qr_invalid, Toast.LENGTH_LONG).show()
        } else {
            ConnectLinks.offer(link)
        }
    }
}
