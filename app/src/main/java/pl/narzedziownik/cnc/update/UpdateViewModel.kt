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
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed interface UpdateState {
    data object Checking : UpdateState
    /** Aplikację można uruchomić; [warning] jest ustawione, gdy nie udało się sprawdzić wersji. */
    data class Ready(val warning: String? = null) : UpdateState
    data class Downloading(val version: Version, val progress: Float) : UpdateState
    data class NeedsPermission(val version: Version) : UpdateState
    data class Installing(val version: Version) : UpdateState
    /** [canSkip] jest prawdą tylko po nieudanej instalacji: wolno wtedy pracować na obecnej wersji. */
    data class Failed(val message: String, val canSkip: Boolean = false) : UpdateState
}

class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val client = GitHubClient(BuildConfig.UPDATE_REPO)
    private val apk = File(app.cacheDir, "update.apk")
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Checking)
    val state = _state.asStateFlow()

    init {
        check()
        viewModelScope.launch {
            Installer.failure.collect {
                // Spóźniony komunikat nie może przerwać pracy po pominięciu aktualizacji.
                if (it != null && _state.value is UpdateState.Installing) {
                    _state.value = UpdateState.Failed(it, canSkip = true)
                }
            }
        }
    }

    fun check() {
        _state.value = UpdateState.Checking
        if (BuildConfig.DEBUG) {
            // Wersja testowa ma inny identyfikator i nie może instalować wydań.
            _state.value = UpdateState.Ready()
            return
        }
        viewModelScope.launch {
            val release = try {
                client.latestRelease()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Brak sieci lub problem z GitHubem: pozwalamy pracować, ale ostrzegamy.
                Log.w(TAG, "Nie sprawdzono wersji", e)
                val reason = when (e) {
                    is UnknownHostException, is ConnectException, is SocketTimeoutException ->
                        "brak połączenia z internetem"
                    else -> e.message
                }
                _state.value = UpdateState.Ready("Nie udało się sprawdzić aktualizacji: $reason")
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Pobieranie nieudane", e)
            _state.value = UpdateState.Failed(e.message ?: "Nieznany błąd")
            return
        }
        tryInstall(release.version)
    }

    private suspend fun tryInstall(version: Version) {
        try {
            install(version)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Instalacja nieudana", e)
            _state.value = UpdateState.Failed(e.message ?: "Nieznany błąd", canSkip = true)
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
        viewModelScope.launch { tryInstall(version) }
    }

    /** Uruchamia obecną wersję po nieudanej instalacji. Przy następnym starcie próba się powtórzy. */
    fun skipUpdate() {
        _state.value = UpdateState.Ready("Aktualizacja nie została zainstalowana. Pracujesz na starszej wersji.")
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
