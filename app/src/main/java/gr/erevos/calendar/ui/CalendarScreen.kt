package gr.erevos.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Agenda
import gr.erevos.calendar.data.DayItem
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.data.Member
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun CalendarScreen() {
    val nav = LocalNav.current
    val data by Graph.repo.agenda.collectAsState()
    var month by remember { mutableStateOf(YearMonth.from(nav.calendarDate)) }
    var filter by remember { mutableStateOf<String?>(null) }
    var listMode by remember { mutableStateOf(false) }
    val selected = nav.calendarDate
    val today = LocalDate.now()
    val members = remember(data) { data.members.associateBy { it.id } }

    val first = month.atDay(1)
    val gridStart = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val gridEnd = gridStart.plusDays(41)
    val rangeStart = if (listMode) today else gridStart
    val rangeEnd = if (listMode) today.plusDays(90) else gridEnd
    val raw = remember(data, rangeStart, rangeEnd) { Agenda.build(rangeStart, rangeEnd, data) }
    val map = remember(raw, filter) {
        val f = filter
        if (f == null) raw else raw.mapValues { (_, v) -> v.filter { it.memberIds.isEmpty() || f in it.memberIds } }
    }

    ScreenScaffold(
        title = "Ημερολόγιο",
        isTab = true,
        actions = {
            TextButton(onClick = {
                nav.calendarDate = today
                month = YearMonth.from(today)
            }) { Text("Σήμερα") }
            IconButton(onClick = { listMode = !listMode }) {
                Icon(if (listMode) Icons.Filled.CalendarMonth else Icons.Filled.ViewAgenda, contentDescription = "Προβολή")
            }
        },
        fab = {
            FloatingActionButton(
                onClick = { nav.push(Screen.EditEvent(date = selected.toString())) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Filled.Add, contentDescription = "Νέο γεγονός") }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = pad.calculateTopPadding(), bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (data.members.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("Όλοι") })
                        }
                        items(data.members, key = { it.id }) { m ->
                            FilterChip(
                                selected = filter == m.id,
                                onClick = { filter = if (filter == m.id) null else m.id },
                                label = { Text("${m.emoji} ${m.name}") },
                            )
                        }
                    }
                }
            }
            if (listMode) {
                val days = map.keys.filter { map[it].orEmpty().isNotEmpty() }.sorted()
                if (days.isEmpty()) {
                    item { EmptyState("🌙", "Τίποτα τους επόμενους 3 μήνες.") }
                }
                days.forEach { d ->
                    item(key = "h$d") {
                        Text(
                            Fmt.dayLong(d) + if (d.year != today.year) " ${d.year}" else "",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (d == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(map[d].orEmpty(), key = { "l" + it.key }) { DayItemRow(it, members) { nav.open(it) } }
                }
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Filled.ChevronLeft, contentDescription = "Προηγούμενος") }
                        Text(
                            Fmt.month(month),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Filled.ChevronRight, contentDescription = "Επόμενος") }
                    }
                }
                item {
                    MonthGrid(gridStart, month, selected, today, map) { d ->
                        nav.calendarDate = d
                        if (YearMonth.from(d) != month) month = YearMonth.from(d)
                    }
                }
                item {
                    Text(
                        Fmt.dayLong(selected),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                    )
                }
                val dayItems = map[selected].orEmpty()
                if (dayItems.isEmpty()) {
                    item { EmptyState("✨", "Ελεύθερη μέρα. Πάτα + για να προσθέσεις κάτι.") }
                } else {
                    items(dayItems, key = { it.key }) { DayItemRow(it, members) { nav.open(it) } }
                }
            }
        }
    }
}

@Composable
private fun MonthGrid(
    start: LocalDate,
    month: YearMonth,
    selected: LocalDate,
    today: LocalDate,
    map: Map<LocalDate, List<DayItem>>,
    onSelect: (LocalDate) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            listOf("Δευ", "Τρί", "Τετ", "Πέμ", "Παρ", "Σάβ", "Κυρ").forEach {
                Text(
                    it,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        for (w in 0 until 6) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val d = start.plusDays((w * 7 + c).toLong())
                    DayCell(
                        day = d,
                        inMonth = YearMonth.from(d) == month,
                        isSelected = d == selected,
                        isToday = d == today,
                        items = map[d].orEmpty(),
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(d) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    inMonth: Boolean,
    isSelected: Boolean,
    isToday: Boolean,
    items: List<DayItem>,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val bg = when {
        isSelected -> MaterialTheme.colorScheme.primary
        else -> Color.Transparent
    }
    val fg = when {
        isSelected -> MaterialTheme.colorScheme.onPrimary
        !inMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        day.dayOfWeek.value >= 6 -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        modifier
            .aspectRatio(0.82f)
            .padding(2.dp)
            .clip(shape)
            .background(bg)
            .then(if (isToday && !isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "${day.dayOfMonth}",
            color = fg,
            fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
            fontSize = 15.sp,
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            items.take(3).forEach { ColorDot(if (isSelected) 0xFFFFFFFF else it.color, 5.dp) }
        }
        if (items.size > 3) {
            Text("+${items.size - 3}", fontSize = 9.sp, color = fg)
        }
    }
}

@Suppress("unused")
private fun memberNames(ids: List<String>, members: Map<String, Member>): String =
    ids.mapNotNull { members[it]?.name }.joinToString(", ")
