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
import pl.narzedziownik.cnc.domain.HornQuery
import pl.narzedziownik.cnc.domain.HornTask
import pl.narzedziownik.cnc.domain.HornTool
import pl.narzedziownik.cnc.domain.parsePositive
import pl.narzedziownik.cnc.domain.pl

private const val PAGE_SIZE = 15

private val HornTool.summary: String
    get() = if (isHolder) {
        listOfNotNull("oprawka", values["d"]?.let { "d ${it.pl()}" }, values["l1"]?.let { "l1 ${it.pl()}" }).joinToString(" · ")
    } else {
        listOfNotNull(
            minBore?.let { "otwór od ${it.pl()}" }, width?.let { "w ${it.pl()}" }, maxDepth?.let { "głęb. do ${it.pl()}" },
            pitch?.let { "skok ${it.pl()}" }, values["l2"]?.let { "l2 ${it.pl()}" },
        ).joinToString(" · ")
    }

@Composable
fun HornScreen(model: AppViewModel) {
    val horn = model.horn
    val form = model.hornForm
    Page("Otwory – Horn", model::back) {
        if (horn.isEmpty) {
            Text(
                if (model.catalogLoading || model.syncing) "Wczytuję…"
                else "Nie ma jeszcze danych Horn. Pobiorą się razem z danymi (Katalog → Automatyczne pobieranie).",
            )
            return@Page
        }
        Text("Co robisz w otworze?")
        Tiles(HornTask.entries.map { Choice(it, it.title) }, selected = form.task) { form.task = it }
        NumberField("Średnica otworu [mm]", form.bore) { form.bore = it }
        if (form.task.usesWidth) NumberField("Szerokość rowka [mm]", form.width) { form.width = it }
        if (form.task == HornTask.THREAD) NumberField("Skok gwintu [mm]", form.pitch) { form.pitch = it }
        if (form.task != HornTask.THREAD && form.task != HornTask.BORING) {
            NumberField("Głębokość [mm] (można pominąć)", form.depth) { form.depth = it }
        }
        val bore = parsePositive(form.bore)
        if (bore != null) {
            val query = HornQuery(
                form.task, bore,
                width = when {
                    form.task.usesWidth -> parsePositive(form.width)
                    form.task == HornTask.THREAD -> parsePositive(form.pitch)
                    else -> null
                },
                depth = if (form.task == HornTask.THREAD || form.task == HornTask.BORING) null else parsePositive(form.depth),
            )
            val found = remember(query, horn) { horn.find(query) }
            if (found.isEmpty()) {
                val widths = horn.widths(query)
                Warning(
                    "Nie ma płytki Supermini/Mini dla tych wymiarów." + if (widths.isEmpty()) {
                        " Sprawdź średnicę i głębokość."
                    } else {
                        " Dostępne ${if (form.task == HornTask.THREAD) "skoki" else "szerokości"}: " +
                            widths.joinToString("; ") { it.pl() }
                    },
                )
            }
            HornList("Płytki", found, model)
        }
        Section("Mam cechę płytki albo oprawki Horn") {
            OutlinedTextField(
                form.code, { form.code = it }, Modifier.fillMaxWidth().testTag("cecha-horn"),
                label = { Text("Np. R105.2108 lub B105.0016") }, singleLine = true,
            )
            if (form.code.trim().length >= 4 && horn.search(form.code).isEmpty()) {
                Text("Nie ma tego w danych Supermini i Mini.")
            }
        }
        HornList("Wyniki dla cechy", remember(form.code, horn) { horn.search(form.code) }, model)
    }
}

@Composable
private fun HornList(title: String, items: List<HornTool>, model: AppViewModel) {
    if (items.isEmpty()) return
    var limit by remember(title, items) { mutableStateOf(PAGE_SIZE) }
    Section("$title (${items.size})") {
        items.take(limit).forEach { tool ->
            OutlinedButton({ model.openHorn(tool) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("${tool.code}\n${tool.summary}", Modifier.fillMaxWidth())
            }
        }
        if (items.size > limit) TextButton({ limit += PAGE_SIZE }) { Text("Pokaż więcej") }
    }
}

@Composable
fun HornToolScreen(model: AppViewModel) {
    val tool = model.hornTool ?: return
    Page(tool.code, model::back, scrollKey = tool) {
        Section(if (tool.isHolder) "Horn – oprawka" else "Horn – płytka") {
            Facts(
                buildList {
                    if (tool.operations.isNotEmpty()) add("Obróbka (wg ikon w katalogu)" to tool.operations.joinToString(", "))
                    addAll(tool.facts)
                    add((if (tool.isHolder) "Gniazda (HWS)" else "Gniazdo (HIS)") to tool.seats.joinToString(", "))
                    if (tool.grades.isNotEmpty()) add("Gatunki" to tool.grades.joinToString("\n"))
                    add("Źródło i rysunek" to "${tool.catalog}, strona ${tool.page} pliku PDF")
                },
            )
        }
        if (tool.isHolder) ToolParts(model, "Horn", tool.code)
        val matching = remember(tool, model.horn) { model.horn.matching(tool) }
        val title = if (tool.isHolder) "Pasujące płytki" else "Pasujące oprawki"
        if (matching.isEmpty()) Text("$title: nie znalazłem w danych.")
        HornList(title, matching, model)
        Text(
            "Dopasowanie według gniazd z katalogu. Strony R i L oraz wymiary potwierdź na rysunku.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
