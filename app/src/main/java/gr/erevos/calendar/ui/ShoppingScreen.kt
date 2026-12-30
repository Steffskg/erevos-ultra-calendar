package gr.erevos.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.data.Member
import gr.erevos.calendar.data.ShopItem
import gr.erevos.calendar.data.ShopList
import gr.erevos.calendar.data.newId

private val LIST_EMOJIS = listOf("🛒", "💊", "🥬", "🔧", "🏠", "🎁", "🐾", "🍼", "👕", "🧴", "🌱", "📚")

/** "Γάλα x2", "Γάλα ×2", "2 Γάλα" → (name, qty) */
private fun parseItem(input: String): Pair<String, String> {
    val t = input.trim()
    Regex("^(.+?)\\s*[xX×]\\s*(\\d+(?:[.,]\\d+)?\\s*\\S*)$").find(t)?.let { return it.groupValues[1].trim() to it.groupValues[2].trim() }
    Regex("^(\\d+(?:[.,]\\d+)?\\s*(?:kg|κιλά|κιλό|γρ|g|lt|λτ|τμχ)?)\\s+(.+)$").find(t)?.let { return it.groupValues[2].trim() to it.groupValues[1].trim() }
    return t to ""
}

@Composable
fun ShoppingScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val lists by Graph.repo.lists.collectAsState()
    val items by Graph.repo.items.collectAsState()
    val membersList by Graph.repo.members.collectAsState()
    val members = remember(membersList) { membersList.associateBy { it.id } }
    val sorted = lists.sortedWith(compareBy<ShopList>({ it.order }, { it.name }))
    val cur = sorted.find { it.id == nav.shopListId } ?: sorted.firstOrNull()

    var input by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var listDialog by remember { mutableStateOf<ShopList?>(null) }
    var newList by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<ShopItem?>(null) }
    var askDeleteList by remember { mutableStateOf(false) }

    val inList = if (cur == null) emptyList() else items.filter { it.listId == cur.id }
    val open = inList.filter { !it.checked }.sortedWith(compareBy<ShopItem>({ !it.urgent }, { Fmt.norm(it.name) }))
    val done = inList.filter { it.checked }.sortedBy { Fmt.norm(it.name) }
    val suggestions = remember(items, cur?.id) {
        if (cur == null) emptyList() else Graph.repo.frequentItems(cur.id, open.map { Fmt.norm(it.name.trim()) }.toSet())
    }

    fun add(text: String) {
        val c = cur ?: return
        if (text.isBlank()) return
        val (name, qty) = parseItem(text)
        val existing = inList.find { Fmt.norm(it.name) == Fmt.norm(name) }
        if (existing != null) {
            Graph.repo.save(existing.copy(checked = false, qty = qty.ifBlank { existing.qty }))
        } else {
            Graph.repo.save(ShopItem(id = newId(), listId = c.id, name = name, qty = qty, addedBy = Graph.prefs.meId.value))
        }
        input = ""
    }

    ScreenScaffold(
        title = "Ψώνια",
        isTab = true,
        actions = {
            if (cur != null) {
                IconButton(onClick = {
                    val text = buildString {
                        append("${cur.emoji} ${cur.name}\n")
                        open.forEach { append("• ${it.name}${if (it.qty.isNotBlank()) " (${it.qty})" else ""}${if (it.urgent) " 🔥" else ""}\n") }
                    }
                    shareText(ctx, text)
                }) { Icon(Icons.Filled.Share, contentDescription = "Αποστολή λίστας") }
            }
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Επιλογές") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Νέα λίστα") }, onClick = {
                    menu = false
                    newList = true
                })
                if (cur != null) {
                    DropdownMenuItem(text = { Text("Μετονομασία λίστας") }, onClick = {
                        menu = false
                        listDialog = cur
                    })
                    DropdownMenuItem(text = { Text("Καθαρισμός καλαθιού") }, onClick = {
                        menu = false
                        Graph.repo.clearChecked(cur.id)
                    })
                    DropdownMenuItem(text = { Text("Διαγραφή λίστας") }, onClick = {
                        menu = false
                        askDeleteList = true
                    })
                }
            }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sorted, key = { it.id }) { l ->
                        val n = items.count { it.listId == l.id && !it.checked }
                        FilterChip(
                            selected = l.id == cur?.id,
                            onClick = { nav.shopListId = l.id },
                            label = { Text("${l.emoji} ${l.name}" + if (n > 0) "  $n" else "") },
                        )
                    }
                    item {
                        FilterChip(selected = false, onClick = { newList = true }, label = { Text("+ Λίστα") })
                    }
                }
            }
            if (cur == null) {
                item { EmptyState("🛒", "Φτιάξε την πρώτη σου λίστα για ψώνια.") }
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = { Text("Πρόσθεσε… (π.χ. Γάλα x2)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { add(input) }),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        IconButton(onClick = { add(input) }) { Icon(Icons.Filled.Add, contentDescription = "Προσθήκη") }
                    }
                }
                if (suggestions.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(suggestions) { s ->
                                SuggestionChip(onClick = { add(s) }, label = { Text(s) })
                            }
                        }
                    }
                }
                if (open.isEmpty() && done.isEmpty()) {
                    item { EmptyState(cur.emoji, "Η λίστα είναι άδεια. Ό,τι προσθέτεις εμφανίζεται αμέσως σε όλη την οικογένεια.") }
                }
                items(open, key = { it.id }) { ItemRow(it, members, onEdit = { editItem = it }) }
                if (done.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Text("Στο καλάθι (${done.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { Graph.repo.clearChecked(cur.id) }) { Text("Καθαρισμός") }
                        }
                    }
                    items(done, key = { it.id }) { ItemRow(it, members, onEdit = { editItem = it }) }
                }
            }
        }
    }

    if (newList || listDialog != null) {
        ListDialog(
            initial = listDialog,
            onDismiss = {
                newList = false
                listDialog = null
            },
        ) { l ->
            Graph.repo.save(l)
            nav.shopListId = l.id
        }
    }
    editItem?.let { it ->
        ItemDialog(it, onDismiss = { editItem = null })
    }
    if (askDeleteList && cur != null) {
        ConfirmDialog(
            title = "Διαγραφή λίστας «${cur.name}»;",
            text = "Θα διαγραφούν η λίστα και όλα τα προϊόντα της από όλες τις συσκευές.",
            onConfirm = {
                Graph.repo.deleteList(cur.id)
                nav.shopListId = null
            },
            onDismiss = { askDeleteList = false },
        )
    }
}

@Composable
private fun ItemRow(item: ShopItem, members: Map<String, Member>, onEdit: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onEdit)
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = item.checked, onCheckedChange = { Graph.repo.save(item.copy(checked = it)) })
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                fontWeight = if (item.urgent && !item.checked) FontWeight.Bold else FontWeight.Normal,
                textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val by = members[item.addedBy ?: ""]
            val sub = listOfNotNull(
                item.qty.takeIf { it.isNotBlank() },
                item.note.takeIf { it.isNotBlank() },
                by?.let { "${it.emoji} ${it.name}" },
            ).joinToString(" • ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (!item.checked) {
            IconButton(onClick = { Graph.repo.save(item.copy(urgent = !item.urgent)) }) {
                Icon(
                    Icons.Filled.Whatshot,
                    contentDescription = "Επείγον",
                    tint = if (item.urgent) Danger else MaterialTheme.colorScheme.outline,
                )
            }
        }
        IconButton(onClick = { Graph.repo.delete(item.id) }) {
            Icon(Icons.Filled.Close, contentDescription = "Αφαίρεση", tint = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun ItemDialog(item: ShopItem, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(item.name) }
    var qty by remember { mutableStateOf(item.qty) }
    var note by remember { mutableStateOf(item.note) }
    var urgent by remember { mutableStateOf(item.urgent) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Προϊόν") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Όνομα") }, singleLine = true)
                OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("Ποσότητα") }, singleLine = true)
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Σημείωση (μάρκα, μέγεθος…)") }, singleLine = true)
                LabeledSwitch("🔥 Επείγον", urgent) { urgent = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) Graph.repo.save(item.copy(name = name.trim(), qty = qty.trim(), note = note.trim(), urgent = urgent))
                onDismiss()
            }) { Text("Αποθήκευση") }
        },
        dismissButton = {
            TextButton(onClick = {
                Graph.repo.delete(item.id)
                onDismiss()
            }) { Text("Διαγραφή", color = MaterialTheme.colorScheme.error) }
        },
    )
}

@Composable
private fun ListDialog(initial: ShopList?, onDismiss: () -> Unit, onSave: (ShopList) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var emoji by remember { mutableStateOf(initial?.emoji ?: "🛒") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Νέα λίστα" else "Λίστα") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Όνομα") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(LIST_EMOJIS) { e ->
                        Text(
                            e,
                            fontSize = 24.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (e == emoji) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { emoji = e }
                                .padding(6.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isNotBlank()) {
                    val order = initial?.order ?: (Graph.repo.lists.value.maxOfOrNull { it.order } ?: 0) + 1
                    onSave((initial ?: ShopList(newId(), name.trim())).copy(name = name.trim(), emoji = emoji, order = order))
                }
                onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Άκυρο") } },
    )
}
