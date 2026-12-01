package pl.narzedziownik.cnc.ui

import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import pl.narzedziownik.cnc.domain.Calc
import pl.narzedziownik.cnc.domain.Material
import pl.narzedziownik.cnc.domain.parsePositive
import pl.narzedziownik.cnc.domain.pl

@Composable
fun HssScreen(model: AppViewModel) {
    val data = model.hss
    Page("Wiertła HSS", model::back) {
        if (data.isEmpty) {
            Text(
                if (model.catalogLoading || model.syncing) "Wczytuję…"
                else "Nie ma jeszcze danych o wiertłach HSS. Pobiorą się razem z danymi (Katalog → Automatyczne pobieranie).",
            )
            return@Page
        }
        NumberField("Średnica wiertła [mm]", model.hssDiameter) { model.hssDiameter = it }
        val variant = data.variants.getOrElse(model.hssVariant) { data.variants.first() }
        data.variants.forEachIndexed { i, v -> FilterChip(v == variant, { model.hssVariant = i }, label = { Text(v.name) }) }
        val groups = Material.entries.filter { g -> variant.materials.any { it.iso == g.code } }
        val group = model.drillGroup.takeIf { it in groups } ?: groups.first()
        Text("Grupa materiału:", style = MaterialTheme.typography.titleSmall)
        groups.forEach { g -> FilterChip(g == group, { model.drillGroup = g }, label = { Text("${g.code} ${g.title}") }) }
        val inGroup = variant.materials.filter { it.iso == group.code }
        val material = inGroup.firstOrNull { it.name == model.hssMaterial } ?: inGroup.first()
        Text("Materiał:", style = MaterialTheme.typography.titleSmall)
        inGroup.forEach { m -> FilterChip(m == material, { model.hssMaterial = m.name }, label = { Text(m.name) }) }
        if (Material.entries.any { it !in groups }) {
            Text(
                "Brak grupy lub materiału na liście oznacza, że karta nie podaje parametrów dla tego wiertła.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        val diameter = parsePositive(model.hssDiameter)
        if (diameter == null) {
            Text("Wpisz średnicę, żeby dostać obroty i posuw.")
            return@Page
        }
        val feed = data.feed(diameter, material.column)
        if (feed == null) {
            Text("Karta obejmuje średnice ${data.diameters?.start?.pl()}–${data.diameters?.endInclusive?.pl()} mm.")
            return@Page
        }
        val rpm = Calc.rpm(material.vc, diameter)
        Section("Parametry dla ⌀ ${diameter.pl()}") {
            Facts(
                listOf(
                    "Prędkość skrawania vc" to "${material.vc.pl(0)} m/min",
                    "Obroty n" to "${rpm.pl(0)} obr/min",
                    "Posuw f" to "${feed.feed.pl(3)} mm/obr" +
                        if (feed.tableDiameter != diameter) " (z wiersza ⌀ ${feed.tableDiameter.pl()})" else "",
                    "Posuw minutowy" to "${Calc.feedPerMinute(feed.feed, rpm).pl(0)} mm/min",
                ),
            )
            Text("Dla otworów do 5×D. Przy starym lub ostrzonym ręcznie wiertle zacznij niżej.")
            Text("${data.source}. Zalecenia producenta dla jego wierteł DIN 338.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
