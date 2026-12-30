package gr.erevos.calendar.sync

import android.content.Context
import android.net.wifi.WifiManager
import gr.erevos.calendar.data.Prefs
import gr.erevos.calendar.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

data class Peer(
    val key: String,
    val deviceId: String?,
    val name: String,
    val host: String,
    val port: Int,
    val lastSeen: Long = 0L,
    val lastSync: Long = 0L,
    val status: String = "",
    val manual: Boolean = false,
)

data class SyncUi(
    val running: Boolean = false,
    val ips: List<String> = emptyList(),
    val port: Int = 0,
    val peers: List<Peer> = emptyList(),
    val message: String = "",
)

/**
 * Finds family devices on the local network and keeps them in sync.
 *
 * Discovery: every device broadcasts a small UDP beacon (family tag, device id, TCP port)
 * every few seconds on the Wi-Fi / hotspot it is connected to. Nothing is ever sent to the
 * internet. Devices that cannot see broadcasts can be added by IP address.
 *
 * Sync runs while the app is open, or all the time if background sync is switched on.
 */
class SyncManager(ctx: Context, private val store: Store, private val prefs: Prefs) {
    companion object {
        const val UDP_PORT = 47810
        const val TCP_PORT = 47811
        const val MAGIC = "ERVB1"
        private const val ALIVE_MS = 90_000L
    }

    private val app = ctx.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engine = SyncEngine(
        store,
        { prefs.deviceId },
        { prefs.deviceName.value },
        object : Marks {
            override fun get(peer: String): Long = prefs.watermark(peer)
            override fun set(peer: String, v: Long) = prefs.setWatermark(peer, v)
        },
    )

    /** Remote sync through the public relay. */
    val relay = RelayClient(store, { prefs.deviceId }, { prefs.family.value }, prefs.relayState)

    private val holders = HashSet<String>()
    private var runJob: Job? = null
    private var stopJob: Job? = null

    @Volatile private var server: ServerSocket? = null
    @Volatile private var udp: DatagramSocket? = null
    private var mlock: WifiManager.MulticastLock? = null

    private val peers = ConcurrentHashMap<String, Peer>()
    private val busy = ConcurrentHashMap<String, Boolean>()

    @Volatile private var dirty = false

    private val _ui = MutableStateFlow(SyncUi())
    val ui: StateFlow<SyncUi> get() = _ui

    init {
        relay.onRemoteApplied = { dirty = true } // pass remote changes on to local-network devices too
        loadManualPeers()
        scope.launch { store.localChanges.collect { dirty = true } }
    }

    private fun loadManualPeers() {
        for (hp in prefs.manualHosts()) {
            val (host, port) = splitHostPort(hp) ?: continue
            peers["m:$hp"] = Peer("m:$hp", null, hp, host, port, manual = true)
        }
    }

    // ---- lifecycle -------------------------------------------------------------------

    @Synchronized
    fun acquire(tag: String) {
        holders.add(tag)
        stopJob?.cancel()
        stopJob = null
        if (runJob == null) start()
    }

    /** Stops a little later, so leaving the app for a moment (e.g. the QR camera) keeps sync alive. */
    @Synchronized
    fun release(tag: String) {
        holders.remove(tag)
        if (holders.isEmpty() && stopJob == null) {
            stopJob = scope.launch {
                delay(20_000)
                synchronized(this@SyncManager) {
                    if (holders.isEmpty()) stop()
                    stopJob = null
                }
            }
        }
    }

    /** Call after joining / leaving a family. */
    @Synchronized
    fun restart() {
        stop()
        peers.clear()
        if (prefs.family.value != null) loadManualPeers()
        publishPeers()
        if (holders.isNotEmpty()) start()
    }

    private fun start() {
        val fam = prefs.family.value ?: return
        runJob = scope.launch {
            launch { serverLoop(fam) }
            launch { udpLoop(fam) }
            launch { beaconLoop(fam) }
            launch { scheduler() }
        }
        mlock = try {
            (app.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
                ?.createMulticastLock("erevos-sync")
                ?.also {
                    it.setReferenceCounted(false)
                    it.acquire()
                }
        } catch (e: Exception) {
            null
        }
        publish { it.copy(running = true, message = "") }
        if (prefs.relayOn.value) relay.start(scope)
    }

    private fun stop() {
        relay.stop()
        runJob?.cancel()
        runJob = null
        try { server?.close() } catch (e: Exception) { }
        server = null
        try { udp?.close() } catch (e: Exception) { }
        udp = null
        try { mlock?.release() } catch (e: Exception) { }
        mlock = null
        publish { it.copy(running = false, port = 0) }
    }

    // ---- public actions --------------------------------------------------------------

    fun syncNow() {
        for (p in peers.values) triggerSync(p.key)
        if (peers.isEmpty()) publish { it.copy(message = "Δεν βρέθηκαν συσκευές ακόμα. Ανοίξτε την εφαρμογή στις άλλες συσκευές, στο ίδιο Wi-Fi.") }
    }

    /** Adds a device by IP ("192.168.1.20" or "192.168.1.20:47811"). */
    fun addManual(input: String): Boolean {
        val t = input.trim()
        val (host, port) = splitHostPort(t) ?: return false
        val hp = "$host:$port"
        prefs.addManualHost(hp)
        val key = "m:$hp"
        peers[key] = Peer(key, null, hp, host, port, manual = true)
        publishPeers()
        triggerSync(key)
        return true
    }

    fun forget(key: String) {
        val p = peers.remove(key) ?: return
        if (p.manual) {
            prefs.removeManualHost("${p.host}:${p.port}")
        }
        publishPeers()
    }

    // ---- loops -----------------------------------------------------------------------

    private suspend fun serverLoop(fam: Family) = coroutineScope {
        val ss: ServerSocket? = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(TCP_PORT))
            }
        } catch (e: Exception) {
            try { ServerSocket(0) } catch (e2: Exception) { null }
        }
        if (ss == null) {
            publish { it.copy(message = "Δεν ήταν δυνατή η εκκίνηση του τοπικού διακομιστή.") }
            return@coroutineScope
        }
        server = ss
        publish { it.copy(port = ss.localPort) }
        try {
            while (isActive) {
                val sock = try { ss.accept() } catch (e: Exception) { break }
                launch { handleIncoming(sock, fam) }
            }
        } finally {
            try { ss.close() } catch (e: Exception) { }
        }
    }

    private fun handleIncoming(sock: Socket, fam: Family) {
        val host = sock.inetAddress?.hostAddress ?: ""
        try {
            val r = sock.use { engine.run(it, fam, initiator = false) }
            onSynced(r, host, null, null)
        } catch (e: Exception) {
            publish { it.copy(message = "Απορρίφθηκε σύνδεση από $host (${e.message ?: "σφάλμα"})") }
        }
    }

    private suspend fun udpLoop(fam: Family) {
        val sock = try {
            DatagramSocket(null as SocketAddress?).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 1000
                bind(InetSocketAddress(UDP_PORT))
            }
        } catch (e: Exception) {
            publish { it.copy(message = "Η ανακάλυψη συσκευών δεν ξεκίνησε. Χρησιμοποιήστε «Σύνδεση με IP».") }
            return
        }
        udp = sock
        val buf = ByteArray(1024)
        try {
            while (currentCoroutineContext().isActive) {
                val p = DatagramPacket(buf, buf.size)
                try {
                    sock.receive(p)
                } catch (e: SocketTimeoutException) {
                    continue
                } catch (e: Exception) {
                    break
                }
                val parts = String(p.data, 0, p.length, Charsets.UTF_8).split("|")
                if (parts.size < 4 || parts[0] != MAGIC || parts[1] != fam.tag || parts[2] == prefs.deviceId) continue
                val dev = parts[2]
                val port = parts[3].toIntOrNull() ?: continue
                val host = p.address?.hostAddress ?: continue
                val now = System.currentTimeMillis()
                val old = peers[dev]
                peers[dev] = (old ?: Peer(dev, dev, "Συσκευή", host, port)).copy(host = host, port = port, lastSeen = now)
                if (old == null || now - old.lastSeen > ALIVE_MS) publishPeers()
                if (old == null || now - old.lastSync > 25_000) triggerSync(dev)
            }
        } finally {
            try { sock.close() } catch (e: Exception) { }
        }
    }

    private suspend fun beaconLoop(fam: Family) {
        val s = try {
            DatagramSocket().apply { broadcast = true }
        } catch (e: Exception) {
            return
        }
        try {
            while (currentCoroutineContext().isActive) {
                val port = server?.localPort ?: TCP_PORT
                val payload = "$MAGIC|${fam.tag}|${prefs.deviceId}|$port".toByteArray(Charsets.UTF_8)
                for (a in Net.broadcastAddresses()) {
                    try {
                        s.send(DatagramPacket(payload, payload.size, a, UDP_PORT))
                    } catch (e: Exception) {
                    }
                }
                val ips = Net.localIps()
                if (ips != _ui.value.ips) publish { it.copy(ips = ips) }
                delay(5_000)
            }
        } finally {
            s.close()
        }
    }

    private suspend fun scheduler() {
        var lastAll = 0L
        delay(1_000)
        while (currentCoroutineContext().isActive) {
            val now = System.currentTimeMillis()
            if (dirty || now - lastAll > 30_000) {
                dirty = false
                lastAll = now
                for (p in peers.values) {
                    if (p.manual || now - p.lastSeen < ALIVE_MS) triggerSync(p.key)
                }
                publishPeers()
            }
            delay(1_500)
        }
    }

    // ---- sync with one peer ------------------------------------------------------------

    private fun triggerSync(key: String) {
        val fam = prefs.family.value ?: return
        if (busy.putIfAbsent(key, true) != null) return
        scope.launch {
            try {
                val p = peers[key] ?: return@launch
                setStatus(key, "συγχρονισμός…")
                val r = Socket().use { s ->
                    s.connect(InetSocketAddress(p.host, p.port), 4_000)
                    engine.run(s, fam, initiator = true)
                }
                onSynced(r, p.host, p.port, if (p.deviceId == null) key else null)
            } catch (e: Exception) {
                setStatus(key, "✗ " + (e.message ?: "χωρίς απάντηση"))
            } finally {
                busy.remove(key)
            }
        }
    }

    private fun onSynced(r: SyncResult, host: String, port: Int?, manualKey: String?) {
        val now = System.currentTimeMillis()
        if (r.received > 0) {
            dirty = true // pass what we just got on to the other Wi-Fi devices
            relay.requestFlush() // and to far-away ones, if its author can't reach the relay itself
        }
        val existing = peers[r.peerId]
        val manual = manualKey != null || existing?.manual == true
        if (manualKey != null) peers.remove(manualKey)
        val status = if (r.received > 0) "✓ +${r.received} αλλαγές" else "✓ ενημερωμένο"
        peers[r.peerId] = Peer(
            key = r.peerId,
            deviceId = r.peerId,
            name = r.peerName,
            host = host,
            port = port ?: existing?.port ?: TCP_PORT,
            lastSeen = now,
            lastSync = now,
            status = status,
            manual = manual,
        )
        publishPeers()
    }

    private fun setStatus(key: String, s: String) {
        val p = peers[key] ?: return
        peers[key] = p.copy(status = s)
        publishPeers()
    }

    private fun publishPeers() {
        val list = peers.values.sortedWith(compareByDescending<Peer> { it.lastSeen }.thenBy { it.name })
        publish { it.copy(peers = list) }
    }

    private fun publish(f: (SyncUi) -> SyncUi) {
        synchronized(_ui) { _ui.value = f(_ui.value) }
    }

    private fun splitHostPort(s: String): Pair<String, Int>? {
        val t = s.trim()
        if (t.isEmpty()) return null
        val i = t.lastIndexOf(':')
        return if (i > 0 && t.count { it == ':' } == 1) {
            val port = t.substring(i + 1).toIntOrNull() ?: return null
            if (port !in 1..65535) null else t.substring(0, i) to port
        } else {
            t to TCP_PORT
        }
    }
}

object Net {
    fun localIps(): List<String> = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .distinct()
    } catch (e: Exception) {
        emptyList()
    }

    fun broadcastAddresses(): List<InetAddress> {
        val out = ArrayList<InetAddress>()
        try {
            out.add(InetAddress.getByName("255.255.255.255"))
        } catch (e: Exception) {
        }
        try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .forEach { ni -> ni.interfaceAddresses.forEach { ia -> ia.broadcast?.let { out.add(it) } } }
        } catch (e: Exception) {
        }
        return out.distinct()
    }
}
