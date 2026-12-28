package app.beverageinventory.order

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import app.beverageinventory.R

/** Opens the `wa.me` [link], in WhatsApp or in a browser. False when the phone has neither. */
internal fun Context.openWhatsApp(link: String): Boolean = try {
    startActivity(Intent(Intent.ACTION_VIEW, link.toUri()))
    true
} catch (_: ActivityNotFoundException) {
    false
}

/** Puts the [message] of an order on the clipboard, and says so. */
internal fun Context.copyMessage(message: String) {
    getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(getString(R.string.order_message), message))
    // Android 13 and later show what was copied themselves.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(this, R.string.order_copied, Toast.LENGTH_SHORT).show()
    }
}
