package gr.erevos.calendar.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale

fun parseDate(s: String?): LocalDate? =
    if (s.isNullOrBlank()) null else try { LocalDate.parse(s) } catch (e: Exception) { null }

fun parseTime(s: String?): LocalTime? =
    if (s.isNullOrBlank()) null else try { LocalTime.parse(s) } catch (e: Exception) { null }

fun LocalTime.hhmm(): String = "%02d:%02d".format(hour, minute)

object Recurrence {
    private fun clampDay(day: Int, d: LocalDate): Int = if (day > d.lengthOfMonth()) d.lengthOfMonth() else day

    fun occursOn(base: LocalDate, repeat: Repeat, until: LocalDate?, day: LocalDate): Boolean {
        if (day < base) return false
        if (until != null && day > until) return false
        return when (repeat) {
            Repeat.NONE -> day == base
            Repeat.DAILY -> true
            Repeat.WEEKLY -> day.dayOfWeek == base.dayOfWeek
            Repeat.MONTHLY -> day.dayOfMonth == clampDay(base.dayOfMonth, day)
            Repeat.YEARLY -> day.month == base.month && day.dayOfMonth == clampDay(base.dayOfMonth, day)
        }
    }

    /** All dates in [from]..[to] (inclusive) on which the series occurs. */
    fun occurrences(base: LocalDate, repeat: Repeat, until: LocalDate?, from: LocalDate, to: LocalDate): List<LocalDate> {
        if (to < from) return emptyList()
        if (repeat == Repeat.NONE) return if (base < from || base > to) emptyList() else listOf(base)
        val start: LocalDate = if (base > from) base else from
        val end: LocalDate = if (until != null && until < to) until else to
        val out = ArrayList<LocalDate>()
        var d = start
        while (!d.isAfter(end)) {
            if (occursOn(base, repeat, until, d)) out.add(d)
            d = d.plusDays(1)
        }
        return out
    }

    fun next(date: LocalDate, repeat: Repeat): LocalDate = when (repeat) {
        Repeat.NONE -> date
        Repeat.DAILY -> date.plusDays(1)
        Repeat.WEEKLY -> date.plusWeeks(1)
        Repeat.MONTHLY -> date.plusMonths(1)
        Repeat.YEARLY -> date.plusYears(1)
    }
}

data class AgendaData(
    val events: List<Event> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val todos: List<Todo> = emptyList(),
    val members: List<Member> = emptyList(),
    val doctors: List<Doctor> = emptyList(),
)

/** One line in a day's agenda, whatever it came from. */
data class DayItem(
    val key: String,
    val kind: String,
    val refId: String,
    val date: LocalDate,
    val title: String,
    val subtitle: String,
    val time: String?,
    val emoji: String,
    val color: Long,
    val memberIds: List<String>,
    val done: Boolean = false,
)

object Agenda {
    fun build(from: LocalDate, to: LocalDate, data: AgendaData): Map<LocalDate, List<DayItem>> {
        val map = HashMap<LocalDate, MutableList<DayItem>>()
        fun add(i: DayItem) {
            map.getOrPut(i.date) { mutableListOf() }.add(i)
        }
        val docs = data.doctors.associateBy { it.id }

        for (e in data.events) {
            val base = parseDate(e.date) ?: continue
            val until = parseDate(e.repeatUntil)
            for (d in Recurrence.occurrences(base, e.repeat, until, from, to)) {
                val doc = e.doctorId?.let { docs[it] }
                val parts = ArrayList<String>()
                if (doc != null) parts.add(listOf(doc.name, doc.specialty).filter { it.isNotBlank() }.joinToString(" · "))
                if (e.location.isNotBlank()) parts.add(e.location)
                if (e.repeat != Repeat.NONE) parts.add("🔁")
                val time = if (e.allDay) null else e.start?.let { s -> e.end?.let { "$s–$it" } ?: s }
                add(
                    DayItem(
                        key = "ev:${e.id}:$d", kind = Kind.EVENT, refId = e.id, date = d,
                        title = e.title.ifBlank { e.category.label },
                        subtitle = parts.joinToString(" • ").ifBlank { e.category.label },
                        time = time, emoji = e.category.emoji, color = e.category.color, memberIds = e.memberIds,
                    )
                )
            }
        }

        for (b in data.bills) {
            val d = parseDate(b.dueDate) ?: continue
            if (d < from || d > to) continue
            add(
                DayItem(
                    key = "bill:${b.id}", kind = Kind.BILL, refId = b.id, date = d,
                    title = b.title.ifBlank { b.type.label },
                    subtitle = (if (b.paid) "Πληρώθηκε • " else "Λήξη • ") + Fmt.money(b.amountCents),
                    time = null, emoji = b.type.emoji,
                    color = if (b.paid) 0xFF607D8B else 0xFFFFB300,
                    memberIds = listOfNotNull(b.memberId), done = b.paid,
                )
            )
        }

        for (t in data.todos) {
            val d = parseDate(t.due) ?: continue
            if (d < from || d > to) continue
            add(
                DayItem(
                    key = "todo:${t.id}", kind = Kind.TODO, refId = t.id, date = d,
                    title = t.title, subtitle = if (t.done) "Ολοκληρώθηκε" else if (t.priority > 0) "Εργασία • Σημαντική" else "Εργασία",
                    time = null, emoji = if (t.done) "✅" else "☑️",
                    color = if (t.priority > 0) 0xFFFF7043 else 0xFF7FD1FF,
                    memberIds = listOfNotNull(t.assigneeId), done = t.done,
                )
            )
        }

        for (m in data.members) {
            val bd = parseDate(m.birthday) ?: continue
            for (d in Recurrence.occurrences(bd, Repeat.YEARLY, null, from, to)) {
                val age = d.year - bd.year
                add(
                    DayItem(
                        key = "bd:${m.id}:$d", kind = Kind.MEMBER, refId = m.id, date = d,
                        title = "Γενέθλια: ${m.name}",
                        subtitle = if (age > 0 && bd.year > 1900) "Κλείνει τα $age" else "Χρόνια πολλά!",
                        time = null, emoji = "🎂", color = Category.BIRTHDAY.color, memberIds = listOf(m.id),
                    )
                )
            }
        }

        return map.mapValues { (_, v) -> v.sortedWith(compareBy<DayItem>({ it.time != null }, { it.time ?: "" }, { it.title })) }
    }

    /** Flattened, date-ordered items from [from] for [days] days. */
    fun upcoming(from: LocalDate, days: Long, data: AgendaData): List<DayItem> {
        val m = build(from, from.plusDays(days), data)
        return m.keys.sorted().flatMap { m[it].orEmpty() }
    }
}

object Fmt {
    val EL: Locale = Locale.forLanguageTag("el-GR")
    private val dayLongF = DateTimeFormatter.ofPattern("EEEE d MMMM", EL)
    private val dayShortF = DateTimeFormatter.ofPattern("EEE d MMM", EL)
    private val dayYearF = DateTimeFormatter.ofPattern("d MMMM yyyy", EL)

    fun cap(s: String): String = s.replaceFirstChar { if (it.isLowerCase()) it.titlecase(EL) else it.toString() }

    fun dayLong(d: LocalDate): String = cap(dayLongF.format(d))
    fun dayShort(d: LocalDate): String = cap(dayShortF.format(d))
    fun dayYear(d: LocalDate): String = dayYearF.format(d)
    fun month(ym: YearMonth): String = cap(ym.month.getDisplayName(TextStyle.FULL_STANDALONE, EL)) + " " + ym.year
    fun weekdayShort(d: LocalDate): String = cap(d.dayOfWeek.getDisplayName(TextStyle.SHORT, EL))

    fun money(cents: Long): String {
        val nf = NumberFormat.getCurrencyInstance(EL)
        nf.currency = Currency.getInstance("EUR")
        return nf.format(BigDecimal.valueOf(cents, 2))
    }

    /** "45,30", "45.30", "1.234,56", "€ 12" → cents. */
    fun parseMoney(input: String): Long? {
        var t = input.trim().replace("€", "").replace(" ", "")
        if (t.isEmpty()) return null
        if (t.contains(',')) t = t.replace(".", "").replace(',', '.')
        else if (t.count { it == '.' } > 1) {
            val last = t.lastIndexOf('.')
            t = t.substring(0, last).replace(".", "") + t.substring(last)
        }
        return try {
            BigDecimal(t).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
        } catch (e: Exception) {
            null
        }
    }

    fun moneyInput(cents: Long): String = if (cents == 0L) "" else BigDecimal.valueOf(cents, 2).toPlainString().replace('.', ',')

    fun rel(d: LocalDate, today: LocalDate = LocalDate.now()): String {
        val n = ChronoUnit.DAYS.between(today, d)
        return when {
            n == 0L -> "Σήμερα"
            n == 1L -> "Αύριο"
            n == -1L -> "Χθες"
            n > 1L -> "σε $n ημέρες"
            else -> "πριν ${-n} ημέρες"
        }
    }

    fun ago(ms: Long, now: Long = System.currentTimeMillis()): String {
        if (ms <= 0L) return "ποτέ"
        val s = (now - ms) / 1000
        return when {
            s < 10 -> "μόλις τώρα"
            s < 60 -> "πριν $s δευτ."
            s < 3600 -> "πριν ${s / 60} λεπτά"
            s < 86400 -> "πριν ${s / 3600} ώρες"
            else -> "πριν ${s / 86400} ημέρες"
        }
    }

    /**
     * Greek vocative for a greeting: Δημήτρης → Δημήτρη, Θανάσης → Θανάση, Λευτέρης → Λευτέρη,
     * Ηλίας → Ηλία; feminine names and foreign names stay as they are. Names in -ος change by
     * syllable count (Νίκος → Νίκο, Αλέξανδρος → Αλέξανδρε) with exceptions too irregular for a
     * rule, so for them it returns null and the greeting goes without the name.
     */
    fun vocative(name: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return null
        val first = n.substringBefore(' ')
        val rest = n.removePrefix(first)
        val v = when {
            first.endsWith("ης") || first.endsWith("ής") || first.endsWith("ας") || first.endsWith("άς") -> first.dropLast(1)
            first.endsWith("ος") || first.endsWith("ός") -> return null
            else -> first
        }
        return v + rest
    }

    /** Lowercase, accent-free text for search ("Γιατρός" ~ "γιατρος"). */
    fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(EL), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace('ς', 'σ')
}
