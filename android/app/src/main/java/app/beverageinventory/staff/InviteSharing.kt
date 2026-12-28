package app.beverageinventory.staff

import android.content.Context
import android.content.Intent
import app.beverageinventory.R

/**
 * Opens the Android share sheet with the text of the [invite], for whatever
 * app the manager picks. The text goes through that app, so it leaves out who
 * the invite is for.
 */
internal fun shareInviteIntent(context: Context, invite: InviteToShare): Intent {
    val text = if (invite.member == null) R.string.staff_invite_text_new else R.string.staff_invite_text_reset
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, context.getString(text, invite.code, invite.expiresAt))
    return Intent.createChooser(send, null)
}
