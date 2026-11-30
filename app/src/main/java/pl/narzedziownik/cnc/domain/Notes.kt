package pl.narzedziownik.cnc.domain

import org.json.JSONArray
import org.json.JSONObject

/** Wiedza użytkownika z hali: jakie narzędzie i co do niego pasuje. [kind] to np. „płytka”. */
data class MyTool(val tool: String, val kind: String, val part: String) {
    val text get() = "$tool → ${if (kind.isEmpty()) "" else "$kind "}$part"

    /** Czy pytanie wymienia to narzędzie albo część. */
    fun mentionedIn(question: String): Boolean {
        val haystack = key(question)
        return listOf(tool, part).any { value ->
            val needle = key(value)
            if (needle.length < 4) return@any false
            // „TCAP 2” nie może pasować do pytania o „TCAP 22”.
            Regex(Regex.escape(needle) + if (needle.last().isDigit()) "(?![0-9])" else "").containsMatchIn(haystack)
        }
    }

    companion object {
        fun key(text: String) = Assistant.plain(text).filter { it.isLetterOrDigit() }
    }
}

/** Trwała lista zapisów; [read] i [write] przechowują całość jako tekst JSON. */
class NoteBook(private val read: () -> String?, private val write: (String) -> Unit) {

    /** Najnowsze na początku. */
    fun all(): List<MyTool> {
        val array = try {
            JSONArray(read() ?: return emptyList())
        } catch (e: org.json.JSONException) {
            return emptyList()
        }
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            MyTool(o.optString("tool"), o.optString("kind"), o.optString("part"))
                .takeIf { it.tool.isNotEmpty() && it.part.isNotEmpty() }
        }
    }

    /** Ten sam typ części dla tego samego narzędzia zastępuje poprzedni zapis. */
    fun save(entry: MyTool) = store(listOf(entry) + all().filterNot { same(it, entry) })

    fun delete(entry: MyTool) = store(all().filterNot { it == entry })

    private fun same(a: MyTool, b: MyTool) = MyTool.key(a.tool) == MyTool.key(b.tool) && a.kind == b.kind

    private fun store(entries: List<MyTool>) {
        val array = JSONArray()
        entries.forEach { array.put(JSONObject().put("tool", it.tool).put("kind", it.kind).put("part", it.part)) }
        write(array.toString())
    }
}
