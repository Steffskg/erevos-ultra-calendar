package gr.erevos.calendar

import gr.erevos.calendar.data.Kind
import gr.erevos.calendar.sync.Family
import gr.erevos.calendar.sync.FamilyCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

/**
 * The same remote sync against the real public server. Uses ~15 of the 250 free daily messages,
 * so it only runs on request:  EREVOS_LIVE_NTFY=1 ./gradlew testDebugUnitTest --tests '*LiveNtfyTest*'
 */
class LiveNtfyTest {
    private val server = System.getenv("EREVOS_NTFY_URL") ?: "https://ntfy.sh"
    private val nodes = ArrayList<RelayNode>()

    @Before fun onlyOnRequest() {
        assumeTrue("set EREVOS_LIVE_NTFY=1 to run", System.getenv("EREVOS_LIVE_NTFY") == "1")
    }

    @After fun tearDown() = nodes.forEach { it.off() }

    private fun node(name: String, fam: Family) = RelayNode(name, fam, server).also { nodes.add(it) }

    /** Raw messages on the topic, exactly as the server stores them. */
    private fun topicMessages(fam: Family): List<String> {
        val c = URL("$server/${fam.relayTopic}/json?poll=1&since=all").openConnection() as HttpURLConnection
        return try {
            c.inputStream.bufferedReader().readLines().filter { it.isNotBlank() }
                .map { Json.parseToJsonElement(it).jsonObject }
                .filter { it["event"]?.jsonPrimitive?.content == "message" }
                .map { it.toString() }
        } finally {
            c.disconnect()
        }
    }

    @Test fun realServer() {
        val fam = FamilyCode.create("Live ${System.currentTimeMillis()}")
        val a = node("A", fam)
        val b = node("B", fam)
        a.store.put(Kind.EVENT, "e0", "{\"title\":\"Παιδίατρος Πέμπτη\"}")
        a.on(); b.on()
        val t0 = waitFor(30_000) { b.live().containsKey("e0") }
        println("first sync on $server: $t0 ms")
        assertTrue(t0 >= 0)

        a.store.put(Kind.ITEM, "i1", "{\"name\":\"Γάλα\"}")
        val t1 = waitFor(20_000) { b.live().containsKey("i1") }
        println("live A -> B: $t1 ms")
        assertTrue(t1 >= 0)
        b.store.put(Kind.BILL, "b1", "{\"title\":\"ΔΕΗ\"}")
        val t2 = waitFor(20_000) { a.live().containsKey("b1") }
        println("live B -> A: $t2 ms")
        assertTrue(t2 >= 0)

        Thread.sleep(8_000)
        val n1 = topicMessages(fam).size
        for (i in 0 until 10) {
            a.store.put(Kind.ITEM, "burst$i", "{\"name\":\"είδος $i\"}")
            Thread.sleep(150)
        }
        assertTrue(waitFor(20_000) { (0 until 10).all { b.live().containsKey("burst$it") } } >= 0)
        Thread.sleep(8_000)
        val n2 = topicMessages(fam).size
        println("10 quick edits -> ${n2 - n1} messages")
        assertTrue(n2 - n1 <= 2)

        for (i in 0 until 600) a.store.put(Kind.ITEM, "bulk$i", "{\"name\":\"Προϊόν $i με μεγάλη περιγραφή\"}")
        val t3 = waitFor(40_000) { b.live().size == a.live().size }
        println("600 records A -> B: $t3 ms")
        assertTrue(t3 >= 0)

        val c = node("C", fam)
        c.on()
        val t4 = waitFor(40_000) { c.live().size == a.live().size }
        println("new device C got ${c.live().size} records: $t4 ms")
        assertTrue(t4 >= 0)

        Thread.sleep(8_000)
        val raw = topicMessages(fam)
        println("messages stored on the server for this family: ${raw.size}; sample: ${raw.first().take(160)}")
        val plain = raw.any { it.contains("Γάλα") || it.contains("Παιδίατρος") || it.contains("ΔΕΗ") || it.contains("dev-A") || it.contains("bulk") }
        assertFalse("the server never sees plain text", plain)
        assertEquals(a.live(), b.live())
        assertEquals(a.live(), c.live())
    }
}
