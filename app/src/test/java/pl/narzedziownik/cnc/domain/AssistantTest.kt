package pl.narzedziownik.cnc.domain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class AssistantTest {
    // Dane wymyślone na potrzeby testu.
    private val drills = Drills.parse(
        JSONObject(
            """{"kind":"drills","maker":"T","source":"t","items":[
          {"type":"body","code":"TCAP 20R-T","DC":"20","MIID":"XCMT 10T3","page":1,"printed":1},
          {"type":"body","code":"TCAP 25R-T","DC":"25","MIID":"XCMT 1304","page":0,"printed":2,"caution":"niepewne"},
          {"type":"insert","code":"XCMT 10T304 TT","page":2,"tool_pages":[1]},
          {"type":"insert","code":"XCMT 130404 TT","page":2,"tool_pages":[2]},
          {"type":"solid","code":"SCD 080-A","DC":"8.00","LU":"29","coolant":true,"page":1},
          {"type":"solid","code":"SCD 080-B","DC":"8.00","LU":"60","coolant":true,"page":1}]}""",
        ),
    )
    private val knowledge = Knowledge(drills, Catalog.EMPTY, Materials.EMPTY)
    private fun ask(text: String) = Assistant.answer(text, knowledge)
    private fun codes(reply: Reply) = reply.links.filterIsInstance<Link.ToDrill>().map { it.drill.code }

    @Test fun findsInsertsForNamedDrill() {
        val reply = ask("Wiertło TCAP 25, znajdź mi do niego pasujące płytki")
        assertEquals(listOf("TCAP 25R-T", "XCMT 130404 TT"), codes(reply))
        assertTrue("⚠ niepewne" in reply.text)
        assertEquals(codes(reply), codes(ask("t-cap25 płytki")))
    }

    @Test fun saysWhenSizeDoesNotExistAndHandlesTwoSizes() {
        val reply = ask("wiertło tcap 25, albo tcap 22")
        assertTrue("TCAP 22: nie ma takiego rozmiaru" in reply.text)
        assertEquals(listOf("TCAP 25R-T", "XCMT 130404 TT"), codes(reply))
        assertTrue(codes(ask("tcap 22")).isEmpty())
    }

    @Test fun findsDrillForInsert() {
        assertEquals(listOf("XCMT 10T304 TT", "TCAP 20R-T"), codes(ask("mam płytki XCMT 10T3, jakie wiertło?")))
    }

    @Test fun understandsDescriptionOfSolidDrill() {
        val reply = ask("potrzebuję wiertło fi 8 z węglika z kanałami na chłodziwo długość 40")
        assertEquals(listOf("SCD 080-B"), codes(reply))
        assertEquals(listOf("SCD 080-A", "SCD 080-B"), codes(ask("wiertło ⌀8 z chłodzeniem")))
        assertTrue("Brak wiertła" in ask("wiertło fi 8 bez chłodzenia").text)
    }

    @Test fun calculatesAndKnowsThreads() {
        assertTrue("1273 obr/min" in ask("obroty vc 200 fi 50").text)
        assertTrue("16ER 2.5 ISO" in ask("gwint M20").text)
        assertTrue(ask("CNMG 120408").links.any { it is Link.ToDecoder })
        assertTrue("Nie rozumiem" in ask("jaka dziś pogoda").text)
    }

    /** Tylko lokalnie: katalog z plikami danych w BAZA_KATALOG. */
    @Test fun localDataAnswersUsersQuestions() {
        val dir = System.getenv("BAZA_KATALOG")
        assumeTrue(dir != null)
        val files = File(dir!!).listFiles { f -> f.extension == "json" }!!.mapNotNull { runCatching { DataFile.parse(it.readText()) }.getOrNull() }
        val all = Knowledge(
            files.fold(Drills.EMPTY) { a, f -> a + f.drills },
            files.fold(Catalog.EMPTY) { a, f -> a + f.catalog },
            files.fold(Materials.EMPTY) { a, f -> a + f.materials },
        )
        listOf(
            "wiertło tcap 25, albo tcap 22, znajdź mi do nich pasujące płytki", "tcap 20", "wiertło fi 8 węglik z chłodzeniem głębokość 40",
            "płytki SOMT 09 jakie wiertło", "materiał 1.4301", "CNMG 120408", "wiertło dcn 8", "mam wiertło DR025 jakie płytki",
        ).forEach { q ->
            val r = Assistant.answer(q, all)
            println("PYTANIE $q\n${r.text.take(600)}\n[przyciski: ${r.links.size}]\n")
        }
        val t20 = Assistant.answer("tcap 20", all)
        assertTrue("XCMT 10T304 TC" in t20.text)
        assertTrue("XCMT 130404 TC" in Assistant.answer("tcap 25", all).text)
    }
}
