package gr.erevos.calendar.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import gr.erevos.calendar.Graph
import gr.erevos.calendar.data.MEMBER_EMOJIS
import gr.erevos.calendar.data.Member
import gr.erevos.calendar.data.PALETTE
import gr.erevos.calendar.data.newId
import gr.erevos.calendar.sync.FamilyCode

@Composable
fun OnboardingScreen() {
    val ctx = LocalContext.current
    var mode by remember { mutableStateOf(0) } // 0 welcome, 1 create, 2 join
    var familyName by remember { mutableStateOf("") }
    var myName by remember { mutableStateOf("") }
    var emoji by remember { mutableStateOf(MEMBER_EMOJIS[0]) }
    var code by remember { mutableStateOf("") }

    fun join(text: String) {
        val f = FamilyCode.decode(text)
        if (f == null) {
            toast(ctx, "Μη έγκυρος κωδικός οικογένειας")
        } else {
            Graph.joinFamily(f)
            toast(ctx, "Μπήκες στην οικογένεια «${f.name}». Τα δεδομένα έρχονται σε λίγα δευτερόλεπτα από τις άλλες συσκευές.")
        }
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents
        if (text != null) join(text)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Text("🌑", fontSize = 64.sp)
            Text(
                "EREVOS",
                fontSize = 34.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 8.sp,
                color = MaterialTheme.colorScheme.primary,
            )
            Text("ULTRA CALENDAR", letterSpacing = 4.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Το ημερολόγιο όλης της οικογένειας: ραντεβού, γιατροί, λογαριασμοί, ψώνια, εργασίες.\nΜόνο στις δικές σας συσκευές, κρυπτογραφημένο από άκρο σε άκρο. Χωρίς λογαριασμό.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))

            when (mode) {
                0 -> {
                    Button(onClick = { mode = 1 }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text("Νέα οικογένεια", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = { mode = 2 }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text("Συμμετοχή σε υπάρχουσα οικογένεια")
                    }
                    Text(
                        "Η πρώτη συσκευή φτιάχνει την οικογένεια. Οι υπόλοιπες μπαίνουν σαρώνοντας το QR της.",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                1 -> {
                    OutlinedTextField(
                        value = familyName, onValueChange = { familyName = it },
                        label = { Text("Όνομα οικογένειας") }, placeholder = { Text("π.χ. Οικογένεια Παπαδόπουλου") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = myName, onValueChange = { myName = it },
                        label = { Text("Το όνομά σου") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MEMBER_EMOJIS.forEach { e ->
                            Text(
                                e,
                                fontSize = 26.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (e == emoji) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .clickable { emoji = e }
                                    .padding(6.dp),
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val f = FamilyCode.create(familyName)
                            val me = Member(newId(), myName.trim().ifBlank { "Εγώ" }, PALETTE[0], emoji)
                            Graph.repo.save(me)
                            Graph.prefs.setMe(me.id)
                            Graph.repo.createDefaultLists()
                            Graph.joinFamily(f)
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text("Δημιουργία", fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { mode = 0 }) { Text("Πίσω") }
                }
                else -> {
                    Button(
                        onClick = {
                            scanner.launch(
                                ScanOptions()
                                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    .setPrompt("Σάρωσε το QR από «Συσκευές» στο άλλο κινητό")
                                    .setBeepEnabled(false)
                                    .setOrientationLocked(false)
                            )
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Σάρωση QR", fontWeight = FontWeight.Bold)
                    }
                    Text("ή επικόλλησε τον κωδικό:", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = code, onValueChange = { code = it },
                        label = { Text("EREVOS1|…") }, minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(onClick = { join(code) }, enabled = code.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text("Σύνδεση με κωδικό")
                    }
                    Text(
                        "Μετά τη σύνδεση, τα δεδομένα έρχονται από τις άλλες συσκευές, είτε στο ίδιο Wi-Fi είτε από απόσταση μέσω internet, όταν κάποια από αυτές είναι online.",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { mode = 0 }) { Text("Πίσω") }
                }
            }
        }
    }
}
