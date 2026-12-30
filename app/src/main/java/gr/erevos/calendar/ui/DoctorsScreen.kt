@file:OptIn(ExperimentalLayoutApi::class)

package gr.erevos.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Agenda
import gr.erevos.calendar.data.Category
import gr.erevos.calendar.data.Doctor
import gr.erevos.calendar.data.Kind
import gr.erevos.calendar.data.SPECIALTIES
import gr.erevos.calendar.data.newId
import gr.erevos.calendar.data.parseDate
import java.time.LocalDate

@Composable
fun DoctorsScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val data by Graph.repo.agenda.collectAsState()
    val members = remember(data) { data.members.associateBy { it.id } }
    val today = LocalDate.now()
    val upcoming = remember(data) {
        Agenda.upcoming(today, 180, data).filter { it.kind == Kind.EVENT && data.events.find { e -> e.id == it.refId }?.category == Category.DOCTOR }
    }
    val doctors = data.doctors.sortedBy { it.name }

    ScreenScaffold(
        title = "Γιατροί & υγεία",
        onBack = { nav.pop() },
        fab = {
            ExtendedFloatingActionButton(
                onClick = { nav.push(Screen.EditEvent(date = today.toString(), category = Category.DOCTOR)) },
                icon = { Text("🩺") },
                text = { Text("Νέο ραντεβού") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                SectionCard("Επόμενα ραντεβού", emoji = "⏰") {
                    if (upcoming.isEmpty()) {
                        Text("Κανένα προγραμματισμένο ραντεβού.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        upcoming.take(10).forEach { DayItemRow(it, members, showDate = true) { nav.open(it) } }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Οι γιατροί μας", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { nav.push(Screen.EditDoctor(null)) }) { Text("+ Γιατρός") }
                }
            }
            if (doctors.isEmpty()) {
                item { EmptyState("🩺", "Πρόσθεσε τους γιατρούς της οικογένειας: τηλέφωνο, διεύθυνση, ποιον παρακολουθούν.") }
            }
            items(doctors, key = { it.id }) { d ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { nav.push(Screen.DoctorDetail(d.id)) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Danger.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) { Text("🩺", fontSize = 20.sp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = listOfNotNull(
                            d.specialty.takeIf { it.isNotBlank() },
                            d.memberIds.mapNotNull { members[it]?.emoji }.joinToString("").takeIf { it.isNotBlank() },
                        ).joinToString(" • ")
                        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (d.phone.isNotBlank()) {
                        IconButton(onClick = { dial(ctx, d.phone) }) { Icon(Icons.Filled.Phone, contentDescription = "Κλήση", tint = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
        }
    }
}

@Composable
fun DoctorDetailScreen(id: String) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val data by Graph.repo.agenda.collectAsState()
    val doctor = data.doctors.find { it.id == id }
    val members = remember(data) { data.members.associateBy { it.id } }
    val today = LocalDate.now()

    if (doctor == null) {
        ScreenScaffold(title = "Γιατρός", onBack = { nav.pop() }) { pad ->
            Box(Modifier.padding(pad)) { EmptyState("🤷", "Ο γιατρός δεν υπάρχει πια.") }
        }
        return
    }
    val visits = data.events.filter { it.doctorId == id }.sortedByDescending { it.date }
    val future = visits.filter { (parseDate(it.date) ?: today) >= today }.reversed()
    val past = visits.filter { (parseDate(it.date) ?: today) < today }

    ScreenScaffold(
        title = doctor.name,
        onBack = { nav.pop() },
        actions = {
            IconButton(onClick = { nav.push(Screen.EditDoctor(id)) }) { Icon(Icons.Filled.Edit, contentDescription = "Επεξεργασία") }
        },
        fab = {
            ExtendedFloatingActionButton(
                onClick = { nav.push(Screen.EditEvent(date = today.toString(), category = Category.DOCTOR, doctorId = id)) },
                icon = { Text("⏰") },
                text = { Text("Κλείσε ραντεβού") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                SectionCard(doctor.specialty.ifBlank { "Γιατρός" }, emoji = "🩺") {
                    if (doctor.phone.isNotBlank() || doctor.address.isNotBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (doctor.phone.isNotBlank()) {
                                OutlinedButton(onClick = { dial(ctx, doctor.phone) }) {
                                    Icon(Icons.Filled.Phone, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(doctor.phone)
                                }
                            }
                            if (doctor.address.isNotBlank()) {
                                OutlinedButton(onClick = { openMap(ctx, doctor.address) }) {
                                    Icon(Icons.Filled.Map, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Χάρτης")
                                }
                            }
                        }
                    }
                    if (doctor.address.isNotBlank()) Text("📍 ${doctor.address}")
                    val who = doctor.memberIds.mapNotNull { members[it] }
                    if (who.isNotEmpty()) Text("Παρακολουθεί: " + who.joinToString { "${it.emoji} ${it.name}" })
                    if (doctor.notes.isNotBlank()) Text(doctor.notes, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { Label("Επόμενα ραντεβού") }
            if (future.isEmpty()) item { Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(future, key = { "f" + it.id }) { e -> VisitRow(e.date, e.start, e.title, e.notes, e.memberIds.mapNotNull { members[it]?.emoji }.joinToString("")) { nav.push(Screen.EditEvent(id = e.id)) } }
            item { Label("Ιστορικό επισκέψεων") }
            if (past.isEmpty()) item { Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(past, key = { "p" + it.id }) { e -> VisitRow(e.date, e.start, e.title, e.notes, e.memberIds.mapNotNull { members[it]?.emoji }.joinToString("")) { nav.push(Screen.EditEvent(id = e.id)) } }
        }
    }
}

@Composable
private fun VisitRow(date: String, time: String?, title: String, notes: String, who: String, onClick: () -> Unit) {
    val d = parseDate(date)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Row {
            Text(
                (d?.let { gr.erevos.calendar.data.Fmt.dayYear(it) } ?: date) + (time?.let { " • $it" } ?: ""),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(who)
        }
        Text(title, style = MaterialTheme.typography.bodyMedium)
        if (notes.isNotBlank()) Text(notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun DoctorEditScreen(id: String?) {
    val nav = LocalNav.current
    val existing = remember(id) { id?.let { x -> Graph.repo.doctors.value.find { it.id == x } } }
    val members by Graph.repo.members.collectAsState()
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var specialty by remember { mutableStateOf(existing?.specialty ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var who by remember { mutableStateOf(existing?.memberIds?.toSet() ?: emptySet()) }
    var askDelete by remember { mutableStateOf(false) }

    fun save() {
        if (name.isBlank()) return
        Graph.repo.save(
            Doctor(
                id = existing?.id ?: newId(),
                name = name.trim(),
                specialty = specialty.trim(),
                phone = phone.trim(),
                address = address.trim(),
                notes = notes.trim(),
                memberIds = members.map { it.id }.filter { it in who },
            )
        )
        nav.pop()
    }

    ScreenScaffold(
        title = if (existing == null) "Νέος γιατρός" else "Γιατρός",
        onBack = { nav.pop() },
        actions = {
            if (existing != null) IconButton(onClick = { askDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Διαγραφή") }
            TextButton(onClick = { save() }, enabled = name.isNotBlank()) { Text("Αποθήκευση") }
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
                value = name, onValueChange = { name = it }, label = { Text("Όνομα γιατρού") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = specialty, onValueChange = { specialty = it }, label = { Text("Ειδικότητα") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SPECIALTIES.forEach { s -> SuggestionChip(onClick = { specialty = s }, label = { Text(s) }) }
            }
            OutlinedTextField(
                value = phone, onValueChange = { phone = it }, label = { Text("Τηλέφωνο") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = address, onValueChange = { address = it }, label = { Text("Διεύθυνση ιατρείου") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (members.isNotEmpty()) {
                Label("Ποιους παρακολουθεί")
                MemberChips(members, who) { m -> who = if (m in who) who - m else who + m }
            }
            OutlinedTextField(
                value = notes, onValueChange = { notes = it }, label = { Text("Σημειώσεις (ωράριο, ΑΜΚΑ ιατρείου, οδηγίες)") },
                minLines = 3, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { save() }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Αποθήκευση") }
        }
    }

    if (askDelete && existing != null) {
        ConfirmDialog(
            title = "Διαγραφή γιατρού;",
            text = "Τα ραντεβού του μένουν στο ημερολόγιο.",
            onConfirm = {
                Graph.repo.delete(existing.id)
                nav.tab(Screen.More)
                nav.push(Screen.Doctors)
            },
            onDismiss = { askDelete = false },
        )
    }
}

/** Small "add doctor" dialog used from the appointment editor. */
@Composable
fun QuickDoctorDialog(onDismiss: () -> Unit, onSave: (Doctor) -> Unit) {
    var name by remember { mutableStateOf("") }
    var specialty by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Νέος γιατρός") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Όνομα") }, singleLine = true)
                OutlinedTextField(value = specialty, onValueChange = { specialty = it }, label = { Text("Ειδικότητα") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SPECIALTIES.take(6).forEach { s -> AssistChip(onClick = { specialty = s }, label = { Text(s) }) }
                }
                OutlinedTextField(
                    value = phone, onValueChange = { phone = it }, label = { Text("Τηλέφωνο") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isNotBlank()) onSave(Doctor(newId(), name.trim(), specialty.trim(), phone.trim()))
                onDismiss()
            }, enabled = name.isNotBlank()) { Text("Προσθήκη") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Άκυρο") } },
    )
}
