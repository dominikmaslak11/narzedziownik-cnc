package pl.narzedziownik.cnc.ui

import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import pl.narzedziownik.cnc.domain.GrooveOperation
import pl.narzedziownik.cnc.domain.MaterialCard
import pl.narzedziownik.cnc.domain.MaterialState

private const val FIRST_GRADES = 6

/** Gatunki, które w liście prędkości idą na górę. */
private val PREFERRED = listOf("TT8125B", "TT9225", "TT9080", "TT8115B")

@Composable
fun VerifiedCard(card: MaterialCard, model: AppViewModel) {
    var chosen by remember(card.name) { mutableStateOf(0) }
    val state = card.states.getOrElse(chosen) { card.states.first() }
    Section(card.name) {
        Text(card.summary)
        if (card.states.size > 1) Text("Stan materiału:", style = MaterialTheme.typography.titleSmall)
        card.states.forEachIndexed { i, s -> FilterChip(i == chosen, { chosen = i }, label = { Text(s.title) }) }
        Facts(
            listOfNotNull(
                if (card.states.size == 1) "Stan" to state.title else null,
                "Twardość" to state.hardness,
                state.strength.takeIf { it.isNotEmpty() }?.let { "Wytrzymałość" to it },
            ),
        )
        if (state.groups.isEmpty()) Warning(state.note) else Text(state.note)
    }
    if (state.groups.isNotEmpty()) CardSpeeds(card, state, model)
    Section("Oznaczenia i skład") {
        Facts(card.names)
        Text("Skład [%]:", style = MaterialTheme.typography.titleSmall)
        Text(card.composition.joinToString("\n") { (element, share) -> "$element: $share" })
        Text(card.compositionNote, style = MaterialTheme.typography.bodySmall)
    }
    Section("Wskazówki i źródła") {
        card.tips.forEach { Text("• $it") }
        card.sources.forEach { (title, address) ->
            Text("$title\n$address", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CardSpeeds(card: MaterialCard, state: MaterialState, model: AppViewModel) {
    Section("Prędkości skrawania z katalogów") {
        var wanted by remember(card.name) { mutableStateOf("") }
        val maker = wanted.takeIf { it in state.groups } ?: state.groups.keys.first()
        state.groups.keys.forEach { m -> FilterChip(m == maker, { wanted = m }, label = { Text(m) }) }
        val group = state.groups.getValue(maker)
        val rows = model.speeds.rows.filter { it.maker == maker && it.group == group }
            .sortedBy { PREFERRED.indexOf(it.grade).let { place -> if (place < 0) PREFERRED.size else place } }
        Text("Grupa $group${rows.firstOrNull()?.let { ": ${it.material}" }.orEmpty()}")
        if (rows.isEmpty()) {
            Text("Nie ma wczytanych prędkości dla tej grupy.")
            return@Section
        }
        var all by remember(card.name, maker, group) { mutableStateOf(false) }
        val parting = model.grooving.speeds.firstOrNull { it.maker == maker && it.operation == GrooveOperation.PARTING }
            ?.materials?.firstOrNull { it.number.toString() == group }?.speeds?.get("TT9080")
        parting?.let { Facts(listOf("Odcinanie, TT9080" to "${it.text(0)} m/min")) }
        Facts(
            (if (all) rows else rows.take(FIRST_GRADES))
                .map { "Toczenie, ${it.grade} (str. ${it.page})" to it.text },
        )
        if (!all && rows.size > FIRST_GRADES) TextButton({ all = true }) { Text("Pokaż wszystkie gatunki (${rows.size})") }
        Text(card.assigned, style = MaterialTheme.typography.bodySmall)
        Text("Posuw i głębokość skrawania weź z karty swojej płytki (Katalog).")
    }
}
