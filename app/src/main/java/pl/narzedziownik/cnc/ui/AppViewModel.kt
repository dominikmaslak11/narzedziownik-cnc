package pl.narzedziownik.cnc.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.narzedziownik.cnc.domain.Catalog
import pl.narzedziownik.cnc.domain.CatalogItem
import java.io.File
import java.io.IOException
import pl.narzedziownik.cnc.domain.CodeBook
import pl.narzedziownik.cnc.domain.KnownCode
import pl.narzedziownik.cnc.scan.readPhoto
import pl.narzedziownik.cnc.domain.Contour
import pl.narzedziownik.cnc.domain.Material
import pl.narzedziownik.cnc.domain.Stage
import pl.narzedziownik.cnc.domain.ThreadSpec
import pl.narzedziownik.cnc.domain.ThreadStandard

enum class Screen { HOME, WIZARD, TURNING, THREAD, DECODER, SHAPES, CALCULATORS, SCANNER, CODES, CATALOG, ITEM }

/** Odpowiedzi kreatora toczenia. [step] to numer bieżącego pytania. */
class TurningForm {
    var step by mutableStateOf(0)
    var internal by mutableStateOf(false)
    var material by mutableStateOf(Material.P)
    var contour by mutableStateOf(Contour.SIMPLE)
    var stage by mutableStateOf(Stage.MEDIUM)
    var unstable by mutableStateOf(false)
    var diameter by mutableStateOf("")
    var overhang by mutableStateOf("")
    var maxRpm by mutableStateOf("")
}

class ThreadForm {
    var step by mutableStateOf(0)
    var standard by mutableStateOf(ThreadStandard.M)
    var spec by mutableStateOf<ThreadSpec?>(null)
    var internal by mutableStateOf(false)
    var leftHand by mutableStateOf(false)
    var material by mutableStateOf(Material.P)
}

/** Stan nawigacji i formularzy; przetrwa obrót ekranu. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("kody", Context.MODE_PRIVATE)
    private val book = CodeBook(
        read = { prefs.getString("lista", null) },
        write = { prefs.edit().putString("lista", it).apply() },
    )
    private val settings = app.getSharedPreferences("ustawienia", Context.MODE_PRIVATE)
    var theme by mutableStateOf(
        ThemeMode.entries.firstOrNull { it.name == settings.getString("motyw", null) } ?: ThemeMode.DARK,
    )
        private set

    fun switchTheme(mode: ThemeMode) {
        theme = mode
        settings.edit().putString("motyw", mode.name).apply()
    }

    // Dane katalogowe: pliki w prywatnym katalogu aplikacji.
    private val catalogDir = File(app.filesDir, "baza")
    var catalog by mutableStateOf(Catalog.EMPTY)
        private set
    var catalogLoading by mutableStateOf(true)
        private set
    var catalogMessage by mutableStateOf<String?>(null)
        private set
    var catalogQuery by mutableStateOf("")
    private val items = mutableStateListOf<CatalogItem>()
    val item get() = items.lastOrNull()

    fun openItem(selected: CatalogItem) {
        items.add(selected)
        stack.add(Screen.ITEM)
    }

    fun searchCatalog(query: String) {
        catalogQuery = query
        open(Screen.CATALOG)
    }

    private fun loadCatalog(): Catalog = catalogDir.listFiles { f -> f.extension == "json" }.orEmpty()
        .sortedBy { it.name }
        .fold(Catalog.EMPTY) { all, file ->
            try {
                all + Catalog.parse(file.readText())
            } catch (e: Exception) {
                Log.w("Katalog", "Pomijam uszkodzony plik ${file.name}", e)
                all
            }
        }

    /** Sprawdza plik i zapisuje go pod nazwą katalogu źródłowego (ponowne wczytanie zastępuje dane). */
    fun importCatalog(uri: Uri) = importCatalog {
        val input = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: throw IOException("Nie można otworzyć pliku")
        input.use { stream ->
            val bytes = stream.readNBytesCompat(MAX_FILE + 1)
            if (bytes.size > MAX_FILE) throw IOException("Plik jest za duży")
            bytes.decodeToString()
        }
    }

    fun importCatalog(read: () -> String) {
        catalogLoading = true
        catalogMessage = null
        viewModelScope.launch {
            try {
                catalog = withContext(Dispatchers.IO) {
                    val text = read()
                    val parsed = Catalog.parse(text)
                    if (parsed.isEmpty) throw IOException("Plik nie zawiera danych")
                    val source = (parsed.holders.firstOrNull() ?: parsed.inserts.first()).catalog
                    catalogDir.mkdirs()
                    File(catalogDir, source.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".json").writeText(text)
                    loadCatalog()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Katalog", "Import nieudany", e)
                catalogMessage = "Nie udało się wczytać pliku. Czy to plik danych katalogowych? (${e.message?.take(120)})"
            }
            catalogLoading = false
        }
    }

    fun clearCatalog() {
        catalogDir.deleteRecursively()
        catalog = Catalog.EMPTY
        items.clear()
    }

    init {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { loadCatalog() }
            catalog = loaded
            catalogLoading = false
        }
    }

    var knownCodes by mutableStateOf(book.all())
        private set
    val scan = ScanState()

    fun save(code: KnownCode) {
        book.save(code)
        knownCodes = book.all()
    }

    fun delete(key: String) {
        book.delete(key)
        knownCodes = book.all()
    }

    fun decode(designation: String) {
        decoderText = designation
        matchText = ""
        open(Screen.DECODER)
    }

    fun readFrom(context: Context, uri: Uri) {
        scan.message = null
        readPhoto(
            context.applicationContext, uri,
            onResult = { codes, labels ->
                scan.add(codes, labels, trusted = true)
                if (codes.isEmpty() && labels.isEmpty()) scan.message = "Na zdjęciu nie znalazłem kodu ani znanej cechy."
            },
            onError = { scan.message = it },
        )
    }

    private val stack = mutableStateListOf(Screen.HOME)
    val screen get() = stack.last()
    val canGoBack get() = stack.size > 1

    var turning by mutableStateOf(TurningForm())
        private set
    var thread by mutableStateOf(ThreadForm())
        private set
    var decoderText by mutableStateOf("")
    var matchText by mutableStateOf("")

    fun open(screen: Screen) {
        if (screen == Screen.TURNING) turning = TurningForm()
        if (screen == Screen.THREAD) thread = ThreadForm()
        if (screen == Screen.SCANNER) scan.clear()
        stack.add(screen)
    }

    /** Cofa pytanie w kreatorze albo wraca na poprzedni ekran. */
    fun back() {
        when {
            screen == Screen.TURNING && turning.step > 0 -> turning.step--
            screen == Screen.THREAD && thread.step > 0 -> thread.step--
            canGoBack -> if (stack.removeAt(stack.lastIndex) == Screen.ITEM) items.removeLastOrNull()
        }
    }
}

private const val MAX_FILE = 30 * 1024 * 1024

/** Czyta najwyżej [limit] bajtów (InputStream.readNBytes jest dopiero od Androida 13). */
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (out.size() < limit) {
        val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
