package gr.erevos.calendar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.data.Note
import gr.erevos.calendar.data.PALETTE
import gr.erevos.calendar.data.newId

@Composable
fun NotesScreen() {
    val nav = LocalNav.current
    val notes by Graph.repo.notes.collectAsState()
    val membersList by Graph.repo.members.collectAsState()
    val members = remember(membersList) { membersList.associateBy { it.id } }
    val sorted = notes.sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.editedAt })

    ScreenScaffold(
        title = "Σημειώσεις οικογένειας",
        onBack = { nav.pop() },
        fab = {
            FloatingActionButton(
                onClick = { nav.push(Screen.EditNote(null)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Filled.Add, contentDescription = "Νέα σημείωση") }
        },
    ) { pad ->
        if (sorted.isEmpty()) {
            Box(Modifier.padding(pad)) {
                EmptyState("📝", "Κωδικός Wi-Fi, τηλέφωνα έκτακτης ανάγκης, συνταγές, οδηγίες για τη γιαγιά… ό,τι πρέπει να ξέρουν όλοι.")
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 96.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(sorted, key = { it.id }) { n ->
                    val c = Color(n.color)
                    val shape = RoundedCornerShape(18.dp)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 110.dp)
                            .clip(shape)
                            .background(c.copy(alpha = 0.16f))
                            .border(1.dp, c.copy(alpha = 0.5f), shape)
                            .clickable { nav.push(Screen.EditNote(n.id)) }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row {
                            Text(
                                n.title.ifBlank { "Σημείωση" },
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (n.pinned) Text("📌")
                        }
                        Text(n.body, style = MaterialTheme.typography.bodySmall, maxLines = 7, overflow = TextOverflow.Ellipsis)
                        val a = members[n.authorId ?: ""]
                        if (a != null) Text("${a.emoji} ${a.name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun NoteEditScreen(id: String?) {
    val nav = LocalNav.current
    val existing = remember(id) { id?.let { x -> Graph.repo.notes.value.find { it.id == x } } }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var body by remember { mutableStateOf(existing?.body ?: "") }
    var color by remember { mutableStateOf(existing?.color ?: PALETTE[0]) }
    var pinned by remember { mutableStateOf(existing?.pinned ?: false) }
    var askDelete by remember { mutableStateOf(false) }

    fun save() {
        if (title.isBlank() && body.isBlank()) {
            nav.pop()
            return
        }
        Graph.repo.save(
            Note(
                id = existing?.id ?: newId(),
                title = title.trim(),
                body = body.trim(),
                color = color,
                pinned = pinned,
                authorId = existing?.authorId ?: Graph.prefs.meId.value,
                editedAt = System.currentTimeMillis(),
            )
        )
        nav.pop()
    }

    BackHandler { save() }

    ScreenScaffold(
        title = if (existing == null) "Νέα σημείωση" else "Σημείωση",
        onBack = { save() },
        actions = {
            IconButton(onClick = { pinned = !pinned }) {
                Icon(
                    Icons.Filled.PushPin,
                    contentDescription = "Καρφίτσωμα",
                    tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                )
            }
            if (existing != null) IconButton(onClick = { askDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Διαγραφή") }
            TextButton(onClick = { save() }) { Text("OK") }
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
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PALETTE.forEach { p ->
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(p))
                            .then(if (p == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .clickable { color = p }
                    )
                }
            }
            OutlinedTextField(
                value = title, onValueChange = { title = it }, label = { Text("Τίτλος") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = body, onValueChange = { body = it }, label = { Text("Κείμενο") }, minLines = 8,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            if (existing != null && existing.editedAt > 0) {
                Text("Τελευταία αλλαγή: ${Fmt.ago(existing.editedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (askDelete && existing != null) {
        ConfirmDialog(
            title = "Διαγραφή σημείωσης;",
            text = "Θα διαγραφεί από όλες τις συσκευές.",
            onConfirm = {
                Graph.repo.delete(existing.id)
                nav.pop()
            },
            onDismiss = { askDelete = false },
        )
    }
}
