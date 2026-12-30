package gr.erevos.calendar.data

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Local-first record store.
 *
 * - All records are kept in memory (family-sized data) and persisted in [db].
 * - Every write gets a device-local sequence number; peers ask "give me everything
 *   after seq N", which also relays records that came from third devices.
 * - Timestamps come from a hybrid clock that never goes backwards and moves forward
 *   when newer remote records arrive, so edits made after a sync always win.
 */
class Store(private val db: RecDb, private val deviceId: () -> String) {
    private val lock = Any()
    private var clock = 0L
    private var seq = 0L
    private val _recs: MutableStateFlow<Map<String, Rec>>
    private val _local = MutableSharedFlow<Unit>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val recs: StateFlow<Map<String, Rec>> get() = _recs

    /** Emits after every local (user) change. Remote merges do not emit here. */
    val localChanges: SharedFlow<Unit> get() = _local

    init {
        val m = HashMap<String, Rec>()
        for ((r, s) in db.loadAll()) {
            m[r.id] = r
            if (r.ts > clock) clock = r.ts
            if (s > seq) seq = s
        }
        _recs = MutableStateFlow(m)
    }

    private fun tick(): Long {
        val t = maxOf(System.currentTimeMillis(), clock + 1)
        clock = t
        return t
    }

    fun get(id: String): Rec? = _recs.value[id]

    fun put(kind: String, id: String, data: String) = local(kind, id, data, false)

    fun delete(id: String) {
        val old = _recs.value[id] ?: return
        if (!old.del) local(old.kind, id, old.data, true)
    }

    private fun local(kind: String, id: String, data: String, del: Boolean) {
        synchronized(lock) {
            val cur = _recs.value[id]
            if (cur != null && cur.del == del && cur.kind == kind && cur.data == data) return
            val r = Rec(id, kind, tick(), deviceId(), del, data)
            seq += 1
            db.writeAll(listOf(r to seq))
            _recs.value = _recs.value + (id to r)
        }
        _local.tryEmit(Unit)
    }

    /** Applies remote records that win against what we have. Returns how many were applied. */
    fun merge(incoming: List<Rec>): Int = mergeTracked(incoming)?.let { (it.last - it.first + 1).toInt() } ?: 0

    /** Like [merge], but returns the local sequence numbers given to the applied records (contiguous). */
    fun mergeTracked(incoming: List<Rec>): LongRange? {
        if (incoming.isEmpty()) return null
        synchronized(lock) {
            val m = HashMap(_recs.value)
            val rows = ArrayList<Pair<Rec, Long>>()
            val limit = System.currentTimeMillis() + 86_400_000L
            for (r in incoming) {
                val cur = m[r.id]
                if (cur == null || r.newerThan(cur)) {
                    seq += 1
                    rows.add(r to seq)
                    m[r.id] = r
                }
                if (r.ts > clock && r.ts < limit) clock = r.ts
            }
            if (rows.isEmpty()) return null
            db.writeAll(rows)
            _recs.value = m
            return rows.first().second..rows.last().second
        }
    }

    fun since(after: Long, limit: Int): List<Pair<Long, Rec>> = db.since(after, limit)

    fun maxSeq(): Long = synchronized(lock) { seq }

    fun all(): List<Rec> = _recs.value.values.toList()

    fun wipe() {
        synchronized(lock) {
            db.wipe()
            _recs.value = emptyMap()
        }
    }
}
