package app.beverageinventory.staff

import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.staff.FakeStaffApi
import app.beverageinventory.data.staff.StaffMember
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test
import org.junit.runner.RunWith

/** The intent that shares an invite: the Android chooser over an ACTION_SEND with a pt-BR text (#68). */
@RunWith(AndroidJUnit4::class)
class InviteSharingTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val bruno = with(FakeStaffApi.bruno) { StaffMember(id, name, username, active) }

    @Test
    fun aNewStaffInviteIsSharedAsTextThroughTheChooser() {
        val chooser = shareInviteIntent(context, InviteToShare(FakeStaffApi.CODE, EXPIRY))

        assertThat(chooser.action).isEqualTo(Intent.ACTION_CHOOSER)
        val send = sent(chooser)
        assertThat(send?.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(send?.type).isEqualTo("text/plain")
        // The manager picks the app: the invite is not tied to WhatsApp or email.
        assertThat(send?.`package`).isNull()
        assertThat(send?.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo(
            """
            Convite para entrar no app Estoque Pantanal.

            No app, toque em “Tenho um convite” e digite o código:
            ABCD-EFGH-IJKL

            O código vale até 17/03/2026 09:00 e só pode ser usado uma vez.
            """.trimIndent(),
        )
    }

    /** It goes through other apps, so it does not carry the name or the username of the member. */
    @Test
    fun aResetInviteSaysThatItIsForANewPassword() {
        val chooser = shareInviteIntent(context, InviteToShare(FakeStaffApi.CODE, EXPIRY, bruno))

        assertThat(sent(chooser)?.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo(
            """
            Convite para criar uma nova senha no app Estoque Pantanal.

            No app, toque em “Tenho um convite” e digite o código:
            ABCD-EFGH-IJKL

            O código vale até 17/03/2026 09:00 e só pode ser usado uma vez.
            """.trimIndent(),
        )
    }

    private fun sent(chooser: Intent): Intent? =
        IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)

    private companion object {
        const val EXPIRY = "17/03/2026 09:00"
    }
}
