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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.BILL_REMINDER_OPTIONS
import gr.erevos.calendar.data.Bill
import gr.erevos.calendar.data.BillRepeat
import gr.erevos.calendar.data.BillType
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.data.Member
import gr.erevos.calendar.data.billReminderLabel
import gr.erevos.calendar.data.newId
import gr.erevos.calendar.data.parseDate
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun BillsScreen() {
    val nav = LocalNav.current
    val bills by Graph.repo.bills.collectAsState()
    val membersList by Graph.repo.members.collectAsState()
    val members = remember(membersList) { membersList.associateBy { it.id } }
    var showPaid by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val thisMonth = YearMonth.from(today)

    val unpaid = bills.filter { !it.paid }.sortedBy { it.dueDate }
    val overdue = unpaid.filter { (parseDate(it.dueDate) ?: today) < today }
    val monthDue = unpaid.filter { parseDate(it.dueDate)?.let { d -> YearMonth.from(d) == thisMonth } == true }
    val paid = bills.filter { it.paid }.sortedByDescending { it.paidDate ?: it.dueDate }
    val paidThisMonth = paid.filter { parseDate(it.paidDate)?.let { d -> YearMonth.from(d) == thisMonth } == true }
    val yearTotals = remember(bills) {
        bills.filter { it.paid && parseDate(it.paidDate)?.year == today.year }
            .groupBy { it.type }
            .mapValues { (_, v) -> v.sumOf { it.amountCents } }
            .entries.sortedByDescending { it.value }
    }

    ScreenScaffold(
        title = "Λογαριασμοί",
        isTab = true,
        fab = {
            FloatingActionButton(
                onClick = { nav.push(Screen.EditBill(null)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Filled.Add, contentDescription = "Νέος λογαριασμός") }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                SectionCard("Σύνοψη", emoji = "💶") {
                    Row(Modifier.fillMaxWidth()) {
                        Stat(
                            "Ληξιπρόθεσμα",
                            Fmt.money(overdue.sumOf { it.amountCents }),
                            Modifier.weight(1f),
                            color = if (overdue.isNotEmpty()) Danger else MaterialTheme.colorScheme.onSurface,
                        )
                        Stat("Μένουν τον μήνα", Fmt.money(monthDue.sumOf { it.amountCents }), Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Stat("Όλα τα απλήρωτα", Fmt.money(unpaid.sumOf { it.amountCents }), Modifier.weight(1f))
                        Stat("Πληρώθηκαν τον μήνα", Fmt.money(paidThisMonth.sumOf { it.amountCents }), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !showPaid, onClick = { showPaid = false }, label = { Text("Απλήρωτοι (${unpaid.size})") })
                    FilterChip(selected = showPaid, onClick = { showPaid = true }, label = { Text("Πληρωμένοι (${paid.size})") })
                }
            }
            val list = if (showPaid) paid else unpaid
            if (list.isEmpty()) {
                item { EmptyState(if (showPaid) "📭" else "🎉", if (showPaid) "Δεν υπάρχουν πληρωμένοι λογαριασμοί ακόμα." else "Κανένας απλήρωτος λογαριασμός!") }
            }
            items(list, key = { it.id }) { b ->
                BillRow(b, members, today) { nav.push(Screen.EditBill(b.id)) }
            }
            if (showPaid && yearTotals.isNotEmpty()) {
                item {
                    SectionCard("Έξοδα ${today.year} ανά κατηγορία", emoji = "📊") {
                        val max = yearTotals.maxOf { it.value }.coerceAtLeast(1L)
                        yearTotals.forEach { (type, sum) ->
                            Column {
                                Row {
                                    Text("${type.emoji} ${type.label}", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(Fmt.money(sum), fontWeight = FontWeight.SemiBold)
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth(sum.toFloat() / max.toFloat())
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BillRow(b: Bill, members: Map<String, Member>, today: LocalDate, onClick: () -> Unit) {
    val due = parseDate(b.dueDate) ?: today
    val overdue = !b.paid && due < today
    val soon = !b.paid && !overdue && due <= today.plusDays(3)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) { Text(b.type.emoji, fontSize = 20.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(b.title.ifBlank { b.type.label }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = when {
                b.paid -> "Πληρώθηκε " + (parseDate(b.paidDate)?.let { Fmt.dayShort(it) } ?: "") +
                    (members[b.paidBy ?: ""]?.let { " από ${it.name}" } ?: "")
                overdue -> "Έληξε ${Fmt.rel(due, today)} (${Fmt.dayShort(due)})"
                else -> "Λήξη ${Fmt.dayShort(due)} • ${Fmt.rel(due, today)}"
            }
            Text(
                sub + if (b.repeat != BillRepeat.NONE) " • 🔁" else "",
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    overdue -> Danger
                    soon -> Amber
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(Fmt.money(b.amountCents), fontWeight = FontWeight.Bold)
        }
        Checkbox(checked = b.paid, onCheckedChange = { Graph.repo.setBillPaid(b, it) })
    }
}

@Composable
fun BillEditScreen(id: String?) {
    val nav = LocalNav.current
    val existing = remember(id) { id?.let { x -> Graph.repo.bills.value.find { it.id == x } } }
    val members by Graph.repo.members.collectAsState()

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: BillType.ELECTRICITY) }
    var amount by remember { mutableStateOf(Fmt.moneyInput(existing?.amountCents ?: 0L)) }
    var due by remember { mutableStateOf(parseDate(existing?.dueDate) ?: LocalDate.now().plusDays(7)) }
    var repeat by remember { mutableStateOf(existing?.repeat ?: BillRepeat.NONE) }
    var reminderDays by remember { mutableStateOf(existing?.reminderDays ?: 2) }
    var memberId by remember { mutableStateOf(existing?.memberId) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var paid by remember { mutableStateOf(existing?.paid ?: false) }
    var askDelete by remember { mutableStateOf(false) }
    val amountOk = amount.isBlank() || Fmt.parseMoney(amount) != null

    fun save() {
        val cents = Fmt.parseMoney(amount) ?: 0L
        val b = (existing ?: Bill(id = newId(), title = "", dueDate = due.toString())).copy(
            title = title.trim().ifBlank { type.label },
            type = type,
            amountCents = cents,
            dueDate = due.toString(),
            repeat = repeat,
            reminderDays = reminderDays,
            memberId = memberId,
            notes = notes.trim(),
        )
        if (paid != b.paid) Graph.repo.setBillPaid(b, paid) else Graph.repo.save(b)
        nav.pop()
    }

    ScreenScaffold(
        title = if (existing == null) "Νέος λογαριασμός" else "Λογαριασμός",
        onBack = { nav.pop() },
        actions = {
            if (existing != null) {
                IconButton(onClick = { askDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Διαγραφή") }
            }
            TextButton(onClick = { if (amountOk) save() }) { Text("Αποθήκευση") }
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
            Label("Τύπος")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BillType.entries.forEach { t ->
                    FilterChip(selected = type == t, onClick = { type = t }, label = { Text("${t.emoji} ${t.label}") })
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Περιγραφή (π.χ. ΔΕΗ σπίτι)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("Ποσό (€)") },
                singleLine = true,
                isError = !amountOk,
                supportingText = { if (!amountOk) Text("Γράψε π.χ. 45,30") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            DateButton("Λήξη", due, Modifier.fillMaxWidth()) { d -> if (d != null) due = d }
            ChoiceButton("Επανάληψη", repeat, BillRepeat.entries.toList(), { it.label }, Modifier.fillMaxWidth()) { repeat = it }
            ChoiceButton("Υπενθύμιση", reminderDays, BILL_REMINDER_OPTIONS, { billReminderLabel(it) }, Modifier.fillMaxWidth()) { reminderDays = it }
            if (members.isNotEmpty()) {
                ChoiceButton<Member?>(
                    "Υπεύθυνος",
                    members.find { it.id == memberId },
                    listOf<Member?>(null) + members,
                    { m -> m?.let { "${it.emoji} ${it.name}" } ?: "Όλοι" },
                    Modifier.fillMaxWidth(),
                ) { memberId = it?.id }
            }
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Σημειώσεις (κωδικός πληρωμής, RF…)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            LabeledSwitch(
                "Πληρώθηκε",
                paid,
                sub = if (repeat != BillRepeat.NONE) "Με την πληρωμή δημιουργείται αυτόματα ο επόμενος" else null,
            ) { paid = it }
            Spacer(Modifier.height(8.dp))
            Button(onClick = { if (amountOk) save() }, modifier = Modifier.fillMaxWidth(), enabled = amountOk) { Text("Αποθήκευση") }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (askDelete && existing != null) {
        ConfirmDialog(
            title = "Διαγραφή λογαριασμού;",
            text = "Θα διαγραφεί από όλες τις συσκευές της οικογένειας.",
            onConfirm = {
                Graph.repo.delete(existing.id)
                nav.pop()
            },
            onDismiss = { askDelete = false },
        )
    }
}
