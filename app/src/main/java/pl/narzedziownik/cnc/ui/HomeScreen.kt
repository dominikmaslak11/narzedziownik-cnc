package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.BuildConfig
import pl.narzedziownik.cnc.domain.Shape

/** Jak pokazywać funkcje na ekranie głównym; wybór w ustawieniach. */
enum class HomeLayout(val title: String, val description: String) {
    TILES("Kafle", "Duże kafle w dwóch kolumnach"),
    LIST("Lista", "Wszystko w jednej liście pod nagłówkami"),
    GROUPS("Rozwijane grupy", "Najpierw grupy, po dotknięciu rozwijają się funkcje"),
    MENU("Menu boczne ☰", "Przycisk ☰ na każdym ekranie otwiera spis funkcji"),
    TABS("Zakładki na dole", "Grupy na dolnym pasku, pod kciukiem"),
}

data class HomeEntry(val screen: Screen, val title: String, val description: String)

data class HomeGroup(val title: String, val short: String, val sign: String, val entries: List<HomeEntry>)

private val ASSISTANT = HomeEntry(Screen.ASSISTANT, "Asystent", "Napisz, czego szukasz")
private val WIZARD = HomeEntry(Screen.WIZARD, "Kreator narzędzia", "Toczenie i gwinty, krok po kroku")
private val DRILLS = HomeEntry(Screen.DRILLS, "Wiertła", "Węglikowe, głowice i płytki")
private val GROOVING = HomeEntry(Screen.GROOVING, "Odcinanie i rowki", "TaeguTec T-Clamp")
private val HORN = HomeEntry(Screen.HORN, "Rowki w otworach", "Horn Supermini i Mini")
private val HSS = HomeEntry(Screen.HSS, "Wiertła HSS", "Obroty i posuw z tabeli")
private val PARTS = HomeEntry(Screen.PARTS, "Śrubki i części", "Co mocuje płytkę w nożu i wiertle")
private val MATERIALS = HomeEntry(Screen.MATERIALS, "Materiały", "Oznaczenie → grupa i parametry")
private val CATALOG = HomeEntry(Screen.CATALOG, "Katalog", "Oprawka ↔ płytka z danych producenta")
private val SCANNER = HomeEntry(Screen.SCANNER, "Skaner", "Kody i napisy na pudełkach")
private val CODES = HomeEntry(Screen.CODES, "Moje kody", "Zapamiętane pudełka")
private val DECODER = HomeEntry(Screen.DECODER, "Dekoder cech", "Płytki, noże, wytaczaki, płytki do gwintów")
private val SHAPES = HomeEntry(Screen.SHAPES, "Kształty płytek", "Porównaj np. WNMG i CCMT")
private val CALCULATORS = HomeEntry(Screen.CALCULATORS, "Kalkulatory", "Obroty, vc, posuw, chropowatość")

/** Kolejność kafli; asystent i kreator stoją osobno na górze. */
private val TILE_ORDER = listOf(DRILLS, GROOVING, HORN, HSS, PARTS, MATERIALS, CATALOG, SCANNER, CODES, DECODER, SHAPES, CALCULATORS)

/** Asystent jest poza grupami – w każdym układzie ma być pod ręką. */
val HOME_ASSISTANT = ASSISTANT

val HOME_GROUPS = listOf(
    HomeGroup("Toczenie i dobór", "Toczenie", "⌀", listOf(WIZARD, CATALOG, DECODER, SHAPES)),
    HomeGroup("Wiercenie", "Wiertła", "↓", listOf(DRILLS, HSS)),
    HomeGroup("Rowki", "Rowki", "‖", listOf(GROOVING, HORN)),
    HomeGroup("Materiały i obliczenia", "Obliczenia", "∑", listOf(MATERIALS, CALCULATORS)),
    HomeGroup("Pudełka i części", "Pudełka", "▣", listOf(SCANNER, CODES, PARTS)),
)

@Composable
fun HomeScreen(model: AppViewModel, warning: String?, onRetry: () -> Unit) {
    val layout = model.homeLayout
    val tab = model.homeTab.coerceIn(HOME_GROUPS.indices)
    val bar: (@Composable () -> Unit)? = if (layout != HomeLayout.TABS) null else {
        {
            NavigationBar {
                HOME_GROUPS.forEachIndexed { i, group ->
                    NavigationBarItem(
                        selected = i == tab,
                        onClick = { model.homeTab = i },
                        icon = { Text(group.sign, style = MaterialTheme.typography.titleLarge) },
                        label = { Text(group.short, maxLines = 1) },
                        modifier = Modifier.semantics { contentDescription = "Zakładka ${group.title}" },
                    )
                }
            }
        }
    }
    // Zakładka zmienia całą treść, więc przewijanie zaczyna się od góry.
    Page("Narzędziownik CNC", onBack = null, scrollKey = if (layout == HomeLayout.TABS) tab else layout, bottomBar = bar) {
        Text("Wersja ${BuildConfig.VERSION_NAME}")
        if (warning != null) {
            Warning(warning)
            TextButton(onRetry) { Text("Sprawdź ponownie") }
        }
        when (layout) {
            HomeLayout.TILES -> TilesHome(model::open)
            HomeLayout.LIST -> ListHome(model::open)
            HomeLayout.GROUPS -> GroupsHome(model)
            HomeLayout.MENU -> MenuHome(model::open)
            HomeLayout.TABS -> {
                AssistantTile(model::open)
                val group = HOME_GROUPS[tab]
                Text(group.title, style = MaterialTheme.typography.titleMedium)
                Tiles(group.entries.map { it.choice() }, columns = 1, onSelect = model::open)
            }
        }
        OutlinedButton({ model.open(Screen.SETTINGS) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text("Ustawienia: układ i wygląd")
        }
    }
}

private fun HomeEntry.choice() = Choice(
    screen, title, description,
    picture = if (screen == Screen.SHAPES) {
        { ShapeDrawing(Shape.W, Modifier.width(64.dp)) }
    } else {
        null
    },
)

@Composable
private fun AssistantTile(onOpen: (Screen) -> Unit) = Tiles(listOf(ASSISTANT.choice()), columns = 1, onSelect = onOpen)

@Composable
private fun TilesHome(onOpen: (Screen) -> Unit) {
    AssistantTile(onOpen)
    Tiles(listOf(WIZARD.choice()), columns = 1, selected = Screen.WIZARD, onSelect = onOpen)
    Tiles(TILE_ORDER.map { it.choice() }, onSelect = onOpen)
    Section("W przygotowaniu") {
        Text("Parametry dla kolejnych rodzin wierteł, kolejne katalogi")
    }
}

/** Wiersz listy: duży obszar dotyku, opis pod nazwą. */
@Composable
private fun EntryRow(entry: HomeEntry, onOpen: (Screen) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(entry.screen) }.heightIn(min = 60.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.titleMedium)
            Text(entry.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
    }
    HorizontalDivider()
}

@Composable
private fun ListHome(onOpen: (Screen) -> Unit) {
    Column {
        EntryRow(ASSISTANT, onOpen)
        HOME_GROUPS.forEach { group ->
            Text(
                group.title, Modifier.padding(top = 20.dp, bottom = 4.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
            group.entries.forEach { EntryRow(it, onOpen) }
        }
    }
}

@Composable
private fun GroupsHome(model: AppViewModel) {
    AssistantTile(model::open)
    HOME_GROUPS.forEach { group ->
        val open = group.title in model.openGroups
        Card(Modifier.fillMaxWidth(), border = cardBorder()) {
            Row(
                Modifier.fillMaxWidth().clickable { model.toggleGroup(group.title) }.heightIn(min = 64.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(group.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(if (open) "▲" else "▼", color = MaterialTheme.colorScheme.primary)
            }
            if (open) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                    group.entries.forEach { EntryRow(it, model::open) }
                }
            }
        }
    }
}

@Composable
private fun MenuHome(onOpen: (Screen) -> Unit) {
    AssistantTile(onOpen)
    Tiles(listOf(WIZARD.choice()), columns = 1, selected = Screen.WIZARD, onSelect = onOpen)
    Text("Pozostałe funkcje są w menu ☰ w lewym górnym rogu. Możesz je też wysunąć palcem od lewej krawędzi.")
}
