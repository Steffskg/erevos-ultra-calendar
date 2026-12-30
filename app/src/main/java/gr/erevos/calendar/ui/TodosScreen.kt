package gr.erevos.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.data.Member
import gr.erevos.calendar.data.Repeat
import gr.erevos.calendar.data.Todo
import gr.erevos.calendar.data.newId
import gr.erevos.calendar.data.parseDate
import java.time.LocalDate

@Composable
fun TodosScreen(startAdding: Boolean) {
    val nav = LocalNav.current
    val todos by Graph.repo.todos.collectAsState()
    val membersList by Graph.repo.members.collectAsState()
    val meId by Graph.prefs.meId.collectAsState()
    val members = remember(membersList) { membersList.associateBy { it.id } }
    var filter by remember { mutableStateOf(0) } // 0 all open, 1 mine, 2 done
    var editing by remember { mutableStateOf<Todo?>(null) }
    var adding by remember { mutableStateOf(startAdding) }
    val today = LocalDate.now()

    val shown = when (filter) {
        1 -> todos.filter { !it.done && (it.assigneeId == meId || it.assigneeId == null) }
        2 -> todos.filter { it.done }
        else -> todos.filter { !it.done }
    }.sortedWith(compareBy<Todo>({ -it.priority }, { it.due ?: "9999-99-99" }, { it.title }))

    ScreenScaffold(
        title = "Εργασίες & δουλειές",
        onBack = { nav.pop() },
        fab = {
            FloatingActionButton(
                onClick = { adding = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Filled.Add, contentDescription = "Νέα εργασία") }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = filter == 0, onClick = { filter = 0 }, label = { Text("Ανοιχτές") })
                    FilterChip(selected = filter == 1, onClick = { filter = 1 }, label = { Text("Δικές μου") })
                    FilterChip(selected = filter == 2, onClick = { filter = 2 }, label = { Text("Ολοκληρωμένες") })
                }
            }
            if (shown.isEmpty()) item { EmptyState("✅", if (filter == 2) "Τίποτα ολοκληρωμένο ακόμα." else "Καμία εκκρεμότητα.") }
            items(shown, key = { it.id }) { t -> TodoRow(t, members, today) { editing = t } }
            if (filter == 2 && shown.isNotEmpty()) {
                item {
                    TextButton(onClick = { shown.forEach { Graph.repo.delete(it.id) } }) { Text("Διαγραφή ολοκληρωμένων") }
                }
            }
        }
    }

    if (adding || editing != null) {
        TodoDialog(editing, membersList, onDismiss = {
            adding = false
            editing = null
        })
    }
}

@Composable
private fun TodoRow(t: Todo, members: Map<String, Member>, today: LocalDate, onClick: () -> Unit) {
    val due = parseDate(t.due)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = t.done, onCheckedChange = { Graph.repo.setTodoDone(t, it) })
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                (if (t.priority > 0) "🔥 " else "") + t.title,
                fontWeight = if (t.priority > 0) FontWeight.SemiBold else FontWeight.Normal,
                textDecoration = if (t.done) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val parts = listOfNotNull(
                due?.let { Fmt.rel(it, today) },
                if (t.repeat != Repeat.NONE) "🔁 ${t.repeat.label}" else null,
                t.notes.takeIf { it.isNotBlank() },
            )
            if (parts.isNotEmpty()) {
                Text(
                    parts.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (due != null && due < today && !t.done) Danger else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val a = members[t.assigneeId ?: ""]
        if (a != null) Avatar(a, 28.dp)
    }
}

@Composable
private fun TodoDialog(existing: Todo?, members: List<Member>, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var assignee by remember { mutableStateOf(existing?.assigneeId) }
    var due by remember { mutableStateOf(parseDate(existing?.due)) }
    var repeat by remember { mutableStateOf(existing?.repeat ?: Repeat.NONE) }
    var priority by remember { mutableStateOf((existing?.priority ?: 0) > 0) }
    var remind by remember { mutableStateOf(existing?.remind ?: true) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Νέα εργασία" else "Εργασία") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it }, label = { Text("Τι πρέπει να γίνει") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (members.isNotEmpty()) {
                    Label("Ποιος")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item { FilterChip(selected = assignee == null, onClick = { assignee = null }, label = { Text("Όποιος προλάβει") }) }
                        items(members, key = { it.id }) { m ->
                            FilterChip(selected = assignee == m.id, onClick = { assignee = m.id }, label = { Text("${m.emoji} ${m.name}") })
                        }
                    }
                }
                DateButton("Προθεσμία", due, Modifier.fillMaxWidth(), allowClear = true) { due = it }
                ChoiceButton("Επανάληψη", repeat, Repeat.entries.toList(), { it.label }, Modifier.fillMaxWidth()) { repeat = it }
                LabeledSwitch("🔥 Σημαντική", priority) { priority = it }
                LabeledSwitch("🔔 Υπενθύμιση την ημέρα", remind) { remind = it }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Σημειώσεις") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                if (title.isNotBlank()) {
                    val base = existing ?: Todo(id = newId(), title = "")
                    Graph.repo.save(
                        base.copy(
                            title = title.trim(),
                            assigneeId = assignee,
                            due = due?.toString(),
                            repeat = repeat,
                            priority = if (priority) 1 else 0,
                            remind = remind,
                            notes = notes.trim(),
                        )
                    )
                }
                onDismiss()
            }, enabled = title.isNotBlank()) { Text("Αποθήκευση") }
        },
        dismissButton = {
            Row {
                if (existing != null) {
                    TextButton(onClick = {
                        Graph.repo.delete(existing.id)
                        onDismiss()
                    }) { Text("Διαγραφή", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("Άκυρο") }
            }
        },
    )
}
