package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.BuildConfig

private data class Tile(val title: String, val description: String, val plannedIn: String)

private val tiles = listOf(
    Tile("Kreator narzędzia", "Toczenie i gwinty, krok po kroku", "0.2"),
    Tile("Dekoder cech", "Płytki i oprawki ISO z rysunkami", "0.2"),
    Tile("Kalkulatory", "Obroty, prędkość skrawania, posuw", "0.2"),
    Tile("Skaner", "Kody kreskowe, QR i etykiety", "0.3"),
    Tile("Katalogi", "Sandvik, Iscar, Kennametal", "0.4"),
)

@Composable
fun HomeScreen(warning: String?, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Narzędziownik CNC", style = MaterialTheme.typography.headlineMedium)
        Text("Wersja ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
        if (warning != null) {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(warning)
                    TextButton(onRetry) { Text("Sprawdź ponownie") }
                }
            }
        }
        tiles.forEach { tile ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text(tile.title, style = MaterialTheme.typography.titleLarge)
                    Text(tile.description)
                    Text(
                        "Planowane w wersji ${tile.plannedIn}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
