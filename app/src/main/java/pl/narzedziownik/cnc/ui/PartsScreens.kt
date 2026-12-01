package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import pl.narzedziownik.cnc.domain.PartsEntry

private const val PAGE_SIZE = 8

private const val CONFIRM = "Przed zamówieniem porównaj cechę ze starą częścią albo z katalogiem."

/** Jedno narzędzie z listą części; dotknięcie części pokazuje, gdzie jeszcze pasuje. */
@Composable
private fun PartsCard(entry: PartsEntry, title: String, onPart: (String) -> Unit) {
    Section(title) {
        entry.parts.forEach { part ->
            OutlinedButton({ onPart(part.code) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("${part.role}\n${part.code}", Modifier.fillMaxWidth())
            }
        }
        if (entry.insert.isNotEmpty()) Text("Płytka wg katalogu: ${entry.insert}", style = MaterialTheme.typography.bodySmall)
        Text("${entry.catalog}, strona ${entry.page} pliku PDF", style = MaterialTheme.typography.bodySmall)
    }
}

/** Sekcja na ekranie konkretnego narzędzia. Gdy katalog nie podaje części, mówimy to wprost. */
@Composable
fun ToolParts(model: AppViewModel, maker: String, code: String) {
    if (model.parts.isEmpty) return
    val entries = remember(maker, code, model.parts) { model.parts.forTool(maker, code) }
    if (entries.isEmpty()) {
        Text("Części mocujące: nie mam ich w danych dla tego narzędzia.", style = MaterialTheme.typography.bodySmall)
        return
    }
    entries.forEachIndexed { i, entry ->
        val title = if (entries.size > 1) "Części mocujące (wariant ${i + 1} z ${entries.size})" else "Części mocujące"
        PartsCard(entry, title, model::searchParts)
    }
    Text(CONFIRM, style = MaterialTheme.typography.bodySmall)
}

@Composable
fun PartsScreen(model: AppViewModel) {
    val parts = model.parts
    Page("Śrubki i części", model::back) {
        if (parts.isEmpty) {
            Text(
                if (model.catalogLoading || model.syncing) "Wczytuję…"
                else "Nie ma jeszcze danych o częściach. Pobiorą się razem z danymi (Katalog → Automatyczne pobieranie).",
            )
            return@Page
        }
        OutlinedTextField(
            model.partsQuery, { model.partsQuery = it }, Modifier.fillMaxWidth().testTag("czesci-szukaj"),
            label = { Text("Cecha noża, wiertła albo śruby") }, singleLine = true,
        )
        val query = model.partsQuery.trim()
        val tools = remember(query, parts) { parts.searchTools(query) }
        val users = remember(query, parts) { parts.usedBy(query) }
        if (query.length >= 3 && tools.isEmpty() && users.isEmpty()) Text("Nie ma tego w danych o częściach.")
        var limit by remember(query) { mutableStateOf(PAGE_SIZE) }
        tools.take(limit).forEach { PartsCard(it, "${it.tool} · ${it.maker}") { code -> model.partsQuery = code } }
        if (tools.size > limit) TextButton({ limit += PAGE_SIZE }) { Text("Pokaż więcej (${tools.size - limit})") }
        if (users.isNotEmpty()) {
            var shown by remember(query) { mutableStateOf(PAGE_SIZE * 3) }
            Section("Narzędzia z tą częścią (${users.size})") {
                users.take(shown).forEach { entry ->
                    val roles = entry.parts.filter { it.code.startsWith(query, ignoreCase = true) }.map { it.role }.distinct()
                    TextButton({ model.partsQuery = entry.tool }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(
                            "${entry.tool} · ${entry.maker}" + if (roles.isEmpty()) "" else "\n${roles.joinToString(", ")}",
                            Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (users.size > shown) TextButton({ shown += PAGE_SIZE * 3 }) { Text("Pokaż więcej (${users.size - shown})") }
            }
        }
        if (tools.isNotEmpty() || users.isNotEmpty()) Text(CONFIRM, style = MaterialTheme.typography.bodySmall)
        else Text("W bazie: części dla ${parts.entries.size} narzędzi.", style = MaterialTheme.typography.bodySmall)
    }
}
