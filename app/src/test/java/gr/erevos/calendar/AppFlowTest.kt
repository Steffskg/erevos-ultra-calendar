@file:OptIn(ExperimentalRoborazziApi::class)

package gr.erevos.calendar

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureScreenRoboImage
import gr.erevos.calendar.data.Kind
import gr.erevos.calendar.data.Prefs
import gr.erevos.calendar.data.Store
import gr.erevos.calendar.sync.FamilyCode
import gr.erevos.calendar.sync.SyncManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real app, end to end: first start, typing, saving, and two phones syncing over Wi-Fi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class AppFlowTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun firstStartCreateFamilyAddShoppingAndEvent() {
        Graph.prefs.setRelayOn(false) // tests never talk to the public server
        Graph.prefs.askedNotifications = true
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Νέα οικογένεια").performClick()
            val fields = compose.onAllNodes(hasSetTextAction())
            fields[0].performTextInput("Οικογένεια Τεστ")
            fields[1].performTextInput("Δημήτρης")
            compose.onNodeWithText("Δημιουργία").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Οικογένεια Τεστ").fetchSemanticsNodes().isNotEmpty() }
            captureScreenRoboImage("build/screens/20-after-create.png")
            assertEquals("Οικογένεια Τεστ", Graph.prefs.family.value?.name)
            assertEquals(4, Graph.repo.lists.value.size)

            // shopping: "Γάλα x2" becomes Γάλα, quantity 2
            tab("Ψώνια").performClick()
            compose.onNode(hasSetTextAction()).performTextInput("Γάλα x2")
            compose.onNodeWithContentDescription("Προσθήκη").performClick()
            compose.waitUntil(10_000) { Graph.repo.items.value.any { it.name == "Γάλα" && it.qty == "2" } }
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Γάλα").fetchSemanticsNodes().isNotEmpty() }
            captureScreenRoboImage("build/screens/21-shopping-added.png")

            // calendar: new event with a title
            tab("Ημερολόγιο").performClick()
            compose.onNodeWithContentDescription("Νέο γεγονός").performClick()
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Ηλεκτρολόγος στο σπίτι")
            clickVisible("Αποθήκευση") // the top-bar button; the one at the bottom of the form is off screen
            compose.waitUntil(10_000) { Graph.repo.events.value.any { it.title == "Ηλεκτρολόγος στο σπίτι" } }
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Ηλεκτρολόγος στο σπίτι").fetchSemanticsNodes().isNotEmpty() }
            captureScreenRoboImage("build/screens/22-event-added.png")
        }
    }

    private fun clickVisible(text: String) {
        val nodes = compose.onAllNodesWithText(text)
        val n = nodes.fetchSemanticsNodes().size
        for (i in 0 until n) {
            if (runCatching { nodes[i].assertIsDisplayed() }.isSuccess) {
                nodes[i].performClick()
                return
            }
        }
        throw AssertionError("no visible \"$text\"")
    }

    private fun tab(label: String) =
        compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    /** Separate settings per "phone" inside one test process. */
    private class PhoneContext(base: Context, private val suffix: String) : ContextWrapper(base) {
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
            super.getSharedPreferences(name + suffix, mode)
        override fun getApplicationContext(): Context = this
    }

    private class Phone(app: Application, suffix: String, fam: gr.erevos.calendar.sync.Family) {
        val ctx = PhoneContext(app, suffix)
        val prefs = Prefs(ctx)
        val store = Store(MemDb()) { prefs.deviceId }
        val mgr: SyncManager

        init {
            prefs.setFamily(fam)
            prefs.setRelayOn(false)
            mgr = SyncManager(ctx, store, prefs)
        }

        fun live() = store.recs.value.values.filter { !it.del }.associate { it.id to it.data }
    }

    @Test fun twoPhonesOnTheSameWifi() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fam = FamilyCode.create("Wi-Fi")
        val a = Phone(app, "_a", fam)
        val b = Phone(app, "_b", fam)
        a.store.put(Kind.EVENT, "e1", "από το A")
        b.store.put(Kind.BILL, "b1", "από το B")
        a.mgr.acquire("test")
        b.mgr.acquire("test")
        try {
            assertTrue(waitFor(10_000) { a.mgr.ui.value.port > 0 && b.mgr.ui.value.port > 0 } >= 0)
            // the same as "Σύνδεση με IP" (discovery by broadcast also runs, but networks differ)
            assertTrue(a.mgr.addManual("127.0.0.1:${b.mgr.ui.value.port}"))
            assertTrue(b.mgr.addManual("127.0.0.1:${a.mgr.ui.value.port}"))
            assertTrue("first sync", waitFor(15_000) { a.live().size == 2 && a.live() == b.live() } >= 0)
            b.store.put(Kind.ITEM, "i1", "Ψωμί")
            val t = waitFor(15_000) { a.live()["i1"] == "Ψωμί" }
            println("edit on B reached A over Wi-Fi in $t ms")
            assertTrue(t >= 0)
            a.store.delete("e1")
            assertTrue("deletion", waitFor(15_000) { !b.live().containsKey("e1") } >= 0)
        } finally {
            a.mgr.release("test")
            b.mgr.release("test")
            a.mgr.restart()
            b.mgr.restart()
        }
    }
}
