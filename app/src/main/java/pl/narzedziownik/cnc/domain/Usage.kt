package pl.narzedziownik.cnc.domain

import org.json.JSONArray
import org.json.JSONObject

/**
 * Jak często otwierane są funkcje. Starsze użycia stopniowo tracą wagę, a kafle szybkiego dostępu
 * trzymają swoje miejsca: nowa funkcja wypiera najsłabszą dopiero, gdy wyraźnie ją wyprzedza.
 */
data class Usage(val scores: Map<String, Double> = emptyMap(), val quick: List<String> = emptyList()) {
    fun used(key: String): Usage {
        val next = scores.mapValues { it.value * FADE }.toMutableMap()
        next[key] = (next[key] ?: 0.0) + 1
        fun score(name: String) = next[name] ?: 0.0
        val places = quick.toMutableList()
        val outside = next.keys.filter { it !in places && score(it) >= ENOUGH }.sortedByDescending { score(it) }
        for (candidate in outside) {
            if (places.size < PLACES) {
                places.add(candidate)
            } else {
                val weakest = places.minBy { score(it) }
                if (score(candidate) > score(weakest) * MARGIN) places[places.indexOf(weakest)] = candidate
            }
        }
        return Usage(next, places)
    }

    /** Grupy od najczęściej używanej; przy remisie zostaje zwykła kolejność. */
    fun <T> order(groups: List<T>, keys: (T) -> List<String>): List<T> =
        groups.sortedByDescending { group -> keys(group).sumOf { scores[it] ?: 0.0 } }

    fun encode(): String = JSONObject().put("scores", JSONObject(scores)).put("quick", JSONArray(quick)).toString()

    companion object {
        const val PLACES = 4
        private const val FADE = 0.97
        /** Funkcja trafia na kafle mniej więcej po drugim użyciu. */
        private const val ENOUGH = 1.9
        private const val MARGIN = 1.25

        /** Uszkodzony zapis oznacza po prostu pustą historię. */
        fun decode(text: String?): Usage = try {
            val root = JSONObject(text.orEmpty())
            val scores = root.getJSONObject("scores")
            val quick = root.getJSONArray("quick")
            Usage(
                scores.keys().asSequence().associateWith { scores.getDouble(it) },
                (0 until quick.length()).map { quick.getString(it) },
            )
        } catch (e: org.json.JSONException) {
            Usage()
        }
    }
}

/** Ostatnio otwierana rzecz: płytka, oprawka, wiertło albo materiał. */
data class Recent(val type: String, val maker: String, val code: String) {
    companion object {
        const val LIMIT = 6

        /** Nowy wpis na początek, bez powtórzeń. */
        fun push(list: List<Recent>, item: Recent) = (listOf(item) + list.filter { it != item }).take(LIMIT)

        fun encode(list: List<Recent>): String =
            JSONArray(list.map { JSONArray(listOf(it.type, it.maker, it.code)) }).toString()

        fun decode(text: String?): List<Recent> = try {
            val array = JSONArray(text.orEmpty())
            (0 until array.length()).map { i ->
                array.getJSONArray(i).let { Recent(it.getString(0), it.getString(1), it.getString(2)) }
            }
        } catch (e: org.json.JSONException) {
            emptyList()
        }
    }
}
