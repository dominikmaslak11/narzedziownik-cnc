package pl.narzedziownik.cnc.domain

import org.json.JSONArray
import org.json.JSONObject

data class HssMaterial(val iso: String, val name: String, val vc: Double, val column: Int)

data class HssVariant(val name: String, val materials: List<HssMaterial>)

/** Posuw dla wiersza tabeli; [tableDiameter] to średnica, z której go wzięto. */
data class HssFeed(val tableDiameter: Double, val feed: Double)

/** Karta parametrów wierteł krętych HSS: prędkość z materiału, posuw z kolumny i średnicy. */
class HssData(val source: String, val feeds: List<Pair<Double, List<Double>>>, val variants: List<HssVariant>) {
    val isEmpty get() = feeds.isEmpty() || variants.isEmpty()

    val diameters get() = if (feeds.isEmpty()) null else feeds.first().first..feeds.last().first

    /**
     * Dla średnicy między wierszami tabeli bierzemy mniejszy wiersz – posuw wychodzi ostrożniejszy.
     * Poza zakresem tabeli nic nie podajemy.
     */
    fun feed(diameter: Double, column: Int): HssFeed? {
        val range = diameters ?: return null
        if (diameter < range.start || diameter > range.endInclusive) return null
        val (d, values) = feeds.last { it.first <= diameter + 1e-9 }
        return values.getOrNull(column - 1)?.let { HssFeed(d, it) }
    }

    operator fun plus(other: HssData) = if (other.isEmpty) this else other

    companion object {
        val EMPTY = HssData("", emptyList(), emptyList())

        fun isHssFile(root: JSONObject) = root.optString("kind") == "hss"

        /** Czyta plik z tools/ekstrakcja/hss.py. */
        fun parse(root: JSONObject): HssData {
            fun <T> JSONArray.map(build: (JSONArray, Int) -> T) = (0 until length()).map { build(this, it) }
            return HssData(
                "${root.getString("maker")} – ${root.getString("source")}",
                root.getJSONArray("feeds").map { a, i ->
                    val row = a.getJSONObject(i)
                    row.getDouble("d") to row.getJSONArray("f").map { f, j -> f.getDouble(j) }
                }.sortedBy { it.first },
                root.getJSONArray("variants").map { a, i ->
                    val v = a.getJSONObject(i)
                    HssVariant(
                        v.getString("name"),
                        v.getJSONArray("rows").map { r, j ->
                            val m = r.getJSONObject(j)
                            HssMaterial(m.getString("iso"), m.getString("name"), m.getDouble("vc"), m.getInt("column"))
                        },
                    )
                },
            )
        }
    }
}
