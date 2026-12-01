package pl.narzedziownik.cnc.domain

import org.json.JSONArray
import org.json.JSONObject

/** Rodzaj obróbki, dla którego katalog ma osobną tabelę prędkości. */
enum class GrooveOperation(val id: String, val title: String) {
    PARTING("parting", "Odcinanie"),
    GROOVING("grooving", "Rowki i toczenie"),
    FACE("face", "Rowki czołowe i wewnętrzne"),
}

sealed interface GrooveTool {
    val maker: String
    val source: String
    val code: String
    val family: String
    val page: Int
    val dimensions: List<Pair<String, String>>
}

/** Płytka do rowków i odcinania. [feed] to posuw przy rowkowaniu i odcinaniu, [turnFeed] przy toczeniu. */
data class GrooveInsert(
    override val maker: String,
    override val source: String,
    override val code: String,
    override val family: String,
    override val page: Int,
    override val dimensions: List<Pair<String, String>>,
    val seat: String,
    val width: Double?,
    val grades: List<String>,
    val operations: List<GrooveOperation>,
    val feed: Range?,
    val turnFeed: Range?,
    val depthOfCut: Range?,
) : GrooveTool

/** Listwa, oprawka albo wytaczak; przyjmuje płytki o podanych gniazdach i rodzinach. */
data class GrooveHolder(
    override val maker: String,
    override val source: String,
    override val code: String,
    override val family: String,
    override val page: Int,
    override val dimensions: List<Pair<String, String>>,
    val seats: Set<String>,
    val inserts: Set<String>,
) : GrooveTool {
    fun takes(insert: GrooveInsert) = insert.maker == maker && insert.seat in seats && insert.family in inserts
}

data class GrooveMaterial(val number: Int, val iso: String, val name: String, val speeds: Map<String, Range>)

data class GrooveSpeeds(val maker: String, val operation: GrooveOperation, val pages: List<Int>, val materials: List<GrooveMaterial>)

class Grooving(val inserts: List<GrooveInsert>, val holders: List<GrooveHolder>, val speeds: List<GrooveSpeeds>) {
    val isEmpty get() = inserts.isEmpty() && holders.isEmpty()

    fun holdersFor(insert: GrooveInsert) = holders.filter { it.takes(insert) }

    fun insertsFor(holder: GrooveHolder) = inserts.filter { holder.takes(it) }

    fun <T : GrooveTool> search(items: List<T>, query: String): List<T> {
        val q = normalize(query)
        if (q.length < 2) return emptyList()
        // Najpierw dokładne oznaczenie, potem zaczynające się od wpisanego tekstu.
        return items.filter { q in normalize(it.code) }
            .sortedBy { val code = normalize(it.code); if (code == q) 0 else if (code.startsWith(q)) 1 else 2 }
    }

    /** Tabele prędkości dla płytki, tylko z gatunkami, które ta płytka ma. */
    fun speedsFor(insert: GrooveInsert, operation: GrooveOperation): GrooveSpeeds? {
        if (operation !in insert.operations) return null
        val table = speeds.firstOrNull { it.maker == insert.maker && it.operation == operation } ?: return null
        val materials = table.materials.mapNotNull { m ->
            val mine = m.speeds.filterKeys { it in insert.grades }
            if (mine.isEmpty()) null else m.copy(speeds = mine)
        }
        return if (materials.isEmpty()) null else table.copy(materials = materials)
    }

    operator fun plus(other: Grooving) =
        Grooving(inserts + other.inserts, holders + other.holders, speeds + other.speeds)

    companion object {
        val EMPTY = Grooving(emptyList(), emptyList(), emptyList())

        fun normalize(code: String) = code.uppercase().filter { it.isLetterOrDigit() || it == '.' }

        fun isGroovingFile(root: JSONObject) = root.optString("kind") == "grooving"

        private val DIMENSIONS = mapOf(
            "CW" to "Szerokość płytki [mm]", "RE" to "Promień naroża [mm]", "BW" to "Szerokość korpusu płytki [mm]",
            "INSL" to "Długość płytki [mm]", "PSIR" to "Kąt skosu krawędzi [°]", "CDX" to "Maks. głębokość [mm]",
            "CUTDIA" to "Maks. średnica odcinania [mm]", "H" to "Wysokość H [mm]", "HF" to "Wysokość ostrza HF [mm]",
            "H(HF)" to "Wysokość trzonka [mm]", "B" to "Szerokość trzonka [mm]", "OAL" to "Długość całkowita [mm]",
            "LH" to "Długość głowicy LH [mm]", "WF" to "Wymiar WF [mm]", "WB" to "Grubość w części roboczej [mm]",
            "D" to "Wymiar D [mm]", "DCONMS" to "Średnica chwytu [mm]", "MIN" to "Min. średnica otworu [mm]",
            "DAXIN" to "Rowek czołowy: min. średnica [mm]", "DAXX" to "Rowek czołowy: maks. średnica [mm]",
            "WB_2" to "Grubość WB 2 [mm]", "HBH" to "Wymiar HBH [mm]", "OAH" to "Wysokość całkowita [mm]",
            "LDRED" to "Długość zmniejszonej średnicy [mm]", "F" to "Wymiar F1 [mm]",
            "TDJ/C" to "Maks. średnica odcinania, TDJ i TDC [mm]", "TSJ/C" to "Maks. średnica odcinania, TSJ i TSC [mm]",
        )

        /** Czyta plik z tools/ekstrakcja/taegutec_rowki.py. */
        fun parse(root: JSONObject): Grooving {
            val maker = root.getString("maker")
            val source = root.getString("source")
            fun <T> JSONArray.map(build: (JSONArray, Int) -> T) = (0 until length()).map { build(this, it) }
            fun JSONArray.records() = map { a, i -> a.getJSONObject(i) }
            fun JSONArray.strings() = map { a, i -> a.getString(i) }
            fun JSONObject.range(key: String) = optJSONArray(key)?.let { Range(it.getDouble(0), it.getDouble(1)) }
            fun named(pairs: List<Pair<String, String>>) = pairs.map { (key, value) -> (DIMENSIONS[key] ?: key) to value }
            val inserts = root.getJSONArray("inserts").records().map { r ->
                val dims = r.getJSONObject("dims")
                GrooveInsert(
                    maker, source, r.getString("code"), r.getString("family"), r.getInt("page"),
                    named(DIMENSIONS.keys.filter { dims.has(it) }.map { it to dims.getString(it) }),
                    r.getString("seat"), if (r.isNull("width")) null else r.getDouble("width"),
                    r.getJSONArray("grades").strings(),
                    r.getJSONArray("operations").strings().map { id -> GrooveOperation.entries.first { it.id == id } },
                    r.range("feed"), r.range("turnFeed"), r.range("ap"),
                )
            }
            val holders = root.getJSONArray("holders").records().map { r ->
                GrooveHolder(
                    maker, source, r.getString("code"), r.getString("family"), r.getInt("page"),
                    r.getJSONArray("dims").map { a, i -> a.getJSONArray(i).let { it.getString(0) to it.getString(1) } }.map { (key, value) ->
                        // W tabeli oprawek „CW” to górna granica szerokości płytki (zapis „≤ 3”).
                        if (key == "CW") "Maks. szerokość płytki [mm]" to value else (DIMENSIONS[key] ?: key) to value
                    },
                    r.getString("seat").split(',').toSet(), r.getJSONArray("inserts").strings().toSet(),
                )
            }
            val speeds = root.getJSONArray("speeds").records().map { t ->
                val operation = GrooveOperation.entries.first { it.id == t.getString("operation") }
                GrooveSpeeds(
                    maker, operation, t.getJSONArray("pages").map { a, i -> a.getInt(i) },
                    t.getJSONArray("materials").records().map { m ->
                        val vc = m.getJSONObject("vc")
                        GrooveMaterial(
                            m.getInt("no"), m.getString("iso"), m.getString("name"),
                            vc.keys().asSequence().sorted().associateWith { grade ->
                                val range = Range(vc.getJSONArray(grade).getDouble(0), vc.getJSONArray(grade).getDouble(1))
                                if (range.min <= 0 || range.min >= range.max) throw org.json.JSONException("Błędna prędkość")
                                range
                            },
                        )
                    },
                )
            }
            return Grooving(inserts, holders, speeds)
        }
    }
}
