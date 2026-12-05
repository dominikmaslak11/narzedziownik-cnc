package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.BuildConfig

/** Jak pokazywać funkcje na ekranie głównym; wybór w ustawieniach. */
enum class HomeLayout(val title: String, val description: String) {
    GROUPS("Rozwijane grupy", "Najpierw grupy, po dotknięciu rozwijają się funkcje"),
    TILES("Kafle", "Duże kafle w dwóch kolumnach"),
    LIST("Lista", "Wszystko w jednej liście pod nagłówkami"),
    MENU("Menu boczne ☰", "Przycisk ☰ na każdym ekranie otwiera spis funkcji"),
    TABS("Zakładki na dole", "Grupy na dolnym pasku, pod kciukiem"),
    ;

    companion object {
        /** Zapisany wybór; bez niego rozwijane grupy. */
        fun saved(name: String?) = entries.firstOrNull { it.name == name } ?: GROUPS
    }
}

/** Na jakiej maszynie pracujesz; od tego zależą funkcje na ekranie głównym i w menu. Wybór w ustawieniach. */
enum class MachineMode(val title: String, val description: String) {
    TURNING("Toczę", "Tokarka: płytki, oprawki, odcinanie, rowki, wiercenie"),
    MILLING("Frezuję", "Frezarka: frezy palcowe, wiercenie, materiały"),
    ;

    companion object {
        fun saved(name: String?) = entries.firstOrNull { it.name == name } ?: TURNING
    }
}

data class HomeEntry(val screen: Screen, val title: String, val description: String)

data class HomeGroup(val title: String, val short: String, val icon: ImageVector, val entries: List<HomeEntry>)

private val ASSISTANT = HomeEntry(Screen.ASSISTANT, "Asystent", "Napisz, czego szukasz")
private val WIZARD = HomeEntry(Screen.WIZARD, "Kreator narzędzia", "Toczenie i gwinty, krok po kroku")
private val MILLING = HomeEntry(Screen.MILLING, "Frezy palcowe", "Parametry i dobór freza do materiału")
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

/** Kolejność kafli; asystent i kreator (przy frezowaniu frezy) stoją osobno na górze. */
private val TILE_ORDER = listOf(DRILLS, GROOVING, HORN, HSS, PARTS, MATERIALS, CATALOG, SCANNER, CODES, DECODER, SHAPES, CALCULATORS)
private val MILLING_TILE_ORDER = listOf(DRILLS, HSS, MATERIALS, CALCULATORS, SCANNER, CODES, PARTS)

private fun MachineMode.main() = if (this == MachineMode.MILLING) MILLING else WIZARD
private fun MachineMode.tiles() = if (this == MachineMode.MILLING) MILLING_TILE_ORDER else TILE_ORDER

/** Asystent jest poza grupami – w każdym układzie ma być pod ręką. */
val HOME_ASSISTANT = ASSISTANT

val TURNING_GROUPS = listOf(
    HomeGroup("Toczenie i dobór", "Toczenie", AppIcons.turning, listOf(WIZARD, CATALOG, DECODER, SHAPES)),
    HomeGroup("Wiercenie", "Wiertła", AppIcons.drilling, listOf(DRILLS, HSS)),
    HomeGroup("Rowki", "Rowki", AppIcons.grooves, listOf(GROOVING, HORN)),
    HomeGroup("Materiały i obliczenia", "Obliczenia", AppIcons.measuring, listOf(MATERIALS, CALCULATORS)),
    HomeGroup("Pudełka i części", "Pudełka", AppIcons.boxes, listOf(SCANNER, CODES, PARTS)),
)

val MILLING_GROUPS = listOf(
    HomeGroup("Frezowanie", "Frezy", AppIcons.milling, listOf(MILLING)),
    HomeGroup("Wiercenie", "Wiertła", AppIcons.drilling, listOf(DRILLS, HSS)),
    HomeGroup("Materiały i obliczenia", "Obliczenia", AppIcons.measuring, listOf(MATERIALS, CALCULATORS)),
    HomeGroup("Pudełka i części", "Pudełka", AppIcons.boxes, listOf(SCANNER, CODES, PARTS)),
)

fun homeGroupsFor(mode: MachineMode) = if (mode == MachineMode.MILLING) MILLING_GROUPS else TURNING_GROUPS

/** Wszystkie funkcje obu trybów: do zliczania używania. */
val HOME_GROUPS = (TURNING_GROUPS + MILLING_GROUPS).distinctBy { it.title + it.entries.map { e -> e.screen } }

@Composable
fun HomeScreen(model: AppViewModel, warning: String?, onRetry: () -> Unit) {
    val layout = model.homeLayout
    val groups = model.homeGroups
    val tab = model.homeTab.coerceIn(groups.indices)
    val bar: (@Composable () -> Unit)? = if (layout != HomeLayout.TABS) null else {
        {
            NavigationBar {
                groups.forEachIndexed { i, group ->
                    NavigationBarItem(
                        selected = i == tab,
                        onClick = { model.homeTab = i },
                        icon = { Icon(group.icon, null, Modifier.size(26.dp)) },
                        label = { Text(group.short, maxLines = 1) },
                        modifier = Modifier.semantics { contentDescription = "Zakładka ${group.title}" },
                    )
                }
            }
        }
    }
    // Zakładka zmienia całą treść, więc przewijanie zaczyna się od góry.
    Page("Narzędziownik CNC", onBack = null, scrollKey = if (layout == HomeLayout.TABS) tab else layout, bottomBar = bar) {
        Text("Wersja ${BuildConfig.VERSION_NAME} · tryb: ${model.machineMode.title.lowercase()}")
        if (warning != null) {
            Warning(warning)
            TextButton(onRetry) { Text("Sprawdź ponownie") }
        }
        QuickAccess(model)
        when (layout) {
            HomeLayout.TILES -> TilesHome(model.machineMode, model::open)
            HomeLayout.LIST -> ListHome(groups, model::open)
            HomeLayout.GROUPS -> GroupsHome(model)
            HomeLayout.MENU -> MenuHome(model.machineMode, model::open)
            HomeLayout.TABS -> {
                AssistantTile(model::open)
                val group = groups[tab]
                Text(group.title, style = MaterialTheme.typography.titleMedium)
                Tiles(group.entries.map { it.choice() }, columns = 1, onSelect = model::open)
            }
        }
        OutlinedButton({ model.open(Screen.SETTINGS) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Icon(AppIcons.settings, null, Modifier.padding(end = 12.dp).size(24.dp))
            Text("Ustawienia: układ i wygląd")
        }
    }
}

private fun HomeEntry.choice() = Choice(screen, title, description, icon = AppIcons.of(screen))

@Composable
private fun AssistantTile(onOpen: (Screen) -> Unit) = Tiles(listOf(ASSISTANT.choice()), columns = 1, onSelect = onOpen)

@Composable
private fun TilesHome(mode: MachineMode, onOpen: (Screen) -> Unit) {
    AssistantTile(onOpen)
    Tiles(listOf(mode.main().choice()), columns = 1, selected = mode.main().screen, onSelect = onOpen)
    Tiles(mode.tiles().map { it.choice() }, onSelect = onOpen)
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
        Icon(AppIcons.of(entry.screen), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.titleMedium)
            Text(entry.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
    }
    HorizontalDivider()
}

/** Nagłówek grupy w liście i w menu bocznym. */
@Composable
fun GroupLabel(group: HomeGroup, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(group.icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(group.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ListHome(groups: List<HomeGroup>, onOpen: (Screen) -> Unit) {
    Column {
        EntryRow(ASSISTANT, onOpen)
        groups.forEach { group ->
            GroupLabel(group, Modifier.padding(top = 20.dp, bottom = 4.dp))
            group.entries.forEach { EntryRow(it, onOpen) }
        }
    }
}

@Composable
private fun GroupsHome(model: AppViewModel) {
    AssistantTile(model::open)
    model.homeGroups.forEach { group ->
        val open = group.title in model.openGroups
        Card(Modifier.fillMaxWidth(), border = cardBorder()) {
            Row(
                Modifier.fillMaxWidth().clickable { model.toggleGroup(group.title) }.heightIn(min = 64.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(group.icon, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(16.dp))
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
private fun MenuHome(mode: MachineMode, onOpen: (Screen) -> Unit) {
    AssistantTile(onOpen)
    Tiles(listOf(mode.main().choice()), columns = 1, selected = mode.main().screen, onSelect = onOpen)
    Text("Pozostałe funkcje są w menu ☰ w lewym górnym rogu. Możesz je też wysunąć palcem od lewej krawędzi.")
}
