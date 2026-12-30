package gr.erevos.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.data.MEMBER_EMOJIS
import gr.erevos.calendar.data.Member
import gr.erevos.calendar.data.PALETTE
import gr.erevos.calendar.data.newId
import gr.erevos.calendar.data.parseDate

@Composable
fun FamilyScreen() {
    val nav = LocalNav.current
    val members by Graph.repo.members.collectAsState()
    val meId by Graph.prefs.meId.collectAsState()
    var editing by remember { mutableStateOf<Member?>(null) }
    var adding by remember { mutableStateOf(false) }

    ScreenScaffold(
        title = "Οικογένεια",
        onBack = { nav.pop() },
        fab = {
            FloatingActionButton(
                onClick = { adding = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Filled.Add, contentDescription = "Νέο μέλος") }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (meId == null || members.none { it.id == meId }) {
                item {
                    SectionCard("Ποιος χρησιμοποιεί αυτή τη συσκευή;", emoji = "👋") {
                        Text(
                            if (members.isEmpty()) "Αν μόλις συνδέθηκες σε οικογένεια, περίμενε λίγο να έρθουν τα μέλη από την άλλη συσκευή — ή πρόσθεσε τον εαυτό σου με το +."
                            else "Πάτα «Είμαι εγώ» στο όνομά σου. Έτσι οι υπενθυμίσεις σου έρχονται σε σένα.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(members.sortedBy { it.name }, key = { it.id }) { m ->
                val isMe = m.id == meId
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { editing = m }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(m, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.name + if (isMe) "  (εγώ)" else "", fontWeight = FontWeight.SemiBold)
                        val bd = parseDate(m.birthday)
                        if (bd != null) Text("🎂 ${Fmt.dayYear(bd)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!isMe) {
                        OutlinedButton(onClick = { Graph.prefs.setMe(m.id) }) { Text("Είμαι εγώ") }
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        MemberDialog(editing, onDismiss = {
            adding = false
            editing = null
        })
    }
}

@Composable
fun MemberDialog(existing: Member?, onDismiss: () -> Unit) {
    val meId by Graph.prefs.meId.collectAsState()
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var emoji by remember { mutableStateOf(existing?.emoji ?: MEMBER_EMOJIS[0]) }
    var color by remember { mutableStateOf(existing?.color ?: PALETTE[(Graph.repo.members.value.size) % PALETTE.size]) }
    var birthday by remember { mutableStateOf(parseDate(existing?.birthday)) }
    var isMe by remember { mutableStateOf(existing != null && existing.id == meId || (existing == null && meId == null)) }
    var askDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Νέο μέλος" else "Μέλος") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Όνομα") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                Label("Εικονίδιο")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MEMBER_EMOJIS.forEach { e ->
                        Text(
                            e,
                            fontSize = 24.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (e == emoji) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .clickable { emoji = e }
                                .padding(6.dp),
                        )
                    }
                }
                Label("Χρώμα")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PALETTE.forEach { p ->
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(p))
                                .then(if (p == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .clickable { color = p }
                        )
                    }
                }
                DateButton("Γενέθλια", birthday, Modifier.fillMaxWidth(), allowClear = true) { birthday = it }
                LabeledSwitch("Αυτός/ή είμαι εγώ σε αυτή τη συσκευή", isMe) { isMe = it }
                if (existing != null) {
                    TextButton(onClick = { askDelete = true }) { Text("Διαγραφή μέλους", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isNotBlank()) {
                    val m = Member(
                        id = existing?.id ?: newId(),
                        name = name.trim(),
                        color = color,
                        emoji = emoji,
                        birthday = birthday?.toString(),
                    )
                    Graph.repo.save(m)
                    if (isMe) Graph.prefs.setMe(m.id) else if (meId == m.id) Graph.prefs.setMe(null)
                }
                onDismiss()
            }, enabled = name.isNotBlank()) { Text("Αποθήκευση") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Άκυρο") } },
    )

    if (askDelete && existing != null) {
        ConfirmDialog(
            title = "Διαγραφή μέλους;",
            text = "Το ${existing.name} θα αφαιρεθεί από όλες τις συσκευές. Τα γεγονότα μένουν.",
            onConfirm = {
                Graph.repo.delete(existing.id)
                if (meId == existing.id) Graph.prefs.setMe(null)
                onDismiss()
            },
            onDismiss = { askDelete = false },
        )
    }
}
