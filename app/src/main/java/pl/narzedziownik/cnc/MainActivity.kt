package pl.narzedziownik.cnc

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import pl.narzedziownik.cnc.ui.AppTheme
import pl.narzedziownik.cnc.ui.ThemeMode
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.narzedziownik.cnc.domain.Threads
import pl.narzedziownik.cnc.ui.AppContent
import pl.narzedziownik.cnc.ui.AppViewModel
import pl.narzedziownik.cnc.ui.Screen
import pl.narzedziownik.cnc.ui.UpdateScreen
import pl.narzedziownik.cnc.update.UpdateState
import pl.narzedziownik.cnc.update.UpdateViewModel

class MainActivity : ComponentActivity() {
    private val updates: UpdateViewModel by viewModels()

    private val app: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG && savedInstanceState == null) openForTesting()
        applySystemBars(app.theme)
        setContent {
            val theme = app.theme
            // Ikony pasków systemowych i tło okna muszą pasować do motywu.
            LaunchedEffect(theme) { applySystemBars(theme) }
            AppTheme(theme, onSwitch = app::switchTheme) {
                Surface(Modifier.fillMaxSize()) {
                    val state by updates.state.collectAsStateWithLifecycle()
                    when (val s = state) {
                        // Funkcje aplikacji są dostępne dopiero po sprawdzeniu wersji.
                        is UpdateState.Ready -> AppContent(app, s.warning, onRetry = updates::check)
                        else -> UpdateScreen(
                            state = s,
                            onRetry = updates::check,
                            onInstall = updates::retryInstall,
                            onPermission = ::openInstallPermission,
                            onSkip = updates::skipUpdate,
                        )
                    }
                }
            }
        }
    }

    private fun applySystemBars(theme: ThemeMode) {
        val clear = android.graphics.Color.TRANSPARENT
        val light = theme == ThemeMode.LIGHT
        val bars = if (light) SystemBarStyle.light(clear, clear) else SystemBarStyle.dark(clear)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val background = when (theme) {
            ThemeMode.DARK -> 0xFF121416
            ThemeMode.LIGHT -> 0xFFFFFBF2
            ThemeMode.CONTRAST -> 0xFF000000
        }
        window.decorView.setBackgroundColor(background.toInt())
    }

    /** Tylko wersja testowa: `am start ... --es ekran DECODER --es cecha WNMG080408`. */
    private fun openForTesting() {
        intent.getStringExtra("cecha")?.let { app.decoderText = it }
        val photo = intent.getStringExtra("zdjecie")
        ThemeMode.entries.firstOrNull { it.name == intent.getStringExtra("motyw") }?.let(app::switchTheme)
        // Plik danych testowych również z katalogu plików wersji testowej.
        intent.getStringExtra("baza")?.let { name ->
            val file = File(getExternalFilesDir(null), File(name).name)
            app.importCatalog { file.readText() }
        }
        intent.getStringExtra("szukaj")?.let { app.catalogQuery = it }
        val screen = Screen.entries.firstOrNull { it.name == intent.getStringExtra("ekran") } ?: return
        app.open(screen)
        // Zdjęcie testowe leży w katalogu plików wersji testowej.
        photo?.let { app.readFrom(this, Uri.fromFile(File(getExternalFilesDir(null), File(it).name))) }
        if (intent.getBooleanExtra("wynik", false)) {
            app.turning.diameter = "80"
            // Przykładowy wybór prędkości do zrzutu: pierwsza grupa i gatunek.
            if (intent.getBooleanExtra("predkosc", false)) {
                app.onDataLoaded = {
                    app.speeds.makers(app.turning.material).firstOrNull()?.let { maker ->
                        app.turning.speedMaker = maker
                        val group = app.speeds.groups(app.turning.material, maker).first()
                        app.turning.speedGroup = group
                        app.turning.speed = app.speeds.grades(group).first()
                    }
                }
            }
            app.turning.step = 6
            app.thread.spec = Threads.coarse.first { it.name == "M20" }
            app.thread.step = 5
        }
    }

    override fun onResume() {
        super.onResume()
        updates.onResume()
    }

    private fun openInstallPermission() {
        startActivity(
            Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:$packageName"),
            )
        )
    }
}
