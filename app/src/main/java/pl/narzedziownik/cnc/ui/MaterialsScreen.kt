package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.domain.MaterialEntry
import pl.narzedziownik.cnc.domain.kennametalGroupName

private const val PAGE_SIZE = 10

@Composable
fun MaterialsScreen(model: AppViewModel) {
    val materials = model.materials
    Page("Materiały", model::back) {
        if (materials.isEmpty && model.cards.isEmpty) {
            Text(
                if (model.catalogLoading || model.syncing) "Wczytuję…"
                else "Nie ma jeszcze listy materiałów. Pobierze się razem z danymi (Katalog → Automatyczne pobieranie).",
            )
            return@Page
        }
        OutlinedTextField(
            model.materialQuery, { model.materialQuery = it }, Modifier.fillMaxWidth().testTag("material"),
            label = { Text("Oznaczenie, np. 35NCD16, 1.4301, C45") }, singleLine = true,
        )
        val found = remember(model.materialQuery, materials) { materials.search(model.materialQuery) }
        var limit by remember(model.materialQuery) { mutableStateOf(PAGE_SIZE) }
        val cards = remember(model.materialQuery, model.cards) { model.cards.search(model.materialQuery) }
        cards.forEach { VerifiedCard(it, model) }
        // Do historii trafia karta znaleziona jednoznacznie, nie każdy wynik wpisywania.
        val single = cards.singleOrNull()
        LaunchedEffect(single) { single?.let(model::rememberMaterial) }
        if (model.materialQuery.isBlank() && !model.cards.isEmpty) {
            Section("Sprawdzone karty") {
                model.cards.cards.forEach { card ->
                    OutlinedButton({ model.materialQuery = card.aliases.first() }, Modifier.fillMaxWidth()) {
                        Text(card.name, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        if (model.materialQuery.trim().length >= 2 && found.isEmpty() && cards.isEmpty()) {
            Warning("Nie ma tego oznaczenia na liście. Brak na liście nie oznacza, że materiał nie istnieje – grupę wybierz sam w kreatorze.")
        }
        if (cards.isNotEmpty() && found.isNotEmpty()) Text("Ze spisu zamienników w katalogu:")
        if (found.map { it.group }.distinct().size > 1) {
            Warning("Wyniki należą do różnych grup. Wybierz według oznaczenia i twardości swojego materiału.")
        }
        found.take(limit).forEach { MaterialCard(it, model) }
        if (found.size > limit) TextButton({ limit += PAGE_SIZE }) { Text("Pokaż więcej (${found.size - limit})") }
    }
}

@Composable
private fun MaterialCard(entry: MaterialEntry, model: AppViewModel) {
    Section("${entry.group} – ${kennametalGroupName(entry.group) ?: entry.material.title}") {
        Text(entry.title, style = MaterialTheme.typography.titleLarge)
        val description = model.materials.description(entry.group)
        if (description.isNotEmpty()) Text("Grupa wg katalogu: $description")
        Facts(entry.names)
        Text("${entry.maker}, strona ${entry.page} pliku PDF", style = MaterialTheme.typography.bodySmall)
        Button({ model.startTurning(entry) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text("Dobierz narzędzie do toczenia")
        }
    }
}
