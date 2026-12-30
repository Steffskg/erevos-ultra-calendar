package gr.erevos.calendar

import gr.erevos.calendar.data.Kind
import gr.erevos.calendar.data.Rec
import gr.erevos.calendar.sync.FamilyCode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Remote sync through an imitation ntfy server on 127.0.0.1. */
class RelayTest {
    private lateinit var ntfy: FakeNtfy
    private val nodes = ArrayList<RelayNode>()

    @Before fun setUp() {
        ntfy = FakeNtfy()
    }

    @After fun tearDown() {
        nodes.forEach { it.off() }
        ntfy.close()
    }

    private fun node(name: String, fam: gr.erevos.calendar.sync.Family) = RelayNode(name, fam, ntfy.url).also { nodes.add(it) }

    /** Waits until no message has been published for [quietMs]. */
    private fun settle(quietMs: Long = 7_000, maxMs: Long = 40_000) {
        val t0 = System.currentTimeMillis()
        var last = ntfy.published.get()
        var since = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < maxMs) {
            Thread.sleep(250)
            val n = ntfy.published.get()
            if (n != last) {
                last = n
                since = System.currentTimeMillis()
            } else if (System.currentTimeMillis() - since >= quietMs) {
                return
            }
        }
    }

    @Test fun liveSyncCatchUpBulkAndSecrecy() {
        val fam = FamilyCode.create("Μακριά")
        val a = node("A", fam)
        val b = node("B", fam)
        a.store.put(Kind.EVENT, "e0", "{\"pre\":\"before remote sync\"}")
        a.on(); b.on()
        assertTrue("B gets A's existing data", waitFor(20_000) { b.live().containsKey("e0") } >= 0)

        a.store.put(Kind.EVENT, "e1", "{\"title\":\"Οδοντίατρος 17:30\"}")
        assertTrue("live A -> B", waitFor(15_000) { b.live()["e1"] != null } >= 0)
        b.store.put(Kind.ITEM, "i1", "{\"name\":\"Γάλα\"}")
        assertTrue("live B -> A", waitFor(15_000) { a.live()["i1"] != null } >= 0)

        val leaked = ntfy.bodies.any { it.contains("Οδοντίατρος") || it.contains("Γάλα") || it.contains("dev-A") }
        assertFalse("the server never sees plain text", leaked)

        // idle: no echo traffic
        settle()
        val p1 = ntfy.published.get()
        Thread.sleep(8_000)
        assertEquals("no echo loop", p1, ntfy.published.get())

        // a burst of edits goes out as one or two messages, not ten
        for (i in 0 until 10) {
            a.store.put(Kind.ITEM, "burst$i", "{\"name\":\"item $i\"}")
            Thread.sleep(150)
        }
        assertTrue(waitFor(15_000) { (0 until 10).all { b.live().containsKey("burst$it") } } >= 0)
        settle()
        assertTrue("burst batched (${ntfy.published.get() - p1} messages)", ntfy.published.get() - p1 <= 2)

        // B offline for a while (server cache still has everything)
        b.off()
        a.store.put(Kind.BILL, "b1", "{\"title\":\"ΔΕΗ\"}")
        a.store.delete("e1")
        settle(3_000)
        b.on()
        assertTrue("B back: new bill + deletion", waitFor(15_000) { b.live()["b1"] != null && !b.live().containsKey("e1") } >= 0)

        // B offline > 12 h: the server forgot everything, A answers B's catch-up request
        b.off()
        a.store.put(Kind.NOTE, "n1", "{\"body\":\"Wi-Fi\"}")
        settle(3_000)
        ntfy.expireAll()
        b.state.cursorTime = System.currentTimeMillis() / 1000 - 13 * 3600
        b.on()
        assertTrue("catch-up after > 12 h", waitFor(25_000) { b.live()["n1"] != null } >= 0)

        // 600 changes travel as an encrypted file
        for (i in 0 until 600) a.store.put(Kind.ITEM, "bulk$i", "{\"name\":\"Προϊόν $i με μεγάλη περιγραφή\"}")
        assertTrue("bulk A -> B", waitFor(25_000) { b.live().size == a.live().size } >= 0)
        assertTrue("bulk went as a file", ntfy.attachments.get() >= 1)

        // a brand-new phone joins from far away while the server cache is empty
        settle()
        ntfy.expireAll()
        val c = node("C", fam)
        c.on()
        assertTrue("new device gets the whole history", waitFor(30_000) { c.live().size == a.live().size } >= 0)
        c.store.put(Kind.EVENT, "e9", "{\"title\":\"from C\"}")
        assertTrue("C -> A, B", waitFor(15_000) { a.live()["e9"] != null && b.live()["e9"] != null } >= 0)
        settle()
        assertEquals(a.live(), b.live())
        assertEquals(b.live(), c.live())
    }

    @Test fun wifiLearnedRecordsAreForwardedOnlyWhenTheirAuthorIsOffTheRelay() {
        val fam = FamilyCode.create("Σπίτι")
        val a = node("A", fam)
        val b = node("B", fam)
        val far = node("F", fam)
        a.on(); b.on(); far.on()
        // let everyone see everyone on the relay
        a.store.put(Kind.NOTE, "hello-a", "{}")
        b.store.put(Kind.NOTE, "hello-b", "{}")
        assertTrue(waitFor(20_000) { far.live().size == 2 } >= 0)
        settle()

        // A edits; B learns it over Wi-Fi as well. A publishes it, B must not publish it again.
        val before = ntfy.published.get()
        a.store.put(Kind.EVENT, "home", "{\"t\":\"at home\"}")
        b.store.merge(listOf(a.store.get("home")!!))
        assertTrue(waitFor(15_000) { far.live().containsKey("home") } >= 0)
        settle()
        assertEquals("one message per change", 1, ntfy.published.get() - before)

        // W has no internet; B learns W's edit over Wi-Fi and forwards it to the far phone
        val w = LanNode("W")
        w.store.put(Kind.ITEM, "from-w", "{\"name\":\"Ψωμί\"}")
        b.store.merge(listOf<Rec>(w.store.get("from-w")!!))
        b.relay.requestFlush()
        assertTrue("forwarded for a phone without internet", waitFor(15_000) { far.live().containsKey("from-w") } >= 0)
    }

    @Test fun anotherFamilyOnTheSameServerSeesNothing() {
        val fam = FamilyCode.create("Εμείς")
        val a = node("A", fam)
        val x = node("X", FamilyCode.create("Ξένοι"))
        a.on(); x.on()
        a.store.put(Kind.NOTE, "secret", "{\"body\":\"κωδικός\"}")
        settle()
        assertTrue(x.live().isEmpty())
    }

    @Test fun backgroundPollPicksUpChangesWithoutSpamming() {
        val fam = FamilyCode.create("Παρασκήνιο")
        val a = node("A", fam)
        val b = node("B", fam)
        a.on(); b.on()
        a.store.put(Kind.NOTE, "x", "{}")
        assertTrue(waitFor(20_000) { b.live().containsKey("x") } >= 0)
        settle()
        b.off()
        a.store.put(Kind.TODO, "t1", "{\"title\":\"Λάδια αυτοκινήτου\"}")
        settle(3_000)
        b.relay.pollOnce()
        assertTrue(b.live().containsKey("t1"))
        assertEquals(0, b.relay.pollOnce())
        val before = ntfy.published.get()
        b.relay.pollOnce(); b.relay.pollOnce()
        assertEquals("repeated polls send nothing", before, ntfy.published.get())
    }
}
