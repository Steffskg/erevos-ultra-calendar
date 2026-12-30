package gr.erevos.calendar.sync

import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object Crypto {
    private val rnd = SecureRandom()

    fun random(n: Int): ByteArray = ByteArray(n).also { rnd.nextBytes(it) }

    fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    /** HKDF-SHA256 (RFC 5869). */
    fun hkdf(ikm: ByteArray, salt: ByteArray, info: String, len: Int = 32): ByteArray {
        val prk = hmac(salt, ikm)
        val out = ByteArrayOutputStream()
        var t = ByteArray(0)
        var i = 1
        while (out.size() < len) {
            t = hmac(prk, t + info.toByteArray(Charsets.UTF_8) + byteArrayOf(i.toByte()))
            out.write(t)
            i++
        }
        return out.toByteArray().copyOf(len)
    }

    fun gcm(mode: Int, key: ByteArray, nonce: ByteArray, data: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(data)
    }

    /** AES-256-GCM with a random nonce: nonce(12) || ciphertext+tag. */
    fun seal(key: ByteArray, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val n = random(12)
        return n + gcm(Cipher.ENCRYPT_MODE, key, n, plain, aad)
    }

    fun open(key: ByteArray, blob: ByteArray, aad: ByteArray? = null): ByteArray {
        require(blob.size > 28) { "too short" }
        return gcm(Cipher.DECRYPT_MODE, key, blob.copyOfRange(0, 12), blob.copyOfRange(12, blob.size), aad)
    }

    fun deflate(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        DeflaterOutputStream(bos, Deflater(Deflater.BEST_COMPRESSION, true)).use { it.write(data) }
        return bos.toByteArray()
    }

    /** Inflates, refusing to produce more than [max] bytes (no zip bombs). */
    fun inflate(data: ByteArray, max: Int = 64 * 1024 * 1024): ByteArray {
        val out = ByteArrayOutputStream()
        InflaterInputStream(data.inputStream(), Inflater(true)).use { ins ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > max) throw java.io.IOException("too large")
            }
        }
        return out.toByteArray()
    }

    fun hex(b: ByteArray): String {
        val sb = StringBuilder(b.size * 2)
        for (x in b) {
            val v = x.toInt() and 0xFF
            sb.append("0123456789abcdef"[v shr 4]).append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }
}

/**
 * A family = a shared 256-bit secret. Every device holding it can sync; nobody else can
 * even read the traffic. The secret is only ever handed over by QR code / pairing code.
 */
class Family(val id: String, val name: String, val key: ByteArray) {
    /** Public, non-secret tag used in discovery beacons so devices find their own family. */
    val tag: String by lazy { Crypto.hex(Crypto.hmac(key, "erevos-beacon:$id".toByteArray(Charsets.UTF_8)).copyOf(8)) }

    /** Key for encrypted backups, separate from the sync keys. */
    val backupKey: ByteArray by lazy { Crypto.hkdf(key, id.toByteArray(Charsets.UTF_8), "erevos-backup") }

    /** Secret, unguessable topic on the public relay (128 bits), derived from the family key. */
    val relayTopic: String by lazy { "erv" + Crypto.hex(Crypto.hmac(key, "erevos-relay-topic:$id".toByteArray(Charsets.UTF_8)).copyOf(16)) }

    /** End-to-end key for everything sent through the relay. */
    val relayKey: ByteArray by lazy { Crypto.hkdf(key, id.toByteArray(Charsets.UTF_8), "erevos-relay-v1") }
}

object FamilyCode {
    private const val PREFIX = "EREVOS1"

    fun create(name: String): Family =
        Family(Crypto.hex(Crypto.random(8)), name.trim().ifBlank { "Η οικογένειά μας" }, Crypto.random(32))

    fun encode(f: Family): String = listOf(
        PREFIX,
        f.id,
        Base64.getUrlEncoder().withoutPadding().encodeToString(f.key),
        URLEncoder.encode(f.name, "UTF-8"),
    ).joinToString("|")

    fun decode(s: String): Family? = try {
        val p = s.trim().split("|")
        if (p.size < 4 || p[0] != PREFIX || p[1].isBlank()) {
            null
        } else {
            val key = Base64.getUrlDecoder().decode(p[2])
            if (key.size != 32) null else Family(p[1], URLDecoder.decode(p[3], "UTF-8"), key)
        }
    } catch (e: Exception) {
        null
    }
}
