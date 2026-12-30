@file:OptIn(ExperimentalRoborazziApi::class)

package gr.erevos.calendar

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureScreenRoboImage
import gr.erevos.calendar.data.Category
import gr.erevos.calendar.ui.ErevosRoot
import gr.erevos.calendar.ui.ErevosTheme
import gr.erevos.calendar.ui.MainApp
import gr.erevos.calendar.ui.Nav
import gr.erevos.calendar.ui.Screen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders every screen with an invented family and saves it as a PNG in app/build/screens/.
 * A crash, a layout exception or a missing state anywhere in a screen fails the test.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private fun show(name: String, light: Boolean = false, action: () -> Unit = {}, setup: Nav.() -> Unit) {
        Demo.seed()
        val nav = Nav()
        nav.setup()
        compose.setContent { ErevosTheme(!light) { MainApp(nav) } }
        compose.waitForIdle()
        action()
        compose.waitForIdle()
        captureScreenRoboImage("build/screens/$name.png")
    }

    @Test fun onboarding() {
        Graph.prefs.setRelayOn(false)
        compose.setContent { ErevosRoot() }
        compose.waitForIdle()
        captureScreenRoboImage("build/screens/01-welcome.png")
        compose.onNodeWithText("Νέα οικογένεια").performClick()
        compose.waitForIdle()
        captureScreenRoboImage("build/screens/01b-new-family.png")
    }

    @Test fun home() = show("02-home") { }

    @Test fun homeLight() = show("02b-home-light", light = true) { }

    @Config(qualifiers = "w360dp-h740dp-xhdpi")
    @Test fun homeSmallPhone() = show("02c-home-small-phone") { }

    @Test fun calendarMonth() = show("03-calendar") { tab(Screen.Calendar) }

    @Test fun calendarList() = show("03b-calendar-list", action = {
        compose.onNodeWithContentDescription("Προβολή").performClick()
    }) { tab(Screen.Calendar) }

    @Test fun doctorAppointment() = show("04-appointment") {
        val ev = Graph.repo.events.value.first { it.category == Category.DOCTOR && it.start == "17:30" }
        push(Screen.EditEvent(id = ev.id))
    }

    @Test fun bills() = show("05-bills") { tab(Screen.Bills) }

    @Test fun newBill() = show("05b-new-bill") { push(Screen.EditBill(null)) }

    @Test fun shopping() = show("06-shopping") { tab(Screen.Shopping) }

    @Test fun more() = show("07-more") { tab(Screen.More) }

    @Test fun doctors() = show("08-doctors") { push(Screen.Doctors) }

    @Test fun doctorDetail() = show("08b-doctor") {
        push(Screen.DoctorDetail(Graph.repo.doctors.value.first { it.specialty == "Παιδίατρος" }.id))
    }

    @Test fun todos() = show("09-todos") { push(Screen.Todos()) }

    @Test fun notes() = show("10-notes") { push(Screen.Notes) }

    @Test fun family() = show("11-family") { push(Screen.Family) }

    @Test fun devices() = show("12-devices") { push(Screen.Devices) }

    @Test fun inviteQr() = show("12b-invite-qr", action = {
        compose.onNodeWithText("Πρόσθεσε συσκευή (QR)").performClick()
    }) { push(Screen.Devices) }

    @Test fun settings() = show("13-settings") { push(Screen.Settings) }

    @Test fun search() = show("14-search", action = {
        compose.onNode(hasSetTextAction()).performTextInput("γιατρ")
    }) { push(Screen.Search) }
}
