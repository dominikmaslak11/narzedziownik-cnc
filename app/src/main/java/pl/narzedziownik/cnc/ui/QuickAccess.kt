package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Ile ostatnich rzeczy mieści się na ekranie głównym, żeby nie spychać grup w dół. */
private const val SHOWN = 4

/** Najczęściej używane funkcje i ostatnio otwierane narzędzia oraz materiały. */
@Composable
fun QuickAccess(model: AppViewModel) {
    if (!model.quickAccess) return
    val frequent = model.frequentEntries()
    val recent = model.recentLinks().take(SHOWN)
    if (frequent.isEmpty() && recent.isEmpty()) return
    if (frequent.isNotEmpty()) {
        Text("Najczęściej", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Tiles(
            frequent.map { Choice(it.screen, it.title, icon = AppIcons.of(it.screen)) },
            columns = 2, onSelect = model::open,
        )
    }
    if (recent.isNotEmpty()) {
        Text("Ostatnio otwierane", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        recent.forEach { entry ->
            OutlinedButton(entry.open, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Icon(AppIcons.of(entry.screen), null, Modifier.padding(end = 12.dp).size(24.dp))
                Text(entry.title, Modifier.weight(1f))
            }
        }
    }
    Text("Wszystkie funkcje", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

/** Pozycja listy „ostatnio”: [screen] decyduje o ikonce. */
data class RecentLink(val screen: Screen, val title: String, val open: () -> Unit)
