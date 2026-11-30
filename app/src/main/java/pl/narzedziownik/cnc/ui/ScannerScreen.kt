package pl.narzedziownik.cnc.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import pl.narzedziownik.cnc.domain.Decoder
import pl.narzedziownik.cnc.domain.KnownCode
import pl.narzedziownik.cnc.domain.Maker
import pl.narzedziownik.cnc.domain.ProductCode
import pl.narzedziownik.cnc.scan.CameraPreview
import pl.narzedziownik.cnc.scan.ScannedCode
import pl.narzedziownik.cnc.scan.readPhoto

private fun Context.openWeb(url: String, onError: () -> Unit) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        onError()
    }
}

@Composable
private fun BigButton(label: String, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(label) }

@Composable
fun ScannerScreen(model: AppViewModel) {
    val context = LocalContext.current
    val scan = model.scan
    var allowed by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var torch by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        if (!it) scan.message = "Bez zgody na aparat możesz czytać tylko ze zdjęć. Zgodę włączysz w ustawieniach aplikacji."
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) model.readFrom(context, uri)
    }

    Page("Skaner", model::back) {
        if (allowed) {
            CameraPreview(torch, { codes, labels -> scan.add(codes, labels, trusted = false) }, Modifier.fillMaxWidth().height(320.dp).clipToBounds())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = torch, onClick = { torch = !torch }, label = { Text("Latarka") })
                TextButton(scan::clear) { Text("Wyczyść wyniki") }
            }
            Text("Skieruj aparat na kod albo napis na pudełku.", style = MaterialTheme.typography.bodySmall)
        } else {
            BigButton("Włącz aparat") { permission.launch(Manifest.permission.CAMERA) }
        }
        OutlinedButton(
            { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) { Text("Odczytaj ze zdjęcia") }
        scan.message?.let { Warning(it) }

        if (scan.designations.isNotEmpty()) Section("Cechy odczytane z etykiety") {
            scan.designations.forEach { label ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ model.decode(label) }, Modifier.weight(1f)) { Text("Dekoduj  $label") }
                }
            }
            Text("Porównaj odczyt z pudełkiem – aparat może się pomylić.", style = MaterialTheme.typography.bodySmall)
            SearchButtons(scan.designations.first(), Maker.OTHER)
        }

        if (scan.codes.size > 1) Section("Zeskanowane kody") {
            scan.codes.forEach { code ->
                FilterChip(
                    selected = code == scan.selected,
                    onClick = { scan.selected = code },
                    label = { Text(code.key.take(40)) },
                )
            }
        }
        scan.selected?.let { code -> key(code.key) { CodeCard(model, code) } }
    }
}

@Composable
private fun SearchButtons(query: String, maker: Maker) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    fun search(q: String) = context.openWeb("https://www.google.com/search?q=${Uri.encode(q)}") { failed = true }
    val name = if (maker == Maker.OTHER) "" else "${maker.title} "
    OutlinedButton({ search("$name$query") }, Modifier.fillMaxWidth()) { Text("Szukaj online") }
    maker.site?.let { site ->
        OutlinedButton({ search("site:$site $query") }, Modifier.fillMaxWidth()) { Text("Szukaj na stronie ${maker.title}") }
    }
    if (failed) Text("Brak przeglądarki.")
}

/** Znany kod pokazuje zapisaną cechę; nieznany można do niej przypisać. */
@Composable
private fun CodeCard(model: AppViewModel, code: ScannedCode) {
    val context = LocalContext.current
    val known = model.knownCodes.firstOrNull { it.key == code.key }
    var editing by rememberSaveable { mutableStateOf(false) }
    Section(if (known == null) "Nowy kod" else "Znany kod") {
        Text(code.raw.take(200))
        if (known != null && !editing) {
            Text(known.designation, style = MaterialTheme.typography.headlineSmall)
            Text(known.maker.title + if (known.note.isBlank()) "" else " – ${known.note}")
            if (Decoder.decode(known.designation) != null) BigButton("Dekoduj") { model.decode(known.designation) }
            SearchButtons(known.designation, known.maker)
            TextButton({ editing = true }) { Text("Popraw") }
        } else {
            var designation by rememberSaveable { mutableStateOf(known?.designation.orEmpty()) }
            var note by rememberSaveable { mutableStateOf(known?.note.orEmpty()) }
            var maker by rememberSaveable { mutableStateOf(known?.maker ?: Maker.OTHER) }
            ProductCode.webLink(code.raw)?.let { link ->
                OutlinedButton({ context.openWeb(link) {} }, Modifier.fillMaxWidth()) { Text("Otwórz adres z kodu") }
            }
            SearchButtons(code.key, Maker.OTHER)
            Text("Przypisz cechę, a następnym razem apka rozpozna ten kod bez internetu.")
            model.scan.designations.forEach { label ->
                FilterChip(selected = label == designation, onClick = { designation = label }, label = { Text(label) })
            }
            OutlinedTextField(
                designation, { designation = it }, Modifier.fillMaxWidth().testTag("kod-cecha"),
                label = { Text("Cecha narzędzia") }, singleLine = true,
            )
            Tiles(Maker.entries.map { Choice(it, it.title) }, selected = maker) { maker = it }
            OutlinedTextField(
                note, { note = it }, Modifier.fillMaxWidth(),
                label = { Text("Notatka (np. szuflada, gatunek)") },
            )
            Button(
                {
                    model.save(KnownCode(code.key, designation.trim(), maker, note.trim()))
                    editing = false
                },
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                enabled = designation.isNotBlank(),
            ) { Text("Zapamiętaj kod") }
        }
    }
}

@Composable
fun SavedCodesScreen(model: AppViewModel) {
    Page("Moje kody", model::back) {
        if (model.knownCodes.isEmpty()) Text("Nie ma jeszcze zapamiętanych kodów. Zeskanuj pudełko i przypisz mu cechę.")
        var filter by rememberSaveable { mutableStateOf("") }
        if (model.knownCodes.isNotEmpty()) {
            OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), label = { Text("Szukaj") }, singleLine = true)
        }
        model.knownCodes.filter {
            listOf(it.designation, it.note, it.maker.title, it.key).any { text -> text.contains(filter.trim(), ignoreCase = true) }
        }.forEach { code ->
            key(code.key) {
                Section(code.designation) {
                    Text(code.maker.title + if (code.note.isBlank()) "" else " – ${code.note}")
                    Text(code.key.take(60), style = MaterialTheme.typography.bodySmall)
                    if (Decoder.decode(code.designation) != null) BigButton("Dekoduj") { model.decode(code.designation) }
                    SearchButtons(code.designation, code.maker)
                    // Usunięcie wymaga drugiego dotknięcia.
                    var confirm by remember { mutableStateOf(false) }
                    TextButton({ if (confirm) model.delete(code.key) else confirm = true }) {
                        Text(if (confirm) "Na pewno usunąć?" else "Usuń")
                    }
                }
            }
        }
    }
}
