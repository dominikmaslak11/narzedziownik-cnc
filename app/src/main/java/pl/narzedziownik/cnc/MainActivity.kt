package pl.narzedziownik.cnc

import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import pl.narzedziownik.cnc.ui.HomeScreen
import pl.narzedziownik.cnc.ui.UpdateScreen
import pl.narzedziownik.cnc.update.UpdateState
import pl.narzedziownik.cnc.update.UpdateViewModel

class MainActivity : ComponentActivity() {
    private val updates: UpdateViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                        is UpdateState.Ready -> HomeScreen(s.warning, onRetry = updates::check)
                        else -> UpdateScreen(
                            state = s,
                            onRetry = updates::check,
                            onInstall = updates::retryInstall,
                            onPermission = ::openInstallPermission,
                        )
                    }
                }
            }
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
