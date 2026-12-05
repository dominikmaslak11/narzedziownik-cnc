package pl.narzedziownik.cnc.domain

import org.json.JSONArray
import org.json.JSONObject

/** Frez palcowy z katalogu. [fz] to zakres posuwu na ząb podany przy narzędziu (mm/ząb), jeśli katalog go ma. */
data class Endmill(
    val maker: String,
    val code: String,
    val family: String,
    val description: String,
    val page: Int,
    val diameter: Double,
    val shank: Double?,
    val cutLength: Double?,
    val reach: Double?,
    val length: Double?,
    val radius: Double?,
    val flutes: Int,
    val grades: List<String>,
    val fz: String?,
    /** Tabela parametrów skrawania przy serii tego freza (Morse), jeśli katalog ją podaje. */
    val table: EndmillTable? = null,
)

/**
 * Wiersz tabeli parametrów skrawania przy serii: [operation] to rodzaj obróbki (frezowanie boczne, rowek, HSM, ogólne),
 * [fz] to posuw na ząb wg pasma średnic, np. „6-8”, „10-12”, „16-” (od 16 mm wzwyż), „0-3” (do 3 mm).
 */
data class EndmillRow(val operation: String, val material: String, val iso: String, val vc: ClosedFloatingPointRange<Double>,
                      val page: Int, val fz: Map<String, ClosedFloatingPointRange<Double>>) {
    /** Posuw dla średnicy, jeśli któreś pasmo ją obejmuje (luki między pasmami, np. 8–10 mm, zostają puste). */
    fun fzFor(diameter: Double): ClosedFloatingPointRange<Double>? = fz.entries.firstOrNull { (band, _) ->
        val low = band.substringBefore('-').toDoubleOrNull() ?: return@firstOrNull false
        val high = band.substringAfter('-').toDoubleOrNull()
        diameter >= low && (high == null || diameter <= high)
    }?.value
}

/** Tabela parametrów skrawania wspólna dla serii [series] jednego producenta. */
data class EndmillTable(val maker: String, val series: List<String>, val rows: List<EndmillRow>)

/** Parametry startowe dla numeru materiału (tabela producenta); posuw jest ułamkiem średnicy. */
data class EndmillMaterial(val no: Int, val iso: String, val name: String, val vc: ClosedFloatingPointRange<Double>,
                           val fz: ClosedFloatingPointRange<Double>, val fzStart: Double)

/** Wiersz przewodnika wyboru: prędkość i posuw dla rodzaju obróbki i grupy materiałów; [fz] wg średnicy (6–8, 10–12, 16–20). */
data class EndmillGuide(val iso: String, val stage: String, val group: String, val vc: ClosedFloatingPointRange<Double>,
                        val vcCoated: ClosedFloatingPointRange<Double>?, val fz: Map<Int, ClosedFloatingPointRange<Double>>) {
    /** Czy numer materiału należy do grupy, np. „6-7” obejmuje 6 i 7. */
    fun covers(no: Int): Boolean {
        val parts = group.split('-').mapNotNull { it.toIntOrNull() }
        return parts.size == 1 && parts[0] == no || parts.size == 2 && no in parts[0]..parts[1]
    }

    /** Pasmo średnic z tabeli, do którego należy [diameter]; poniżej 6 i powyżej 20 mm tabela nie sięga. */
    fun band(diameter: Double): Int? = when {
        diameter < 6 || diameter > 20 -> null
        diameter < 10 -> 6
        diameter < 16 -> 10
        else -> 16
    }
}

/** Kolejność zalecanych frezów (1 = pierwszy wybór) dla grupy ISO i rodzaju obróbki. */
data class EndmillPriority(val iso: String, val tool: String, val rough: Int?, val semi: Int?, val finish: Int?) {
    fun rank(stage: String) = when (stage) { "rough" -> rough; "semi" -> semi; else -> finish }
}

/** Frezy palcowe z węglika wraz z parametrami z katalogu (Iscar: Solid Carbide Endmills). */
class Endmills(
    val source: String,
    val tools: List<Endmill>,
    val materials: List<EndmillMaterial>,
    val guide: List<EndmillGuide>,
    val priorities: List<EndmillPriority>,
) {
    val isEmpty get() = tools.isEmpty()

    operator fun plus(other: Endmills) = if (other.isEmpty) this else if (isEmpty) other else Endmills(
        "$source; ${other.source}", tools + other.tools, materials + other.materials, guide + other.guide, priorities + other.priorities,
    )

    /** Czy frez należy do rodziny z przewodnika, np. „EC-H4M-CF-E” → rodzina EC-H4M, „EC-E7/H7-CF” → EC-E7 i EC-H7. */
    fun belongsTo(tool: Endmill, name: String): Boolean {
        val parts = name.split('/')
        return parts.mapIndexed { i, p -> if (i == 0 || p.startsWith("EC")) p else parts[0].substringBefore('-') + "-" + p }
            .any { it.startsWith(tool.family) }
    }

    companion object {
        val EMPTY = Endmills("", emptyList(), emptyList(), emptyList(), emptyList())

        fun isEndmillFile(root: JSONObject) = root.optString("kind") == "endmills"

        /** Czyta plik z tools/ekstrakcja/iscar_frezy.py. */
        fun parse(root: JSONObject): Endmills {
            fun <T> JSONArray.map(build: (JSONObject) -> T) = (0 until length()).map { build(getJSONObject(it)) }
            fun JSONArray.pair(): ClosedFloatingPointRange<Double> = getDouble(0)..getDouble(1)
            val maker = root.getString("maker")
            val tools = root.getJSONArray("tools").map { t ->
                fun num(key: String) = if (t.has(key)) t.getDouble(key) else null
                Endmill(
                    maker, t.getString("code"), t.getString("family"), t.optString("description"), t.optInt("page"),
                    t.getDouble("DC"), num("DCONMS"), num("APMX"), num("LU"), num("OAL"), num("RE"), t.getDouble("NOF").toInt(),
                    t.optJSONArray("grades")?.let { g -> (0 until g.length()).map { g.getString(it) } }.orEmpty(),
                    t.optString("fz").ifEmpty { null },
                )
            }
            val tableGroups = root.optJSONArray("tables")?.map { g ->
                val series = g.getJSONArray("series").let { a -> (0 until a.length()).map { a.getString(it) } }
                EndmillTable(maker, series, g.getJSONArray("tables").map { r ->
                    val fz = r.getJSONObject("fz")
                    EndmillRow(r.getString("op"), r.getString("material"), r.optString("iso"), r.getJSONArray("vc").pair(), r.optInt("page"),
                        fz.keys().asSequence().associateWith { fz.getJSONArray(it).pair() })
                })
            }.orEmpty()
            val tools2 = tools.mapIndexed { i, tool ->
                val group = root.getJSONArray("tools").getJSONObject(i).let { if (it.has("table_group")) it.getInt("table_group") else null }
                if (group != null) tool.copy(table = tableGroups.getOrNull(group)) else tool
            }
            val materials = root.getJSONArray("materials").map { m ->
                EndmillMaterial(m.getInt("no"), m.getString("iso"), m.getString("name"), m.getJSONArray("vc").pair(),
                    m.getJSONArray("fz").pair(), m.getDouble("fz_start"))
            }
            val guide = root.getJSONArray("guide").map { g ->
                val fz = g.getJSONObject("fz")
                EndmillGuide(g.getString("iso"), g.getString("stage"), g.getString("group"), g.getJSONArray("vc").pair(),
                    g.optJSONArray("vc_coated")?.pair(),
                    fz.keys().asSequence().associate { it.removePrefix("fz").toInt() to fz.getJSONArray(it).pair() })
            }
            val priorities = root.getJSONArray("priorities").map { p ->
                fun rank(key: String) = if (p.isNull(key)) null else p.getInt(key)
                EndmillPriority(p.getString("iso"), p.getString("tool"), rank("rough"), rank("semi"), rank("finish"))
            }
            return Endmills("$maker – ${root.getString("source")}", tools2, materials, guide, priorities)
        }
    }
}
