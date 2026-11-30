package pl.narzedziownik.cnc.update

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.narzedziownik.cnc.BuildConfig
import java.io.File

sealed interface UpdateState {
    data object Checking : UpdateState
    /** Aplikację można uruchomić; [warning] jest ustawione, gdy nie udało się sprawdzić wersji. */
    data class Ready(val warning: String? = null) : UpdateState
    data class Downloading(val version: Version, val progress: Float) : UpdateState
    data class NeedsPermission(val version: Version) : UpdateState
    data class Installing(val version: Version) : UpdateState
    data class Failed(val message: String) : UpdateState
}

class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val client = GitHubClient(BuildConfig.UPDATE_REPO)
    private val apk = File(app.cacheDir, "update.apk")
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Checking)
    val state = _state.asStateFlow()

    init {
        check()
        viewModelScope.launch {
            Installer.failure.collect { if (it != null) _state.value = UpdateState.Failed(it) }
        }
    }

    fun check() {
        _state.value = UpdateState.Checking
        viewModelScope.launch {
            val release = try {
                client.latestRelease()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Brak sieci lub problem z GitHubem: pozwalamy pracować, ale ostrzegamy.
                Log.w(TAG, "Nie sprawdzono wersji", e)
                _state.value = UpdateState.Ready("Nie udało się sprawdzić aktualizacji: ${e.message}")
                return@launch
            }
            val current = Version.parse(BuildConfig.VERSION_NAME)!!
            Log.i(TAG, "Wersja zainstalowana $current, na GitHubie ${release.version}")
            if (release.version <= current) {
                apk.delete()
                _state.value = UpdateState.Ready()
            } else {
                download(release)
            }
        }
    }

    private suspend fun download(release: Release) {
        try {
            _state.value = UpdateState.Downloading(release.version, 0f)
            client.download(release, apk) {
                _state.value = UpdateState.Downloading(release.version, it)
            }
            check(Installer.isNewerBuild(getApplication(), apk)) {
                "Pobrany plik nie jest nowszą wersją tej aplikacji"
            }
            install(release.version)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Aktualizacja nieudana", e)
            _state.value = UpdateState.Failed(e.message ?: "Nieznany błąd")
        }
    }

    private suspend fun install(version: Version) {
        val context = getApplication<Application>()
        if (!context.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsPermission(version)
            return
        }
        _state.value = UpdateState.Installing(version)
        withContext(Dispatchers.IO) { Installer.install(context, apk) }
    }

    /** Ponawia instalację pobranego pliku (po nadaniu zgody albo po anulowaniu). */
    fun retryInstall(version: Version) {
        viewModelScope.launch {
            try {
                install(version)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = UpdateState.Failed(e.message ?: "Nieznany błąd")
            }
        }
    }

    fun onResume() {
        val s = _state.value
        if (s is UpdateState.NeedsPermission &&
            getApplication<Application>().packageManager.canRequestPackageInstalls()
        ) retryInstall(s.version)
    }

    private companion object {
        const val TAG = "Aktualizacja"
    }
}
