package pl.narzedziownik.cnc.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

@Composable
fun AppContent(model: AppViewModel, warning: String?, onRetry: () -> Unit) {
    BackHandler(enabled = model.canGoBack, onBack = model::back)
    when (model.screen) {
        Screen.HOME -> HomeScreen(warning, onRetry, model::open)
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
        Screen.HORN -> HornScreen(model)
        Screen.HORN_TOOL -> HornToolScreen(model)
    }
}
