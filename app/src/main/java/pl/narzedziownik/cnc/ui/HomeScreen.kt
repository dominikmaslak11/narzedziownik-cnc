package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.BuildConfig
import pl.narzedziownik.cnc.domain.Shape

@Composable
fun HomeScreen(warning: String?, onRetry: () -> Unit, onOpen: (Screen) -> Unit) {
    Page("Narzędziownik CNC", onBack = null) {
        Text("Wersja ${BuildConfig.VERSION_NAME}")
        if (warning != null) {
            Warning(warning)
            TextButton(onRetry) { Text("Sprawdź ponownie") }
        }
        Tiles(
            listOf(Choice(Screen.ASSISTANT, "Asystent", "Napisz, czego szukasz")),
            columns = 1, onSelect = onOpen,
        )
        Tiles(
            listOf(Choice(Screen.WIZARD, "Kreator narzędzia", "Toczenie i gwinty, krok po kroku")),
            columns = 1, selected = Screen.WIZARD, onSelect = onOpen,
        )
        Tiles(
            listOf(
                Choice(Screen.DRILLS, "Wiertła", "Węglikowe, głowice i płytki"),
                Choice(Screen.HORN, "Rowki w otworach", "Horn Supermini i Mini"),
                Choice(Screen.HSS, "Wiertła HSS", "Obroty i posuw z tabeli"),
                Choice(Screen.PARTS, "Śrubki i części", "Co mocuje płytkę w nożu i wiertle"),
                Choice(Screen.MATERIALS, "Materiały", "Oznaczenie → grupa i parametry"),
                Choice(Screen.CATALOG, "Katalog", "Oprawka ↔ płytka z danych producenta"),
                Choice(Screen.SCANNER, "Skaner", "Kody i napisy na pudełkach"),
                Choice(Screen.CODES, "Moje kody", "Zapamiętane pudełka"),
                Choice(Screen.DECODER, "Dekoder cech", "Płytki, noże, wytaczaki, płytki do gwintów"),
                Choice(Screen.SHAPES, "Kształty płytek", "Porównaj np. WNMG i CCMT", picture = { ShapeDrawing(Shape.W, Modifier.width(64.dp)) }),
                Choice(Screen.CALCULATORS, "Kalkulatory", "Obroty, vc, posuw, chropowatość"),
            ),
            onSelect = onOpen,
        )
        Section("W przygotowaniu") {
            Text("Parametry dla kolejnych rodzin wierteł, kolejne katalogi")
        }
    }
}
