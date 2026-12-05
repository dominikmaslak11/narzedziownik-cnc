package pl.narzedziownik.cnc.ui

import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import pl.narzedziownik.cnc.domain.Material

private val GROUPS = listOf(Material.P, Material.M, Material.K, Material.N, Material.S, Material.H)
private val STEELS = listOf("austenityczna (304, 316)" to "", "martenzytyczna (420)" to "martenzytyczna", "ferrytyczna (430)" to "ferrytyczna")
private val STAGES = listOf("Dowolna" to null, "Zgrubna" to "zgrubnie", "Półwykańczająca" to "półwykańczająco", "Wykańczająca" to "wykańczająco")

/** Dobór freza palcowego i parametrów; liczy asystent z danych producenta, ekran tylko zbiera wybory. */
@Composable
fun MillingScreen(model: AppViewModel) {
    Page("Frezy palcowe", model::back) {
        if (model.endmills.isEmpty) {
            Text(
                if (model.catalogLoading || model.syncing) "Wczytuję…"
                else "Nie ma jeszcze danych o frezach. Pobiorą się razem z danymi (Katalog → Automatyczne pobieranie).",
            )
            return@Page
        }
        Text("Materiał:", style = MaterialTheme.typography.titleSmall)
        GROUPS.forEach { g -> FilterChip(g == model.millGroup, { model.millGroup = g }, label = { Text("${g.code} ${g.title}") }) }
        if (model.millGroup == Material.M) {
            Text("Rodzaj nierdzewki:", style = MaterialTheme.typography.titleSmall)
            STEELS.forEach { (title, word) -> FilterChip(model.millSteel == word, { model.millSteel = word }, label = { Text(title) }) }
        }
        NumberField("Średnica freza [mm]", model.millDiameter) { model.millDiameter = it }
        Text("Liczba piór:", style = MaterialTheme.typography.titleSmall)
        FilterChip(model.millFlutes == null, { model.millFlutes = null }, label = { Text("Dowolna") })
        (2..6).forEach { n -> FilterChip(model.millFlutes == n, { model.millFlutes = n }, label = { Text("$n") }) }
        Text("Obróbka:", style = MaterialTheme.typography.titleSmall)
        STAGES.forEach { (title, word) -> FilterChip(model.millStage == word, { model.millStage = word }, label = { Text(title) }) }
        val reply = model.millingReply()
        if (reply != null) Section("Parametry i frezy z katalogu") { Text(reply.text) }
    }
}
