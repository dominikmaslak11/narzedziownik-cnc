package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.domain.Drill
import pl.narzedziownik.cnc.domain.DrillKind
import pl.narzedziownik.cnc.domain.DrillQuery
import pl.narzedziownik.cnc.domain.parsePositive
import pl.narzedziownik.cnc.domain.pl

private const val PAGE_SIZE = 15

private val Drill.summary: String
    get() = listOfNotNull(
        diameter?.let { d -> "⌀ ${d.pl()}" + (maxDiameter?.let { "–${it.pl()}" } ?: "") },
        depth?.let { "głęb. ${it.pl(1)} mm" },
        when (coolant) {
            true -> "chłodzenie wewn."
            false -> "bez kanałów"
            null -> null
        },
        grades.takeIf { it.isNotEmpty() }?.joinToString(" "),
    ).joinToString(" · ")

@Composable
fun DrillsScreen(model: AppViewModel) {
    val drills = model.drills
    val form = model.drillForm
    Page("Wiertła", model::back) {
        if (drills.isEmpty) {
            Text(
                if (model.catalogLoading || model.syncing) "Wczytuję…"
                else "Nie ma jeszcze danych o wiertłach. Pobiorą się razem z danymi (Katalog → Automatyczne pobieranie).",
            )
            return@Page
        }
        Text("Jakiego wiertła szukasz?")
        Tiles(
            listOf(DrillKind.SOLID, DrillKind.HEAD_BODY, DrillKind.INSERT_BODY).map { Choice(it, it.title) },
            columns = 1, selected = form.kind,
        ) { form.kind = it }
        NumberField("Średnica [mm]", form.diameter) { form.diameter = it }
        NumberField("Min. głębokość wiercenia [mm] (można pominąć)", form.depth) { form.depth = it }
        // Przy dużej czcionce przyciski nie mieszczą się w wierszu, więc można je przewijać.
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(null to "Dowolne", true to "Z kanałami", false to "Bez kanałów").forEach { (value, label) ->
                FilterChip(selected = form.coolant == value, onClick = { form.coolant = value }, label = { Text(label) })
            }
        }
        val diameter = parsePositive(form.diameter)
        if (diameter != null) {
            val query = DrillQuery(form.kind, diameter, parsePositive(form.depth), form.coolant)
            val found = remember(query, drills) { drills.find(query) }
            if (found.isEmpty()) {
                val nearby = drills.nearbyDiameters(query)
                Warning(
                    "Brak wiertła spełniającego te warunki." +
                        if (nearby.isEmpty()) "" else " Średnice w pobliżu: ${nearby.joinToString("; ") { it.pl() }}.",
                )
            }
            DrillList("Znalezione", found, model)
        }
        Section("Mam cechę wiertła, głowicy albo płytki") {
            OutlinedTextField(
                form.code, { form.code = it }, Modifier.fillMaxWidth().testTag("cecha-wiertla"),
                label = { Text("Cecha lub fragment, np. SOMT 09") }, singleLine = true,
            )
            val found = remember(form.code, drills) { drills.search(form.code) }
            if (form.code.trim().length >= 3 && found.isEmpty()) Text("Nie ma tego w danych o wiertłach.")
        }
        DrillList("Wyniki dla cechy", remember(form.code, drills) { drills.search(form.code) }, model)
    }
}

@Composable
private fun DrillList(title: String, items: List<Drill>, model: AppViewModel) {
    if (items.isEmpty()) return
    var limit by remember(title, items) { mutableStateOf(PAGE_SIZE) }
    Section("$title (${items.size})") {
        items.take(limit).forEach { drill ->
            OutlinedButton({ model.openDrill(drill) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("${drill.code}\n${drill.summary}", Modifier.fillMaxWidth())
            }
        }
        if (items.size > limit) TextButton({ limit += PAGE_SIZE }) { Text("Pokaż więcej") }
    }
}

@Composable
fun DrillScreen(model: AppViewModel) {
    val drill = model.drill ?: return
    Page(drill.code, model::back, scrollKey = drill) {
        if (drill.caution.isNotEmpty()) Warning(drill.caution)
        val mine = model.notes.filter { it.mentionedIn(drill.code) }
        if (mine.isNotEmpty()) Section("Twoje zapisy") { mine.forEach { Text("✔ ${it.text}") } }
        Section("${drill.maker} – ${drill.kind.title}") {
            Facts(
                buildList {
                    if (drill.family.isNotEmpty()) add("Rodzina (opis z katalogu)" to drill.family)
                    addAll(drill.facts)
                    drill.coolant?.let { add("Chłodzenie" to if (it) "kanały wewnętrzne" else "bez kanałów") }
                    if (drill.grades.isNotEmpty()) add("Gatunki" to drill.grades.joinToString(", "))
                    // Strona 0 oznacza źródło inne niż plik PDF.
                    add("Źródło" to if (drill.page > 0) "${drill.catalog}, strona ${drill.page} pliku PDF" else drill.catalog)
                },
            )
        }
        if (drill.kind == DrillKind.HEAD_BODY || drill.kind == DrillKind.INSERT_BODY) ToolParts(model, drill.maker, drill.code)
        if (drill.kind != DrillKind.SOLID) {
            val matching = remember(drill, model.drills) { model.drills.matching(drill) }
            val title = when (drill.kind) {
                DrillKind.HEAD_BODY -> "Pasujące głowice"
                DrillKind.INSERT_BODY -> "Pasujące płytki"
                else -> "Pasujące korpusy"
            }
            if (matching.isEmpty()) Text("$title: nie znalazłem w danych. Sprawdź katalog.")
            DrillList(title, matching, model)
            Text(
                "Dopasowanie według odsyłaczy i rozmiarów z katalogu. Przed zamówieniem potwierdź.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        val fromTable = DrillParameters(model, drill)
        val hasData = fromTable || remember(drill) { drill.facts.any { it.first.startsWith("Vc ") || it.first.startsWith("Posuw ") } }
        Text(
            if (hasData) "Parametry to wartości startowe z katalogu producenta."
            else "Parametrów wiercenia dla tego narzędzia aplikacja jeszcze nie podaje.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
