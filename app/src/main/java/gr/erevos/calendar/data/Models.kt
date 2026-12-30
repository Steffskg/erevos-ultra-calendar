package gr.erevos.calendar.data

import kotlinx.serialization.Serializable
import java.util.UUID

/** Record kinds stored in the local store and exchanged during sync. */
object Kind {
    const val MEMBER = "member"
    const val EVENT = "event"
    const val BILL = "bill"
    const val LIST = "list"
    const val ITEM = "item"
    const val TODO = "todo"
    const val DOCTOR = "doctor"
    const val NOTE = "note"
}

fun newId(): String = UUID.randomUUID().toString()

val PALETTE: List<Long> = listOf(
    0xFF3DDC97, 0xFF4FC3F7, 0xFFFFB74D, 0xFFF06292, 0xFFBA68C8,
    0xFFFFD54F, 0xFF81C784, 0xFFE57373, 0xFF4DB6AC, 0xFF90A4AE,
)

val MEMBER_EMOJIS: List<String> = listOf(
    "👨", "👩", "👧", "👦", "👶", "👴", "👵", "🧔", "👱‍♀️", "🧑",
    "🐶", "🐱", "🦊", "🐻", "🦁", "🐺", "🦉", "⭐", "🌿", "🔥",
)

@Serializable
enum class Category(val label: String, val emoji: String, val color: Long) {
    GENERAL("Γενικό", "📌", 0xFF4FC3F7),
    DOCTOR("Γιατρός", "🩺", 0xFFEF5350),
    SCHOOL("Σχολείο", "🎒", 0xFFFFCA28),
    WORK("Δουλειά", "💼", 0xFFA1887F),
    BIRTHDAY("Γενέθλια", "🎂", 0xFFEC407A),
    NAMEDAY("Γιορτή", "🎉", 0xFFAB47BC),
    VEHICLE("Όχημα", "🚗", 0xFF90A4AE),
    HOME("Σπίτι", "🏠", 0xFF66BB6A),
    SOCIAL("Έξοδος", "🍽️", 0xFFFF8A65),
    TRAVEL("Ταξίδι", "✈️", 0xFF26C6DA),
    SPORT("Άθληση", "⚽", 0xFF9CCC65),
    PET("Κατοικίδιο", "🐾", 0xFFD4A373),
}

@Serializable
enum class Repeat(val label: String) {
    NONE("Χωρίς επανάληψη"),
    DAILY("Κάθε μέρα"),
    WEEKLY("Κάθε εβδομάδα"),
    MONTHLY("Κάθε μήνα"),
    YEARLY("Κάθε χρόνο"),
}

@Serializable
enum class BillType(val label: String, val emoji: String) {
    ELECTRICITY("Ρεύμα", "⚡"),
    WATER("Νερό", "💧"),
    PHONE("Τηλέφωνο / Internet", "📶"),
    RENT("Ενοίκιο / Δόση σπιτιού", "🏠"),
    INSURANCE("Ασφάλεια", "🛡️"),
    TAX("Εφορία / Φόροι", "🏛️"),
    LOAN("Δάνειο", "🏦"),
    CARD("Κάρτα", "💳"),
    HEATING("Θέρμανση / Καύσιμα", "🔥"),
    VEHICLE("Όχημα (τέλη, ΚΤΕΟ, service)", "🚗"),
    SCHOOL("Σχολείο / Φροντιστήριο", "🎒"),
    SUBSCRIPTION("Συνδρομή", "📺"),
    HEALTH("Υγεία", "🩺"),
    OTHER("Άλλο", "🧾"),
}

@Serializable
enum class BillRepeat(val label: String, val months: Int) {
    NONE("Μία φορά", 0),
    MONTHLY("Μηνιαίος", 1),
    BIMONTHLY("Διμηνιαίος", 2),
    QUARTERLY("Τριμηνιαίος", 3),
    SEMIANNUAL("Εξαμηνιαίος", 6),
    YEARLY("Ετήσιος", 12),
}

@Serializable
data class Member(
    val id: String,
    val name: String,
    val color: Long = 0xFF3DDC97,
    val emoji: String = "🙂",
    val birthday: String? = null,
)

@Serializable
data class Event(
    val id: String,
    val title: String,
    val date: String,
    val allDay: Boolean = false,
    val start: String? = null,
    val end: String? = null,
    val category: Category = Category.GENERAL,
    val memberIds: List<String> = emptyList(),
    val location: String = "",
    val notes: String = "",
    val repeat: Repeat = Repeat.NONE,
    val repeatUntil: String? = null,
    val reminderMin: Int = -1,
    val doctorId: String? = null,
)

@Serializable
data class Bill(
    val id: String,
    val title: String,
    val type: BillType = BillType.OTHER,
    val amountCents: Long = 0,
    val dueDate: String,
    val repeat: BillRepeat = BillRepeat.NONE,
    val paid: Boolean = false,
    val paidDate: String? = null,
    val paidBy: String? = null,
    val notes: String = "",
    val reminderDays: Int = 2,
    val memberId: String? = null,
    val seriesId: String? = null,
)

@Serializable
data class ShopList(
    val id: String,
    val name: String,
    val emoji: String = "🛒",
    val order: Int = 0,
)

@Serializable
data class ShopItem(
    val id: String,
    val listId: String,
    val name: String,
    val qty: String = "",
    val checked: Boolean = false,
    val urgent: Boolean = false,
    val addedBy: String? = null,
    val note: String = "",
)

@Serializable
data class Todo(
    val id: String,
    val title: String,
    val assigneeId: String? = null,
    val due: String? = null,
    val done: Boolean = false,
    val doneBy: String? = null,
    val priority: Int = 0,
    val repeat: Repeat = Repeat.NONE,
    val remind: Boolean = true,
    val notes: String = "",
    val seriesId: String? = null,
)

@Serializable
data class Doctor(
    val id: String,
    val name: String,
    val specialty: String = "",
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    val memberIds: List<String> = emptyList(),
)

@Serializable
data class Note(
    val id: String,
    val title: String = "",
    val body: String = "",
    val color: Long = 0xFF3DDC97,
    val pinned: Boolean = false,
    val authorId: String? = null,
    val editedAt: Long = 0,
)

val SPECIALTIES: List<String> = listOf(
    "Παθολόγος", "Παιδίατρος", "Οδοντίατρος", "Καρδιολόγος", "Οφθαλμίατρος",
    "Δερματολόγος", "Γυναικολόγος", "Ορθοπεδικός", "ΩΡΛ", "Ενδοκρινολόγος",
    "Νευρολόγος", "Ουρολόγος", "Φυσικοθεραπευτής", "Μικροβιολόγος", "Κτηνίατρος",
)

val REMINDER_OPTIONS: List<Int> = listOf(-1, 0, 15, 30, 60, 120, 1440, 2880, 10080)

fun reminderLabel(min: Int): String = when (min) {
    -1 -> "Καμία"
    0 -> "Την ώρα του"
    15 -> "15 λεπτά πριν"
    30 -> "30 λεπτά πριν"
    60 -> "1 ώρα πριν"
    120 -> "2 ώρες πριν"
    1440 -> "1 ημέρα πριν"
    2880 -> "2 ημέρες πριν"
    10080 -> "1 εβδομάδα πριν"
    else -> "$min λεπτά πριν"
}

val BILL_REMINDER_OPTIONS: List<Int> = listOf(-1, 0, 1, 2, 3, 5, 7)

fun billReminderLabel(days: Int): String = when (days) {
    -1 -> "Καμία"
    0 -> "Την ημέρα λήξης"
    1 -> "1 ημέρα πριν"
    else -> "$days ημέρες πριν"
}
