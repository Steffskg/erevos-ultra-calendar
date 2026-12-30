package gr.erevos.calendar.ui

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gr.erevos.calendar.BuildConfig
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Category
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.data.parseDate
import gr.erevos.calendar.reminders.Notifs
import java.time.LocalDate

private class Hit(val key: String, val emoji: String, val title: String, val sub: String, val go: () -> Unit)

private data class Tile(val emoji: String, val title: String, val sub: String, val go: () -> Unit)

@Composable
fun MoreScreen() {
    val nav = LocalNav.current
    val data by Graph.repo.agenda.collectAsState()
    val notes by Graph.repo.notes.collectAsState()
    val sync by Graph.sync.ui.collectAsState()
    val today = LocalDate.now()
    val nextDoctor = data.events
        .filter { it.category == Category.DOCTOR && (parseDate(it.date) ?: today) >= today }
        .minByOrNull { it.date }
    val tiles = listOf(
        Tile("🩺", "Γιατροί", nextDoctor?.let { "Επόμενο: ${parseDate(it.date)?.let { d -> Fmt.dayShort(d) } ?: ""}" } ?: "${data.doctors.size} γιατροί") { nav.push(Screen.Doctors) },
        Tile("✅", "Εργασίες", "${data.todos.count { !it.done }} ανοιχτές") { nav.push(Screen.Todos()) },
        Tile("📝", "Σημειώσεις", "${notes.size} σημειώσεις") { nav.push(Screen.Notes) },
        Tile("👨‍👩‍👧‍👦", "Οικογένεια", "${data.members.size} μέλη") { nav.push(Screen.Family) },
        Tile("🔗", "Συσκευές", "${sync.peers.size} γνωστές") { nav.push(Screen.Devices) },
        Tile("🔎", "Αναζήτηση", "Σε όλα") { nav.push(Screen.Search) },
        Tile("⚙️", "Ρυθμίσεις", "Θέμα, ειδοποιήσεις") { nav.push(Screen.Settings) },
    )
    ScreenScaffold(title = "Άλλα", isTab = true) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(tiles) { t ->
                val shape = RoundedCornerShape(20.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp)
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                        .clickable { t.go() }
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(t.emoji, fontSize = 30.sp)
                    Text(t.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(t.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Erevos Ultra Calendar ${BuildConfig.VERSION_NAME} • τα δεδομένα σας μένουν στα χέρια σας",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
fun SettingsScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val theme by Graph.prefs.theme.collectAsState()
    var askLeave by remember { mutableStateOf(false) }
    var askLeave2 by remember { mutableStateOf(false) }
    val canNotify = Notifs.canNotify(ctx)

    ScreenScaffold(title = "Ρυθμίσεις", onBack = { nav.pop() }) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard("Εμφάνιση", emoji = "🎨") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Σκούρο", "Φωτεινό", "Αυτόματο").forEachIndexed { i, label ->
                        FilterChip(selected = theme == i, onClick = {
                            Graph.prefs.setTheme(i)
                            (ctx as? Activity)?.recreate()
                        }, label = { Text(label) })
                    }
                }
            }
            SectionCard("Ειδοποιήσεις", emoji = "🔔") {
                Text(
                    if (canNotify) "Οι υπενθυμίσεις είναι ενεργές. Κάθε μέλος λαμβάνει όσες το αφορούν στη δική του συσκευή."
                    else "Οι ειδοποιήσεις είναι κλειστές. Ενεργοποίησέ τες για να έρχονται υπενθυμίσεις.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (canNotify) MaterialTheme.colorScheme.onSurfaceVariant else Amber,
                )
                OutlinedButton(onClick = {
                    openSafely(ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                }) { Text("Ρυθμίσεις ειδοποιήσεων") }
            }
            SectionCard("Απόρρητο", emoji = "🛡️") {
                Text(
                    "• Κανένας λογαριασμός. Τα δεδομένα αποθηκεύονται μόνο στις συσκευές της οικογένειας.\n" +
                        "• Στο ίδιο Wi-Fi οι συσκευές μιλάνε απευθείας. Από απόσταση οι αλλαγές περνούν από δημόσιο server (ntfy) κρυπτογραφημένες από άκρο σε άκρο. Ο server δεν έχει το κλειδί και τις σβήνει σε 12 ώρες. Κλείνει από τις Συσκευές.\n" +
                        "• Το Android backup είναι απενεργοποιημένο, ώστε τίποτα να μην ανεβαίνει στο Google Drive.\n" +
                        "• Ανοιχτός κώδικας (GPL-3.0): ο καθένας μπορεί να ελέγξει τι κάνει.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            SectionCard("Σχετικά", emoji = "🌑") {
                Text("Erevos Ultra Calendar ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.SemiBold)
                Text("Μέρος του οικοσυστήματος Erevos • © Steff_SKG • GPL-3.0-or-later", style = MaterialTheme.typography.bodySmall)
            }
            SectionCard("Ζώνη κινδύνου", emoji = "⚠️") {
                Text(
                    "Αποσύνδεση αυτής της συσκευής από την οικογένεια. Διαγράφονται όλα τα δεδομένα από ΑΥΤΗ τη συσκευή. Οι άλλες συσκευές δεν επηρεάζονται.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(
                    onClick = { askLeave = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) { Text("Αποσύνδεση & διαγραφή") }
            }
        }
    }

    if (askLeave) {
        ConfirmDialog(
            title = "Αποσύνδεση από την οικογένεια;",
            text = "Όλα τα δεδομένα θα σβηστούν από αυτή τη συσκευή. Για να επιστρέψεις θα χρειαστείς ξανά το QR από άλλη συσκευή.",
            confirm = "Συνέχεια",
            onConfirm = { askLeave2 = true },
            onDismiss = { askLeave = false },
        )
    }
    if (askLeave2) {
        ConfirmDialog(
            title = "Σίγουρα;",
            text = "Δεν αναιρείται.",
            confirm = "Διαγραφή όλων",
            onConfirm = { Graph.leaveFamily() },
            onDismiss = { askLeave2 = false },
        )
    }
}

@Composable
fun SearchScreen() {
    val nav = LocalNav.current
    val data by Graph.repo.agenda.collectAsState()
    val items by Graph.repo.items.collectAsState()
    val lists by Graph.repo.lists.collectAsState()
    val notes by Graph.repo.notes.collectAsState()
    var q by remember { mutableStateOf("") }
    val nq = Fmt.norm(q.trim())

    val hits = remember(nq, data, items, notes, lists) {
        if (nq.length < 2) emptyList()
        else {
            fun m(vararg s: String?) = s.any { it != null && Fmt.norm(it).contains(nq) }
            val out = ArrayList<Hit>()
            val docs = data.doctors.associateBy { it.id }
            data.events.filter { e ->
                val d = e.doctorId?.let { docs[it] }
                m(e.title, e.notes, e.location, e.category.label, d?.name, d?.specialty)
            }.sortedByDescending { it.date }.forEach { e ->
                out.add(Hit("e" + e.id, e.category.emoji, e.title, parseDate(e.date)?.let { Fmt.dayYear(it) } ?: e.date) { nav.push(Screen.EditEvent(id = e.id)) })
            }
            data.bills.filter { m(it.title, it.notes, it.type.label) }.sortedByDescending { it.dueDate }.forEach { b ->
                out.add(Hit("b" + b.id, b.type.emoji, b.title, "${Fmt.money(b.amountCents)} • ${b.dueDate}" + if (b.paid) " • πληρωμένος" else "") { nav.push(Screen.EditBill(b.id)) })
            }
            data.doctors.filter { m(it.name, it.specialty, it.notes, it.address) }.forEach { d ->
                out.add(Hit("d" + d.id, "🩺", d.name, d.specialty) { nav.push(Screen.DoctorDetail(d.id)) })
            }
            data.todos.filter { m(it.title, it.notes) }.forEach { t ->
                out.add(Hit("t" + t.id, if (t.done) "✅" else "☑️", t.title, "Εργασία") { nav.push(Screen.Todos()) })
            }
            notes.filter { m(it.title, it.body) }.forEach { n ->
                out.add(Hit("n" + n.id, "📝", n.title.ifBlank { n.body.take(40) }, "Σημείωση") { nav.push(Screen.EditNote(n.id)) })
            }
            val listNames = lists.associate { it.id to "${it.emoji} ${it.name}" }
            items.filter { m(it.name, it.note) }.forEach { i ->
                out.add(Hit("i" + i.id, "🛒", i.name, listNames[i.listId] ?: "Ψώνια") {
                    nav.shopListId = i.listId
                    nav.tab(Screen.Shopping)
                })
            }
            data.members.filter { m(it.name) }.forEach { mem ->
                out.add(Hit("m" + mem.id, mem.emoji, mem.name, "Μέλος") { nav.push(Screen.Family) })
            }
            out
        }
    }

    ScreenScaffold(title = "Αναζήτηση", onBack = { nav.pop() }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                OutlinedTextField(
                    value = q,
                    onValueChange = { q = it },
                    placeholder = { Text("Γιατρός, ΔΕΗ, γάλα, κωδικός Wi-Fi…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (nq.length >= 2 && hits.isEmpty()) item { EmptyState("🔎", "Δεν βρέθηκε τίποτα.") }
            items(hits, key = { it.key }) { h ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { h.go() }
                        .padding(12.dp)
                ) {
                    Text(h.emoji, fontSize = 20.sp)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(h.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (h.sub.isNotBlank()) Text(h.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}
