package pl.narzedziownik.cnc.domain

import org.json.JSONArray
import org.json.JSONObject

/** Zapamiętane kody. [read] i [write] przechowują całość jako tekst JSON. */
class CodeBook(private val read: () -> String?, private val write: (String) -> Unit) {

    /** Najnowsze na początku. Uszkodzone wpisy są pomijane. */
    fun all(): List<KnownCode> {
        val array = try {
            JSONArray(read() ?: return emptyList())
        } catch (e: org.json.JSONException) {
            return emptyList()
        }
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val key = o.optString("key")
            if (key.isEmpty()) return@mapNotNull null
            KnownCode(
                key = key,
                designation = o.optString("designation"),
                maker = Maker.entries.firstOrNull { it.name == o.optString("maker") } ?: Maker.OTHER,
                note = o.optString("note"),
            )
        }
    }

    fun find(key: String) = all().firstOrNull { it.key == key }

    fun save(code: KnownCode) = store(listOf(code) + all().filter { it.key != code.key })

    fun delete(key: String) = store(all().filter { it.key != key })

    private fun store(codes: List<KnownCode>) {
        val array = JSONArray()
        codes.forEach {
            array.put(
                JSONObject().put("key", it.key).put("designation", it.designation)
                    .put("maker", it.maker.name).put("note", it.note),
            )
        }
        write(array.toString())
    }
}
