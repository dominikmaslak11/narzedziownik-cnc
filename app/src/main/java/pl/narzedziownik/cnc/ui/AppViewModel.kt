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
import pl.narzedziownik.cnc.domain.AiCommand
import pl.narzedziownik.cnc.domain.Assistant
import pl.narzedziownik.cnc.data.DeepSeekClient
import pl.narzedziownik.cnc.data.Interpreter
import pl.narzedziownik.cnc.domain.Knowledge
import pl.narzedziownik.cnc.domain.Link
import pl.narzedziownik.cnc.domain.MyTool
import pl.narzedziownik.cnc.domain.NoteBook
import pl.narzedziownik.cnc.domain.Topic
import pl.narzedziownik.cnc.domain.Reply
import pl.narzedziownik.cnc.domain.Breaker
import pl.narzedziownik.cnc.domain.Breakers
import pl.narzedziownik.cnc.domain.Catalog
import pl.narzedziownik.cnc.domain.CatalogItem
import pl.narzedziownik.cnc.domain.CuttingSpeed
import pl.narzedziownik.cnc.domain.Drill
import pl.narzedziownik.cnc.domain.DrillKind
import pl.narzedziownik.cnc.domain.Drills
import pl.narzedziownik.cnc.domain.Horn
import pl.narzedziownik.cnc.domain.HornTask
import pl.narzedziownik.cnc.domain.HornTool
import pl.narzedziownik.cnc.domain.Parts
import pl.narzedziownik.cnc.domain.parsePositive
import pl.narzedziownik.cnc.domain.pl
import pl.narzedziownik.cnc.domain.GrooveOperation
import pl.narzedziownik.cnc.domain.GrooveTool
import pl.narzedziownik.cnc.domain.Grooving
import pl.narzedziownik.cnc.domain.Endmills
import pl.narzedziownik.cnc.domain.MillCutters
import pl.narzedziownik.cnc.domain.HssData
import pl.narzedziownik.cnc.domain.ThreadData
import pl.narzedziownik.cnc.domain.DrillCutting
import pl.narzedziownik.cnc.domain.SpeedGroup
import pl.narzedziownik.cnc.domain.Speeds
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.narzedziownik.cnc.BuildConfig
import pl.narzedziownik.cnc.data.DataSync
import pl.narzedziownik.cnc.data.GitHubData
import pl.narzedziownik.cnc.data.PrefsSyncMemory
import pl.narzedziownik.cnc.data.SecretStore
import pl.narzedziownik.cnc.data.TokenStore
import pl.narzedziownik.cnc.domain.DataFile
import pl.narzedziownik.cnc.domain.CodeBook
import pl.narzedziownik.cnc.domain.KnownCode
import pl.narzedziownik.cnc.scan.readPhoto
import pl.narzedziownik.cnc.domain.Contour
import pl.narzedziownik.cnc.domain.Material
import pl.narzedziownik.cnc.domain.MaterialCard
import pl.narzedziownik.cnc.domain.MaterialCards
import pl.narzedziownik.cnc.domain.Recent
import pl.narzedziownik.cnc.domain.Usage
import pl.narzedziownik.cnc.domain.MaterialEntry
import pl.narzedziownik.cnc.domain.Materials
import pl.narzedziownik.cnc.domain.Stage
import pl.narzedziownik.cnc.domain.ThreadSpec
import pl.narzedziownik.cnc.domain.ThreadStandard

enum class Screen { HOME, WIZARD, TURNING, THREAD, DECODER, SHAPES, CALCULATORS, SCANNER, CODES, CATALOG, ITEM, MATERIALS, DRILLS, DRILL, ASSISTANT, HORN, HORN_TOOL, NOTES, PARTS, HSS, GROOVING, GROOVING_TOOL, MILLING, SETTINGS }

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
    /** Materiał wskazany po oznaczeniu; null, gdy grupę wybrano kaflem. */
    var preset by mutableStateOf<MaterialEntry?>(null)
    var speedMaker by mutableStateOf<String?>(null)
    var speedGroup by mutableStateOf<SpeedGroup?>(null)
    var speed by mutableStateOf<CuttingSpeed?>(null)
    var breaker by mutableStateOf<Breaker?>(null)

    fun next() {
        step += if (preset != null && step == 0) 2 else 1
    }

    fun previous() {
        step -= if (preset != null && step == 2) 2 else 1
    }
}

class DrillForm {
    var kind by mutableStateOf(DrillKind.SOLID)
    var diameter by mutableStateOf("")
    var depth by mutableStateOf("")
    var coolant by mutableStateOf<Boolean?>(null)
    var code by mutableStateOf("")
}

class HornForm {
    var task by mutableStateOf(HornTask.GROOVE)
    var bore by mutableStateOf("")
    var width by mutableStateOf("")
    var pitch by mutableStateOf("")
    var depth by mutableStateOf("")
    var code by mutableStateOf("")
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
    private val dataLock = Mutex()
    var catalog by mutableStateOf(Catalog.EMPTY)
        private set
    var speeds by mutableStateOf(Speeds.EMPTY)
        private set
    var materials by mutableStateOf(Materials.EMPTY)
        private set
    var cards by mutableStateOf(MaterialCards.EMPTY)
        private set
    var breakers by mutableStateOf(Breakers.EMPTY)
        private set
    var drills by mutableStateOf(Drills.EMPTY)
        private set
    val drillForm = DrillForm()
    private val drillStack = mutableStateListOf<Drill>()
    val drill get() = drillStack.lastOrNull()

    fun openDrill(selected: Drill) {
        remember(Recent("drill", selected.maker, selected.code))
        drillStack.add(selected)
        stack.add(Screen.DRILL)
    }

    var horn by mutableStateOf(Horn.EMPTY)
        private set
    val hornForm = HornForm()
    private val hornStack = mutableStateListOf<HornTool>()
    val hornTool get() = hornStack.lastOrNull()

    fun openHorn(tool: HornTool) {
        remember(Recent("horn", "Horn", tool.code))
        hornStack.add(tool)
        stack.add(Screen.HORN_TOOL)
    }

    var parts by mutableStateOf(Parts.EMPTY)
        private set
    var partsQuery by mutableStateOf("")
    var threading by mutableStateOf(ThreadData.EMPTY)
        private set
    var drilling by mutableStateOf(DrillCutting.EMPTY)
        private set
    var hss by mutableStateOf(HssData.EMPTY)
    var endmills by mutableStateOf(Endmills.EMPTY)
    var millCutters by mutableStateOf(MillCutters.EMPTY)
        private set
    var hssDiameter by mutableStateOf("")
    var hssVariant by mutableStateOf(0)
    var hssMaterial by mutableStateOf("")
    var grooving by mutableStateOf(Grooving.EMPTY)
        private set
    var grooveQuery by mutableStateOf("")
    var grooveOperation by mutableStateOf(GrooveOperation.PARTING)
    var grooveGrade by mutableStateOf("")
    var grooveMaterial by mutableStateOf(0)
    var grooveDiameter by mutableStateOf("")
    private val grooveStack = mutableStateListOf<GrooveTool>()
    val grooveTool get() = grooveStack.lastOrNull()

    fun openGroove(tool: GrooveTool) {
        remember(Recent("groove", tool.maker, tool.code))
        grooveStack.add(tool)
        stack.add(Screen.GROOVING_TOOL)
    }

    /** Ostatnio wybrana grupa materiału na ekranie wiertła. */
    var drillGroup by mutableStateOf(Material.P)

    fun searchParts(query: String) {
        partsQuery = query
        if (screen != Screen.PARTS) open(Screen.PARTS)
    }

    private val notePrefs = app.getSharedPreferences("moje_narzedzia", Context.MODE_PRIVATE)
    private val noteBook = NoteBook(
        read = { notePrefs.getString("lista", null) },
        write = { notePrefs.edit().putString("lista", it).apply() },
    )
    var notes by mutableStateOf(noteBook.all())
        private set
    private var topic: Topic? = null

    fun saveNote(entry: MyTool) {
        noteBook.save(entry)
        notes = noteBook.all()
    }

    fun deleteNote(entry: MyTool) {
        noteBook.delete(entry)
        notes = noteBook.all()
    }

    fun clearChat() {
        chat.clear()
        topic = null
        lastQuestion = null
    }

    // DeepSeek: opcjonalne tłumaczenie swobodnych zdań na polecenia asystenta.
    private val aiKeys: TokenStore = SecretStore(app, "deepseek")
    var hasAiKey by mutableStateOf(settings.getBoolean("ai_klucz", false))
        private set
    var aiWhenLost by mutableStateOf(settings.getBoolean("ai_auto", true))
        private set
    var aiBusy by mutableStateOf(false)
        private set
    var aiMessage by mutableStateOf<String?>(null)
        private set
    private var lastQuestion: String? = null

    /** Testy podstawiają tu własnego tłumacza zamiast sieci. */
    var interpreter: (String) -> Interpreter = { DeepSeekClient(it) }

    fun saveAiKey(key: String) {
        val clean = key.trim()
        if (!AI_KEY.matches(clean)) {
            aiMessage = "To nie wygląda na klucz API."
            return
        }
        try {
            aiKeys.write(clean)
        } catch (e: Exception) {
            Log.w("AI", "Nie można zapisać klucza", e)
            aiMessage = "Nie udało się bezpiecznie zapisać klucza na tym telefonie."
            return
        }
        hasAiKey = true
        settings.edit().putBoolean("ai_klucz", true).apply()
        aiMessage = "Klucz zapisany. Sprawdzi się przy pierwszym pytaniu."
    }

    fun removeAiKey() {
        aiKeys.write(null)
        hasAiKey = false
        aiMessage = null
        settings.edit().putBoolean("ai_klucz", false).apply()
    }

    fun switchAiWhenLost(on: Boolean) {
        aiWhenLost = on
        settings.edit().putBoolean("ai_auto", on).apply()
    }

    private fun knowledge() = Knowledge(drills, catalog, materials, horn, notes, parts, threading, hss, grooving, cards, speeds, endmills, millCutters)

    /** [fallback] to zwykła odpowiedź asystenta, pokazywana gdy AI nie pomoże. */
    fun askAi(asked: String, previous: String? = lastQuestion, fallback: Reply? = null) {
        if (aiBusy) return
        aiBusy = true
        say(asked, Reply("Pytam DeepSeek…"))
        val place = chat.lastIndex
        val context = previous.takeIf { it != asked }
        viewModelScope.launch {
            val reply = try {
                val result = withContext(Dispatchers.IO) {
                    val key = aiKeys.read() ?: throw IOException("Brak klucza API – zapisz go ponownie")
                    interpreter(key).interpret(asked, context)
                }
                val command = result.command
                if (command == null) {
                    fallback ?: Reply(
                        "DeepSeek nie potrafi zamienić tego na pytanie do danych aplikacji. ${result.reason}".trim(),
                        understood = false,
                    )
                } else {
                    val answer = Assistant.answer(command, knowledge(), topic)
                    if (answer.understood) {
                        topic = answer.topic
                        lastQuestion = command
                    }
                    val added = AiCommand.addedNumbers(command, asked, context)
                    val warning = if (added.isEmpty()) "" else
                        "\n⚠ Sprawdź liczby: ${added.joinToString(", ")} (nie były w pytaniu zapisane cyframi)."
                    answer.copy(text = "AI zrozumiała to jako: „$command”$warning\n\n${answer.text}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AI", "Zapytanie nieudane", e)
                val reason = if (e is UnknownHostException || e is ConnectException || e is SocketTimeoutException) {
                    "brak połączenia z internetem"
                } else {
                    e.message
                }
                val note = "Nie udało się zapytać AI: $reason."
                fallback?.let { it.copy(text = "$note\n\n${it.text}") } ?: Reply(note, understood = false)
            }
            if (place < chat.size) chat[place] = asked to reply
            aiBusy = false
        }
    }

    var question by mutableStateOf("")
    val chat = mutableStateListOf<Pair<String, Reply>>()

    fun ask() {
        val asked = question.trim()
        if (asked.isEmpty() || catalogLoading) return
        val reply = Assistant.answer(asked, knowledge(), topic)
        question = ""
        val previous = lastQuestion
        if (reply.understood) {
            topic = reply.topic
            lastQuestion = asked
        }
        if ((!reply.understood || reply.incomplete) && hasAiKey && aiWhenLost && !aiBusy) {
            askAi(asked, previous, fallback = reply.takeIf { it.incomplete })
            return
        }
        val offerAi = hasAiKey && !Assistant.changesMemory(asked)
        say(asked, if (offerAi) reply.copy(links = reply.links + Link.AskAi(asked)) else reply)
    }

    private fun say(asked: String, reply: Reply) {
        chat.add(asked to reply)
        if (chat.size > 30) chat.removeAt(0)
    }

    fun follow(link: Link) {
        when (link) {
            is Link.AskAi -> askAi(link.question)
            is Link.SaveNote -> {
                saveNote(link.entry)
                say("Zapis", Reply("✔ Zapamiętane: ${link.entry.text}"))
            }
            is Link.DeleteNote -> {
                deleteNote(link.entry)
                say("Zapis", Reply("Usunięte: ${link.entry.text}"))
            }
            is Link.ToParts -> searchParts(link.query)
            is Link.ToHss -> {
                hssDiameter = link.diameter.pl()
                link.material?.let { name ->
                    hssMaterial = name
                    hss.variants.firstOrNull()?.materials?.firstOrNull { it.name == name }
                        ?.let { m -> Material.entries.firstOrNull { it.code == m.iso }?.let { drillGroup = it } }
                    hssVariant = 0
                }
                open(Screen.HSS)
            }
            is Link.ToDrill -> openDrill(link.drill)
            is Link.ToGroove -> openGroove(link.tool)
            is Link.ToHorn -> openHorn(link.tool)
            is Link.ToItem -> openItem(link.item)
            is Link.ToDecoder -> decode(link.code)
            is Link.ToMaterial -> {
                materialQuery = link.query
                open(Screen.MATERIALS)
            }
        }
    }

    var materialQuery by mutableStateOf("")
    var catalogLoading by mutableStateOf(true)
        private set
    var catalogMessage by mutableStateOf<String?>(null)
        private set
    var catalogQuery by mutableStateOf("")
    private val items = mutableStateListOf<CatalogItem>()
    val item get() = items.lastOrNull()

    fun openItem(selected: CatalogItem) {
        remember(Recent("item", selected.maker, selected.code))
        items.add(selected)
        stack.add(Screen.ITEM)
    }

    fun searchCatalog(query: String) {
        catalogQuery = query
        open(Screen.CATALOG)
    }

    /** Wszystkie zapisane pliki; uszkodzone są pomijane. */
    private fun loadData(): List<DataFile> = catalogDir.listFiles { f -> f.extension == "json" }.orEmpty()
        .sortedBy { it.name }
        .mapNotNull { file ->
            try {
                DataFile.parse(file.readText())
            } catch (e: Exception) {
                Log.w("Katalog", "Pomijam uszkodzony plik ${file.name}", e)
                null
            }
        }

    /** Używane tylko przez wersję testową. */
    var onDataLoaded: () -> Unit = {}

    private fun show(files: List<DataFile>) {
        catalog = files.fold(Catalog.EMPTY) { all, f -> all + f.catalog }
        speeds = files.fold(Speeds.EMPTY) { all, f -> all + f.speeds }
        materials = files.fold(Materials.EMPTY) { all, f -> all + f.materials }
        breakers = files.fold(Breakers.EMPTY) { all, f -> all + f.breakers }
        drills = files.fold(Drills.EMPTY) { all, f -> all + f.drills }
        horn = files.fold(Horn.EMPTY) { all, f -> all + f.horn }
        parts = files.fold(Parts.EMPTY) { all, f -> all + f.parts }
        threading = files.fold(ThreadData.EMPTY) { all, f -> all + f.threading }
        drilling = files.fold(DrillCutting.EMPTY) { all, f -> all + f.drilling }
        hss = files.fold(HssData.EMPTY) { all, f -> all + f.hss }
        endmills = files.fold(Endmills.EMPTY) { all, f -> all + f.endmills }
        millCutters = files.fold(MillCutters.EMPTY) { all, f -> all + f.millCutters }
        grooving = files.fold(Grooving.EMPTY) { all, f -> all + f.grooving }
        cards = files.fold(MaterialCards.EMPTY) { all, f -> all + f.cards }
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
                        val data = DataFile.parse(text)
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

    // Automatyczne pobieranie z prywatnego repozytorium.
    private val tokens: TokenStore = SecretStore(app)
    private val syncMemory = PrefsSyncMemory(app)
    var hasToken by mutableStateOf(false)
        private set
    var syncing by mutableStateOf(false)
        private set
    var syncMessage by mutableStateOf<String?>(null)
        private set

    /** Zapisuje token i od razu pobiera dane. */
    fun saveToken(token: String) {
        val clean = token.trim()
        if (!TOKEN.matches(clean)) {
            syncMessage = "To nie wygląda na token GitHuba."
            return
        }
        try {
            tokens.write(clean)
        } catch (e: Exception) {
            Log.w("Dane", "Nie można zapisać tokena", e)
            syncMessage = "Nie udało się bezpiecznie zapisać tokena na tym telefonie."
            return
        }
        hasToken = true
        syncData()
    }

    fun removeToken() {
        tokens.write(null)
        hasToken = false
        syncMessage = null
    }

    fun syncData() {
        if (syncing) return
        viewModelScope.launch { sync() }
    }

    private suspend fun sync() {
        val token = withContext(Dispatchers.IO) { tokens.read() }
        hasToken = token != null
        if (token == null) return
        syncing = true
        syncMessage = "Sprawdzam, czy są nowe dane…"
        try {
            val result = withContext(Dispatchers.IO) {
                dataLock.withLock { DataSync(GitHubData(BuildConfig.DATA_REPO, token), catalogDir, syncMemory).run() }
            }
            if (result.downloaded + result.removed > 0) show(withContext(Dispatchers.IO) { loadData() })
            syncMessage = when {
                result.failed.isNotEmpty() -> "Nie pobrano: " + result.failed.joinToString("; ")
                result.downloaded + result.removed > 0 -> "Zaktualizowano dane (pobrane pliki: ${result.downloaded})."
                else -> "Dane są aktualne."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Dane", "Pobieranie nieudane", e)
            val reason = if (e is UnknownHostException || e is ConnectException || e is SocketTimeoutException) {
                "brak połączenia z internetem"
            } else {
                e.message
            }
            syncMessage = "Nie sprawdzono danych: $reason. Działam na zapisanych."
        } finally {
            syncing = false
        }
    }

    fun clearCatalog() {
        syncMemory.entries = emptyMap()
        catalogDir.deleteRecursively()
        catalog = Catalog.EMPTY
        speeds = Speeds.EMPTY
        materials = Materials.EMPTY
        cards = MaterialCards.EMPTY
        breakers = Breakers.EMPTY
        drills = Drills.EMPTY
        drillStack.clear()
        horn = Horn.EMPTY
        hornStack.clear()
        parts = Parts.EMPTY
        threading = ThreadData.EMPTY
        drilling = DrillCutting.EMPTY
        hss = HssData.EMPTY
        endmills = Endmills.EMPTY
        millCutters = MillCutters.EMPTY
        grooving = Grooving.EMPTY
        grooveStack.clear()
        items.clear()
    }

    init {
        viewModelScope.launch {
            show(withContext(Dispatchers.IO) { loadData() })
            catalogLoading = false
            // Przy każdym uruchomieniu: najpierw zapisane dane, potem nowsze ze źródła.
            sync()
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

    var homeLayout by mutableStateOf(savedLayout())
        private set

    var machineMode by mutableStateOf(MachineMode.saved(settings.getString("tryb", null)))
        private set

    fun switchMode(mode: MachineMode) {
        machineMode = mode
        settings.edit().putString("tryb", mode.name).apply()
        homeGroups = orderedGroups()
    }

    // Formularz frezowania.
    var millGroup by mutableStateOf(Material.M)
    var millSteel by mutableStateOf("")
    var millDiameter by mutableStateOf("")
    var millFlutes by mutableStateOf<Int?>(null)
    var millStage by mutableStateOf<String?>(null)

    /** Odpowiedź asystenta dla wybranych ustawień frezowania; ta sama logika co w rozmowie. */
    fun millingReply(): Reply? {
        val material = when (millGroup) {
            Material.P -> "stali"
            Material.M -> "nierdzewki $millSteel"
            Material.K -> "żeliwa"
            Material.N -> "aluminium"
            Material.S -> "tytanu"
            Material.H -> "stali hartowanej"
            else -> return null
        }
        val query = "frez do $material" + (parsePositive(millDiameter)?.let { " fi ${it.pl()}" }.orEmpty()) +
            (millFlutes?.let { " $it pióra" }.orEmpty()) + (millStage?.let { " $it" }.orEmpty())
        return Assistant.answer(query, knowledge())
    }

    private fun savedLayout(): HomeLayout {
        // Od 0.21.0 domyślne są rozwijane grupy: raz porzucamy wybór z czasu próbowania układów.
        if (!settings.getBoolean("uklad_grupy_domyslne", false)) {
            settings.edit().remove("uklad").putBoolean("uklad_grupy_domyslne", true).apply()
        }
        return HomeLayout.saved(settings.getString("uklad", null))
    }

    /** Wybrana zakładka dolnego paska i rozwinięte grupy; apka pamięta je po ponownym uruchomieniu. */
    private var tab by mutableStateOf(settings.getInt("zakladka", 0))
    var homeTab: Int
        get() = tab
        set(value) {
            tab = value
            settings.edit().putInt("zakladka", value).apply()
        }
    var openGroups by mutableStateOf(settings.getStringSet("grupy", null).orEmpty().toSet())
        private set

    fun switchLayout(layout: HomeLayout) {
        homeLayout = layout
        settings.edit().putString("uklad", layout.name).apply()
    }

    fun toggleGroup(title: String) {
        openGroups = if (title in openGroups) openGroups - title else openGroups + title
        settings.edit().putStringSet("grupy", openGroups).apply()
    }

    /** Wybór z menu zaczyna od nowa, żeby „Wstecz” prowadziło prosto na ekran główny. */
    fun openFromMenu(screen: Screen) {
        stack.removeRange(1, stack.size)
        items.clear()
        drillStack.clear()
        hornStack.clear()
        grooveStack.clear()
        if (screen != Screen.HOME) open(screen)
    }

    private val stack = mutableStateListOf(Screen.HOME)
    val screen get() = stack.last()
    val canGoBack get() = stack.size > 1

    // -------------------------------------------------------- pamięć używania

    var usage by mutableStateOf(Usage.decode(settings.getString("uzycie", null)))
        private set
    private var recent by mutableStateOf(Recent.decode(settings.getString("ostatnie", null)))
    var quickAccess by mutableStateOf(settings.getBoolean("szybki_dostep", false))
        private set
    var sortGroups by mutableStateOf(settings.getBoolean("grupy_wg_uzycia", false))
        private set
    var startOnLast by mutableStateOf(settings.getBoolean("start_od_ostatniej", false))
        private set

    /** Kolejność grup ustalana przy starcie, żeby nie przeskakiwały w trakcie pracy. */
    var homeGroups by mutableStateOf(orderedGroups())
        private set

    private fun orderedGroups(): List<HomeGroup> {
        val groups = homeGroupsFor(machineMode)
        return if (sortGroups) usage.order(groups) { group -> group.entries.map { it.screen.name } } else groups
    }

    /** Historia powstaje dopiero, gdy któraś z opcji pamięci jest włączona. */
    private val remembers get() = quickAccess || sortGroups || startOnLast

    private fun track(screen: Screen) {
        if (!remembers) return
        if (HOME_GROUPS.none { group -> group.entries.any { it.screen == screen } } && screen != Screen.ASSISTANT) return
        settings.edit().putString("ostatnia_funkcja", screen.name).apply()
        // Asystent ma stałe miejsce na górze, więc nie zajmuje kafla.
        if (screen == Screen.ASSISTANT) return
        usage = usage.used(screen.name)
        settings.edit().putString("uzycie", usage.encode()).apply()
    }

    private fun remember(item: Recent) {
        if (!remembers) return
        recent = Recent.push(recent, item)
        settings.edit().putString("ostatnie", Recent.encode(recent)).apply()
    }

    /** Materiał, którego kartę oglądano. */
    fun rememberMaterial(card: MaterialCard) = remember(Recent("material", "", card.aliases.first()))

    fun frequentEntries(): List<HomeEntry> {
        val all = homeGroupsFor(machineMode).flatMap { it.entries }
        return usage.quick.mapNotNull { name -> all.firstOrNull { it.screen.name == name } }
    }

    /** Tylko to, co nadal jest w wczytanych danych. */
    fun recentLinks(): List<RecentLink> = recent.mapNotNull { r ->
        when (r.type) {
            "item" -> (catalog.inserts + catalog.holders).firstOrNull { it.maker == r.maker && it.code == r.code }
                ?.let { RecentLink(Screen.CATALOG, "${r.code}  (${r.maker})") { openItem(it) } }
            "drill" -> drills.items.firstOrNull { it.maker == r.maker && it.code == r.code }
                ?.let { RecentLink(Screen.DRILLS, "${r.code}  (${r.maker})") { openDrill(it) } }
            "groove" -> (grooving.inserts + grooving.holders).firstOrNull { it.maker == r.maker && it.code == r.code }
                ?.let { RecentLink(Screen.GROOVING, "${r.code}  (${r.maker})") { openGroove(it) } }
            "horn" -> horn.tools.firstOrNull { it.code == r.code }
                ?.let { RecentLink(Screen.HORN, "${r.code}  (Horn)") { openHorn(it) } }
            "material" -> cards.cards.firstOrNull { r.code in it.aliases }?.let { card ->
                RecentLink(Screen.MATERIALS, card.name) {
                    materialQuery = r.code
                    open(Screen.MATERIALS)
                }
            }
            else -> null
        }
    }

    fun switchQuickAccess(on: Boolean) {
        quickAccess = on
        settings.edit().putBoolean("szybki_dostep", on).apply()
    }

    fun switchSortGroups(on: Boolean) {
        sortGroups = on
        settings.edit().putBoolean("grupy_wg_uzycia", on).apply()
        homeGroups = orderedGroups()
    }

    fun switchStartOnLast(on: Boolean) {
        startOnLast = on
        settings.edit().putBoolean("start_od_ostatniej", on).apply()
    }

    fun clearHistory() {
        usage = Usage()
        recent = emptyList()
        settings.edit().remove("uzycie").remove("ostatnie").remove("ostatnia_funkcja").apply()
        homeGroups = orderedGroups()
    }

    init {
        // „Wstecz” z przywróconej funkcji prowadzi na ekran główny.
        val last = settings.getString("ostatnia_funkcja", null)
        if (startOnLast) Screen.entries.firstOrNull { it.name == last }?.let { stack.add(it) }
    }

    var turning by mutableStateOf(TurningForm())
        private set
    var thread by mutableStateOf(ThreadForm())
        private set
    var decoderText by mutableStateOf("")
    var matchText by mutableStateOf("")

    fun open(screen: Screen) {
        track(screen)
        if (screen == Screen.TURNING) turning = TurningForm()
        if (screen == Screen.THREAD) thread = ThreadForm()
        if (screen == Screen.SCANNER) scan.clear()
        stack.add(screen)
    }

    /** Kreator toczenia z materiałem wybranym z listy; pytanie o materiał jest wtedy pomijane. */
    fun startTurning(entry: MaterialEntry) {
        open(Screen.TURNING)
        turning.material = entry.material
        turning.preset = entry
    }

    /** Cofa pytanie w kreatorze albo wraca na poprzedni ekran. */
    fun back() {
        when {
            screen == Screen.TURNING && turning.step > 0 -> turning.previous()
            screen == Screen.THREAD && thread.step > 0 -> thread.step--
            canGoBack -> when (stack.removeAt(stack.lastIndex)) {
                Screen.ITEM -> items.removeLastOrNull()
                Screen.DRILL -> drillStack.removeLastOrNull()
                Screen.HORN_TOOL -> hornStack.removeLastOrNull()
                Screen.GROOVING_TOOL -> grooveStack.removeLastOrNull()
                else -> Unit
            }
        }
    }
}

private val TOKEN = Regex("[A-Za-z0-9_]{20,255}")

private val AI_KEY = Regex("[A-Za-z0-9_-]{16,200}")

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
