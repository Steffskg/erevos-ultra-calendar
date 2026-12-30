package gr.erevos.calendar.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.Fmt
import gr.erevos.calendar.sync.Backup
import gr.erevos.calendar.sync.FamilyCode
import gr.erevos.calendar.sync.SyncService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun DevicesScreen() {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sync by Graph.sync.ui.collectAsState()
    val family by Graph.prefs.family.collectAsState()
    val bg by Graph.prefs.bgSync.collectAsState()
    val deviceName by Graph.prefs.deviceName.collectAsState()
    var showQr by remember { mutableStateOf(false) }
    var showIp by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    val relayOn by Graph.prefs.relayOn.collectAsState()
    val relayUrl by Graph.prefs.relayUrl.collectAsState()
    val relay by Graph.sync.relay.ui.collectAsState()
    var editServer by remember { mutableStateOf(false) }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(5_000)
            value = System.currentTimeMillis()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    try {
                        "Αποθηκεύτηκαν ${Backup.export(ctx, uri)} εγγραφές (κρυπτογραφημένα)."
                    } catch (e: Exception) {
                        "Αποτυχία: ${e.message}"
                    }
                }
                toast(ctx, msg)
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val msg = withContext(Dispatchers.IO) {
                    try {
                        "Επαναφέρθηκαν ${Backup.import(ctx, uri)} νεότερες εγγραφές."
                    } catch (e: Exception) {
                        "Αποτυχία: ${e.message}"
                    }
                }
                toast(ctx, msg)
            }
        }
    }

    ScreenScaffold(
        title = "Συσκευές & συγχρονισμός",
        onBack = { nav.pop() },
        actions = {
            IconButton(onClick = { Graph.sync.syncNow() }) { Icon(Icons.Filled.Sync, contentDescription = "Συγχρονισμός τώρα") }
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionCard(family?.name ?: "Οικογένεια", emoji = "🔒") {
                    Text(
                        "Τα δεδομένα αποθηκεύονται μόνο στις συσκευές της οικογένειας. Στο ίδιο Wi-Fi συγχρονίζονται απευθείας μεταξύ τους, από απόσταση μέσω internet. Πάντα κρυπτογραφημένα με AES-256-GCM και ένα κλειδί που έχει μόνο η οικογένεια.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { showQr = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.QrCode, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Πρόσθεσε συσκευή (QR)")
                    }
                }
            }
            item {
                SectionCard("Από απόσταση (internet)", emoji = "🌍") {
                    Text(
                        "Οι αλλαγές φτάνουν σε όλη την οικογένεια σε 1–2 δευτερόλεπτα, όπου κι αν βρίσκεται. Περνούν από δημόσιο δωρεάν server (ntfy) κρυπτογραφημένες από άκρο σε άκρο. Ο server βλέπει μόνο ακατανόητα bytes και τη διεύθυνση IP, και τα σβήνει σε 12 ώρες.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LabeledSwitch("Συγχρονισμός από απόσταση", relayOn) { on -> Graph.setRemoteSync(on) }
                    if (relayOn) {
                        val status = when {
                            relay.connected -> "🟢 Συνδεδεμένο • " + if (relay.lastRemoteAt > 0) "τελευταία λήψη ${Fmt.ago(relay.lastRemoteAt, now)}" else "σε αναμονή αλλαγών"
                            sync.running -> "🟡 Σύνδεση…" + if (relay.error.isNotBlank()) " (${relay.error})" else ""
                            else -> "⏸ Ζωντανά όταν η εφαρμογή είναι ανοιχτή · έλεγχος κάθε ~15′ στο παρασκήνιο"
                        }
                        Text(status, style = MaterialTheme.typography.bodySmall)
                        if (relay.sent > 0 || relay.received > 0) {
                            Text(
                                "Στάλθηκαν ${relay.sent} • ήρθαν ${relay.received} αλλαγές σε αυτή τη συνεδρία",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { editServer = true }, modifier = Modifier.weight(1f)) {
                                Text(relayUrl.removePrefix("https://").removePrefix("http://"), maxLines = 1)
                            }
                            OutlinedButton(onClick = {
                                Graph.sync.relay.requestFullResync()
                                toast(ctx, "Ζητήθηκε πλήρης ενημέρωση από όλες τις συσκευές που είναι online.")
                            }, modifier = Modifier.weight(1f)) { Text("Πλήρης ενημέρωση", maxLines = 1) }
                        }
                    }
                }
            }
            item {
                SectionCard("Αυτή η συσκευή", emoji = "📱", trailing = { TextButton(onClick = { rename = true }) { Text("Μετονομασία") } }) {
                    Text(deviceName, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (sync.running) "Ενεργή • IP: ${sync.ips.joinToString().ifBlank { "χωρίς δίκτυο" }} • θύρα ${sync.port}"
                        else "Ο συγχρονισμός είναι σε παύση",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (sync.message.isNotBlank()) {
                        Text(sync.message, style = MaterialTheme.typography.bodySmall, color = Amber)
                    }
                    LabeledSwitch(
                        "Συγχρονισμός στο παρασκήνιο",
                        bg,
                        sub = "Μένει συνδεδεμένη ακόμα κι όταν η εφαρμογή είναι κλειστή (εμφανίζει μόνιμη ειδοποίηση).",
                    ) { on ->
                        Graph.prefs.setBgSync(on)
                        SyncService.setEnabled(ctx, on)
                    }
                    if (bg) {
                        TextButton(onClick = { openSafely(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) {
                            Text("Ρυθμίσεις μπαταρίας (για να μην κόβεται)")
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Συσκευές οικογένειας", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showIp = true }) { Text("Σύνδεση με IP") }
                }
            }
            if (sync.peers.isEmpty()) {
                item {
                    EmptyState(
                        "📡",
                        "Ψάχνω συσκευές…\nΆνοιξε την εφαρμογή στο άλλο κινητό, στο ίδιο Wi-Fi ή στο hotspot ενός από τα δύο.",
                    )
                }
            }
            items(sync.peers, key = { it.key }) { p ->
                val online = now - p.lastSeen < 90_000
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (online) "🟢" else "⚪")
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${p.host}:${p.port}" + (if (p.manual) " • χειροκίνητη" else "") + " • συγχρ. ${Fmt.ago(p.lastSync, now)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (p.status.isNotBlank()) Text(p.status, style = MaterialTheme.typography.labelSmall, color = if (p.status.startsWith("✗")) Danger else MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { Graph.sync.forget(p.key) }) { Icon(Icons.Filled.Close, contentDescription = "Αφαίρεση", tint = MaterialTheme.colorScheme.outline) }
                }
            }
            item {
                SectionCard("Αντίγραφο ασφαλείας", emoji = "💾") {
                    Text(
                        "Κρυπτογραφημένο αρχείο για USB, κάρτα SD ή υπολογιστή. Ανοίγει μόνο από συσκευή της ίδιας οικογένειας.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { exportLauncher.launch("erevos-${LocalDate.now()}.erevos") }, modifier = Modifier.weight(1f)) { Text("Εξαγωγή") }
                        OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) { Text("Εισαγωγή") }
                    }
                }
            }
            item {
                SectionCard("Πώς δουλεύει", emoji = "ℹ️") {
                    Text(
                        "• Κάθε συσκευή κρατά ολόκληρο το ημερολόγιο τοπικά και δουλεύει και χωρίς δίκτυο.\n" +
                            "• Στο ίδιο Wi-Fi οι συσκευές μιλάνε απευθείας. Αλλού, οι αλλαγές περνούν κρυπτογραφημένες από τον server απόστασης.\n" +
                            "• Αν ένα κινητό μείνει κλειστό πάνω από 12 ώρες, μόλις ανοίξει ζητά από τα άλλα ό,τι έχασε.\n" +
                            "• Ανταλλάσσονται μόνο οι αλλαγές, όχι όλο το ημερολόγιο.\n" +
                            "• Αν το ίδιο πράγμα αλλάξει σε δύο κινητά, κρατιέται η πιο πρόσφατη αλλαγή.\n" +
                            "• Μια συσκευή μεταφέρει και τις αλλαγές των άλλων, οπότε αρκεί να συναντηθούν ανά δύο.\n" +
                            "• Χωρίς router: άνοιξε hotspot στο ένα κινητό και σύνδεσε τα άλλα σε αυτό.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }

    if (showQr) {
        val f = family
        if (f != null) InviteDialog(FamilyCode.encode(f), onDismiss = { showQr = false })
    }
    if (showIp) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showIp = false },
            title = { Text("Σύνδεση με IP") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Γράψε την IP που δείχνει η άλλη συσκευή σε αυτή την οθόνη (π.χ. 192.168.1.23).", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = text, onValueChange = { text = it }, singleLine = true, label = { Text("IP ή IP:θύρα") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (!Graph.sync.addManual(text)) toast(ctx, "Μη έγκυρη διεύθυνση")
                    showIp = false
                }) { Text("Σύνδεση") }
            },
            dismissButton = { TextButton(onClick = { showIp = false }) { Text("Άκυρο") } },
        )
    }
    if (editServer) {
        var text by remember { mutableStateOf(relayUrl) }
        AlertDialog(
            onDismissRequest = { editServer = false },
            title = { Text("Server απόστασης") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Προεπιλογή: το δημόσιο δωρεάν https://ntfy.sh. Μπορείς να βάλεις δικό σου server ntfy. Όλες οι συσκευές της οικογένειας πρέπει να έχουν τον ίδιο.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = text, onValueChange = { text = it }, singleLine = true, label = { Text("URL") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    TextButton(onClick = { text = gr.erevos.calendar.data.Prefs.DEFAULT_RELAY }) { Text("Επαναφορά σε ntfy.sh") }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val t = text.trim()
                    if (t.startsWith("https://") || t.startsWith("http://")) {
                        Graph.setRelayServer(t)
                        editServer = false
                    } else {
                        toast(ctx, "Το URL πρέπει να αρχίζει με https://")
                    }
                }) { Text("Αποθήκευση") }
            },
            dismissButton = { TextButton(onClick = { editServer = false }) { Text("Άκυρο") } },
        )
    }
    if (rename) {
        var text by remember { mutableStateOf(deviceName) }
        AlertDialog(
            onDismissRequest = { rename = false },
            title = { Text("Όνομα συσκευής") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    Graph.prefs.setDeviceName(text)
                    rename = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { rename = false }) { Text("Άκυρο") } },
        )
    }
}

@Composable
fun InviteDialog(code: String, onDismiss: () -> Unit) {
    val clip = LocalClipboardManager.current
    val ctx = LocalContext.current
    val bmp = remember(code) { Qr.bitmap(code).asImageBitmap() }
    LaunchedEffect(Unit) { Graph.sync.syncNow() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Πρόσθεσε συσκευή") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Στο άλλο κινητό: εγκατάσταση της εφαρμογής → «Συμμετοχή σε οικογένεια» → σάρωση. Από απόσταση: «Αντιγραφή» και στείλε τον κωδικό μόνο με ασφαλή τρόπο (π.χ. Signal).",
                    style = MaterialTheme.typography.bodySmall,
                )
                Image(
                    bitmap = bmp,
                    contentDescription = "QR οικογένειας",
                    modifier = Modifier
                        .size(240.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White),
                )
                Text(
                    "⚠️ Ο κωδικός είναι το κλειδί της οικογένειας. Όποιος τον έχει βλέπει τα πάντα. Καλύτερα από κοντά.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Amber,
                )
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Τέλος") } },
        dismissButton = {
            TextButton(onClick = {
                clip.setText(AnnotatedString(code))
                toast(ctx, "Ο κωδικός αντιγράφηκε. Μετά την αποστολή, σβήσ' τον από τη συνομιλία.")
            }) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Αντιγραφή")
            }
        },
    )
}
