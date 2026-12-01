package pl.narzedziownik.cnc.domain

import org.json.JSONArray
import org.json.JSONObject

/** Stan dostawy materiału i grupy z katalogów narzędzi (producent -> numer grupy), które mu odpowiadają. */
data class MaterialState(
    val title: String,
    val hardness: String,
    val strength: String,
    val note: String,
    /** Pusta mapa = nie wolno podawać parametrów. */
    val groups: Map<String, String>,
)

/** Karta materiału sprawdzona w źródłach: skład, stany, wskazówki i skąd to wiadomo. */
data class MaterialCard(
    val name: String,
    val iso: String,
    val aliases: List<String>,
    val summary: String,
    /** Pary (norma, oznaczenie). */
    val names: List<Pair<String, String>>,
    val composition: List<Pair<String, String>>,
    val compositionNote: String,
    /** Skąd przyporządkowanie do grup narzędziowych. */
    val assigned: String,
    val states: List<MaterialState>,
    val tips: List<String>,
    /** Pary (tytuł, adres). */
    val sources: List<Pair<String, String>>,
)

class MaterialCards(val cards: List<MaterialCard>) {
    val isEmpty get() = cards.isEmpty()

    /** Karty, których któreś oznaczenie zawiera wpisany tekst. */
    fun search(query: String): List<MaterialCard> {
        val q = key(query)
        if (q.length < 3) return emptyList()
        return cards.filter { card -> card.aliases.any { q in key(it) } }
    }

    /** Karta, której całe oznaczenie pada w zdaniu, np. „dziś toczę 35 NCD 16”. */
    fun findIn(message: String): MaterialCard? {
        val words = message.split(Regex("""[\s?!;:()"„”]+""")).map { it.trim('.', ',') }.filter { it.isNotEmpty() }
        // Oznaczenie bywa pisane z odstępami, więc sklejamy do czterech sąsiednich słów.
        val phrases = words.indices.flatMap { from ->
            (from until minOf(from + 4, words.size)).map { to -> key(words.subList(from, to + 1).joinToString("")) }
        }.toSet()
        return cards.firstOrNull { card -> card.aliases.any { key(it) in phrases } }
    }

    operator fun plus(other: MaterialCards) = MaterialCards(cards + other.cards)

    companion object {
        val EMPTY = MaterialCards(emptyList())

        fun key(text: String) = text.uppercase().replace(',', '.').filter { it.isLetterOrDigit() || it == '.' }

        fun isCardFile(root: JSONObject) = root.optString("kind") == "material-cards"

        fun parse(root: JSONObject): MaterialCards {
            fun <T> JSONArray.map(build: (JSONArray, Int) -> T) = (0 until length()).map { build(this, it) }
            fun JSONObject.strings(name: String) = getJSONArray(name).map { a, i -> a.getString(i) }
            fun JSONObject.pairs(name: String) =
                getJSONArray(name).map { a, i -> a.getJSONArray(i).let { it.getString(0) to it.getString(1) } }
            return MaterialCards(
                root.getJSONArray("cards").map { a, i ->
                    val c = a.getJSONObject(i)
                    val card = MaterialCard(
                        c.getString("name"), c.getString("iso"), c.strings("aliases"), c.getString("summary"),
                        c.pairs("names"), c.pairs("composition"), c.getString("compositionNote"), c.getString("assigned"),
                        c.getJSONArray("states").map { states, n ->
                            val s = states.getJSONObject(n)
                            val groups = s.getJSONObject("groups")
                            MaterialState(
                                s.getString("title"), s.getString("hardness"), s.getString("strength"), s.getString("note"),
                                groups.keys().asSequence().sortedDescending().associateWith { groups.getString(it) },
                            )
                        },
                        c.strings("tips"), c.pairs("sources"),
                    )
                    // Karta bez źródła nie jest „sprawdzona”.
                    if (card.aliases.isEmpty() || card.states.isEmpty() || card.sources.isEmpty()) {
                        throw org.json.JSONException("Niepełna karta: ${card.name}")
                    }
                    card
                },
            )
        }
    }
}
