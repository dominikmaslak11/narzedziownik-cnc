package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.update.UpdateState
import kotlinx.coroutines.delay
import pl.narzedziownik.cnc.update.Version

@Composable
fun UpdateScreen(
    state: UpdateState,
    onRetry: () -> Unit,
    onInstall: (Version) -> Unit,
    onPermission: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (state) {
            UpdateState.Checking -> {
                CircularProgressIndicator()
                Message("Sprawdzam, czy jest nowsza wersja…")
            }
            is UpdateState.Downloading -> {
                Message("Pobieram wersję ${state.version}")
                LinearProgressIndicator(progress = { state.progress }, Modifier.fillMaxWidth())
                Message("${(state.progress * 100).toInt()}%")
            }
            is UpdateState.NeedsPermission -> {
                Message("Aby zainstalować wersję ${state.version}, zezwól tej aplikacji na instalowanie aktualizacji.")
                BigButton("Otwórz ustawienia", onPermission)
            }
            is UpdateState.Installing -> {
                CircularProgressIndicator()
                Message("Instaluję wersję ${state.version}. Potwierdź, jeśli telefon o to poprosi. Po instalacji otwórz aplikację ponownie.")
                BigButton("Ponów instalację") { onInstall(state.version) }
                // Udana instalacja zamyka aplikację. Jeśli ekran nadal tu jest, coś ją zatrzymało.
                var stuck by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    delay(20_000)
                    stuck = true
                }
                if (stuck) SkipButton(onSkip)
            }
            is UpdateState.Failed -> {
                Message("Aktualizacja nieudana:\n${state.message}")
                BigButton("Spróbuj ponownie", onRetry)
                if (state.canSkip) SkipButton(onSkip)
            }
            is UpdateState.Ready -> Unit
        }
    }
}

@Composable
private fun SkipButton(onClick: () -> Unit) =
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text("Pracuj na obecnej wersji") }

@Composable
private fun Message(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)

@Composable
private fun BigButton(label: String, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(label) }
