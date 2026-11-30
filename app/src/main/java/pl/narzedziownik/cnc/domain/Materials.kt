package pl.narzedziownik.cnc.domain

import org.json.JSONObject

/** Jeden wiersz listy zamienników: oznaczenia z różnych norm i grupa materiałowa wg katalogu. */
data class MaterialEntry(
    val group: String,
    /** Pary (norma, oznaczenie) w kolejności z katalogu. */
    val names: List<Pair<String, String>>,
    val maker: String,
    val page: Int,
) {
    /** Grupa główna używana przez kreator. N5 i N6 to tworzywa i kompozyty. */
    val material: Material
        get() = if (group == "N5" || group == "N6") Material.PLASTIC
        else Material.entries.first { it.code == group.take(1) }

    val title: String
        get() = listOf("Nr mat.", "DIN", "EN", "AISI").mapNotNull { key -> names.firstOrNull { it.first == key }?.second }
            .take(2).joinToString("  ·  ").ifEmpty { names.first().second }
}

class Materials(val entries: List<MaterialEntry>, private val descriptions: Map<String, String>) {
    val isEmpty get() = entries.isEmpty()

    /** Opis grupy z katalogu: skład, wytrzymałość, twardość. */
    fun description(group: String): String = descriptions[group].orEmpty()

    /** Najpierw dokładne trafienia, potem oznaczenia zawierające wpisany tekst. */
    fun search(query: String): List<MaterialEntry> {
        val q = normalize(query)
        if (q.length < 2) return emptyList()
        return entries.mapNotNull { entry ->
            val values = entry.names.map { normalize(it.second) }
            val rank = when {
                values.any { it == q } -> 0
                values.any { it.startsWith(q) } -> 1
                values.any { q in it } -> 2
                else -> return@mapNotNull null
            }
            rank to entry
        }.sortedBy { it.first }.map { it.second }.distinct()
    }

    operator fun plus(other: Materials) = Materials(entries + other.entries, descriptions + other.descriptions)

    companion object {
        val EMPTY = Materials(emptyList(), emptyMap())

        private val COLUMNS = listOf(
            "number" to "Nr mat.", "DIN" to "DIN", "EN" to "EN", "AISI" to "AISI", "UNS" to "UNS", "BTS" to "BS",
            "JIS" to "JIS", "AFNOR" to "AFNOR", "UNI" to "UNI", "SIS" to "SIS", "SAE" to "SAE", "ASTM" to "ASTM",
            "reference" to "Oznaczenie producenta",
        )
        private val GROUP = Regex("[PMKNSH][0-9]")

        fun normalize(text: String) = text.uppercase().filterNot { it.isWhitespace() || it in "-™®" }.replace(',', '.')
            // „INCONEL alloy 625” i „Inconel 625” to to samo.
            .replace("ALLOY", "")

        fun isMaterialFile(root: JSONObject) = root.optString("kind") == "materials"

        /** Czyta plik z tools/ekstrakcja/materialy.py. Rzuca wyjątek dla błędnych danych. */
        fun parse(root: JSONObject): Materials {
            val maker = root.getString("maker")
            val rows = root.getJSONArray("rows")
            val entries = (0 until rows.length()).mapNotNull { i ->
                val row = rows.getJSONObject(i)
                val group = row.getString("group")
                if (!GROUP.matches(group)) throw org.json.JSONException("Nieznana grupa: $group")
                val names = COLUMNS.mapNotNull { (key, label) ->
                    row.optString(key).takeIf { it.isNotBlank() }?.let { label to it }
                }
                if (names.isEmpty()) null else MaterialEntry(group, names, maker, row.getInt("page"))
            }
            val groups = root.optJSONObject("groups")
            val descriptions = groups?.keys()?.asSequence()?.associateWith { groups.getString(it) }.orEmpty()
            return Materials(entries, descriptions)
        }
    }
}
