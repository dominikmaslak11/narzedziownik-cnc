package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.domain.Assistant
import pl.narzedziownik.cnc.domain.Link

@Composable
fun AssistantScreen(model: AppViewModel) {
    // Pole pytania jest na górze, a najnowsza rozmowa zaraz pod nim.
    Page("Asystent", model::back) {
        OutlinedTextField(
            model.question, { model.question = it }, Modifier.fillMaxWidth().testTag("pytanie"),
            label = { Text("Napisz, czego szukasz") },
            // Autokorekta psuje skróty warsztatowe (np. „fi” zmienia na „ci”).
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onSend = { model.ask() }),
        )
        Button(
            { model.ask() }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
            enabled = model.question.isNotBlank() && !model.catalogLoading,
        ) { Text("Zapytaj") }
        OutlinedButton({ model.open(Screen.NOTES) }, Modifier.fillMaxWidth()) {
            Text("Moje narzędzia (${model.notes.size})")
        }
        if (model.chat.isEmpty()) {
            Text(Assistant.HELP)
            Text(
                "Odpowiedzi pochodzą tylko z danych wczytanych w aplikacji. Bez klucza DeepSeek nic nie jest wysyłane do internetu.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        model.chat.asReversed().forEach { (question, reply) ->
            Section(question) {
                Text(reply.text)
                reply.links.forEach { link ->
                    OutlinedButton({ model.follow(link) }, Modifier.fillMaxWidth()) {
                        Text(link.label, Modifier.fillMaxWidth())
                    }
                }
            }
        }
        if (model.chat.isNotEmpty()) TextButton(model::clearChat) { Text("Wyczyść rozmowę (nowy temat)") }
        AiSettings(model)
    }
}

/** Klucz API i zasady wysyłania pytań do DeepSeek. */
@Composable
private fun AiSettings(model: AppViewModel) {
    Section("DeepSeek (opcjonalnie)") {
        model.aiMessage?.let { Text(it) }
        Text(
            "AI tylko tłumaczy zdanie na pytanie do danych aplikacji. Do DeepSeek idzie treść pytania i poprzedniego " +
                "pytania, nic więcej. Nie pisz w pytaniach danych firmy ani klientów.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (model.hasAiKey) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(model.aiWhenLost, model::switchAiWhenLost, Modifier.testTag("ai-auto"))
                Text("Pytaj AI sam, gdy nie rozumiem", Modifier.weight(1f))
            }
            var confirm by remember { mutableStateOf(false) }
            TextButton({ if (confirm) { model.removeAiKey(); confirm = false } else confirm = true }) {
                Text(if (confirm) "Na pewno usunąć klucz?" else "Usuń klucz DeepSeek")
            }
        } else {
            // Celowo bez rememberSaveable: klucz nie ma trafiać do zapisanego stanu ekranu.
            var key by remember { mutableStateOf("") }
            OutlinedTextField(
                key, { key = it }, Modifier.fillMaxWidth().testTag("klucz-ai"),
                label = { Text("Klucz API DeepSeek") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            )
            Button(
                { model.saveAiKey(key) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = key.isNotBlank(),
            ) { Text("Zapisz klucz") }
        }
    }
}
