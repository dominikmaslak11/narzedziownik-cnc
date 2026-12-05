package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(model: AppViewModel) {
    Page("Ustawienia", model::back) {
        Section("Na czym pracuję") {
            MachineMode.entries.forEach { mode ->
                Option(mode.title, mode.description, mode == model.machineMode) { model.switchMode(mode) }
            }
            Text("Zmienia funkcje na ekranie głównym i w menu. Asystent i dane zostają te same.", style = MaterialTheme.typography.bodySmall)
        }
        Section("Układ ekranu głównego") {
            HomeLayout.entries.forEach { layout ->
                Option(layout.title, layout.description, layout == model.homeLayout) { model.switchLayout(layout) }
            }
            Text("Po wybraniu wróć przyciskiem „Wstecz”, żeby zobaczyć układ.", style = MaterialTheme.typography.bodySmall)
        }
        Section("Pamięć i skróty") {
            Text("Wszystko jest domyślnie wyłączone. Włącz to, czego chcesz używać.", style = MaterialTheme.typography.bodySmall)
            Toggle(
                "Szybki dostęp", "Najczęściej używane funkcje i ostatnio otwierane rzeczy na górze ekranu głównego",
                model.quickAccess, model::switchQuickAccess,
            )
            Toggle(
                "Grupy według używania", "Najczęściej używana grupa na górze; kolejność zmienia się przy starcie apki",
                model.sortGroups, model::switchSortGroups,
            )
            Toggle(
                "Zaczynaj od ostatniej funkcji", "Apka otworzy to, czego używałeś ostatnio; „Wstecz” wraca na ekran główny",
                model.startOnLast, model::switchStartOnLast,
            )
            var confirm by remember { mutableStateOf(false) }
            TextButton({ if (confirm) { model.clearHistory(); confirm = false } else confirm = true }) {
                Text(if (confirm) "Na pewno? Dotknij jeszcze raz" else "Wyczyść historię używania")
            }
        }
        val theme = LocalThemeMode.current
        val switch = LocalThemeSwitch.current
        Section("Motyw") {
            ThemeMode.entries.forEach { mode -> Option(mode.title, "", mode == theme) { switch(mode) } }
        }
    }
}

@Composable
private fun Toggle(title: String, description: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
        Switch(on, onCheckedChange = null)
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
