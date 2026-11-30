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
import pl.narzedziownik.cnc.domain.CuttingSpeed
import pl.narzedziownik.cnc.domain.SpeedGroup
import pl.narzedziownik.cnc.domain.Speeds
import org.json.JSONObject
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
    var speedMaker by mutableStateOf<String?>(null)
    var speedGroup by mutableStateOf<SpeedGroup?>(null)
    var speed by mutableStateOf<CuttingSpeed?>(null)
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
    var speeds by mutableStateOf(Speeds.EMPTY)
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

    /** Zawartość jednego pliku danych: narzędzia albo prędkości skrawania. */
    private class Data(val catalog: Catalog, val speeds: Speeds, val fileName: String) {
        companion object {
            fun parse(text: String): Data {
                val root = JSONObject(text)
                if (Speeds.isSpeedFile(root)) {
                    val speeds = Speeds.parse(root)
                    if (speeds.isEmpty) throw IOException("Plik nie zawiera danych")
                    return Data(Catalog.EMPTY, speeds, "predkosci.json")
                }
                val catalog = Catalog.parse(text)
                if (catalog.isEmpty) throw IOException("Plik nie zawiera danych")
                val source = (catalog.holders.firstOrNull() ?: catalog.inserts.first()).catalog
                return Data(catalog, Speeds.EMPTY, source.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".json")
            }
        }
    }

    private fun loadData(): Pair<Catalog, Speeds> = catalogDir.listFiles { f -> f.extension == "json" }.orEmpty()
        .sortedBy { it.name }
        .fold(Catalog.EMPTY to Speeds.EMPTY) { (catalog, speeds), file ->
            try {
                val data = Data.parse(file.readText())
                catalog + data.catalog to speeds + data.speeds
            } catch (e: Exception) {
                Log.w("Katalog", "Pomijam uszkodzony plik ${file.name}", e)
                catalog to speeds
            }
        }

    /** Używane tylko przez wersję testową. */
    var onDataLoaded: () -> Unit = {}

    private fun show(data: Pair<Catalog, Speeds>) {
        catalog = data.first
        speeds = data.second
        onDataLoaded()
    }

    /** Sprawdza plik i zapisuje go w aplikacji (ponowne wczytanie tego samego źródła zastępuje dane). */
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
                show(
                    withContext(Dispatchers.IO) {
                        val text = read()
                        val data = Data.parse(text)
                        catalogDir.mkdirs()
                        File(catalogDir, data.fileName).writeText(text)
                        loadData()
                    },
                )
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
        speeds = Speeds.EMPTY
        items.clear()
    }

    init {
        viewModelScope.launch {
            show(withContext(Dispatchers.IO) { loadData() })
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
