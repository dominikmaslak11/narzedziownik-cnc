package pl.narzedziownik.cnc.domain

import org.json.JSONArray
import org.json.JSONObject

data class Grade(val iso: String, val name: String, val firstChoice: Boolean)

/** Rekord z katalogu producenta; [page] to numer strony pliku PDF. */
sealed interface CatalogItem {
    val maker: String
    val catalog: String
    val code: String
    val family: String
    val page: Int
    val size: String
    val dimensions: List<Pair<String, String>>
}

data class CatalogHolder(
    override val maker: String,
    override val catalog: String,
    override val code: String,
    override val family: String,
    override val page: Int,
    override val size: String,
    override val dimensions: List<Pair<String, String>>,
    /** Płytka wzorcowa podana w katalogu przy tej oprawce. */
    val referenceInsert: String,
) : CatalogItem

data class CatalogInsert(
    override val maker: String,
    override val catalog: String,
    override val code: String,
    override val family: String,
    override val page: Int,
    override val size: String,
    override val dimensions: List<Pair<String, String>>,
    val grades: List<Grade>,
) : CatalogItem

class Catalog(val holders: List<CatalogHolder>, val inserts: List<CatalogInsert>) {
    val isEmpty get() = holders.isEmpty() && inserts.isEmpty()

    private val decoded: Map<String, Insert?> by lazy {
        inserts.associate { it.code to Decoder.decode(it.code) as? Insert }
    }

    fun searchHolders(query: String) = search(holders, query)
    fun searchInserts(query: String) = search(inserts, query)

    private fun <T : CatalogItem> search(items: List<T>, query: String): List<T> {
        val q = normalize(query)
        if (q.length < 2) return emptyList()
        // Najpierw kody zaczynające się od wpisanego tekstu.
        return items.filter { q in normalize(it.code) }.sortedBy { !normalize(it.code).startsWith(q) }
    }

    fun insertsFor(holder: CatalogHolder): List<CatalogInsert> {
        val reference = Decoder.decode(holder.referenceInsert) as? Insert
        return inserts.filter {
            it.maker == holder.maker && fits(holder.referenceInsert, reference, it.code, decoded[it.code])
        }
    }

    fun holdersFor(insert: CatalogInsert): List<CatalogHolder> {
        val iso = decoded[insert.code]
        return holders.filter {
            it.maker == insert.maker &&
                fits(it.referenceInsert, Decoder.decode(it.referenceInsert) as? Insert, insert.code, iso)
        }
    }

    operator fun plus(other: Catalog) = Catalog(holders + other.holders, inserts + other.inserts)

    companion object {
        val EMPTY = Catalog(emptyList(), emptyList())

        private val DIMENSIONS = linkedMapOf(
            "LE" to "Krawędź skrawająca [mm]", "S" to "Grubość [mm]", "RE" to "Promień naroża [mm]",
            "IC" to "Okrąg wpisany [mm]", "H" to "Wysokość trzonka [mm]", "B" to "Szerokość trzonka [mm]",
            "DCONMS" to "Średnica chwytu [mm]", "DMIN" to "Min. średnica otworu [mm]", "LF" to "Długość robocza [mm]",
            "WF" to "Wymiar WF [mm]", "OHX" to "Maks. wysięg [mm]", "TQ" to "Moment dokręcenia [Nm]",
            "AP" to "Głębokość skrawania ap [mm]", "FN" to "Posuw f [mm/obr]", "HF" to "Wysokość ostrza HF [mm]",
            "LH" to "Długość głowicy LH [mm]", "LDRED" to "Długość zmniejszonej średnicy [mm]",
        )

        fun normalize(code: String) = code.uppercase().filterNot { it.isWhitespace() || it == '-' }

        /**
         * Płytka ISO pasuje, gdy ma ten sam kształt, kąt przyłożenia, rozmiar, grubość i rodzaj otworu
         * co płytka wzorcowa. Oznaczenia firmowe porównujemy po początku kodu.
         */
        fun fits(referenceCode: String, reference: Insert?, code: String, insert: Insert?): Boolean {
            if (reference == null) {
                val prefix = normalize(referenceCode)
                return prefix.length >= 4 && normalize(code).startsWith(prefix)
            }
            if (insert == null) return false
            return insert.shape == reference.shape && insert.clearance == reference.clearance &&
                insert.size == reference.size && insert.thickness == reference.thickness &&
                FIXING.getValue(insert.fixing).hole == FIXING.getValue(reference.fixing).hole
        }

        /** Czyta plik przygotowany programami z tools/ekstrakcja. Rzuca wyjątek dla obcego formatu. */
        fun parse(json: String): Catalog {
            val root = JSONObject(json)
            val maker = root.getString("maker")
            val catalog = root.getString("source")
            fun <T> JSONArray.records(build: (JSONObject) -> T) = (0 until length()).map { build(getJSONObject(it)) }
            fun JSONObject.dimensions() = DIMENSIONS.mapNotNull { (key, label) ->
                // Nagłówki typu „DMIN 1” w katalogu zaczynają się od nazwy wymiaru.
                val value = optString(key).ifEmpty { if (key == "DMIN") optString("DMIN 1 _") else "" }
                if (value.isEmpty()) null else label to value
            }
            val holders = root.getJSONArray("holders").records {
                CatalogHolder(
                    maker, catalog, it.getString("code"), it.optString("family"), it.getInt("page"),
                    it.optString("SSC"), it.dimensions(), it.getString("MIID"),
                )
            }
            val inserts = root.getJSONArray("inserts").records { record ->
                val grades = record.optJSONArray("grades")?.records {
                    Grade(it.optString("iso"), it.getString("grade"), it.optBoolean("first"))
                }.orEmpty()
                CatalogInsert(
                    maker, catalog, record.getString("code"), record.optString("family"), record.getInt("page"),
                    record.optString("SSC"), record.dimensions(), grades,
                )
            }
            return Catalog(holders, inserts)
        }
    }
}
