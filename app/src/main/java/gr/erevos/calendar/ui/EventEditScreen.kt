@file:OptIn(ExperimentalLayoutApi::class)

package gr.erevos.calendar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Category
import gr.erevos.calendar.data.Doctor
import gr.erevos.calendar.data.Event
import gr.erevos.calendar.data.REMINDER_OPTIONS
import gr.erevos.calendar.data.Repeat
import gr.erevos.calendar.data.hhmm
import gr.erevos.calendar.data.newId
import gr.erevos.calendar.data.parseDate
import gr.erevos.calendar.data.parseTime
import gr.erevos.calendar.data.reminderLabel
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun EventEditScreen(args: Screen.EditEvent) {
    val nav = LocalNav.current
    val existing = remember(args.id) { args.id?.let { id -> Graph.repo.events.value.find { it.id == id } } }
    val members by Graph.repo.members.collectAsState()
    val doctors by Graph.repo.doctors.collectAsState()
    val initCat = existing?.category ?: args.category ?: if (args.doctorId != null) Category.DOCTOR else Category.GENERAL

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var date by remember { mutableStateOf(parseDate(existing?.date) ?: parseDate(args.date) ?: LocalDate.now()) }
    var allDay by remember { mutableStateOf(existing?.allDay ?: false) }
    var start by remember { mutableStateOf<LocalTime?>(parseTime(existing?.start) ?: LocalTime.of(10, 0)) }
    var end by remember { mutableStateOf(parseTime(existing?.end)) }
    var cat by remember { mutableStateOf(initCat) }
    var who by remember { mutableStateOf(existing?.memberIds?.toSet() ?: setOfNotNull(Graph.prefs.meId.value)) }
    var location by remember { mutableStateOf(existing?.location ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var repeat by remember { mutableStateOf(existing?.repeat ?: if (initCat == Category.BIRTHDAY || initCat == Category.NAMEDAY) Repeat.YEARLY else Repeat.NONE) }
    var until by remember { mutableStateOf(parseDate(existing?.repeatUntil)) }
    var reminder by remember { mutableStateOf(existing?.reminderMin ?: if (initCat == Category.DOCTOR) 1440 else 60) }
    var doctorId by remember { mutableStateOf(existing?.doctorId ?: args.doctorId) }
    var askDelete by remember { mutableStateOf(false) }
    var addDoctor by remember { mutableStateOf(false) }

    fun save() {
        val doc = doctors.find { it.id == doctorId }
        val t = title.trim().ifBlank {
            if (cat == Category.DOCTOR && doc != null) "Ραντεβού: ${doc.name}" else cat.label
        }
        Graph.repo.save(
            Event(
                id = existing?.id ?: newId(),
                title = t,
                date = date.toString(),
                allDay = allDay,
                start = if (allDay) null else start?.hhmm(),
                end = if (allDay) null else end?.hhmm(),
                category = cat,
                memberIds = members.map { it.id }.filter { it in who },
                location = location.trim().ifBlank { if (cat == Category.DOCTOR) doc?.address ?: "" else "" },
                notes = notes.trim(),
                repeat = repeat,
                repeatUntil = if (repeat == Repeat.NONE) null else until?.toString(),
                reminderMin = reminder,
                doctorId = if (cat == Category.DOCTOR) doctorId else null,
            )
        )
        nav.pop()
    }

    ScreenScaffold(
        title = if (existing == null) "Νέο γεγονός" else "Επεξεργασία",
        onBack = { nav.pop() },
        actions = {
            if (existing != null) {
                IconButton(onClick = { askDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Διαγραφή") }
            }
            TextButton(onClick = { save() }) { Text("Αποθήκευση") }
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Τίτλος") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Label("Κατηγορία")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Category.entries.forEach { c ->
                    FilterChip(selected = cat == c, onClick = {
                        cat = c
                        if (existing == null) {
                            if (c == Category.DOCTOR && reminder == 60) reminder = 1440
                            if ((c == Category.BIRTHDAY || c == Category.NAMEDAY) && repeat == Repeat.NONE) repeat = Repeat.YEARLY
                        }
                    }, label = { Text("${c.emoji} ${c.label}") })
                }
            }

            if (cat == Category.DOCTOR) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    ChoiceButton<Doctor?>(
                        label = "Γιατρός",
                        value = doctors.find { it.id == doctorId },
                        options = listOf<Doctor?>(null) + doctors.sortedBy { it.name },
                        text = { d -> d?.let { if (it.specialty.isNotBlank()) "${it.name} (${it.specialty})" else it.name } ?: "—" },
                        modifier = Modifier.weight(1f),
                    ) { doctorId = it?.id }
                    TextButton(onClick = { addDoctor = true }) { Text("+ Νέος") }
                }
            }

            DateButton("Ημερομηνία", date, Modifier.fillMaxWidth()) { d -> if (d != null) date = d }
            LabeledSwitch("Ολοήμερο", allDay) { allDay = it }
            if (!allDay) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeButton("Από", start, Modifier.weight(1f)) { start = it }
                    TimeButton("Έως", end, Modifier.weight(1f), allowClear = true) { end = it }
                }
            }

            if (members.isNotEmpty()) {
                Label("Ποιους αφορά")
                MemberChips(members, who) { id -> who = if (id in who) who - id else who + id }
            }

            OutlinedTextField(
                value = location,
                onValueChange = { location = it },
                label = { Text("Τοποθεσία") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(if (cat == Category.DOCTOR) "Σημειώσεις (τι να ρωτήσω, εξετάσεις, φάρμακα)" else "Σημειώσεις") },
                minLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            ChoiceButton("Επανάληψη", repeat, Repeat.entries.toList(), { it.label }, Modifier.fillMaxWidth()) { repeat = it }
            if (repeat != Repeat.NONE) {
                DateButton("Μέχρι", until, Modifier.fillMaxWidth(), allowClear = true) { until = it }
            }
            ChoiceButton("Υπενθύμιση", reminder, REMINDER_OPTIONS, { reminderLabel(it) }, Modifier.fillMaxWidth()) { reminder = it }

            Spacer(Modifier.height(8.dp))
            Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("Αποθήκευση") }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (addDoctor) {
        QuickDoctorDialog(onDismiss = { addDoctor = false }) { d ->
            Graph.repo.save(d)
            doctorId = d.id
        }
    }

    if (askDelete && existing != null) {
        ConfirmDialog(
            title = "Διαγραφή γεγονότος;",
            text = if (existing.repeat != Repeat.NONE) "Θα διαγραφεί όλη η σειρά επαναλήψεων από όλες τις συσκευές." else "Θα διαγραφεί από όλες τις συσκευές της οικογένειας.",
            onConfirm = {
                Graph.repo.delete(existing.id)
                nav.pop()
            },
            onDismiss = { askDelete = false },
        )
    }
}
