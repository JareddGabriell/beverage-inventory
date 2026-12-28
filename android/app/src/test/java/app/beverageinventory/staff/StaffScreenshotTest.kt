package app.beverageinventory.staff

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.staff.StaffError
import app.beverageinventory.data.staff.StaffMember
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The staff management in light and dark, with long pt-BR names (Roborazzi, #68). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class StaffScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun staff() = capture(darkTheme = false, loaded)

    @Test
    fun staffDark() = capture(darkTheme = true, loaded)

    /** The narrowest phone in use, with the largest text most people choose. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.3f)
    fun staffNarrowWithLargeText() = capture(darkTheme = false, loaded)

    @Test
    fun staffWithAnError() = capture(darkTheme = false, loaded.copy(error = StaffError.MemberInactive))

    @Test
    fun staffWithAnErrorDark() = capture(darkTheme = true, loaded.copy(error = StaffError.MemberInactive))

    @Test
    fun noStaff() = capture(darkTheme = false, StaffUiState(members = emptyList()))

    @Test
    fun noStaffDark() = capture(darkTheme = true, StaffUiState(members = emptyList()))

    @Test
    fun offline() = capture(darkTheme = false, StaffUiState(error = StaffError.NoConnection))

    @Test
    fun offlineDark() = capture(darkTheme = true, StaffUiState(error = StaffError.NoConnection))

    @Test
    fun memberMenu() = captureMenu(darkTheme = false)

    @Test
    fun memberMenuDark() = captureMenu(darkTheme = true)

    @Test
    fun deactivateWarning() = captureDialog(darkTheme = false) { DeactivateDialog(member, {}, {}) }

    @Test
    fun deactivateWarningDark() = captureDialog(darkTheme = true) { DeactivateDialog(member, {}, {}) }

    @Test
    fun newStaffInvite() = captureDialog(darkTheme = false) { InviteDialog(newStaff, {}, {}) }

    @Test
    fun newStaffInviteDark() = captureDialog(darkTheme = true) { InviteDialog(newStaff, {}, {}) }

    @Test
    fun resetInvite() = captureDialog(darkTheme = false) { InviteDialog(reset, {}, {}) }

    @Test
    fun resetInviteDark() = captureDialog(darkTheme = true) { InviteDialog(reset, {}, {}) }

    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.3f)
    fun resetInviteNarrowWithLargeText() = captureDialog(darkTheme = false) { InviteDialog(reset, {}, {}) }

    private fun capture(darkTheme: Boolean, state: StaffUiState) {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = darkTheme) { Surface { StaffScreen(state, StaffActions()) } }
        }
        compose.onRoot().captureRoboImage()
    }

    /** The items outside the menu, whose window Robolectric does not draw (docs/testing/README.md). */
    private fun captureMenu(darkTheme: Boolean) {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = darkTheme) {
                Surface(color = MenuDefaults.containerColor) {
                    Column(Modifier.width(IntrinsicSize.Max)) { MemberMenuItems(onInvite = {}, onDeactivate = {}) }
                }
            }
        }
        compose.onRoot().captureRoboImage()
    }

    private fun captureDialog(darkTheme: Boolean, dialog: @Composable () -> Unit) {
        compose.setContent { BeverageInventoryTheme(darkTheme = darkTheme, content = dialog) }
        compose.onNode(isDialog()).captureRoboImage()
    }

    /** Invented data (security.md). */
    private companion object {
        const val EXPIRY = "27/12/2026 18:45"
        const val CODE = "ABCD-EFGH-IJKL"

        val member = StaffMember("1", "Maria Aparecida dos Santos Albuquerque", "maria.aparecida.albuquerque", active = true)
        val loaded = StaffUiState(
            members = listOf(
                StaffMember("2", "Bruno Lima", "bruno.lima", active = true),
                StaffMember("3", "Carla Dias", "carla.dias", active = false),
                member,
            ),
        )
        val newStaff = InviteToShare(CODE, EXPIRY)
        val reset = InviteToShare(CODE, EXPIRY, member)
    }
}
