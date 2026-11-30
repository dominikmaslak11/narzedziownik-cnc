package pl.narzedziownik.cnc.domain

import org.json.JSONObject

/** Zalecany zakres posuwu i głębokości skrawania dla łamacza wióra z katalogu. */
data class Breaker(
    val maker: String,
    val catalog: String,
    /** Zapis katalogowy, np. „MG-MN”: tolerancja i mocowanie płytki oraz geometria. */
    val style: String,
    val note: String,
    val operation: String,
    val positive: Boolean,
    val materials: Set<String>,
    val feed: Range,
    val depth: Range,
    /** Liczby w tabeli nie zgadzają się z rysunkiem obok nich w katalogu. */
    val chartMismatch: Boolean,
    val page: Int,
) {
    val stage: Stage
        get() = when {
            "roughing" in operation -> Stage.ROUGH
            "medium" in operation -> Stage.MEDIUM
            else -> Stage.FINISH
        }
    val wiper get() = "wiper" in operation

    /** Posuw na start: środek zakresu (katalog zaleca środkowe 60%). */
    val startFeed get() = feed.at(0.5)

    /** Zastrzeżenia dotyczące konkretnej płytki; zakresy z katalogu obejmują wszystkie rozmiary. */
    fun cautions(insert: Insert?): List<String> = buildList {
        if (chartMismatch) add("W katalogu rysunek nie zgadza się z tymi liczbami. Sprawdź stronę $page i pudełko płytki.")
        val edge = insert?.edgeLength
        if (edge != null && depth.max > edge * 0.5) {
            add("Zakres ap obejmuje wszystkie rozmiary. Przy krawędzi ${edge.pl()} mm nie bierz więcej niż ok. ${(edge * 0.5).pl(1)} mm.")
        }
        val radius = insert?.radiusMm
        if (radius != null && radius > 0 && startFeed > radius * 0.5) {
            add("Przy promieniu ${radius.pl()} mm posuw nie powinien przekraczać ok. ${(radius * 0.5).pl()} mm/obr.")
        }
    }
}

class Breakers(val rows: List<Breaker>) {
    val isEmpty get() = rows.isEmpty()

    /** Łamacze dla materiału i rodzaju płytki; najpierw te do wybranej obróbki, wipery na końcu. */
    fun suggest(material: Material, stage: Stage, positive: Boolean): List<Breaker> {
        val code = if (material == Material.PLASTIC) "N" else material.code
        return rows.filter { code in it.materials && it.positive == positive && it.stage == stage }
            .sortedBy { it.wiper }
    }

    /** Łamacze pasujące do zapisu płytki Kennametal, np. CNMG 120408 MN. */
    fun forInsert(insert: Insert): List<Breaker> {
        val geometry = insert.suffix.trim().uppercase()
        if (geometry.isEmpty()) return emptyList()
        val style = "${insert.tolerance}${insert.fixing}-$geometry"
        return rows.filter { it.style.trimStart('.') == style }
    }

    operator fun plus(other: Breakers) = Breakers(rows + other.rows)

    companion object {
        val EMPTY = Breakers(emptyList())

        fun isBreakerFile(root: JSONObject) = root.optString("kind") == "chipbreakers"

        /** Czyta plik z tools/ekstrakcja/lamacze.py. Rzuca wyjątek dla błędnych zakresów. */
        fun parse(root: JSONObject): Breakers {
            val maker = root.getString("maker")
            val source = root.getString("source")
            val rows = root.getJSONArray("rows")
            return Breakers(
                (0 until rows.length()).map { i ->
                    val r = rows.getJSONObject(i)
                    fun range(key: String): Range {
                        val range = Range(r.getDouble("${key}_min"), r.getDouble("${key}_max"))
                        if (!(range.min > 0 && range.min < range.max && range.max < 100)) {
                            throw org.json.JSONException("Błędny zakres w wierszu ${i + 1}")
                        }
                        return range
                    }
                    val materials = r.getJSONArray("materials")
                    Breaker(
                        maker, source, r.getString("style"), r.optString("note"), r.optString("operation"),
                        positive = "Screw" in r.optString("family"),
                        materials = (0 until materials.length()).map { materials.getString(it) }.toSet(),
                        feed = range("f"), depth = range("ap"),
                        chartMismatch = r.has("chart_mismatch"), page = r.getInt("page"),
                    )
                },
            )
        }
    }
}
