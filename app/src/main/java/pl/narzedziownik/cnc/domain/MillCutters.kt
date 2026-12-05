package pl.narzedziownik.cnc.domain

import org.json.JSONObject

/** Gatunek płytki frezarskiej z grupą ISO; [first] to pierwszy wybór producenta (●), inaczej dobry wybór (○). */
data class MillGrade(val iso: String, val name: String, val first: Boolean)

/** Płytka do frezu składanego (Sandvik CoroMill): [size] to rozmiar gniazda z katalogu (kolumna SSC). */
data class MillInsert(
    val maker: String, val code: String, val family: String, val page: Int, val size: String,
    val radius: Double?, val ic: Double?, val edge: Double?, val grades: List<MillGrade>,
)

/** Korpus frezu składanego; [teeth] to liczba zębów (płytek), jeśli katalog ją podaje. */
data class MillCutter(
    val maker: String, val code: String, val family: String, val page: Int, val diameter: Double,
    val depth: Double?, val shank: Double?, val length: Double?, val teeth: Int?,
) {
    /** Numer serii z oznaczenia, np. „R390-040A32-11M” i „RA390-…” → „390”, „MS20-…” → „MS20”. */
    val series: String get() = seriesOf(code)

    /** Rozmiar płytki z końcówki oznaczenia, np. „-11M” → „11”; długie korpusy („-36L”) nie mówią o płytce, więc brak. */
    val insertSize: String? get() = code.substringAfterLast('-').takeWhile { it.isDigit() }.takeIf { it.isNotEmpty() }

    companion object {
        fun seriesOf(code: String): String {
            val head = code.substringBefore('-')
            return Regex("""^(?:R|RA|A|L)?(\d{3})[A-Z]?$""").find(head)?.groupValues?.get(1) ?: head
        }
    }
}

/** Frezy składane z płytkami z katalogu wraz z płytkami; powiązanie po serii i rozmiarze gniazda. */
class MillCutters(val source: String, val cutters: List<MillCutter>, val inserts: List<MillInsert>) {
    val isEmpty get() = cutters.isEmpty()

    operator fun plus(other: MillCutters) = if (other.isEmpty) this else if (isEmpty) other else
        MillCutters("$source; ${other.source}", cutters + other.cutters, inserts + other.inserts)

    /**
     * Płytki pasujące do korpusu. Dopasowanie wynika z nazewnictwa producenta (R390-…-11M przyjmuje płytki R390-11…);
     * dla korpusów bez rozmiaru w oznaczeniu (długie, składane) nie zgadujemy.
     */
    fun insertsFor(cutter: MillCutter): List<MillInsert> {
        val size = cutter.insertSize ?: return emptyList()
        return inserts.filter { it.maker == cutter.maker && MillCutter.seriesOf(it.code) == cutter.series && it.size.substringBefore(' ') == size }
    }

    companion object {
        val EMPTY = MillCutters("", emptyList(), emptyList())

        fun isMillCutterFile(root: JSONObject) = root.optString("kind") == "mill-cutters"

        /** Czyta plik z tools/ekstrakcja/sandvik_frezowanie.py. */
        fun parse(root: JSONObject): MillCutters {
            val maker = root.getString("maker")
            fun JSONObject.num(key: String) = optString(key).replace(',', '.').toDoubleOrNull()
            val cutters = root.getJSONArray("cutters").let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { c ->
                    MillCutter(maker, c.getString("code"), c.optString("family"), c.optInt("page"), c.getDouble("DC"),
                        c.num("APMX"), c.num("DCON"), c.num("LF"), if (c.has("teeth")) c.getInt("teeth") else null)
                }
            }
            val inserts = root.getJSONArray("inserts").let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { i ->
                    val g = i.getJSONArray("grades")
                    MillInsert(maker, i.getString("code"), i.optString("family"), i.optInt("page"), i.optString("SSC"),
                        i.num("RE"), i.num("IC"), i.num("LE"),
                        (0 until g.length()).map { g.getJSONObject(it) }.filter { !it.isNull("iso") }
                            .map { MillGrade(it.getString("iso"), it.getString("grade"), it.getBoolean("first")) })
                }
            }
            return MillCutters("$maker – ${root.getString("source")}", cutters, inserts)
        }
    }
}
