package pl.narzedziownik.cnc.domain

import org.json.JSONObject
import kotlin.math.abs

enum class DrillKind(val title: String) {
    SOLID("Pełny węglik"),
    HEAD_BODY("Korpus na wymienną głowicę"),
    INSERT_BODY("Korpus na płytki"),
    HEAD("Głowica"),
    INSERT("Płytka do wiertła"),
}

data class Drill(
    val maker: String,
    val catalog: String,
    val kind: DrillKind,
    val code: String,
    val family: String,
    val page: Int,
    /** Numer strony wydrukowany w katalogu; po nim głowice i płytki wskazują pasujące korpusy. */
    val printedPage: Int?,
    /** Średnica (dla korpusu najmniejsza). */
    val diameter: Double?,
    val maxDiameter: Double?,
    /** Użyteczna głębokość wiercenia [mm]. */
    val depth: Double?,
    val seat: String,
    val referenceTool: String,
    val coolant: Boolean?,
    val grades: List<String>,
    val toolPages: Set<Int>,
    val facts: List<Pair<String, String>>,
    /** Zastrzeżenie o pochodzeniu danych; puste, gdy pochodzą wprost z katalogu. */
    val caution: String = "",
)

data class DrillQuery(
    val kind: DrillKind,
    val diameter: Double,
    val minDepth: Double? = null,
    val coolant: Boolean? = null,
)

class Drills(val items: List<Drill>) {
    val isEmpty get() = items.isEmpty()

    /** Najbliższa średnica pierwsza, potem najkrótsze wiertło spełniające warunki. */
    fun find(query: DrillQuery): List<Drill> = items.filter {
        it.kind == query.kind && covers(it, query.diameter) &&
            (query.minDepth == null || (it.depth ?: 0.0) >= query.minDepth - 1e-6) &&
            (query.coolant == null || it.coolant == query.coolant)
    }.sortedWith(compareBy({ abs(it.diameter!! - query.diameter) }, { it.depth ?: Double.MAX_VALUE }, { it.code }))

    private fun covers(drill: Drill, wanted: Double): Boolean {
        val low = drill.diameter ?: return false
        val high = drill.maxDiameter
        // Korpus obejmuje zakres średnic; wiertło pełne i głowica mają jedną.
        return if (high != null) wanted >= low - 1e-6 && wanted <= high + 1e-6 else abs(low - wanted) < 0.005
    }

    /** Średnice dostępne w pobliżu, gdy dokładnej brak. */
    fun nearbyDiameters(query: DrillQuery): List<Double> =
        items.filter { it.kind == query.kind }.mapNotNull { it.diameter }
            .filter { abs(it - query.diameter) <= 0.5 }.distinct().sortedBy { abs(it - query.diameter) }.take(8).sorted()

    fun search(text: String): List<Drill> {
        val q = Catalog.normalize(text)
        if (q.length < 3) return emptyList()
        return items.filter { q in Catalog.normalize(it.code) }.sortedBy { !Catalog.normalize(it.code).startsWith(q) }
    }

    /** Głowice albo płytki do korpusu; korpusy do głowicy albo płytki. Źródłem są odsyłacze w katalogu. */
    fun matching(drill: Drill): List<Drill> = items.filter { other ->
        when (drill.kind) {
            DrillKind.HEAD_BODY -> other.kind == DrillKind.HEAD && fits(drill, other)
            DrillKind.INSERT_BODY -> other.kind == DrillKind.INSERT && fits(drill, other)
            DrillKind.HEAD -> other.kind == DrillKind.HEAD_BODY && fits(other, drill)
            DrillKind.INSERT -> other.kind == DrillKind.INSERT_BODY && fits(other, drill)
            DrillKind.SOLID -> false
        }
    }.sortedWith(compareBy({ it.diameter ?: 0.0 }, { it.code }))

    private fun fits(body: Drill, part: Drill): Boolean {
        if (body.maker != part.maker || body.printedPage !in part.toolPages) return false
        if (part.kind == DrillKind.HEAD) {
            // Ten sam rozmiar gniazda i średnica głowicy w zakresie korpusu.
            val size = part.diameter ?: return false
            return sameSeat(body.seat, part.seat) && size >= (body.diameter ?: 0.0) - 1e-6 &&
                size <= (body.maxDiameter ?: Double.MAX_VALUE) + 1e-6
        }
        val wanted = insertSize(body.referenceTool)
        return wanted.length >= 2 && insertSize(part.code).startsWith(wanted)
    }

    private fun sameSeat(a: String, b: String): Boolean {
        val x = a.toDoubleOrNull()
        val y = b.toDoubleOrNull()
        return if (x != null && y != null) x == y else a.isNotEmpty() && a == b
    }

    operator fun plus(other: Drills) = Drills(items + other.items)

    companion object {
        val EMPTY = Drills(emptyList())

        /** Cyfry rozmiaru płytki, np. „SOMT 09T306-DT” -> „09T306”. */
        fun insertSize(code: String): String =
            Regex("""^[A-Z]{4}\s*([0-9][0-9T]*)""").find(code.trim())?.groupValues?.get(1).orEmpty()

        fun isDrillFile(root: JSONObject) = root.optString("kind") == "drills"

        private val FACTS = listOf(
            "DC" to "Średnica [mm]", "DCN" to "Średnica od [mm]", "DCX" to "Średnica do [mm]",
            "LU" to "Głębokość wiercenia [mm]", "OAL" to "Długość całkowita [mm]", "LCF" to "Długość rowka [mm]",
            "LS" to "Długość chwytu [mm]", "DCONMS" to "Średnica chwytu [mm]", "SIG" to "Kąt wierzchołkowy [°]",
            "SSC" to "Rozmiar gniazda", "IC" to "Okrąg wpisany [mm]", "S" to "Grubość [mm]",
            "RE" to "Promień naroża [mm]", "MIID" to "Wzorcowa głowica/płytka",
            "XMAX" to "Maks. przestawienie promieniowe [mm]", "DCMAX" to "Maks. średnica z przestawieniem [mm]",
            "FEED" to "Posuw wg katalogu [mm/obr]", "VC" to "Vc wg katalogu [m/min]",
        )

        /** Czyta plik z programów *_wiertla.py w tools/ekstrakcja. */
        fun parse(root: JSONObject): Drills {
            val maker = root.getString("maker")
            val source = root.getString("source")
            val items = root.getJSONArray("items")
            return Drills(
                (0 until items.length()).map { i ->
                    val r = items.getJSONObject(i)
                    val type = r.getString("type")
                    val seat = r.optString("SSC")
                    val kind = when (type) {
                        "solid" -> DrillKind.SOLID
                        "head" -> DrillKind.HEAD
                        "insert" -> DrillKind.INSERT
                        "body" -> if (seat.isNotEmpty()) DrillKind.HEAD_BODY else DrillKind.INSERT_BODY
                        else -> throw org.json.JSONException("Nieznany rodzaj: $type")
                    }
                    fun number(vararg keys: String) =
                        keys.firstNotNullOfOrNull { r.optString(it).toDoubleOrNull() }
                    fun <T> list(key: String, get: (org.json.JSONArray, Int) -> T): List<T> =
                        r.optJSONArray(key)?.let { a -> (0 until a.length()).map { get(a, it) } }.orEmpty()
                    Drill(
                        maker, source, kind, r.getString("code"), r.optString("family"), r.getInt("page"),
                        if (r.isNull("printed")) null else r.getInt("printed"),
                        diameter = if (kind == DrillKind.INSERT) null else number("DC", "DCN"),
                        maxDiameter = if (kind == DrillKind.HEAD_BODY || kind == DrillKind.INSERT_BODY) number("DCX") else null,
                        depth = number("LU"), seat = seat, referenceTool = r.optString("MIID"),
                        coolant = if (r.has("coolant")) r.getBoolean("coolant") else null,
                        grades = list("grades") { a, j -> a.getString(j) },
                        toolPages = list("tool_pages") { a, j -> a.getInt(j) }.toSet(),
                        facts = FACTS.mapNotNull { (key, label) ->
                            r.optString(key).takeIf { it.isNotEmpty() }?.let { label to it.replace('.', ',') }
                        },
                        caution = r.optString("caution"),
                    )
                },
            )
        }
    }
}
