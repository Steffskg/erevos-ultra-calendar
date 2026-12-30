package gr.erevos.calendar.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.time.LocalDate

/** Typed view over the [Store]. */
class Repo(private val store: Store, private val prefs: Prefs, private val scope: CoroutineScope) {
    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }
    }

    private fun <T : Any> decodeAll(m: Map<String, Rec>, kind: String, ser: KSerializer<T>): List<T> =
        m.values.filter { it.kind == kind && !it.del }.mapNotNull { r ->
            try {
                json.decodeFromString(ser, r.data)
            } catch (e: Exception) {
                null
            }
        }

    private fun <T : Any> typed(kind: String, ser: KSerializer<T>): StateFlow<List<T>> =
        store.recs.map { decodeAll(it, kind, ser) }
            .stateIn(scope, SharingStarted.Eagerly, decodeAll(store.recs.value, kind, ser))

    val members: StateFlow<List<Member>> = typed(Kind.MEMBER, Member.serializer())
    val events: StateFlow<List<Event>> = typed(Kind.EVENT, Event.serializer())
    val bills: StateFlow<List<Bill>> = typed(Kind.BILL, Bill.serializer())
    val lists: StateFlow<List<ShopList>> = typed(Kind.LIST, ShopList.serializer())
    val items: StateFlow<List<ShopItem>> = typed(Kind.ITEM, ShopItem.serializer())
    val todos: StateFlow<List<Todo>> = typed(Kind.TODO, Todo.serializer())
    val doctors: StateFlow<List<Doctor>> = typed(Kind.DOCTOR, Doctor.serializer())
    val notes: StateFlow<List<Note>> = typed(Kind.NOTE, Note.serializer())

    val agenda: StateFlow<AgendaData> =
        combine(events, bills, todos, members, doctors) { e, b, t, m, d -> AgendaData(e, b, t, m, d) }
            .stateIn(scope, SharingStarted.Eagerly, AgendaData(events.value, bills.value, todos.value, members.value, doctors.value))

    private fun <T> put(kind: String, id: String, ser: KSerializer<T>, v: T) =
        store.put(kind, id, json.encodeToString(ser, v))

    fun save(v: Member) = put(Kind.MEMBER, v.id, Member.serializer(), v)
    fun save(v: Event) = put(Kind.EVENT, v.id, Event.serializer(), v)
    fun save(v: Bill) = put(Kind.BILL, v.id, Bill.serializer(), v)
    fun save(v: ShopList) = put(Kind.LIST, v.id, ShopList.serializer(), v)
    fun save(v: ShopItem) = put(Kind.ITEM, v.id, ShopItem.serializer(), v)
    fun save(v: Todo) = put(Kind.TODO, v.id, Todo.serializer(), v)
    fun save(v: Doctor) = put(Kind.DOCTOR, v.id, Doctor.serializer(), v)
    fun save(v: Note) = put(Kind.NOTE, v.id, Note.serializer(), v)

    fun delete(id: String) = store.delete(id)

    fun member(id: String?): Member? = if (id == null) null else members.value.find { it.id == id }

    /** Marks a bill paid/unpaid. Paying a recurring bill creates the next one (same id on every device). */
    fun setBillPaid(b: Bill, paid: Boolean) {
        save(
            b.copy(
                paid = paid,
                paidDate = if (paid) LocalDate.now().toString() else null,
                paidBy = if (paid) prefs.meId.value else null,
            )
        )
        if (paid && b.repeat != BillRepeat.NONE) {
            val due = parseDate(b.dueDate) ?: return
            val series = b.seriesId ?: b.id
            val next = due.plusMonths(b.repeat.months.toLong())
            val nextId = "$series@$next"
            if (store.get(nextId) == null) {
                save(b.copy(id = nextId, seriesId = series, dueDate = next.toString(), paid = false, paidDate = null, paidBy = null))
            }
        }
    }

    /** Completes a task. Completing a repeating task schedules the next one. */
    fun setTodoDone(t: Todo, done: Boolean) {
        save(t.copy(done = done, doneBy = if (done) prefs.meId.value else null))
        if (done && t.repeat != Repeat.NONE) {
            val due = parseDate(t.due) ?: LocalDate.now()
            val series = t.seriesId ?: t.id
            val next = Recurrence.next(due, t.repeat)
            val nextId = "$series@$next"
            if (store.get(nextId) == null) {
                save(t.copy(id = nextId, seriesId = series, due = next.toString(), done = false, doneBy = null))
            }
        }
    }

    fun deleteList(listId: String) {
        items.value.filter { it.listId == listId }.forEach { delete(it.id) }
        delete(listId)
    }

    fun clearChecked(listId: String) {
        items.value.filter { it.listId == listId && it.checked }.forEach { delete(it.id) }
    }

    /** Most frequently bought names in a list (deleted items count too), minus [exclude] (normalized). */
    fun frequentItems(listId: String, exclude: Set<String>): List<String> {
        val counts = HashMap<String, Int>()
        val display = HashMap<String, String>()
        for (r in store.recs.value.values) {
            if (r.kind != Kind.ITEM) continue
            val item = try {
                json.decodeFromString(ShopItem.serializer(), r.data)
            } catch (e: Exception) {
                continue
            }
            if (item.listId != listId) continue
            val name = item.name.trim()
            val k = Fmt.norm(name)
            if (k.isEmpty() || k in exclude) continue
            counts[k] = (counts[k] ?: 0) + 1
            if (!display.containsKey(k)) display[k] = name
        }
        return counts.entries.sortedByDescending { it.value }.take(16).mapNotNull { display[it.key] }
    }

    fun createDefaultLists() {
        save(ShopList(newId(), "Σούπερ μάρκετ", "🛒", 0))
        save(ShopList(newId(), "Φαρμακείο", "💊", 1))
        save(ShopList(newId(), "Λαϊκή", "🥬", 2))
        save(ShopList(newId(), "Μαστορέματα", "🔧", 3))
    }
}
