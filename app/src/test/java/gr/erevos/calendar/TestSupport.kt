package gr.erevos.calendar

import gr.erevos.calendar.data.Rec
import gr.erevos.calendar.data.RecDb
import gr.erevos.calendar.data.Store
import gr.erevos.calendar.sync.Family
import gr.erevos.calendar.sync.Marks
import gr.erevos.calendar.sync.RelayClient
import gr.erevos.calendar.sync.RelayState
import gr.erevos.calendar.sync.SyncEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class MemDb : RecDb {
    private val rows = LinkedHashMap<String, Pair<Rec, Long>>()

    @Synchronized override fun loadAll() = rows.values.toList()

    @Synchronized override fun writeAll(rows: List<Pair<Rec, Long>>) {
        for (p in rows) this.rows[p.first.id] = p
    }

    @Synchronized override fun since(after: Long, limit: Int) =
        rows.values.filter { it.second > after }.sortedBy { it.second }.take(limit).map { it.second to it.first }

    @Synchronized override fun wipe() = rows.clear()
}

class MemMarks : Marks {
    private val m = ConcurrentHashMap<String, Long>()
    override fun get(peer: String) = m[peer] ?: 0L
    override fun set(peer: String, v: Long) {
        m[peer] = v
    }
}

/** A device for the Wi-Fi protocol tests. */
class LanNode(name: String) {
    val id = "dev-$name"
    val db = MemDb()
    val store = Store(db) { id }
    val engine = SyncEngine(store, { id }, { "Phone $name" }, MemMarks())
    fun live() = store.recs.value.values.filter { !it.del }.associate { it.id to it.data }
}

class TestRelayState(override val url: String) : RelayState {
    override val enabled = true
    @Volatile override var cursorTime = 0L
    @Volatile override var pubSeq = 0L
}

/** A device for the relay tests. */
class RelayNode(name: String, fam: Family, url: String) {
    val id = "dev-$name"
    val store = Store(MemDb()) { id }
    val state = TestRelayState(url)
    val relay = RelayClient(store, { id }, { fam }, state)
    private var scope: CoroutineScope? = null
    fun live() = store.recs.value.values.filter { !it.del }.associate { it.id to it.data }
    fun on() {
        val s = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = s
        relay.start(s)
    }
    fun off() {
        relay.stop()
        scope?.cancel()
        scope = null
    }
}

/** Polls [cond] every 100 ms; returns the milliseconds it took, or -1 on timeout. */
fun waitFor(ms: Long, cond: () -> Boolean): Long {
    val t0 = System.currentTimeMillis()
    while (System.currentTimeMillis() - t0 < ms) {
        if (cond()) return System.currentTimeMillis() - t0
        Thread.sleep(100)
    }
    return if (cond()) System.currentTimeMillis() - t0 else -1
}

/**
 * A small imitation of an ntfy server on 127.0.0.1 (plain sockets, HTTP/1.1, one request per
 * connection): publish (POST text / PUT file), JSON stream and poll with since=all|<unix seconds>,
 * attachments, message cache, and ntfy.sh's size limits.
 */
class FakeNtfy : AutoCloseable {
    private data class Msg(val time: Long, val topic: String, val json: String)

    private val cache = CopyOnWriteArrayList<Msg>()
    private val files = ConcurrentHashMap<String, ByteArray>()
    private val subs = CopyOnWriteArrayList<Pair<String, LinkedBlockingQueue<String>>>()
    private val ids = AtomicInteger()
    val published = AtomicInteger()
    val bodies = CopyOnWriteArrayList<String>()
    val attachments = AtomicInteger()
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool()
    val url: String get() = "http://127.0.0.1:${server.localPort}"

    init {
        pool.execute {
            while (!server.isClosed) {
                val sock = try { server.accept() } catch (e: Exception) { break }
                pool.execute {
                    try {
                        sock.use { handle(it) }
                    } catch (e: Exception) {
                    }
                }
            }
        }
    }

    private fun now() = System.currentTimeMillis() / 1000

    private class Req(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: ByteArray)

    private fun readReq(ins: InputStream): Req {
        fun line(): String {
            val sb = StringBuilder()
            while (true) {
                val c = ins.read()
                if (c < 0 || c == '\n'.code) break
                if (c != '\r'.code) sb.append(c.toChar())
            }
            return sb.toString()
        }
        val first = line().split(" ")
        val headers = HashMap<String, String>()
        while (true) {
            val l = line()
            if (l.isEmpty()) break
            val i = l.indexOf(':')
            if (i > 0) headers[l.substring(0, i).trim().lowercase()] = String(l.substring(i + 1).trim().toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8)
        }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        val body = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = ins.read(body, off, len - off)
            if (n < 0) break
            off += n
        }
        val target = first.getOrElse(1) { "/" }
        val path = target.substringBefore("?").trim('/')
        val query = target.substringAfter("?", "").split("&").filter { it.contains("=") }
            .associate { it.substringBefore("=") to it.substringAfter("=") }
        return Req(first[0], path, query, headers, body)
    }

    private fun respond(out: OutputStream, code: Int, body: ByteArray = ByteArray(0)) {
        out.write("HTTP/1.1 $code X\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(body)
        out.flush()
    }

    private fun handle(sock: Socket) {
        val ins = sock.getInputStream().buffered()
        val out = sock.getOutputStream()
        val r = readReq(ins)
        if (r.path.startsWith("file/")) {
            val b = files[r.path.removePrefix("file/")]
            if (b == null) respond(out, 404) else respond(out, 200, b)
            return
        }
        if ((r.method == "POST" || r.method == "PUT") && !r.path.contains("/")) {
            val id = "m" + ids.incrementAndGet()
            val t = now()
            val fname = r.headers["x-filename"]
            val json = if (fname != null) {
                if (r.body.size > 2 * 1024 * 1024) return respond(out, 413)
                files[id] = r.body
                attachments.incrementAndGet()
                buildJsonObject {
                    put("id", id); put("time", t); put("event", "message"); put("topic", r.path)
                    put("message", r.headers["x-message"] ?: "")
                    put("attachment", buildJsonObject { put("name", fname); put("url", "$url/file/$id"); put("size", r.body.size) })
                }.toString()
            } else {
                if (r.body.size > 4096) return respond(out, 413)
                val text = String(r.body, Charsets.UTF_8)
                bodies.add(text)
                buildJsonObject { put("id", id); put("time", t); put("event", "message"); put("topic", r.path); put("message", text) }.toString()
            }
            published.incrementAndGet()
            cache.add(Msg(t, r.path, json))
            subs.filter { it.first == r.path }.forEach { it.second.offer(json) }
            respond(out, 200, json.toByteArray())
            return
        }
        if (r.method == "GET" && r.path.endsWith("/json")) {
            val topic = r.path.removeSuffix("/json")
            val since = r.query["since"]
            val backlog = cache.filter { it.topic == topic }.filter { m ->
                when {
                    since == null -> false
                    since == "all" -> true
                    since.toLongOrNull() != null -> m.time >= since.toLong()
                    else -> true
                }
            }
            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/x-ndjson\r\nConnection: close\r\n\r\n".toByteArray())
            fun line(s: String) {
                out.write((s + "\n").toByteArray())
                out.flush()
            }
            if (r.query["poll"] == "1") {
                backlog.forEach { line(it.json) }
                return
            }
            val queue = LinkedBlockingQueue<String>()
            val sub = topic to queue
            subs.add(sub)
            try {
                line(buildJsonObject { put("id", "o"); put("time", now()); put("event", "open"); put("topic", topic) }.toString())
                backlog.forEach { line(it.json) }
                while (!server.isClosed) {
                    val m = queue.poll(2, TimeUnit.SECONDS)
                    if (m == null) line(buildJsonObject { put("id", "k"); put("time", now()); put("event", "keepalive"); put("topic", topic) }.toString())
                    else line(m)
                }
            } finally {
                subs.remove(sub)
            }
            return
        }
        respond(out, 404)
    }

    /** What ntfy.sh does after 12 h (messages) and 3 h (files). */
    fun expireAll() {
        cache.clear()
        files.clear()
    }

    override fun close() {
        server.close()
        pool.shutdownNow()
    }
}
