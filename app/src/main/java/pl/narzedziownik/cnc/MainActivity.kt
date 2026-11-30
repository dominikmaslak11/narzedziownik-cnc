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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
        // Aplikacja jest zawsze ciemna, więc ikony pasków systemowych muszą być jasne.
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFFFC107),
                    onPrimary = Color(0xFF1B1B1B),
                    background = Color(0xFF121416),
                    surface = Color(0xFF121416),
                )
            ) {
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

    /** Tylko wersja testowa: `am start ... --es ekran DECODER --es cecha WNMG080408`. */
    private fun openForTesting() {
        intent.getStringExtra("cecha")?.let { app.decoderText = it }
        val photo = intent.getStringExtra("zdjecie")
        val screen = Screen.entries.firstOrNull { it.name == intent.getStringExtra("ekran") } ?: return
        app.open(screen)
        // Zdjęcie testowe leży w katalogu plików wersji testowej.
        photo?.let { app.readFrom(this, Uri.fromFile(File(getExternalFilesDir(null), File(it).name))) }
        if (intent.getBooleanExtra("wynik", false)) {
            app.turning.diameter = "80"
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
