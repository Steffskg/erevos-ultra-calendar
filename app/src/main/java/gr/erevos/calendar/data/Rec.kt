package gr.erevos.calendar.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/**
 * One versioned record. Every piece of family data (an event, a bill, a shopping item…)
 * is stored as a Rec whose [data] is the JSON of the model.
 *
 * Conflicts are resolved last-writer-wins on ([ts], [by], [data]), which every device
 * evaluates identically, so all devices converge to the same state.
 * Deletions are tombstones ([del] = true) so they propagate like any other change.
 */
data class Rec(
    val id: String,
    val kind: String,
    val ts: Long,
    val by: String,
    val del: Boolean,
    val data: String,
) {
    fun newerThan(o: Rec): Boolean = when {
        ts != o.ts -> ts > o.ts
        by != o.by -> by > o.by
        del != o.del -> del
        else -> data > o.data
    }

    fun toJson(): JsonObject = buildJsonObject {
        put("i", id)
        put("k", kind)
        put("t", ts)
        put("b", by)
        put("d", del)
        put("x", data)
    }

    companion object {
        fun fromJson(o: JsonObject): Rec = Rec(
            id = o["i"]!!.jsonPrimitive.content,
            kind = o["k"]!!.jsonPrimitive.content,
            ts = o["t"]!!.jsonPrimitive.long,
            by = o["b"]!!.jsonPrimitive.content,
            del = o["d"]!!.jsonPrimitive.boolean,
            data = o["x"]!!.jsonPrimitive.content,
        )
    }
}

/** Persistence behind the [Store]. The app uses SQLite; tests use memory. */
interface RecDb {
    /** Every stored record with its local sequence number. */
    fun loadAll(): List<Pair<Rec, Long>>

    /** Insert or replace rows atomically. */
    fun writeAll(rows: List<Pair<Rec, Long>>)

    /** Rows with seq > [after], ascending, at most [limit]. */
    fun since(after: Long, limit: Int): List<Pair<Long, Rec>>

    fun wipe()
}
