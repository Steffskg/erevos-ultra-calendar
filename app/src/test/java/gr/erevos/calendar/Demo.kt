package gr.erevos.calendar

import gr.erevos.calendar.data.Bill
import gr.erevos.calendar.data.BillRepeat
import gr.erevos.calendar.data.BillType
import gr.erevos.calendar.data.Category
import gr.erevos.calendar.data.Doctor
import gr.erevos.calendar.data.Event
import gr.erevos.calendar.data.Member
import gr.erevos.calendar.data.Note
import gr.erevos.calendar.data.PALETTE
import gr.erevos.calendar.data.Repeat
import gr.erevos.calendar.data.ShopItem
import gr.erevos.calendar.data.Todo
import gr.erevos.calendar.data.newId
import gr.erevos.calendar.sync.FamilyCode
import java.time.LocalDate

/** An invented family, used to render and exercise every screen in the tests. */
object Demo {
    fun seed() {
        val repo = Graph.repo
        val prefs = Graph.prefs
        val today = LocalDate.now()
        fun d(days: Long) = today.plusDays(days).toString()

        prefs.setRelayOn(false)
        prefs.askedNotifications = true

        val dad = Member(newId(), "Δημήτρης", PALETTE[0], "🧔", "1990-03-14")
        val mom = Member(newId(), "Μαρία", PALETTE[3], "👩", "1992-06-21")
        val kid = Member(newId(), "Ελένη", PALETTE[5], "👧", today.plusDays(4).withYear(2017).toString())
        val baby = Member(newId(), "Νίκος", PALETTE[1], "👶", "2026-10-02")
        listOf(dad, mom, kid, baby).forEach { repo.save(it) }
        prefs.setMe(dad.id)

        val ped = Doctor(newId(), "Κ. Αλεξίου", "Παιδίατρος", "2310123456", "Εγνατίας 100, Θεσσαλονίκη", "Δευτέρα–Παρασκευή 17:00–21:00", listOf(kid.id, baby.id))
        val dent = Doctor(newId(), "Ε. Ιωάννου", "Οδοντίατρος", "2310654321", "Τσιμισκή 20, Θεσσαλονίκη", "", listOf(dad.id, mom.id, kid.id))
        listOf(ped, dent).forEach { repo.save(it) }

        repo.save(Event(newId(), "Εμβόλιο Νίκου", d(0), start = "17:30", end = "18:00", category = Category.DOCTOR, memberIds = listOf(mom.id, baby.id), location = ped.address, notes = "Βιβλιάριο υγείας, ερώτηση για βιταμίνη D", reminderMin = 1440, doctorId = ped.id))
        repo.save(Event(newId(), "Παράδοση ανταλλακτικών", d(0), start = "10:00", category = Category.WORK, memberIds = listOf(dad.id)))
        repo.save(Event(newId(), "Εκδρομή σχολείου", d(1), allDay = true, category = Category.SCHOOL, memberIds = listOf(kid.id), notes = "Κολατσιό και νερό"))
        repo.save(Event(newId(), "ΚΤΕΟ αυτοκινήτου", d(2), start = "08:30", category = Category.VEHICLE, memberIds = listOf(dad.id), location = "ΚΤΕΟ Σίνδου"))
        repo.save(Event(newId(), "Καθαρισμός δοντιών", d(6), start = "18:00", category = Category.DOCTOR, memberIds = listOf(kid.id), doctorId = dent.id))
        repo.save(Event(newId(), "Ποδόσφαιρο", d(-12), start = "19:00", end = "20:30", category = Category.SPORT, memberIds = listOf(dad.id), repeat = Repeat.WEEKLY))
        repo.save(Event(newId(), "Τραπέζι στη γιαγιά", d(3), start = "14:00", category = Category.SOCIAL))
        repo.save(Event(newId(), "Έλεγχος ανάπτυξης", d(-40), start = "18:30", category = Category.DOCTOR, memberIds = listOf(baby.id), notes = "Βάρος 5,1 kg — όλα καλά", doctorId = ped.id))

        repo.save(Bill(newId(), "ΔΕΗ σπίτι", BillType.ELECTRICITY, 8420, d(-3), BillRepeat.BIMONTHLY))
        repo.save(Bill(newId(), "ΕΥΑΘ νερό", BillType.WATER, 2310, d(5), BillRepeat.QUARTERLY))
        repo.save(Bill(newId(), "Internet", BillType.PHONE, 3500, d(9), BillRepeat.MONTHLY, memberId = dad.id))
        repo.save(Bill(newId(), "Ασφάλεια αυτοκινήτου", BillType.INSURANCE, 21800, d(20), BillRepeat.SEMIANNUAL))
        repo.save(Bill(newId(), "Ενοίκιο", BillType.RENT, 45000, d(-5), BillRepeat.MONTHLY, paid = true, paidDate = d(-6), paidBy = dad.id))

        repo.createDefaultLists()
        waitFor(5_000) { repo.lists.value.size >= 4 }
        val market = repo.lists.value.minByOrNull { it.order }!!
        val pharmacy = repo.lists.value.sortedBy { it.order }[1]
        listOf(
            ShopItem(newId(), market.id, "Γάλα", "2", addedBy = mom.id),
            ShopItem(newId(), market.id, "Πάνες νο. 3", urgent = true, addedBy = mom.id),
            ShopItem(newId(), market.id, "Ψωμί", addedBy = dad.id),
            ShopItem(newId(), market.id, "Ντομάτες", "1 κιλό", note = "για σαλάτα"),
            ShopItem(newId(), market.id, "Αυγά", "12", checked = true),
            ShopItem(newId(), pharmacy.id, "Παυσίπονο σιρόπι", urgent = true),
        ).forEach { repo.save(it) }

        repo.save(Todo(newId(), "Αλλαγή λαδιών", assigneeId = dad.id, due = d(2)))
        repo.save(Todo(newId(), "Ραντεβού για εμβόλιο Ελένης", assigneeId = mom.id, due = d(1), priority = 1))
        repo.save(Todo(newId(), "Πότισμα κήπου", due = d(0), repeat = Repeat.WEEKLY))

        repo.save(Note(newId(), "Wi-Fi σπιτιού", "Δίκτυο: Erevos-Home\nΚωδικός στο ψυγείο", PALETTE[1], pinned = true, authorId = dad.id, editedAt = System.currentTimeMillis()))
        repo.save(Note(newId(), "Έκτακτη ανάγκη", "Ευρωπαϊκός αριθμός 112\nΕΚΑΒ 166\nΔηλητηριάσεις 210 7793777", PALETTE[7], pinned = true, authorId = mom.id, editedAt = System.currentTimeMillis()))
        repo.save(Note(newId(), "Φαγητά εβδομάδας", "Δευτέρα φακές\nΤετάρτη κοτόπουλο", PALETTE[2], authorId = mom.id, editedAt = System.currentTimeMillis()))

        prefs.setFamily(FamilyCode.create("Οικογένεια Παπαδόπουλου"))
        // the typed views update on a background dispatcher
        waitFor(5_000) { repo.notes.value.size == 3 && repo.items.value.size == 6 && repo.agenda.value.todos.size == 3 && repo.agenda.value.events.size == 8 }
    }
}
