package gr.erevos.calendar

import gr.erevos.calendar.data.Agenda
import gr.erevos.calendar.data.AgendaData
import gr.erevos.calendar.data.Bill
import gr.erevos.calendar.data.BillType
import gr.erevos.calendar.data.Category
import gr.erevos.calendar.data.Doctor
import gr.erevos.calendar.data.Event
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.data.Kind
import gr.erevos.calendar.data.Member
import gr.erevos.calendar.data.Recurrence
import gr.erevos.calendar.data.Repeat
import gr.erevos.calendar.data.Store
import gr.erevos.calendar.sync.Crypto
import gr.erevos.calendar.sync.Family
import gr.erevos.calendar.sync.FamilyCode
import gr.erevos.calendar.sync.SyncResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.time.LocalDate
import kotlin.concurrent.thread

/** Wi-Fi sync protocol, store, crypto, recurrence and formatting. Plain JVM, no Android. */
class CoreTest {

    private fun sync(a: LanNode, b: LanNode, famA: Family, famB: Family = famA): Result<SyncResult> {
        val ss = ServerSocket(0)
        var serverErr: Throwable? = null
        val t = thread { try { ss.accept().use { b.engine.run(it, famB, false) } } catch (e: Throwable) { serverErr = e } }
        return try {
            val r = Socket("127.0.0.1", ss.localPort).use { a.engine.run(it, famA, true) }
            t.join()
            if (serverErr != null) Result.failure(serverErr!!) else Result.success(r)
        } catch (e: Throwable) {
            t.join()
            Result.failure(e)
        } finally {
            ss.close()
        }
    }

    @Test fun familyCodeRoundTrip() {
        val fam = FamilyCode.create("Οικογένεια Τεστ")
        val back = FamilyCode.decode(FamilyCode.encode(fam))!!
        assertEquals(fam.id, back.id)
        assertArrayEquals(fam.key, back.key)
        assertEquals("Οικογένεια Τεστ", back.name)
        assertEquals(fam.tag, back.tag)
        assertEquals(fam.relayTopic, back.relayTopic)
        assertNull(FamilyCode.decode("garbage"))
        assertNull(FamilyCode.decode("EREVOS1|x|AAAA|n"))
    }

    @Test fun derivedSecretsDifferPerFamily() {
        val a = FamilyCode.create("A")
        val b = FamilyCode.create("B")
        assertFalse(a.relayTopic == b.relayTopic)
        assertEquals(35, a.relayTopic.length) // "erv" + 128 bits hex
        assertFalse(a.relayKey.contentEquals(a.key))
        assertFalse(a.relayKey.contentEquals(a.backupKey))
    }

    @Test fun sealOpenAndTamper() {
        val k = Crypto.random(32)
        val ct = Crypto.seal(k, "μυστικό".toByteArray(), "aad".toByteArray())
        assertEquals("μυστικό", String(Crypto.open(k, ct, "aad".toByteArray())))
        ct[ct.size - 1] = (ct[ct.size - 1].toInt() xor 1).toByte()
        assertTrue(runCatching { Crypto.open(k, ct, "aad".toByteArray()) }.isFailure)
        val ok = Crypto.seal(k, "x".toByteArray(), "aad".toByteArray())
        assertTrue(runCatching { Crypto.open(k, ok, "other".toByteArray()) }.isFailure)
    }

    @Test fun inflateRefusesBombs() {
        val big = ByteArray(5_000_000)
        val packed = Crypto.deflate(big)
        assertTrue(packed.size < 20_000)
        assertTrue(runCatching { Crypto.inflate(packed, 1_000_000) }.isFailure)
        assertEquals(big.size, Crypto.inflate(packed).size)
    }

    @Test fun wifiSyncConvergesRelaysAndResolvesConflicts() {
        val fam = FamilyCode.create("Σπίτι")
        val a = LanNode("A")
        val b = LanNode("B")
        val c = LanNode("C")
        a.store.put(Kind.EVENT, "e1", "a1")
        a.store.put(Kind.EVENT, "e2", "a2")
        b.store.put(Kind.BILL, "b1", "b1")

        val r1 = sync(a, b, fam).getOrThrow()
        assertEquals(1, r1.received)
        assertEquals(2, r1.sent)
        assertEquals(3, a.live().size)
        assertEquals(a.live(), b.live())

        // C has never met A: it gets A's records through B
        sync(c, b, fam).getOrThrow()
        assertEquals(b.live(), c.live())

        // nothing new: nothing applied
        assertEquals(0, sync(a, b, fam).getOrThrow().received)

        // both edit the same record: the later edit wins everywhere
        a.store.put(Kind.EVENT, "e1", "A-edit")
        Thread.sleep(5)
        c.store.put(Kind.EVENT, "e1", "C-edit")
        sync(a, b, fam).getOrThrow(); sync(c, b, fam).getOrThrow(); sync(a, b, fam).getOrThrow()
        assertEquals("C-edit", a.live()["e1"])
        assertEquals(a.live(), b.live())
        assertEquals(a.live(), c.live())

        // deletions travel too
        b.store.delete("e2")
        sync(a, b, fam).getOrThrow(); sync(c, b, fam).getOrThrow()
        assertFalse(a.live().containsKey("e2"))
        assertFalse(c.live().containsKey("e2"))

        // many records, several batches
        for (i in 0 until 1200) a.store.put(Kind.ITEM, "i$i", "{\"n\":$i}")
        sync(a, c, fam).getOrThrow()
        assertEquals(a.live(), c.live())
    }

    @Test fun strangersAndForgedKeysAreRejected() {
        val fam = FamilyCode.create("Σπίτι")
        val a = LanNode("A")
        val b = LanNode("B")
        b.store.put(Kind.NOTE, "secret", "Wi-Fi: 1234")
        assertTrue(sync(a, b, fam, FamilyCode.create("Ξένοι")).isFailure)
        // someone who copied the public beacon tag but not the key
        assertTrue(sync(a, b, fam, Family(fam.id, fam.name, Crypto.random(32))).isFailure)
        assertTrue(a.live().isEmpty())
    }

    @Test fun storeSurvivesRestartAndClockNeverGoesBack() {
        val node = LanNode("A")
        node.store.put(Kind.EVENT, "e1", "x")
        val ts1 = node.store.get("e1")!!.ts
        val reloaded = Store(node.db) { node.id }
        assertEquals(node.store.recs.value.keys, reloaded.recs.value.keys)
        reloaded.put(Kind.EVENT, "e1", "y")
        assertTrue(reloaded.get("e1")!!.ts > ts1)
    }

    @Test fun mergeIgnoresOlderAndTracksSequence() {
        val a = LanNode("A")
        val b = LanNode("B")
        a.store.put(Kind.EVENT, "e1", "old")
        Thread.sleep(2)
        b.store.put(Kind.EVENT, "e1", "new")
        assertEquals(0, b.store.merge(listOf(a.store.get("e1")!!)))
        val range = a.store.mergeTracked(listOf(b.store.get("e1")!!))
        assertNotNull(range)
        assertEquals("new", a.live()["e1"])
        assertNull(a.store.mergeTracked(listOf(b.store.get("e1")!!)))
    }

    @Test fun recurrence() {
        val jan31 = LocalDate.of(2026, 1, 31)
        assertEquals(
            listOf(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 30)),
            Recurrence.occurrences(jan31, Repeat.MONTHLY, null, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 4, 30)),
        )
        assertEquals(
            listOf(LocalDate.of(2025, 2, 28), LocalDate.of(2026, 2, 28), LocalDate.of(2027, 2, 28), LocalDate.of(2028, 2, 29)),
            Recurrence.occurrences(LocalDate.of(2024, 2, 29), Repeat.YEARLY, null, LocalDate.of(2025, 1, 1), LocalDate.of(2028, 12, 31)),
        )
        assertEquals(
            4,
            Recurrence.occurrences(LocalDate.of(2026, 11, 3), Repeat.WEEKLY, LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 31)).size,
        )
        assertEquals(1, Recurrence.occurrences(LocalDate.of(2026, 11, 3), Repeat.NONE, null, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)).size)
    }

    @Test fun agendaBuildsDoctorBillAndBirthdayLines() {
        val data = AgendaData(
            events = listOf(Event("x", "Οδοντίατρος", "2026-11-03", start = "17:30", category = Category.DOCTOR, doctorId = "d1")),
            bills = listOf(Bill("b", "ΔΕΗ", BillType.ELECTRICITY, 4530, "2026-11-05")),
            members = listOf(Member("m", "Δημήτρης", birthday = "1990-11-04")),
            doctors = listOf(Doctor("d1", "Παπαδόπουλος", "Οδοντίατρος")),
        )
        val ag = Agenda.build(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), data)
        assertEquals("17:30", ag[LocalDate.of(2026, 11, 3)]!!.single().time)
        assertTrue(ag[LocalDate.of(2026, 11, 3)]!!.single().subtitle.startsWith("Παπαδόπουλος"))
        assertEquals("Κλείνει τα 36", ag[LocalDate.of(2026, 11, 4)]!!.single().subtitle)
        assertTrue(ag[LocalDate.of(2026, 11, 5)]!!.single().subtitle.contains("45,30"))
    }

    @Test fun greekFormatting() {
        assertEquals(4530L, Fmt.parseMoney("45,30"))
        assertEquals(123456L, Fmt.parseMoney("1.234,56"))
        assertEquals(1200L, Fmt.parseMoney("12"))
        assertEquals(1250L, Fmt.parseMoney("12.5"))
        assertEquals(1250L, Fmt.parseMoney("€ 12,50"))
        assertNull(Fmt.parseMoney("abc"))
        assertEquals("γιατροσ ψωνια", Fmt.norm("Γιατρός Ψώνια"))
        assertEquals("Τρίτη 3 Νοεμβρίου", Fmt.dayLong(LocalDate.of(2026, 11, 3)))
        assertEquals("Νοέμβριος 2026", Fmt.month(java.time.YearMonth.of(2026, 11)))
        assertEquals("Δημήτρη", Fmt.vocative("Δημήτρης"))
        assertEquals("Ηλία", Fmt.vocative("Ηλίας"))
        assertEquals("Μαρία", Fmt.vocative("Μαρία"))
        assertEquals("Steff", Fmt.vocative("Steff"))
        assertNull(Fmt.vocative("Νίκος"))
    }
}
