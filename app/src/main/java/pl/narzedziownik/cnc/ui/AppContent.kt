package pl.narzedziownik.cnc.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun AppContent(model: AppViewModel, warning: String?, onRetry: () -> Unit) {
    // Obsługa „Wstecz” przed menu: otwarte menu rejestruje się później, więc ma pierwszeństwo.
    BackHandler(enabled = model.canGoBack, onBack = model::back)
    if (model.homeLayout != HomeLayout.MENU) {
        Screens(model, warning, onRetry)
        return
    }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                DrawerList(model) { screen ->
                    scope.launch { drawer.close() }
                    model.openFromMenu(screen)
                }
            }
        },
    ) {
        CompositionLocalProvider(LocalMenu provides { scope.launch { drawer.open() }; Unit }) {
            Screens(model, warning, onRetry)
        }
    }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
}

@Composable
private fun DrawerList(model: AppViewModel, onOpen: (Screen) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
        @Composable
        fun item(screen: Screen, title: String) = NavigationDrawerItem(
            icon = { Icon(AppIcons.of(screen), null, Modifier.size(24.dp)) },
            label = { Text(title) }, selected = model.screen == screen, onClick = { onOpen(screen) },
        )
        item(Screen.HOME, "Ekran główny")
        item(HOME_ASSISTANT.screen, HOME_ASSISTANT.title)
        model.homeGroups.forEach { group ->
            GroupLabel(group, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
            group.entries.forEach { item(it.screen, it.title) }
        }
        item(Screen.SETTINGS, "Ustawienia")
    }
}

@Composable
private fun Screens(model: AppViewModel, warning: String?, onRetry: () -> Unit) {
    when (model.screen) {
        Screen.HOME -> HomeScreen(model, warning, onRetry)
        Screen.SETTINGS -> SettingsScreen(model)
        Screen.WIZARD -> WizardScreen(model)
        Screen.TURNING -> TurningScreen(model)
        Screen.THREAD -> ThreadScreen(model)
        Screen.DECODER -> DecoderScreen(model)
        Screen.SHAPES -> ShapesScreen(model::back)
        Screen.CALCULATORS -> CalculatorScreen(model::back)
        Screen.SCANNER -> ScannerScreen(model)
        Screen.CODES -> SavedCodesScreen(model)
        Screen.CATALOG -> CatalogScreen(model)
        Screen.ITEM -> CatalogItemScreen(model)
        Screen.MATERIALS -> MaterialsScreen(model)
        Screen.DRILLS -> DrillsScreen(model)
        Screen.DRILL -> DrillScreen(model)
        Screen.ASSISTANT -> AssistantScreen(model)
        Screen.NOTES -> NotesScreen(model)
        Screen.PARTS -> PartsScreen(model)
        Screen.HSS -> HssScreen(model)
        Screen.GROOVING -> GroovingScreen(model)
        Screen.GROOVING_TOOL -> GroovingToolScreen(model)
        Screen.HORN -> HornScreen(model)
        Screen.HORN_TOOL -> HornToolScreen(model)
        Screen.MILLING -> MillingScreen(model)
    }
}
