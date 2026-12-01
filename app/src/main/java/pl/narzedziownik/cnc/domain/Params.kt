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

data class DiameterFeed(val from: Double, val to: Double, val feed: Range)

data class DrillMaterial(val number: Int, val iso: String, val name: String, val vc: Range, val feeds: List<DiameterFeed>)

data class DrillTable(
    val maker: String,
    val source: String,
    val title: String,
    val page: Int,
    /** Rodziny wierteł (początek opisu w katalogu), których dotyczy tabela. */
    val families: Regex,
    val materials: List<DrillMaterial>,
    val notes: List<String>,
)

/** Parametry wybrane dla konkretnej średnicy. */
data class DrillAdvice(val table: DrillTable, val rows: List<Pair<DrillMaterial, Range>>)

class DrillCutting(val tables: List<DrillTable>) {
    val isEmpty get() = tables.isEmpty()

    /** Tylko wiertła pełne z rodzin, dla których tabela obowiązuje, i w zakresie jej średnic. */
    fun adviceFor(drill: Drill): DrillAdvice? {
        if (drill.kind != DrillKind.SOLID) return null
        val diameter = drill.diameter ?: return null
        for (table in tables) {
            if (table.maker != drill.maker || !table.families.containsMatchIn(drill.family)) continue
            val rows = table.materials.mapNotNull { material ->
                // Zakresy w katalogu mają przerwy co 0,1 mm (np. 3–5 i 5,1–8).
                material.feeds.firstOrNull { diameter >= it.from - 0.001 && diameter < it.to + 0.0999 }
                    ?.let { material to it.feed }
            }
            if (rows.isNotEmpty()) return DrillAdvice(table, rows)
        }
        return null
    }

    operator fun plus(other: DrillCutting) = DrillCutting(tables + other.tables)

    companion object {
        val EMPTY = DrillCutting(emptyList())

        fun isDrillingFile(root: JSONObject) = root.optString("kind") == "drilling"

        /** Czyta plik z tools/ekstrakcja/wiercenie.py. */
        fun parse(root: JSONObject): DrillCutting {
            val maker = root.getString("maker")
            val source = root.getString("source")
            return DrillCutting(
                root.getJSONArray("tables").records().map { t ->
                    DrillTable(
                        maker, source, t.getString("title"), t.getInt("page"), Regex(t.getString("families")),
                        t.getJSONArray("materials").records().map { m ->
                            DrillMaterial(
                                m.getInt("no"), m.getString("iso"), m.getString("name"), m.getJSONArray("vc").range(),
                                m.getJSONArray("feeds").records().map {
                                    DiameterFeed(it.getDouble("from"), it.getDouble("to"), Range(it.getDouble("min"), it.getDouble("max")))
                                },
                            )
                        },
                        t.getJSONArray("notes").map { a, i -> a.getString(i) },
                    )
                },
            )
        }
    }
}
