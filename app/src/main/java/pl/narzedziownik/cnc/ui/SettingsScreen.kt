package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(model: AppViewModel) {
    Page("Ustawienia", model::back) {
        Section("Układ ekranu głównego") {
            HomeLayout.entries.forEach { layout ->
                Option(layout.title, layout.description, layout == model.homeLayout) { model.switchLayout(layout) }
            }
            Text("Po wybraniu wróć przyciskiem „Wstecz”, żeby zobaczyć układ.", style = MaterialTheme.typography.bodySmall)
        }
        val theme = LocalThemeMode.current
        val switch = LocalThemeSwitch.current
        Section("Motyw") {
            ThemeMode.entries.forEach { mode -> Option(mode.title, "", mode == theme) { switch(mode) } }
        }
    }
}

@Composable
private fun Option(title: String, description: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (description.isNotEmpty()) Text(description, style = MaterialTheme.typography.bodySmall)
        }
    }
}
