package pl.narzedziownik.cnc.domain

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

private fun <T> JSONArray.map(build: (JSONArray, Int) -> T): List<T> = (0 until length()).map { build(this, it) }

private fun JSONArray.records() = map { a, i -> a.getJSONObject(i) }

private fun JSONArray.range() = Range(getDouble(0), getDouble(1))

/** Dosuwy kolejnych przejść noża z tabeli katalogu (promieniowo, mm). */
data class Infeed(
    val standard: String,
    /** „ext”, „int” albo „both”. */
    val side: String,
    /** Skok w mm dla gwintów metrycznych, zwoje na cal dla calowych. */
    val pitch: Double,
    val total: Double,
    val passes: List<Double>,
    val page: Int,
    /** Niespójność tabeli w katalogu; takich dosuwów nie pokazujemy. */
    val caution: String,
)

data class ThreadSpeed(val iso: String, val material: String, val grades: List<Pair<String, Range>>, val page: Int)

class ThreadData(val source: String, val infeed: List<Infeed>, val speeds: List<ThreadSpeed>) {
    val isEmpty get() = infeed.isEmpty() && speeds.isEmpty()

    /** Tabela dla gwintu z kreatora. Dla rurowych G katalog nie ma tabeli – nic nie podstawiamy. */
    fun infeedFor(thread: ThreadSpec, internal: Boolean): Infeed? {
        val (standard, pitch) = when (thread.standard) {
            ThreadStandard.M, ThreadStandard.MF -> "M" to thread.pitch
            ThreadStandard.UNC, ThreadStandard.UNF -> "UN" to (thread.tpi?.toDouble() ?: return null)
            ThreadStandard.G -> return null
        }
        val side = if (internal) "int" else "ext"
        return infeed.firstOrNull { it.standard == standard && it.side == side && abs(it.pitch - pitch) < 1e-3 }
    }

    fun speedsFor(material: Material) = speeds.filter { it.iso == material.code }

    operator fun plus(other: ThreadData) =
        ThreadData(other.source.ifEmpty { source }, infeed + other.infeed, speeds + other.speeds)

    companion object {
        val EMPTY = ThreadData("", emptyList(), emptyList())

        fun isThreadingFile(root: JSONObject) = root.optString("kind") == "threading"

        /** Czyta plik z tools/ekstrakcja/gwinty.py. */
        fun parse(root: JSONObject): ThreadData {
            val maker = root.getString("maker")
            return ThreadData(
                "$maker – ${root.getString("source")}",
                root.getJSONArray("infeed").records().map { r ->
                    Infeed(
                        r.getString("standard"), r.getString("side"), r.getString("pitch").toDouble(), r.getDouble("total"),
                        r.getJSONArray("passes").map { a, i -> a.getDouble(i) }, r.getInt("page"), r.optString("caution"),
                    )
                },
                root.getJSONArray("speeds").records().map { r ->
                    val grades = r.getJSONObject("grades")
                    ThreadSpeed(
                        r.getString("iso"), r.getString("material"),
                        grades.keys().asSequence().sorted().map { it to grades.getJSONArray(it).range() }.toList(), r.getInt("page"),
                    )
                },
            )
        }
    }
}

/** Posuw dla zakresu średnic; [start] to wartość zalecana, gdy katalog ją wyróżnia. */
data class DiameterFeed(val from: Double, val to: Double, val feed: Range, val start: Double? = null)

/** Posuw zależny od rozmiaru płytki i łamacza wióra. */
data class InsertFeed(val sizes: Set<String>, val chipformer: String, val feed: Range)

data class DrillMaterial(
    val number: Int,
    val iso: String,
    val name: String,
    val vc: Range,
    val feeds: List<DiameterFeed> = emptyList(),
    val vcStart: Double? = null,
    /** Prędkości dla innych gatunków płytek, z opisem. */
    val otherSpeeds: List<Pair<String, Range>> = emptyList(),
    val insertFeeds: List<InsertFeed> = emptyList(),
)

data class DrillTable(
    val maker: String,
    val source: String,
    val title: String,
    val page: Int,
    /** Rodziny wierteł (początek opisu w katalogu), których dotyczy tabela. */
    val families: Regex,
    val materials: List<DrillMaterial>,
    val notes: List<String>,
    val kind: DrillKind = DrillKind.SOLID,
    /** Dla głowic i wierteł na płytki: wzorzec oznaczenia. */
    val codes: Regex? = null,
    /** Czego dotyczy główna prędkość, np. gatunku płytki. */
    val speedLabel: String = "",
)

data class FeedChoice(val chipformer: String, val feed: Range, val start: Double)

/** Parametry wybrane dla konkretnego wiertła. */
data class DrillAdvice(val table: DrillTable, val rows: List<Pair<DrillMaterial, List<FeedChoice>>>)

class DrillCutting(val tables: List<DrillTable>) {
    val isEmpty get() = tables.isEmpty()

    /** Tylko narzędzia, dla których tabela obowiązuje: rodzaj, rodzina lub oznaczenie i rozmiar. */
    fun adviceFor(drill: Drill): DrillAdvice? {
        for (table in tables) {
            if (table.maker != drill.maker || table.kind != drill.kind) continue
            if (!(table.codes?.containsMatchIn(drill.code) ?: table.families.containsMatchIn(drill.family))) continue
            val rows = table.materials.mapNotNull { material ->
                choices(material, drill).takeIf { it.isNotEmpty() }?.let { material to it }
            }
            if (rows.isNotEmpty()) return DrillAdvice(table, rows)
        }
        return null
    }

    private fun choices(material: DrillMaterial, drill: Drill): List<FeedChoice> {
        if (drill.kind == DrillKind.INSERT_BODY) {
            val size = INSERT_SIZE.find(drill.code)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() } ?: return emptyList()
            return material.insertFeeds.filter { size in it.sizes }.map { FeedChoice(it.chipformer, it.feed, it.feed.at(0.5)) }
        }
        val diameter = drill.diameter ?: return emptyList()
        // Zakresy w katalogu mają przerwy co 0,1 mm (np. 3–5 i 5,1–8).
        val row = material.feeds.firstOrNull { diameter >= it.from - 0.001 && diameter < it.to + 0.0999 } ?: return emptyList()
        return listOf(FeedChoice("", row.feed, row.start ?: row.feed.at(0.5)))
    }

    operator fun plus(other: DrillCutting) = DrillCutting(tables + other.tables)

    companion object {
        val EMPTY = DrillCutting(emptyList())

        /** Rozmiar w oznaczeniu: płytki wiertła DR (DR120-024-16-04-2D-N -> 04) albo średnica T-Cap (TCAP 25R… -> 25). */
        private val INSERT_SIZE = Regex("""^(?:DR\d{3}-\d{3}-\d{2}-(\d{2})-|TCAP (\d\d))""")

        fun isDrillingFile(root: JSONObject) = root.optString("kind").let { it == "drilling" || it == "drilling-tools" }

        /** Czyta pliki z tools/ekstrakcja/wiercenie.py. */
        fun parse(root: JSONObject): DrillCutting {
            val maker = root.getString("maker")
            val source = root.getString("source")
            return DrillCutting(
                root.getJSONArray("tables").records().map { t ->
                    val kind = when (t.optString("kind")) {
                        "" -> DrillKind.SOLID
                        "head" -> DrillKind.HEAD
                        "inserts" -> DrillKind.INSERT_BODY
                        else -> throw org.json.JSONException("Nieznany rodzaj tabeli")
                    }
                    DrillTable(
                        maker, source, t.getString("title"), t.getInt("page"), Regex(t.getString("families")),
                        t.getJSONArray("materials").records().map { m -> material(m, kind) },
                        t.getJSONArray("notes").map { a, i -> a.getString(i) }, kind,
                        t.optString("codes").takeIf { it.isNotEmpty() }?.let(::Regex), t.optString("vcLabel"),
                    )
                },
            )
        }

        private fun material(m: JSONObject, kind: DrillKind): DrillMaterial {
            val feeds = m.getJSONArray("feeds").records()
            val inserts = kind == DrillKind.INSERT_BODY
            return DrillMaterial(
                m.getInt("no"), m.getString("iso"), m.getString("name"), m.getJSONArray("vc").range(),
                feeds = if (inserts) emptyList() else feeds.map {
                    DiameterFeed(
                        it.getDouble("from"), it.getDouble("to"), Range(it.getDouble("min"), it.getDouble("max")),
                        if (it.has("start")) it.getDouble("start") else null,
                    )
                },
                vcStart = if (m.has("vcStart")) m.getDouble("vcStart") else null,
                otherSpeeds = m.optJSONArray("vcExtra")?.records()?.map { it.getString("label") to it.getJSONArray("vc").range() }
                    .orEmpty(),
                insertFeeds = if (!inserts) emptyList() else feeds.map { f ->
                    val sizes = f.getJSONArray("sizes")
                    InsertFeed(
                        sizes.map { a, i -> a.getString(i) }.toSet(), f.getString("label"),
                        Range(f.getDouble("min"), f.getDouble("max")),
                    )
                },
            )
        }
    }
}
