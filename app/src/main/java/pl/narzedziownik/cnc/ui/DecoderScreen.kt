package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.domain.Decoder
import pl.narzedziownik.cnc.domain.FIXING
import pl.narzedziownik.cnc.domain.Holder
import pl.narzedziownik.cnc.domain.Insert
import pl.narzedziownik.cnc.domain.Matching
import pl.narzedziownik.cnc.domain.ThreadInsert

private val EXAMPLES = listOf("WNMG 080408", "CCMT 09T304", "PCLNR 2525M12", "S20R-SCLCR09", "16ER 1.5 ISO")

@Composable
private fun CodeField(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth().testTag(tag),
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
        ),
    )
}

@Composable
fun DecoderScreen(model: AppViewModel) {
    Page("Dekoder cech", model::back) {
        CodeField("Cecha płytki lub oprawki", model.decoderText, "cecha") {
            model.decoderText = it
            model.matchText = ""
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EXAMPLES.forEach { example ->
                AssistChip(onClick = { model.decoderText = example; model.matchText = "" }, label = { Text(example) })
            }
        }
        val result = Decoder.decode(model.decoderText)
        if (result == null) {
            if (model.decoderText.isNotBlank()) {
                Warning("Nie rozpoznaję tej cechy. Obsługuję metryczne zapisy ISO płytek, noży i wytaczaków oraz płytki do gwintów. Systemy firmowe dojdą razem z katalogami.")
            }
            return@Page
        }
        Text(result.code, style = MaterialTheme.typography.headlineMedium)
        if (result is Insert) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ShapeDrawing(result.shape, Modifier.width(150.dp), FIXING.getValue(result.fixing).hole, result.radiusMm)
                SideDrawing(result, Modifier.weight(1f))
            }
        }
        if (result is Holder) ShapeDrawing(result.shape, Modifier.width(150.dp))
        Section("Co oznacza") { Facts(result.details) }
        if (result !is ThreadInsert) CatalogButton(model, result.code)
        if (result is Insert) model.breakers.forInsert(result).forEach { breaker ->
            Section("Łamacz ${breaker.style} – tylko płytki Kennametal") {
                breaker.cautions(result).forEach { Warning(it) }
                Facts(
                    listOf(
                        "Posuw f" to "${breaker.feed.text(3)} mm/obr",
                        "Głębokość skrawania ap" to "${breaker.depth.text()} mm",
                        "Materiały" to breaker.materials.joinToString(", "),
                        "Źródło" to "strona ${breaker.page} pliku PDF",
                    ),
                )
            }
        }
        when (result) {
            is Insert -> {
                Section("Sprawdź, czy pasuje do oprawki") {
                    CodeField("Cecha noża lub wytaczaka", model.matchText, "dopasowanie") { model.matchText = it }
                    Verdict(model.matchText, (Decoder.decode(model.matchText) as? Holder)?.let { Matching.problems(it, result) })
                }
                listOf(false to "Noże zewnętrzne (rodziny ISO)", true to "Wytaczaki (rodziny ISO)").forEach { (boring, title) ->
                    val families = Matching.holdersFor(result, boring)
                    if (families.isNotEmpty()) Section(title) {
                        families.forEach { Text(it) }
                        Text(
                            "Do litery dodaj kierunek (R/L). Nie każda kombinacja jest produkowana.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            is Holder -> {
                Section("Pasujące płytki (przykłady)") {
                    Matching.insertsFor(result).forEach { Text("$it + promień 02/04/08/12") }
                    Text(
                        "Grubość płytki i części mocujące potwierdź w katalogu producenta oprawki.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Section("Sprawdź swoją płytkę") {
                    CodeField("Cecha płytki", model.matchText, "dopasowanie") { model.matchText = it }
                    Verdict(model.matchText, (Decoder.decode(model.matchText) as? Insert)?.let { Matching.problems(result, it) })
                }
            }
            is ThreadInsert -> Section("Dobór") {
                Text("Płytka musi mieć ten sam rozmiar, stronę (E/I) i kierunek (R/L) co oprawka do gwintów.")
            }
        }
    }
}

@Composable
private fun Verdict(text: String, problems: List<String>?) {
    when {
        text.isBlank() -> Unit
        problems == null -> Text("Nie rozpoznaję tej cechy.")
        problems.isEmpty() -> Text(
            "✔ Zgodne wg oznaczeń ISO. Sprawdź jeszcze grubość płytki.",
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium,
        )
        else -> Warning("✘ Nie pasuje:\n" + problems.joinToString("\n") { "• $it" })
    }
}
