package gr.erevos.calendar.sync

import gr.erevos.calendar.data.Rec
import gr.erevos.calendar.data.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.Collections
import java.util.Random
import kotlin.concurrent.thread

/** Persistent relay settings and cursors (device-local). */
interface RelayState {
    val enabled: Boolean
    val url: String

    /** Server time (unix seconds) of the last event we saw on the topic. 0 = never connected. */
    var cursorTime: Long

    /** Highest local sequence number already published to the relay. */
    var pubSeq: Long
}

data class RelayUi(
    val enabled: Boolean = false,
    val connected: Boolean = false,
    val server: String = "",
    val lastEventAt: Long = 0L,
    val lastRemoteAt: Long = 0L,
    val error: String = "",
    val sent: Int = 0,
    val received: Int = 0,
)

/**
 * Remote sync through a public ntfy server (default https://ntfy.sh).
 *
 * - The family has a secret topic (128-bit, derived from the family key). Nobody else can find it.
 * - Every message is compressed and encrypted end-to-end with AES-256-GCM (relay key derived from
 *   the family key; the topic is bound as associated data). The server only sees random bytes.
 * - Live: an open HTTP stream delivers changes within a second or two.
 * - Offline < 12 h: on reconnect we read the server's cache since our last cursor.
 * - Offline > 12 h or a new device: we publish an encrypted "request", and any family device that
 *   is online answers with the records changed since then (big answers go as encrypted files).
 * - Records that arrived from the relay are never re-published (no echo loops); records that
 *   arrived over the local network are forwarded, so a phone without internet still reaches everyone.
 */
class RelayClient(
    private val store: Store,
    private val deviceId: () -> String,
    private val family: () -> Family?,
    private val state: RelayState,
) {
    companion object {
        private const val PREFIX = "ERV1:"
        private const val INLINE_MAX = 3_900
        private const val GAP_SEC = 11 * 3600L
        private const val BATCH = 400
        private const val CHUNK = 2_000
        private const val MAX_BULK = 1_800_000 // ntfy.sh anonymous attachment limit is 2 MB
        private const val MAX_DOWNLOAD = 32 * 1024 * 1024
        private const val QUIET_MS = 2_000L
        private const val MAX_WAIT_MS = 6_000L
        private const val ACTIVE_MS = 15 * 60_000L
        private const val CATCHUP_EVERY_MS = 10 * 60_000L
    }

    private val _ui = MutableStateFlow(RelayUi())
    val ui: StateFlow<RelayUi> get() = _ui

    private var job: Job? = null
    @Volatile private var conn: HttpURLConnection? = null

    @Volatile var streaming: Boolean = false
        private set

    private val skip = ArrayList<LongRange>()
    private val answered: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val seen = LinkedHashSet<String>()
    private val pubLock = Any()
    private val rnd = Random()

    @Volatile private var flushRequested = true
    @Volatile private var firstPending = 0L
    @Volatile private var lastPending = 0L
    @Volatile private var lastCatchUp = 0L

    /** Family devices that published on the relay recently: they send their own changes themselves. */
    private val relayActive = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Called after records from the relay were applied. */
    var onRemoteApplied: (() -> Unit)? = null

    // ---- lifecycle --------------------------------------------------------------------

    @Synchronized
    fun start(scope: CoroutineScope) {
        if (job != null) return
        ui { it.copy(enabled = true, server = base()) }
        job = scope.launch {
            launch { streamLoop() }
            launch { publishLoop() }
            launch { store.localChanges.collect { requestFlush() } }
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
        try { conn?.disconnect() } catch (e: Exception) { }
        conn = null
        streaming = false
        ui { it.copy(connected = false, enabled = state.enabled) }
    }

    /** Something new to send (a local edit, or records learned over Wi-Fi). Sent once things settle. */
    fun requestFlush() {
        val now = System.currentTimeMillis()
        if (!flushRequested) firstPending = now
        lastPending = now
        flushRequested = true
    }

    /** Asks every online family device to resend everything (e.g. after restoring a phone). */
    fun requestFullResync() {
        val fam = family() ?: return
        thread(isDaemon = true) {
            try {
                requestCatchUp(fam, 0L, force = true)
            } catch (e: Exception) {
                ui { it.copy(error = "Αποστολή αιτήματος: ${e.message}") }
            }
        }
    }

    /**
     * One-shot check used by the periodic background job when the app is closed:
     * read what arrived, publish what is pending, ask for catch-up after a long gap.
     */
    fun pollOnce(): Int {
        val fam = family() ?: return 0
        if (!state.enabled || streaming) return 0
        val before = _ui.value.received
        val nowSec = System.currentTimeMillis() / 1000
        val gap = state.cursorTime == 0L || nowSec - state.cursorTime > GAP_SEC
        val reqSince = catchUpSince()
        val since = if (gap) "all" else (state.cursorTime - 120).toString()
        val c = http("${base()}/${fam.relayTopic}/json?poll=1&since=$since", "GET")
        try {
            val code = c.responseCode
            if (code != 200) throw IOException("HTTP $code")
            val serverNow = if (c.date > 0) c.date / 1000 else nowSec
            BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8)).use { r ->
                while (true) {
                    val line = r.readLine() ?: break
                    if (line.isNotBlank()) handleLine(fam, line)
                }
            }
            if (serverNow > state.cursorTime) state.cursorTime = serverNow
        } finally {
            c.disconnect()
        }
        if (gap) requestCatchUp(fam, reqSince, force = true)
        flushOutbox()
        return _ui.value.received - before
    }

    // ---- loops --------------------------------------------------------------------------

    private suspend fun streamLoop() {
        var backoff = 2_000L
        while (currentCoroutineContext().isActive) {
            val fam = family() ?: return
            if (!state.enabled) return
            try {
                val nowSec = System.currentTimeMillis() / 1000
                val gap = state.cursorTime == 0L || nowSec - state.cursorTime > GAP_SEC
                val reqSince = catchUpSince()
                val since = if (gap) "all" else (state.cursorTime - 120).toString()
                val c = http("${base()}/${fam.relayTopic}/json?since=$since", "GET")
                c.readTimeout = 100_000
                conn = c
                val code = c.responseCode
                if (code != 200) throw IOException("HTTP $code" + if (code == 429) " (πολλά αιτήματα, περιμένω)" else "")
                streaming = true
                backoff = 2_000L
                ui { it.copy(connected = true, error = "", server = base()) }
                if (gap) requestCatchUp(fam, reqSince, force = true)
                requestFlush()
                BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8)).use { r ->
                    while (true) {
                        val line = r.readLine() ?: break
                        if (line.isNotBlank()) handleLine(fam, line)
                    }
                }
                throw IOException("η σύνδεση έκλεισε")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ui { it.copy(connected = false, error = e.message ?: "σφάλμα δικτύου") }
            } finally {
                streaming = false
                try { conn?.disconnect() } catch (e: Exception) { }
                conn = null
            }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(60_000L)
        }
    }

    /**
     * Sends pending changes once the user pauses for [QUIET_MS] (at most [MAX_WAIT_MS] after the
     * first one), so a burst of edits goes out as one message and the free daily quota lasts.
     */
    private suspend fun publishLoop() {
        var lastCheck = 0L
        while (currentCoroutineContext().isActive) {
            delay(500)
            if (!streaming) continue
            val now = System.currentTimeMillis()
            val settled = flushRequested && (now - lastPending >= QUIET_MS || now - firstPending >= MAX_WAIT_MS)
            if (settled || now - lastCheck > 30_000) {
                flushRequested = false
                lastCheck = now
                try {
                    flushOutbox()
                } catch (e: Exception) {
                    requestFlush()
                    val msg = e.message ?: "σφάλμα"
                    ui { it.copy(error = "Αποστολή: $msg") }
                    delay(if (msg.contains("429")) 60_000 else 10_000)
                }
            }
        }
    }

    // ---- incoming -------------------------------------------------------------------------

    private fun handleLine(fam: Family, line: String) {
        val o = try {
            Json.parseToJsonElement(line).jsonObject
        } catch (e: Exception) {
            return
        }
        val time = o.long("time")
        if (time > state.cursorTime) state.cursorTime = time
        ui { it.copy(lastEventAt = System.currentTimeMillis()) }
        if (o.str("event") != "message") return
        if (!markSeen(o.str("id"))) return
        val env = try {
            openEnvelope(fam, o.str("message"))
        } catch (e: Exception) {
            return // not ours, or tampered with
        }
        val from = env.str("from")
        if (from == deviceId()) return
        if (from.isNotBlank()) relayActive[from] = System.currentTimeMillis()
        when (env.str("t")) {
            "chg", "snap" -> {
                if (env.str("t") == "snap") answered.add(env.str("req"))
                val recs = try {
                    if (env.bool("att")) {
                        val url = o["attachment"]?.jsonObject?.str("url").orEmpty()
                        if (url.isBlank()) emptyList() else decodeBulk(fam, download(url))
                    } else {
                        env["recs"]?.jsonArray?.map { Rec.fromJson(it.jsonObject) } ?: emptyList()
                    }
                } catch (e: Exception) {
                    // attachment expired or unreadable: ask the family to resend that period
                    try { requestCatchUp(fam, (time - 3600) * 1000) } catch (e2: Exception) { }
                    emptyList()
                }
                applyRemote(recs)
            }
            "req" -> scheduleAnswer(fam, env.str("req"), env.long("since"))
        }
    }

    private fun applyRemote(recs: List<Rec>) {
        if (recs.isEmpty()) return
        val range = store.mergeTracked(recs) ?: return
        synchronized(skip) { skip.add(range) }
        val n = (range.last - range.first + 1).toInt()
        ui { it.copy(received = it.received + n, lastRemoteAt = System.currentTimeMillis()) }
        onRemoteApplied?.invoke()
    }

    private fun markSeen(id: String): Boolean = synchronized(seen) {
        if (id.isBlank()) return@synchronized true
        if (!seen.add(id)) return@synchronized false
        if (seen.size > 3000) {
            val iter = seen.iterator()
            repeat(1000) {
                if (iter.hasNext()) {
                    iter.next()
                    iter.remove()
                }
            }
        }
        true
    }

    // ---- catch-up -------------------------------------------------------------------------

    /** Since when (ms) to ask others for changes: 2 days before we were last connected, or everything. */
    private fun catchUpSince(): Long =
        if (state.cursorTime == 0L) 0L else (state.cursorTime - 2 * 86_400L) * 1000L

    /**
     * Asks the family to resend changes since [sinceMs]. Requests caused by expired files are limited
     * to one every [CATCHUP_EVERY_MS], so they can't cause a storm. Forced ones (a long gap, which
     * happens once per reconnection, or the user's button) always go out.
     */
    private fun requestCatchUp(fam: Family, sinceMs: Long, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCatchUp < CATCHUP_EVERY_MS) return
        lastCatchUp = now
        val req = Crypto.hex(Crypto.random(8))
        answered.add(req)
        publishEnvelope(fam, "req", emptyList()) {
            put("req", req)
            put("since", sinceMs)
        }
    }

    /** Answer after a random short delay, unless another device answered first. */
    private fun scheduleAnswer(fam: Family, req: String, sinceMs: Long) {
        if (req.isBlank() || answered.contains(req)) return
        thread(isDaemon = true) {
            try {
                Thread.sleep(1_500L + rnd.nextInt(4_500))
            } catch (e: InterruptedException) {
                return@thread
            }
            if (!answered.add(req)) return@thread
            try {
                val recs = store.all().filter { it.ts >= sinceMs }
                publishEnvelope(fam, "snap", recs) { put("req", req) }
            } catch (e: Exception) {
                answered.remove(req)
            }
        }
    }

    // ---- outgoing -------------------------------------------------------------------------

    /**
     * Publishes every local record not yet sent: our own edits, and records learned over Wi-Fi whose
     * author is not on the relay itself (e.g. a phone without internet). Records whose author is
     * active on the relay are left to that author, so every change costs one message, not one per phone.
     */
    fun flushOutbox(): Int {
        val fam = family() ?: return 0
        if (!state.enabled) return 0
        val me = deviceId()
        val now = System.currentTimeMillis()
        fun forward(r: Rec): Boolean = r.by == me || now - (relayActive[r.by] ?: 0L) > ACTIVE_MS
        synchronized(pubLock) {
            var total = 0
            while (true) {
                if (state.pubSeq > store.maxSeq()) state.pubSeq = 0L
                val rows = store.since(state.pubSeq, BATCH)
                if (rows.isEmpty()) return total
                val last = rows.last().first
                val send = synchronized(skip) { rows.filter { r -> skip.none { r.first in it } } }.map { it.second }.filter { forward(it) }
                if (send.isNotEmpty()) publishEnvelope(fam, "chg", send)
                state.pubSeq = last
                synchronized(skip) { skip.removeAll { it.last <= last } }
                total += send.size
                if (rows.size < BATCH) return total
            }
        }
    }

    private fun publishEnvelope(fam: Family, type: String, recs: List<Rec>, extra: JsonObjectBuilder.() -> Unit = {}) {
        if (recs.size > CHUNK) {
            recs.chunked(CHUNK).forEach { publishEnvelope(fam, type, it, extra) }
            return
        }
        val me = deviceId()
        val recsJson = JsonArray(recs.map { it.toJson() })
        val full = buildJsonObject {
            put("t", type)
            put("from", me)
            extra()
            put("recs", recsJson)
        }
        val text = seal(fam, full.toString())
        if (text.length <= INLINE_MAX) {
            post(fam, text, null)
        } else {
            val head = buildJsonObject {
                put("t", type)
                put("from", me)
                extra()
                put("att", true)
            }
            val bulk = Crypto.seal(fam.relayKey, Crypto.deflate(recsJson.toString().toByteArray(Charsets.UTF_8)), fam.relayTopic.toByteArray(Charsets.UTF_8))
            if (bulk.size > MAX_BULK && recs.size > 1) {
                recs.chunked((recs.size + 1) / 2).forEach { publishEnvelope(fam, type, it, extra) }
                return
            }
            post(fam, seal(fam, head.toString()), bulk)
        }
        ui { it.copy(sent = it.sent + recs.size) }
    }

    private fun post(fam: Family, text: String, bulk: ByteArray?) {
        val c = http("${base()}/${fam.relayTopic}", if (bulk == null) "POST" else "PUT")
        try {
            c.doOutput = true
            c.setRequestProperty("X-Firebase", "no")
            val body: ByteArray
            if (bulk == null) {
                c.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                body = text.toByteArray(Charsets.UTF_8)
            } else {
                c.setRequestProperty("X-Filename", "erevos.bin")
                c.setRequestProperty("X-Message", text)
                body = bulk
            }
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            val code = c.responseCode
            try { (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } } catch (e: Exception) { }
            if (code !in 200..299) {
                throw IOException("HTTP $code" + if (code == 429) " (όριο του server, θα ξαναδοκιμάσω)" else "")
            }
        } finally {
            c.disconnect()
        }
    }

    private fun download(url: String): ByteArray {
        val c = http(url, "GET")
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val out = ByteArrayOutputStream()
            c.inputStream.use { ins ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_DOWNLOAD) throw IOException("πολύ μεγάλο αρχείο")
                }
            }
            return out.toByteArray()
        } finally {
            c.disconnect()
        }
    }

    // ---- crypto envelope ----------------------------------------------------------------

    private fun seal(fam: Family, json: String): String {
        val ct = Crypto.seal(fam.relayKey, Crypto.deflate(json.toByteArray(Charsets.UTF_8)), fam.relayTopic.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.getEncoder().encodeToString(ct)
    }

    private fun openEnvelope(fam: Family, text: String): JsonObject {
        val t = text.trim()
        if (!t.startsWith(PREFIX)) throw IOException("not ours")
        val ct = Base64.getDecoder().decode(t.substring(PREFIX.length))
        val plain = Crypto.inflate(Crypto.open(fam.relayKey, ct, fam.relayTopic.toByteArray(Charsets.UTF_8)), 1024 * 1024)
        return Json.parseToJsonElement(String(plain, Charsets.UTF_8)).jsonObject
    }

    private fun decodeBulk(fam: Family, data: ByteArray): List<Rec> {
        val plain = Crypto.inflate(Crypto.open(fam.relayKey, data, fam.relayTopic.toByteArray(Charsets.UTF_8)))
        return Json.parseToJsonElement(String(plain, Charsets.UTF_8)).jsonArray.map { Rec.fromJson(it.jsonObject) }
    }

    // ---- helpers ----------------------------------------------------------------------------

    private fun base(): String = state.url.trim().trimEnd('/').ifBlank { "https://ntfy.sh" }

    private fun http(url: String, method: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.useCaches = false
        c.setRequestProperty("User-Agent", "ErevosUltraCalendar/1")
        return c
    }

    private fun ui(f: (RelayUi) -> RelayUi) {
        synchronized(_ui) { _ui.value = f(_ui.value) }
    }
}

private fun JsonObject.str(k: String): String = this[k]?.jsonPrimitive?.contentOrNull ?: ""
private fun JsonObject.long(k: String): Long = this[k]?.jsonPrimitive?.longOrNull ?: 0L
private fun JsonObject.bool(k: String): Boolean = this[k]?.jsonPrimitive?.booleanOrNull ?: false
