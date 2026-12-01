package pl.narzedziownik.cnc.ui

import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import pl.narzedziownik.cnc.domain.Calc
import pl.narzedziownik.cnc.domain.Drill
import pl.narzedziownik.cnc.domain.Infeed
import pl.narzedziownik.cnc.domain.Material
import pl.narzedziownik.cnc.domain.ThreadSpeed
import pl.narzedziownik.cnc.domain.pl

/** Dosuwy z katalogu: przejście po przejściu, razem z głębokością narastająco. */
@Composable
fun CatalogPasses(infeed: Infeed, source: String) {
    if (infeed.caution.isNotEmpty()) {
        Warning("${infeed.caution} Sprawdź katalog, str. ${infeed.page} – poniżej wartości orientacyjne aplikacji.")
        return
    }
    Section("Przejścia wg katalogu: ${infeed.passes.size}, razem ${infeed.total.pl(3)} mm") {
        var total = 0.0
        infeed.passes.forEachIndexed { i, step ->
            total += step
            Text("${i + 1}.  dosuw ${step.pl(3)}   łącznie ${total.pl(3)} mm  (⌀ ${(2 * total).pl(3)})")
        }
        Text("Przy płytce z pełnym profilem zostaw 0,08–0,13 mm naddatku materiału.", style = MaterialTheme.typography.bodySmall)
        Text(
            "Katalog podaje te wartości dla dosuwu po boku zarysu (X/Z). $source, strona ${infeed.page} pliku PDF.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun CatalogThreadSpeed(rows: List<ThreadSpeed>, source: String, diameter: Double, pitch: Double) {
    var chosen by remember(rows) { mutableStateOf(rows.first()) }
    Section("Prędkość gwintowania wg katalogu") {
        if (rows.size > 1) {
            rows.forEach { row -> FilterChip(row == chosen, { chosen = row }, label = { Text(row.material) }) }
        } else {
            Text(chosen.material)
        }
        Facts(
            chosen.grades.map { (grade, speed) ->
                // Start przy jednej trzeciej zakresu, jak w pozostałych podpowiedziach aplikacji.
                val vc = speed.at(0.3)
                val rpm = Calc.rpm(vc, diameter)
                "Gatunek $grade: vc ${speed.text(0)} m/min" to
                    "start ${vc.pl(0)} m/min → ${rpm.pl(0)} obr/min, posuw osiowy ${Calc.feedPerMinute(pitch, rpm).pl(0)} mm/min"
            },
        )
        Text(
            "Posuw f = skok ${pitch.pl(3)} mm/obr. Sprawdź, czy maszyna nadąży. Przy twardszym materiale zacznij od dolnej " +
                "granicy. $source, strona ${chosen.page} pliku PDF.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Prędkość i posuw dla wiertła pełnego, gdy katalog ma tabelę dla jego rodziny. */
@Composable
fun DrillParameters(model: AppViewModel, drill: Drill): Boolean {
    val advice = remember(drill, model.drilling) { model.drilling.adviceFor(drill) } ?: return false
    val diameter = drill.diameter ?: return false
    val groups = Material.entries.filter { g -> advice.rows.any { it.first.iso == g.code } }
    val group = model.drillGroup.takeIf { it in groups } ?: groups.first()
    val inGroup = advice.rows.filter { it.first.iso == group.code }
    var number by remember(drill, group) { mutableStateOf(inGroup.first().first.number) }
    val (material, feed) = inGroup.firstOrNull { it.first.number == number } ?: inGroup.first()
    Section("Parametry wiercenia wg katalogu") {
        groups.forEach { g -> FilterChip(g == group, { model.drillGroup = g }, label = { Text("${g.code} ${g.title}") }) }
        Text("Materiał:", style = MaterialTheme.typography.titleSmall)
        inGroup.forEach { (m, _) -> FilterChip(m.number == material.number, { number = m.number }, label = { Text(m.name) }) }
        // Katalog radzi zacząć od środka zakresu.
        val vc = material.vc.at(0.5)
        val f = feed.at(0.5)
        val rpm = Calc.rpm(vc, diameter)
        Facts(
            listOf(
                "Prędkość skrawania vc" to "${material.vc.text(0)} m/min",
                "Posuw f" to "${feed.text(2)} mm/obr",
                "Na start (środek zakresu)" to "vc ${vc.pl(0)} m/min → ${rpm.pl(0)} obr/min",
                "Posuw na start" to "${f.pl(3)} mm/obr → ${Calc.feedPerMinute(f, rpm).pl(0)} mm/min",
            ),
        )
        advice.table.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        Text(
            "${advice.table.title}. ${advice.table.source}, strona ${advice.table.page} pliku PDF.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
    return true
}
