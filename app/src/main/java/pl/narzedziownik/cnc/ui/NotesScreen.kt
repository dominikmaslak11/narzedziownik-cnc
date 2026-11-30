package pl.narzedziownik.cnc.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Zapisy użytkownika: wiedza z hali, której brakuje w katalogach. */
@Composable
fun NotesScreen(model: AppViewModel) {
    Page("Moje narzędzia", model::back) {
        Text(
            "Zapisy są tylko na tym telefonie. Dodasz je w asystencie: „zapamiętaj: narzędzie płytka …”.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (model.notes.isEmpty()) Text("Nie ma jeszcze zapisów.")
        model.notes.forEach { entry ->
            key(entry) {
                Section(entry.tool) {
                    Text((if (entry.kind.isEmpty()) "" else "${entry.kind}: ") + entry.part, style = MaterialTheme.typography.titleLarge)
                    // Usunięcie wymaga drugiego dotknięcia.
                    var confirm by remember { mutableStateOf(false) }
                    TextButton({ if (confirm) model.deleteNote(entry) else confirm = true }) {
                        Text(if (confirm) "Na pewno usunąć?" else "Usuń")
                    }
                }
            }
        }
    }
}
