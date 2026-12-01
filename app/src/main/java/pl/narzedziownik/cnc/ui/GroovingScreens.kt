package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.fillMaxWidth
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
import pl.narzedziownik.cnc.domain.Calc
import pl.narzedziownik.cnc.domain.GrooveHolder
import pl.narzedziownik.cnc.domain.GrooveInsert
import pl.narzedziownik.cnc.domain.GrooveOperation
import pl.narzedziownik.cnc.domain.GrooveTool
import pl.narzedziownik.cnc.domain.Material
import pl.narzedziownik.cnc.domain.parsePositive
import pl.narzedziownik.cnc.domain.pl

private const val PAGE_SIZE = 20

@Composable
fun GroovingScreen(model: AppViewModel) {
    val data = model.grooving
    Page("Odcinanie i rowki", model::back) {
        if (data.isEmpty) {
            Text(
                if (model.catalogLoading || model.syncing) "Wczytuję…"
                else "Nie ma jeszcze danych. Pobiorą się razem z innymi (Katalog → Automatyczne pobieranie).",
            )
            return@Page
        }
        OutlinedTextField(
            model.grooveQuery, { model.grooveQuery = it }, Modifier.fillMaxWidth().testTag("szukaj-rowki"),
            label = { Text("Cecha płytki lub oprawki, np. TDC 2") }, singleLine = true,
        )
        val inserts = data.search(data.inserts, model.grooveQuery)
        val holders = data.search(data.holders, model.grooveQuery)
        if (model.grooveQuery.trim().length >= 2 && inserts.isEmpty() && holders.isEmpty()) Text("Nie ma tego w danych.")
        GrooveList("Płytki", inserts, model)
        GrooveList("Listwy i oprawki", holders, model)
        Text(
            "TaeguTec T-Clamp: ${data.inserts.size} płytek, ${data.holders.size} listew i oprawek.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun GrooveList(title: String, items: List<GrooveTool>, model: AppViewModel) {
    if (items.isEmpty()) return
    var limit by remember(title, items.size) { mutableStateOf(PAGE_SIZE) }
    Section("$title (${items.size})") {
        items.take(limit).forEach { item ->
            OutlinedButton({ model.openGroove(item) }, Modifier.fillMaxWidth()) {
                Text(item.code, Modifier.fillMaxWidth())
            }
        }
        if (items.size > limit) TextButton({ limit += PAGE_SIZE }) { Text("Pokaż więcej") }
    }
}

@Composable
fun GroovingToolScreen(model: AppViewModel) {
    val tool = model.grooveTool ?: return
    val data = model.grooving
    Page(tool.code, model::back, scrollKey = tool) {
        // Przy płytce najpierw parametry – po to się ją otwiera.
        if (tool is GrooveInsert) GrooveParameters(model, tool)
        Section(tool.maker) {
            Facts(
                buildList {
                    if (tool is GrooveInsert) {
                        add("Gniazdo" to tool.seat)
                        add("Gatunki" to tool.grades.joinToString(", "))
                    }
                    if (tool is GrooveHolder) {
                        add("Gniazdo płytki" to tool.seats.joinToString(", "))
                        if (tool.inserts.isNotEmpty()) add("Płytki" to tool.inserts.sorted().joinToString(", "))
                    }
                    addAll(tool.dimensions.map { (name, value) -> name to value.replace('.', ',') })
                    add("Źródło" to "${tool.source}, strona ${tool.page} pliku PDF")
                },
            )
        }
        when (tool) {
            is GrooveInsert -> {
                val holders = remember(tool, data) { data.holdersFor(tool) }
                if (holders.isEmpty()) Text("Nie znalazłem w danych oprawki do tej płytki.")
                GrooveList("Pasujące listwy i oprawki", holders, model)
            }
            is GrooveHolder -> {
                val inserts = remember(tool, data) { data.insertsFor(tool) }
                if (inserts.isEmpty()) Text("Katalog nie podaje przy tej oprawce listy płytek z tych danych. Sprawdź w katalogu.")
                GrooveList("Pasujące płytki", inserts, model)
            }
        }
        Text(
            "Dopasowanie wynika z numeru gniazda i listy płytek przy oprawce. Przed zamówieniem potwierdź w katalogu.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun GrooveParameters(model: AppViewModel, insert: GrooveInsert) {
    val data = model.grooving
    val tables = insert.operations.mapNotNull { data.speedsFor(insert, it) }
    Section("Parametry wg katalogu") {
        insert.feed?.let {
            val name = if (insert.turnFeed == null) "Posuw f" else "Posuw f przy rowkowaniu"
            Facts(listOf(name to "${it.text()} mm/obr"))
        }
        insert.turnFeed?.let { feed ->
            Facts(
                listOfNotNull(
                    insert.depthOfCut?.let { "Toczenie: głębokość skrawania ap" to "${it.text(2)} mm" },
                    "Toczenie: posuw f" to "${feed.text()} mm/obr",
                ),
            )
        }
        if (tables.isEmpty()) {
            Text("Katalog nie podaje prędkości dla gatunków tej płytki.")
            return@Section
        }
        val table = tables.firstOrNull { it.operation == model.grooveOperation } ?: tables.first()
        if (tables.size > 1) {
            Text("Obróbka:", style = MaterialTheme.typography.titleSmall)
            tables.forEach { t ->
                FilterChip(t == table, { model.grooveOperation = t.operation }, label = { Text(t.operation.title) })
            }
        }
        val grades = insert.grades.filter { grade -> table.materials.any { grade in it.speeds } }
        val grade = model.grooveGrade.takeIf { it in grades } ?: "TT9080".takeIf { it in grades } ?: grades.first()
        if (grades.size > 1) {
            Text("Gatunek:", style = MaterialTheme.typography.titleSmall)
            grades.forEach { g -> FilterChip(g == grade, { model.grooveGrade = g }, label = { Text(g) }) }
        }
        val usable = table.materials.filter { grade in it.speeds }
        val groups = Material.entries.filter { g -> usable.any { it.iso == g.code } }
        val group = model.drillGroup.takeIf { it in groups } ?: groups.first()
        Text("Grupa materiału:", style = MaterialTheme.typography.titleSmall)
        groups.forEach { g -> FilterChip(g == group, { model.drillGroup = g }, label = { Text("${g.code} ${g.title}") }) }
        val inGroup = usable.filter { it.iso == group.code }
        val material = inGroup.firstOrNull { it.number == model.grooveMaterial } ?: inGroup.first()
        Text("Materiał:", style = MaterialTheme.typography.titleSmall)
        inGroup.forEach { m -> FilterChip(m == material, { model.grooveMaterial = m.number }, label = { Text(m.name) }) }
        val speed = material.speeds.getValue(grade)
        Facts(listOf("Prędkość skrawania vc, $grade" to "${speed.text(0)} m/min"))
        NumberField("Średnica toczenia [mm]", model.grooveDiameter) { model.grooveDiameter = it }
        val diameter = parsePositive(model.grooveDiameter)
        if (diameter == null) {
            Text("Wpisz średnicę, żeby dostać obroty.")
        } else {
            val vc = speed.at(0.5)
            Facts(listOf("Na start (środek zakresu)" to "vc ${vc.pl(0)} m/min → ${Calc.rpm(vc, diameter).pl(0)} obr/min"))
        }
        if (table.operation == GrooveOperation.PARTING) {
            Text("Przy odcinaniu obroty rosną ku osi – ustaw ograniczenie obrotów maszyny (G50 / LIMS).")
        }
        Text(
            "${table.operation.title}: ${insert.source}, strona ${table.pages.joinToString("–")} pliku PDF.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
