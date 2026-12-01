package pl.narzedziownik.cnc.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import pl.narzedziownik.cnc.BuildConfig
import pl.narzedziownik.cnc.domain.CatalogHolder
import pl.narzedziownik.cnc.domain.CatalogInsert
import pl.narzedziownik.cnc.domain.CatalogItem
import pl.narzedziownik.cnc.domain.Decoder
import pl.narzedziownik.cnc.domain.FIXING
import pl.narzedziownik.cnc.domain.Insert

private const val PAGE_SIZE = 30

@Composable
fun CatalogScreen(model: AppViewModel) {
    val catalog = model.catalog
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importCatalog(uri)
    }
    Page("Katalog", model::back) {
        model.catalogMessage?.let { Warning(it) }
        if (!catalog.isEmpty) {
            OutlinedTextField(
                model.catalogQuery, { model.catalogQuery = it }, Modifier.fillMaxWidth().testTag("szukaj"),
                label = { Text("Cecha lub jej fragment") }, singleLine = true,
            )
            val holders = catalog.searchHolders(model.catalogQuery)
            val inserts = catalog.searchInserts(model.catalogQuery)
            if (model.catalogQuery.trim().length >= 2 && holders.isEmpty() && inserts.isEmpty()) {
                Text("Nie ma tego w wczytanych katalogach.")
            }
            Results("Oprawki", holders, model)
            Results("Płytki", inserts, model)
            Text(
                "W bazie: ${catalog.holders.size} oprawek i ${catalog.inserts.size} płytek.",
                style = MaterialTheme.typography.bodySmall,
            )
        } else if (!model.catalogLoading && model.speeds.isEmpty && model.materials.isEmpty && model.breakers.isEmpty && model.drills.isEmpty && model.horn.isEmpty && model.parts.isEmpty &&
            model.threading.isEmpty && model.drilling.isEmpty && model.hss.isEmpty && model.grooving.isEmpty
        ) {
            Text("Nie ma jeszcze danych. Ustaw automatyczne pobieranie albo wczytaj plik .json z komputera.")
        }
        if (!model.speeds.isEmpty) {
            Text(
                "Wczytane prędkości skrawania: ${model.speeds.rows.size}. Pokazuje je kreator toczenia.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!model.materials.isEmpty) {
            Text("Lista materiałów: ${model.materials.entries.size} pozycji.", style = MaterialTheme.typography.bodySmall)
        }
        if (!model.breakers.isEmpty) {
            Text("Łamacze wióra z zakresami: ${model.breakers.rows.size}.", style = MaterialTheme.typography.bodySmall)
        }
        if (!model.drills.isEmpty) {
            Text("Wiertła, głowice i płytki: ${model.drills.items.size}.", style = MaterialTheme.typography.bodySmall)
        }
        if (!model.threading.isEmpty) {
            Text("Tabele gwintowania: ${model.threading.infeed.size}. Pokazuje je kreator gwintu.", style = MaterialTheme.typography.bodySmall)
        }
        if (!model.drilling.isEmpty) {
            Text("Tabele wiercenia: ${model.drilling.tables.size}. Pokazują je ekrany wierteł.", style = MaterialTheme.typography.bodySmall)
        }
        if (!model.hss.isEmpty) {
            Text("Parametry wierteł HSS są wczytane.", style = MaterialTheme.typography.bodySmall)
        }
        if (!model.grooving.isEmpty) {
            Text(
                "Odcinanie i rowki TaeguTec: ${model.grooving.inserts.size} płytek, ${model.grooving.holders.size} oprawek.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!model.parts.isEmpty) {
            Text("Części mocujące dla narzędzi: ${model.parts.entries.size}.", style = MaterialTheme.typography.bodySmall)
        }
        if (!model.horn.isEmpty) {
            Text("Płytki i oprawki Horn: ${model.horn.tools.size}.", style = MaterialTheme.typography.bodySmall)
        }
        if (model.catalogLoading) Text("Wczytuję…")
        AutoDownload(model)
        OutlinedButton(
            { picker.launch(arrayOf("application/json", "application/octet-stream")) },
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
            enabled = !model.catalogLoading,
        ) { Text("Wczytaj plik danych") }
        if (!catalog.isEmpty || !model.speeds.isEmpty || !model.materials.isEmpty || !model.breakers.isEmpty || !model.drills.isEmpty || !model.horn.isEmpty || !model.parts.isEmpty ||
            !model.threading.isEmpty || !model.drilling.isEmpty || !model.hss.isEmpty || !model.grooving.isEmpty
        ) {
            var confirm by remember { mutableStateOf(false) }
            TextButton({ if (confirm) { model.clearCatalog(); confirm = false } else confirm = true }) {
                Text(if (confirm) "Na pewno usunąć wszystkie dane?" else "Usuń dane katalogowe")
            }
        }
    }
}

/** Pobieranie danych z prywatnego repozytorium. Token wpisuje się raz. */
@Composable
private fun AutoDownload(model: AppViewModel) {
    Section("Automatyczne pobieranie") {
        model.syncMessage?.let { Text(it) }
        if (model.hasToken) {
            Text("Dane sprawdzane są przy każdym uruchomieniu.", style = MaterialTheme.typography.bodySmall)
            Button(model::syncData, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = !model.syncing) {
                Text("Sprawdź teraz")
            }
            var confirm by remember { mutableStateOf(false) }
            TextButton({ if (confirm) { model.removeToken(); confirm = false } else confirm = true }) {
                Text(if (confirm) "Na pewno usunąć token?" else "Usuń token")
            }
        } else {
            Text("Wklej token GitHuba z prawem „Contents: Read-only” tylko do repozytorium ${BuildConfig.DATA_REPO}.")
            // Celowo bez rememberSaveable: token nie ma trafiać do zapisanego stanu ekranu.
            var token by remember { mutableStateOf("") }
            OutlinedTextField(
                token, { token = it }, Modifier.fillMaxWidth().testTag("token"),
                label = { Text("Token") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            )
            Button(
                { model.saveToken(token) },
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                enabled = token.isNotBlank(),
            ) { Text("Zapisz token") }
        }
    }
}

/** Lista wyników pokazywana porcjami. */
@Composable
private fun Results(title: String, items: List<CatalogItem>, model: AppViewModel) {
    if (items.isEmpty()) return
    var limit by remember(title, items.size) { mutableStateOf(PAGE_SIZE) }
    Section("$title (${items.size})") {
        items.take(limit).forEach { item ->
            OutlinedButton({ model.openItem(item) }, Modifier.fillMaxWidth()) {
                Text("${item.code}\n${item.maker}, str. ${item.page}", Modifier.fillMaxWidth())
            }
        }
        if (items.size > limit) TextButton({ limit += PAGE_SIZE }) { Text("Pokaż więcej") }
    }
}

@Composable
fun CatalogItemScreen(model: AppViewModel) {
    val item = model.item ?: return
    Page(item.code, model::back, scrollKey = item) {
        val iso = Decoder.decode(if (item is CatalogHolder) item.referenceInsert else item.code) as? Insert
        if (iso != null) {
            ShapeDrawing(iso.shape, Modifier.width(140.dp), FIXING.getValue(iso.fixing).hole, iso.radiusMm)
        }
        Section(item.maker) {
            Facts(
                buildList {
                    add("Rodzina" to item.family)
                    if (item is CatalogHolder) add("Płytka wzorcowa (do dopasowania)" to item.referenceInsert)
                    add("Rozmiar (SSC)" to item.size)
                    addAll(item.dimensions.map { (name, value) -> name to value.replace('.', ',') })
                    add("Źródło" to "${item.catalog}, strona ${item.page} pliku PDF")
                },
            )
        }
        when (item) {
            is CatalogInsert -> {
                Section("Gatunki") {
                    if (item.grades.isEmpty()) Text("Brak danych o gatunkach.")
                    Facts(
                        item.grades.groupBy { it.iso }.map { (group, grades) ->
                            "Materiał $group" to grades.sortedBy { !it.firstChoice }.joinToString(", ") {
                                if (it.firstChoice) "${it.name} (pierwszy wybór)" else it.name
                            }
                        },
                    )
                }
                val holders = remember(item, model.catalog) { model.catalog.holdersFor(item) }
                if (holders.isEmpty()) Text("Nie znalazłem w bazie oprawki do tej płytki.")
                Results("Pasujące oprawki", holders, model)
            }
            is CatalogHolder -> {
                val all = remember(item, model.catalog) { model.catalog.insertsFor(item) }
                var material by rememberSaveable(item.code) { mutableStateOf("") }
                val groups = all.flatMap { it.grades }.map { it.iso }.distinct()
                if (groups.isNotEmpty()) {
                    Text("Materiał:")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        groups.forEach {
                            FilterChip(selected = it == material, onClick = { material = if (it == material) "" else it }, label = { Text(it) })
                        }
                    }
                }
                val shown = if (material.isEmpty()) all else all.filter { insert -> insert.grades.any { it.iso == material } }
                if (shown.isEmpty()) Text("Nie znalazłem w bazie płytek do tej oprawki.")
                Results("Pasujące płytki", shown, model)
            }
        }
        Text(
            "Dopasowanie wynika z płytki wzorcowej i oznaczeń ISO. Przed zamówieniem potwierdź w katalogu.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Przycisk przejścia do wyszukiwania w katalogu, gdy są wczytane dane. */
@Composable
fun CatalogButton(model: AppViewModel, query: String) {
    if (!model.catalog.isEmpty) {
        Button({ model.searchCatalog(query) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text("Szukaj w katalogu")
        }
    }
}
