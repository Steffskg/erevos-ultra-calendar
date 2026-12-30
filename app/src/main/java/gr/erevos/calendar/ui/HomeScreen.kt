package gr.erevos.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Agenda
import gr.erevos.calendar.data.Bill
import gr.erevos.calendar.data.Category
import gr.erevos.calendar.data.DayItem
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.data.Kind
import gr.erevos.calendar.data.parseDate
import gr.erevos.calendar.sync.RelayUi
import gr.erevos.calendar.sync.SyncUi
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun HomeScreen() {
    val nav = LocalNav.current
    val data by Graph.repo.agenda.collectAsState()
    val lists by Graph.repo.lists.collectAsState()
    val items by Graph.repo.items.collectAsState()
    val notes by Graph.repo.notes.collectAsState()
    val meId by Graph.prefs.meId.collectAsState()
    val sync by Graph.sync.ui.collectAsState()
    val relay by Graph.sync.relay.ui.collectAsState()
    val family by Graph.prefs.family.collectAsState()

    val today = LocalDate.now()
    val agenda = remember(data, today) { Agenda.build(today, today.plusDays(30), data) }
    val members = remember(data) { data.members.associateBy { it.id } }
    val me = meId?.let { members[it] }
    val greeting = when (LocalTime.now().hour) {
        in 5..11 -> "Καλημέρα"
        in 12..19 -> "Καλησπέρα"
        else -> "Καληνύχτα"
    }

    val todayItems = agenda[today].orEmpty()
    val upcoming = (1L..7L).flatMap { agenda[today.plusDays(it)].orEmpty() }
    val unpaid = data.bills.filter { !it.paid }
    val overdue = unpaid.filter { (parseDate(it.dueDate) ?: today) < today }
    val soonBills = unpaid.filter {
        val d = parseDate(it.dueDate) ?: today
        d >= today && d <= today.plusDays(14)
    }.sortedBy { it.dueDate }
    val openTodos = data.todos.filter { t ->
        !t.done && (t.assigneeId == null || t.assigneeId == meId) &&
            (parseDate(t.due)?.let { it <= today.plusDays(2) } ?: true)
    }.sortedBy { it.due ?: "9999" }
    val birthdays = (0L..30L).flatMap { d -> agenda[today.plusDays(d)].orEmpty().filter { it.kind == Kind.MEMBER } }
    val pinned = notes.filter { it.pinned }.sortedByDescending { it.editedAt }

    ScreenScaffold(
        title = family?.name ?: "Erevos",
        isTab = true,
        actions = {
            IconButton(onClick = { nav.push(Screen.Search) }) { Icon(Icons.Filled.Search, contentDescription = "Αναζήτηση") }
        },
        fab = { QuickAddFab() },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Text(
                        greeting + (me?.let { m -> Fmt.vocative(m.name)?.let { ", $it" } } ?: ""),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(Fmt.dayLong(today), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    SyncPill(sync, relay) { nav.push(Screen.Devices) }
                }
            }
            if (me == null) {
                item {
                    SectionCard("Ποιος είσαι;", emoji = "👋", onClick = { nav.push(Screen.Family) }) {
                        Text("Διάλεξε ποιο μέλος της οικογένειας χρησιμοποιεί αυτή τη συσκευή, ή πρόσθεσε τον εαυτό σου.")
                    }
                }
            }
            item {
                WeekStrip(today, agenda) { d ->
                    nav.calendarDate = d
                    nav.tab(Screen.Calendar)
                }
            }
            item {
                SectionCard("Σήμερα", emoji = "☀️") {
                    if (todayItems.isEmpty()) {
                        Text("Τίποτα προγραμματισμένο για σήμερα.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        todayItems.forEach { DayItemRow(it, members) { nav.open(it) } }
                    }
                }
            }
            item {
                SectionCard(
                    "Επόμενες 7 ημέρες",
                    emoji = "⏩",
                    trailing = { TextButton(onClick = { nav.tab(Screen.Calendar) }) { Text("Ημερολόγιο") } },
                ) {
                    if (upcoming.isEmpty()) {
                        Text("Ήσυχη εβδομάδα.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        upcoming.take(8).forEach { DayItemRow(it, members, showDate = true) { nav.open(it) } }
                        if (upcoming.size > 8) Text("+${upcoming.size - 8} ακόμα", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                SectionCard("Λογαριασμοί", emoji = "🧾", onClick = { nav.tab(Screen.Bills) }) {
                    Row(Modifier.fillMaxWidth()) {
                        Stat(
                            "Ληξιπρόθεσμοι",
                            Fmt.money(overdue.sumOf { it.amountCents }),
                            Modifier.weight(1f),
                            color = if (overdue.isNotEmpty()) Danger else MaterialTheme.colorScheme.onSurface,
                        )
                        Stat("Επόμενες 14 ημ.", Fmt.money(soonBills.sumOf { it.amountCents }), Modifier.weight(1f))
                    }
                    (overdue + soonBills).take(4).forEach { BillMini(it, today) }
                    if (unpaid.isEmpty()) Text("Όλα πληρωμένα. 👌", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                SectionCard("Ψώνια", emoji = "🛒", onClick = { nav.tab(Screen.Shopping) }) {
                    val sorted = lists.sortedBy { it.order }
                    if (sorted.isEmpty()) {
                        Text("Δεν υπάρχουν λίστες ακόμα.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(sorted, key = { it.id }) { l ->
                                val n = items.count { it.listId == l.id && !it.checked }
                                val urgent = items.any { it.listId == l.id && !it.checked && it.urgent }
                                AssistChip(
                                    onClick = {
                                        nav.shopListId = l.id
                                        nav.tab(Screen.Shopping)
                                    },
                                    label = { Text("${l.emoji} ${l.name} · $n" + if (urgent) " 🔥" else "") },
                                )
                            }
                        }
                    }
                }
            }
            item {
                SectionCard(
                    "Εργασίες",
                    emoji = "✅",
                    onClick = { nav.push(Screen.Todos()) },
                ) {
                    if (openTodos.isEmpty()) {
                        Text("Καμία εκκρεμότητα για σένα.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        openTodos.take(5).forEach { t ->
                            val due = parseDate(t.due)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (t.priority > 0) "🔥" else "☑️")
                                Spacer(Modifier.width(8.dp))
                                Text(t.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (due != null) {
                                    Text(
                                        Fmt.rel(due, today),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (due < today) Danger else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (birthdays.isNotEmpty()) {
                item {
                    SectionCard("Γενέθλια που έρχονται", emoji = "🎂") {
                        birthdays.take(4).forEach { DayItemRow(it, members, showDate = true) { nav.open(it) } }
                    }
                }
            }
            if (pinned.isNotEmpty()) {
                item {
                    SectionCard("Πίνακας οικογένειας", emoji = "📌", onClick = { nav.push(Screen.Notes) }) {
                        pinned.take(3).forEach { n ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(n.color).copy(alpha = 0.14f))
                                    .clickable { nav.push(Screen.EditNote(n.id)) }
                                    .padding(10.dp)
                            ) {
                                if (n.title.isNotBlank()) Text(n.title, fontWeight = FontWeight.SemiBold)
                                if (n.body.isNotBlank()) Text(n.body, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SyncPill(sync: SyncUi, relay: RelayUi, onClick: () -> Unit) {
    val now = System.currentTimeMillis()
    val online = sync.peers.count { now - it.lastSeen < 90_000 }
    val parts = ArrayList<String>()
    if (online == 1) parts.add("1 συσκευή στο Wi-Fi") else if (online > 1) parts.add("$online συσκευές στο Wi-Fi")
    if (relay.connected) parts.add("🌍 online")
    val text = when {
        !sync.running -> "🔒 Κρυπτογραφημένα • σε παύση"
        parts.isEmpty() -> "🔒 Κρυπτογραφημένα • σύνδεση…"
        else -> "🔒 Κρυπτογραφημένα • " + parts.joinToString(" • ")
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun WeekStrip(today: LocalDate, agenda: Map<LocalDate, List<DayItem>>, onPick: (LocalDate) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0L until 7L) {
            val d = today.plusDays(i)
            val list = agenda[d].orEmpty()
            val isToday = i == 0L
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                    .clickable { onPick(d) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val fg = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Text(Fmt.weekdayShort(d), style = MaterialTheme.typography.labelSmall, color = fg)
                Text("${d.dayOfMonth}", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = fg)
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    list.take(3).forEach { ColorDot(it.color, 6.dp) }
                }
            }
        }
    }
}

@Composable
private fun BillMini(b: Bill, today: LocalDate) {
    val due = parseDate(b.dueDate) ?: today
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(b.type.emoji)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(b.title.ifBlank { b.type.label }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (due < today) "Έληξε ${Fmt.rel(due, today)}" else Fmt.rel(due, today),
                style = MaterialTheme.typography.bodySmall,
                color = if (due < today) Danger else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(Fmt.money(b.amountCents), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QuickAddFab() {
    val nav = LocalNav.current
    var open by remember { mutableStateOf(false) }
    val today = LocalDate.now().toString()
    Box {
        ExtendedFloatingActionButton(
            onClick = { open = true },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("Νέο") },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("⏰  Γεγονός") }, onClick = {
                open = false
                nav.push(Screen.EditEvent(date = today))
            })
            DropdownMenuItem(text = { Text("🩺  Ραντεβού γιατρού") }, onClick = {
                open = false
                nav.push(Screen.EditEvent(date = today, category = Category.DOCTOR))
            })
            DropdownMenuItem(text = { Text("🧾  Λογαριασμός") }, onClick = {
                open = false
                nav.push(Screen.EditBill(null))
            })
            DropdownMenuItem(text = { Text("🛒  Ψώνια") }, onClick = {
                open = false
                nav.tab(Screen.Shopping)
            })
            DropdownMenuItem(text = { Text("✅  Εργασία") }, onClick = {
                open = false
                nav.push(Screen.Todos(add = true))
            })
            DropdownMenuItem(text = { Text("📝  Σημείωση") }, onClick = {
                open = false
                nav.push(Screen.EditNote(null))
            })
        }
    }
}
