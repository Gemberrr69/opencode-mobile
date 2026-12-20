package dev.blazelight.p4oc.core.connect

import android.content.Context
import android.widget.Toast
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import dev.blazelight.p4oc.R

/**
 * Scans a QR code with Google's code scanner (no camera permission needed: the scanner UI runs in
 * Google Play services) and hands a valid server link to [ConnectLinks].
 */
object QrScanner {
    fun scan(context: Context) {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        GmsBarcodeScanning.getClient(context, options)
            .startScan()
            .addOnSuccessListener { barcode ->
                val link = ConnectLinks.parse(barcode.rawValue)
                if (link == null) {
                    Toast.makeText(context, R.string.qr_invalid, Toast.LENGTH_LONG).show()
                } else {
                    ConnectLinks.offer(link)
                }
            }
            .addOnFailureListener {
                Toast.makeText(context, R.string.qr_scanner_unavailable, Toast.LENGTH_LONG).show()
            }
    }
}
