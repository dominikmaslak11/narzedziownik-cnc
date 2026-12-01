package pl.narzedziownik.cnc.domain

import org.json.JSONObject

/** Jedna część mocująca, np. śruba płytki albo klucz; [code] to oznaczenie do zamówienia. */
data class Part(val role: String, val code: String)

/** Części przypisane w katalogu do jednego noża, oprawki albo wiertła. */
data class PartsEntry(
    val maker: String,
    val catalog: String,
    val tool: String,
    val page: Int,
    /** Płytka podana w katalogu przy tym narzędziu; może być pusta. */
    val insert: String,
    val parts: List<Part>,
)

class Parts(val entries: List<PartsEntry>) {
    val isEmpty get() = entries.isEmpty()

    private val byTool by lazy { entries.groupBy { it.maker to normalize(it.tool) } }

    fun forTool(maker: String, code: String): List<PartsEntry> = byTool[maker to normalize(code)].orEmpty()

    /** Narzędzia, których cecha zawiera wpisany tekst; zaczynające się od niego idą pierwsze. */
    fun searchTools(query: String): List<PartsEntry> {
        val q = normalize(query)
        if (q.length < 3) return emptyList()
        return entries.filter { q in normalize(it.tool) }.sortedBy { !normalize(it.tool).startsWith(q) }
    }

    /**
     * Narzędzia używające części o tym oznaczeniu. Najpierw dokładne dopasowanie; gdy go brak,
     * oznaczenia zaczynające się od wpisanego tekstu.
     */
    fun usedBy(code: String): List<PartsEntry> {
        val q = normalize(code)
        if (q.length < 3) return emptyList()
        val exact = entries.filter { entry -> entry.parts.any { normalize(it.code) == q } }
        if (exact.isNotEmpty() || q.length < 4) return exact
        return entries.filter { entry -> entry.parts.any { normalize(it.code).startsWith(q) } }
    }

    operator fun plus(other: Parts) = Parts(entries + other.entries)

    companion object {
        val EMPTY = Parts(emptyList())

        fun normalize(code: String) = code.uppercase().filter { it.isLetterOrDigit() }

        fun isPartsFile(root: JSONObject) = root.optString("kind") == "parts"

        /** Czyta plik z tools/ekstrakcja/czesci.py. */
        fun parse(root: JSONObject): Parts {
            val maker = root.getString("maker")
            val items = root.getJSONArray("items")
            return Parts(
                (0 until items.length()).map { i ->
                    val item = items.getJSONObject(i)
                    val parts = item.getJSONArray("parts")
                    PartsEntry(
                        maker, item.optString("catalog"), item.getString("tool"), item.getInt("page"), item.optString("insert"),
                        (0 until parts.length()).map { j ->
                            parts.getJSONArray(j).let { Part(it.getString(0), it.getString(1)) }
                        },
                    )
                },
            )
        }
    }
}
