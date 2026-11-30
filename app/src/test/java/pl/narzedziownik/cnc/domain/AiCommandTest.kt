package pl.narzedziownik.cnc.domain

import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCommandTest {
    private fun response(content: String) = JSONObject()
        .put("choices", org.json.JSONArray().put(JSONObject().put("message", JSONObject().put("content", content))))
        .toString()

    @Test fun requestAsksForJsonWithoutThinking() {
        val r = JSONObject(AiCommand.request("kanałek w dwunastce", "rowek w otworze 12"))
        assertEquals("deepseek-flash", r.getString("model"))
        assertEquals("json_object", r.getJSONObject("response_format").getString("type"))
        assertEquals("disabled", r.getJSONObject("thinking").getString("type"))
        val user = r.getJSONArray("messages").getJSONObject(1).getString("content")
        assertEquals("Poprzednie pytanie: rowek w otworze 12\nPytanie: kanałek w dwunastce", user)
        // Wymóg trybu JSON: słowo „json” w poleceniu systemowym.
        assertTrue("json" in AiCommand.PROMPT)
    }

    @Test fun readsCommandOrRefusal() {
        assertEquals("gwint M20", AiCommand.parse(response("""{"command":"gwint M20"}""")).command)
        val refused = AiCommand.parse(response("""{"command":null,"reason":"to nie narzędzie"}"""))
        assertNull(refused.command)
        assertEquals("to nie narzędzie", refused.reason)
        listOf("", "nie json", """{"x":1}""").forEach {
            assertThrows(JSONException::class.java) { AiCommand.parse(response(it)) }
        }
    }

    @Test fun modelCannotChangeMemoryAndAddedNumbersAreReported() {
        assertNull(AiCommand.parse(response("""{"command":"zapamiętaj: TCAP 22 płytka X"}""")).command)
        assertNull(AiCommand.parse(response("""{"command":"Zapomnij TCAP 22"}""")).command)
        assertTrue(AiCommand.addedNumbers("rowek w otworze 12 szerokość 2", "otwór 12, kanałek 2 mm").isEmpty())
        assertEquals(listOf("12"), AiCommand.addedNumbers("rowek w otworze 12 szerokość 2", "dwunastka, kanałek 2"))
        assertTrue(AiCommand.addedNumbers("materiał 1.4301", "stal 1,4301").isEmpty())
        assertTrue(AiCommand.addedNumbers("rowek w otworze 12 szerokość 3", "szerokość 3", "rowek w otworze 12").isEmpty())
    }
}
