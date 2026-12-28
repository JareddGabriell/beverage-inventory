package app.beverageinventory.order

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** What leaves the app with an order: the intent on the link and the text on the clipboard (#67). */
@RunWith(AndroidJUnit4::class)
class OrderHandOffTest {

    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    @Test
    fun theLinkOpensAsAViewIntent() {
        val link = "https://wa.me/5511900000000?text=Bom%20dia%20%26%20obrigado%21%0A%E2%80%A2"

        assertThat(activity.openWhatsApp(link)).isTrue()

        val intent = shadowOf(activity).nextStartedActivity
        assertThat(intent).isNotNull()
        assertThat(intent.action).isEqualTo(Intent.ACTION_VIEW)
        // The text stays encoded as it was: decoded once, it is what the manager wrote.
        assertThat(intent.data).isEqualTo(link.toUri())
        assertThat(intent.data?.getQueryParameter("text")).isEqualTo("Bom dia & obrigado!\n•")
    }

    /** No WhatsApp and no browser: rare, and not a reason to crash. */
    @Test
    fun aPhoneWithoutAnAppForTheLinkSaysSo() {
        shadowOf(activity.application).checkActivities(true)

        assertThat(activity.openWhatsApp("https://wa.me/?text=Oi")).isFalse()
    }

    @Test
    fun theMessageGoesToTheClipboard() {
        activity.copyMessage("Olá!\n• Suco: 6 un")

        val clip = activity.getSystemService<ClipboardManager>()?.primaryClip
        assertThat(clip?.getItemAt(0)?.text?.toString()).isEqualTo("Olá!\n• Suco: 6 un")
    }

    /** Android 13 and later show the copied text themselves: a second notice would repeat it. */
    @Test
    @Config(sdk = [33])
    fun aRecentAndroidConfirmsTheCopyItself() {
        activity.copyMessage("Olá!")

        assertThat(ShadowToast.getTextOfLatestToast()).isNull()
    }

    @Test
    @Config(sdk = [32])
    fun anOlderAndroidIsToldAboutTheCopy() {
        activity.copyMessage("Olá!")

        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo("Mensagem copiada")
    }
}
