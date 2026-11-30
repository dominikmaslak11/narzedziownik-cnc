package pl.narzedziownik.cnc.domain

import org.json.JSONObject
import kotlin.math.abs

/** Zadanie w otworze; [operations] to nazwy obróbek z katalogu przypisane do zadania. */
enum class HornTask(val title: String, val operations: Set<String>) {
    GROOVE("Rowek w otworze", setOf("rowek wewnętrzny", "rowek wewnętrzny z fazą", "rowek wewnętrzny z pełnym promieniem")),
    RADIUS_GROOVE("Rowek z pełnym promieniem", setOf("rowek wewnętrzny z pełnym promieniem")),
    UNDERCUT(
        "Podcięcie, profil, toczenie wsteczne",
        setOf("toczenie wsteczne w otworze", "wytaczanie profilowe", "wytaczanie i fazowanie rowka", "wstępny rowek i faza"),
    ),
    BORING("Wytaczanie małych otworów", setOf("wytaczanie", "wytaczanie w pełnym materiale")),
    FACE("Rowek czołowy", setOf("rowek czołowy", "rowek czołowy przed osią", "rowek czołowy z kołnierzem")),
    THREAD("Gwint w otworze", setOf("gwint wewnętrzny")),
    CHAMFER("Fazowanie w otworze", setOf("fazowanie w otworze", "rowek wewnętrzny z fazą", "wstępny rowek i faza"));

    val usesWidth get() = this == GROOVE || this == RADIUS_GROOVE || this == FACE
}

data class HornTool(
    val isHolder: Boolean,
    val code: String,
    val system: String,
    val operations: List<String>,
    /** Rozmiary gniazd: u płytki HIS, u oprawki HWS. */
    val seats: List<String>,
    val values: Map<String, Double>,
    val facts: List<Pair<String, String>>,
    val grades: List<String>,
    val page: Int,
    val catalog: String,
) {
    val width get() = values["w"]
    val maxDepth get() = values["tmax"]
    val minBore get() = values["Dmin"] ?: values["Damin"]
    val pitch get() = values["P"]
}

data class HornQuery(
    val task: HornTask,
    val bore: Double,
    /** Szerokość rowka; dla gwintu skok. */
    val width: Double? = null,
    val depth: Double? = null,
)

class Horn(val tools: List<HornTool>) {
    val isEmpty get() = tools.isEmpty()

    private val inserts by lazy { tools.filter { !it.isHolder } }

    /** Płytki wchodzące do otworu, o żądanej szerokości i wystarczającej głębokości; sztywniejsze pierwsze. */
    fun find(query: HornQuery): List<HornTool> = candidates(query).filter { tool ->
        val wanted = query.width ?: return@filter true
        val actual = (if (query.task == HornTask.THREAD) tool.pitch else tool.width) ?: return@filter false
        // Rowki pod pierścienie mają szerokość nieco większą od nominalnej (np. 0,74 dla 0,7).
        abs(actual - wanted) < if (query.task == HornTask.THREAD) 0.001 else 0.051
    }.sortedWith(
        compareByDescending<HornTool> { it.minBore }
            .thenBy { query.width?.let { w -> abs((it.width ?: w) - w) } ?: 0.0 }
            // Przy tym samym rozmiarze częściej używane wykonanie prawe przed lewym.
            .thenBy { it.code.startsWith("L") }
            .thenBy { it.values["l2"] ?: Double.MAX_VALUE }
            .thenBy { it.maxDepth ?: Double.MAX_VALUE }
            .thenBy { it.code },
    )

    private fun candidates(query: HornQuery) = inserts.filter { tool ->
        val min = tool.minBore
        tool.operations.any { it in query.task.operations } && min != null && min <= query.bore + 1e-6 &&
            (query.depth == null || (tool.maxDepth ?: 0.0) >= query.depth - 1e-6)
    }

    /** Szerokości (albo skoki) dostępne przy pozostałych warunkach. */
    fun widths(query: HornQuery): List<Double> =
        candidates(query).mapNotNull { if (query.task == HornTask.THREAD) it.pitch else it.width }.distinct().sorted()

    /** Oprawki do płytki albo płytki do oprawki: gniazdo płytki musi być na liście gniazd oprawki. */
    fun matching(tool: HornTool): List<HornTool> = tools.filter { other ->
        other.isHolder != tool.isHolder && other.seats.any { it in tool.seats }
    }.sortedBy { it.code }

    fun search(text: String): List<HornTool> {
        val q = normalize(text)
        if (q.length < 4) return emptyList()
        return tools.filter { q in normalize(it.code) }.sortedBy { !normalize(it.code).startsWith(q) }
    }

    operator fun plus(other: Horn) = Horn(tools + other.tools)

    companion object {
        val EMPTY = Horn(emptyList())

        /** W numerach Horna kropki są częścią zapisu, ale przy wyszukiwaniu je pomijamy. */
        private fun normalize(code: String) = Catalog.normalize(code).replace(".", "")

        fun isHornFile(root: JSONObject) = root.optString("kind") == "horn"

        private val LABELS = linkedMapOf(
            "w" to "Szerokość w [mm]", "Dmin" to "Min. średnica otworu [mm]", "Damin" to "Min. średnica (czołowo) [mm]",
            "tmax" to "Maks. głębokość [mm]", "r" to "Promień r [mm]", "P" to "Skok [mm]", "TPI" to "Zwoje na cal",
            "E" to "Wymiar E [mm]", "l2" to "Wysięg l2 [mm]", "l5" to "Długość l5 [mm]", "d" to "Średnica d [mm]",
            "s" to "Wymiar s [mm]", "f" to "Wymiar f [mm]", "a" to "Wymiar a [mm]", "b" to "Wymiar b [mm]",
            "d1" to "Wymiar d1 [mm]", "d2" to "Wymiar d2 [mm]", "h" to "Wysokość h [mm]", "l1" to "Długość l1 [mm]",
            "l4" to "Wymiar l4 [mm]", "Damax" to "Maks. średnica toczenia [mm]",
        )

        /** Czyta plik z tools/ekstrakcja/horn_mini.py. */
        fun parse(root: JSONObject): Horn {
            val source = root.getString("source")
            val items = root.getJSONArray("items")
            return Horn(
                (0 until items.length()).map { i ->
                    val r = items.getJSONObject(i)
                    fun list(key: String) =
                        r.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                    val suitability = r.optJSONObject("suitability")
                    val grades = list("grades").map { grade ->
                        val marks = suitability?.optJSONObject(grade) ?: return@map grade
                        val best = "PMKNSH".filter { marks.optBoolean(it.toString()) }
                        val also = "PMKNSH".filter { marks.has(it.toString()) && !marks.optBoolean(it.toString()) }
                        grade + (if (best.isEmpty()) "" else " – zalecany: ${best.toList().joinToString(" ")}") +
                            (if (also.isEmpty()) "" else "; możliwy: ${also.toList().joinToString(" ")}")
                    }
                    val type = r.getString("type")
                    if (type != "insert" && type != "holder") throw org.json.JSONException("Nieznany rodzaj: $type")
                    HornTool(
                        isHolder = type == "holder", code = r.getString("code"), system = r.optString("system"),
                        operations = list("operations"), seats = list("seats"),
                        values = LABELS.keys.mapNotNull { key ->
                            r.optString(key).replace(',', '.').toDoubleOrNull()?.let { key to it }
                        }.toMap(),
                        facts = LABELS.mapNotNull { (key, label) ->
                            r.optString(key).takeIf { it.isNotEmpty() }?.let { label to it }
                        },
                        grades = grades, page = r.getInt("page"), catalog = source,
                    )
                },
            )
        }
    }
}
