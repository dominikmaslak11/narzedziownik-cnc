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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.domain.Assistant
import pl.narzedziownik.cnc.domain.Link

@Composable
fun AssistantScreen(model: AppViewModel) {
    // Pole pytania jest na górze, a najnowsza rozmowa zaraz pod nim.
    Page("Asystent (eksperyment)", model::back) {
        OutlinedTextField(
            model.question, { model.question = it }, Modifier.fillMaxWidth().testTag("pytanie"),
            label = { Text("Napisz, czego szukasz") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { model.ask() }),
        )
        Button(
            { model.ask() }, Modifier.fillMaxWidth().heightIn(min = 56.dp),
            enabled = model.question.isNotBlank() && !model.catalogLoading,
        ) { Text("Zapytaj") }
        if (model.chat.isEmpty()) {
            Text(Assistant.HELP)
            Text(
                "Asystent rozpoznaje słowa i liczby i odpowiada tylko z danych wczytanych w aplikacji. " +
                    "To nie jest sztuczna inteligencja i nic nie jest wysyłane do internetu.",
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
        if (model.chat.isNotEmpty()) TextButton({ model.chat.clear() }) { Text("Wyczyść rozmowę") }
    }
}
