package gr.erevos.calendar.sync

import gr.erevos.calendar.data.Rec
import gr.erevos.calendar.data.Store
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher

/** Remembers, per peer device, the highest peer sequence number already received. */
interface Marks {
    fun get(peer: String): Long
    fun set(peer: String, v: Long)
}

class SyncResult(val peerId: String, val peerName: String, val received: Int, val sent: Int)

/**
 * One sync session over a TCP socket.
 *
 * Handshake (plaintext): protocol id, family tag, 16-byte nonces from both sides.
 * Keys: HKDF-SHA256(familyKey, nonceC||nonceS) → one AES-256-GCM key per direction.
 * Every frame after that is encrypted and authenticated with a counter nonce, so a device
 * without the family key cannot read, forge, reorder or replay anything.
 *
 * Exchange (encrypted, half-duplex, deadlock free):
 *   C: hello      S: hello
 *   C: pull(since=mark[S])        S: batch… done
 *   S: pull(since=mark[C])        C: batch… done
 *   S: bye
 */
class SyncEngine(
    private val store: Store,
    private val deviceId: () -> String,
    private val deviceName: () -> String,
    private val marks: Marks,
) {
    companion object {
        const val PROTO = "ERVS1"
        const val BATCH = 250
        const val MAX_FRAME = 16 * 1024 * 1024
    }

    fun run(sock: Socket, fam: Family, initiator: Boolean): SyncResult {
        sock.soTimeout = 20_000
        sock.tcpNoDelay = true
        val inp = DataInputStream(BufferedInputStream(sock.getInputStream()))
        val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))
        val mine = Crypto.random(16)
        val theirs = ByteArray(16)
        if (initiator) {
            out.writeUTF(PROTO)
            out.writeUTF(fam.tag)
            out.write(mine)
            out.flush()
            if (inp.readUTF() != PROTO) throw IOException("άγνωστο πρωτόκολλο")
            inp.readFully(theirs)
        } else {
            if (inp.readUTF() != PROTO) throw IOException("άγνωστο πρωτόκολλο")
            if (inp.readUTF() != fam.tag) throw IOException("άλλη οικογένεια")
            inp.readFully(theirs)
            out.writeUTF(PROTO)
            out.write(mine)
            out.flush()
        }
        val salt = if (initiator) mine + theirs else theirs + mine
        val c2s = Crypto.hkdf(fam.key, salt, "erevos-c2s")
        val s2c = Crypto.hkdf(fam.key, salt, "erevos-s2c")
        val ch = Channel(inp, out, if (initiator) c2s else s2c, if (initiator) s2c else c2s)

        val me = deviceId()
        ch.send(buildJsonObject {
            put("t", "hello")
            put("dev", me)
            put("name", deviceName())
        })
        val hello = ch.recv()
        if (hello.str("t") != "hello") throw IOException("λάθος χαιρετισμός")
        val peer = hello.str("dev")
        val peerName = hello.str("name").ifBlank { "Συσκευή" }
        if (peer.isBlank() || peer == me) throw IOException("σύνδεση με τον εαυτό")

        val received: Int
        val sent: Int
        if (initiator) {
            ch.send(pull(peer))
            received = receive(ch, peer)
            val p = ch.recv()
            if (p.str("t") != "pull") throw IOException("αναμενόταν pull")
            sent = sendSince(ch, p.long("since"), peer)
            ch.recv() // bye
        } else {
            val p = ch.recv()
            if (p.str("t") != "pull") throw IOException("αναμενόταν pull")
            sent = sendSince(ch, p.long("since"), peer)
            ch.send(pull(peer))
            received = receive(ch, peer)
            ch.send(buildJsonObject { put("t", "bye") })
        }
        return SyncResult(peer, peerName, received, sent)
    }

    private fun pull(peer: String) = buildJsonObject {
        put("t", "pull")
        put("since", marks.get(peer))
    }

    private fun receive(ch: Channel, peer: String): Int {
        var n = 0
        while (true) {
            val m = ch.recv()
            when (m.str("t")) {
                "batch" -> {
                    val recs = m["recs"]?.jsonArray?.map { Rec.fromJson(it.jsonObject) } ?: emptyList()
                    n += store.merge(recs)
                    marks.set(peer, m.long("upto"))
                }
                "done" -> {
                    marks.set(peer, m.long("upto"))
                    return n
                }
                else -> throw IOException("απρόσμενο μήνυμα")
            }
        }
    }

    /** Sends our records after [sinceIn]. Records the peer itself wrote are skipped (it has them). */
    private fun sendSince(ch: Channel, sinceIn: Long, peer: String): Int {
        var cursor = if (sinceIn < 0 || sinceIn > store.maxSeq()) 0L else sinceIn
        var sent = 0
        while (true) {
            val rows = store.since(cursor, BATCH)
            if (rows.isEmpty()) break
            cursor = rows.last().first
            val toSend = rows.filter { it.second.by != peer }
            sent += toSend.size
            val arr = JsonArray(toSend.map { it.second.toJson() })
            ch.send(buildJsonObject {
                put("t", "batch")
                put("upto", cursor)
                put("recs", arr)
            })
            if (rows.size < BATCH) break
        }
        ch.send(buildJsonObject {
            put("t", "done")
            put("upto", cursor)
        })
        return sent
    }

    private class Channel(
        private val inp: DataInputStream,
        private val out: DataOutputStream,
        private val sendKey: ByteArray,
        private val recvKey: ByteArray,
    ) {
        private var sc = 0L
        private var rc = 0L

        private fun nonce(c: Long): ByteArray = ByteBuffer.allocate(12).putInt(0).putLong(c).array()

        fun send(o: JsonObject) {
            val ct = Crypto.gcm(Cipher.ENCRYPT_MODE, sendKey, nonce(sc++), o.toString().toByteArray(Charsets.UTF_8))
            out.writeInt(ct.size)
            out.write(ct)
            out.flush()
        }

        fun recv(): JsonObject {
            val n = inp.readInt()
            if (n <= 16 || n > MAX_FRAME) throw IOException("λάθος πλαίσιο")
            val b = ByteArray(n)
            inp.readFully(b)
            val pt = try {
                Crypto.gcm(Cipher.DECRYPT_MODE, recvKey, nonce(rc++), b)
            } catch (e: GeneralSecurityException) {
                throw IOException("αποτυχία πιστοποίησης (λάθος κλειδί)")
            }
            return Json.parseToJsonElement(String(pt, Charsets.UTF_8)).jsonObject
        }
    }
}

private fun JsonObject.str(k: String): String = this[k]?.jsonPrimitive?.contentOrNull ?: ""
private fun JsonObject.long(k: String): Long = this[k]?.jsonPrimitive?.longOrNull ?: 0L
