package pl.narzedziownik.cnc.domain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class DrillsTest {
    // Dane wymyślone na potrzeby testu.
    private val sample = """{"kind":"drills","maker":"T","source":"t.pdf","items":[
      {"type":"solid","code":"S 80-A","DC":"8.00","LU":"29","coolant":true,"page":1},
      {"type":"solid","code":"S 80-B","DC":"8.00","LU":"43","coolant":false,"page":1},
      {"type":"solid","code":"S 81-A","DC":"8.10","LU":"43","coolant":true,"page":1},
      {"type":"body","code":"B-8","DCN":"8.00","DCX":"8.49","SSC":"8.0","LU":"24","page":2,"printed":10},
      {"type":"head","code":"H 82","DC":"8.20","SSC":"8","page":3,"tool_pages":[10]},
      {"type":"head","code":"H 82-inna","DC":"8.20","SSC":"8","page":3,"tool_pages":[11]},
      {"type":"head","code":"H 90","DC":"9.00","SSC":"9","page":3,"tool_pages":[10]},
      {"type":"body","code":"DR-15","DC":"15","DCX":"17","MIID":"SOMX 050204-DT","page":4,"printed":20},
      {"type":"insert","code":"SOMX 050204-HD","IC":"5.4","page":5,"tool_pages":[20]},
      {"type":"insert","code":"SOMX 060304-HD","IC":"6.2","page":5,"tool_pages":[20]}]}"""

    private val drills = Drills.parse(JSONObject(sample))
    private fun codes(list: List<Drill>) = list.map { it.code }

    @Test fun findsByDiameterDepthAndCoolant() {
        val q = DrillQuery(DrillKind.SOLID, 8.0)
        assertEquals(listOf("S 80-A", "S 80-B"), codes(drills.find(q)))
        assertEquals(listOf("S 80-B"), codes(drills.find(q.copy(minDepth = 30.0))))
        assertEquals(listOf("S 80-A"), codes(drills.find(q.copy(coolant = true))))
        assertEquals(listOf("B-8"), codes(drills.find(DrillQuery(DrillKind.HEAD_BODY, 8.2))))
        assertTrue(drills.find(DrillQuery(DrillKind.SOLID, 8.05)).isEmpty())
        assertEquals(listOf(8.0, 8.1), drills.nearbyDiameters(DrillQuery(DrillKind.SOLID, 8.05)))
    }

    @Test fun matchesPartsByCatalogCrossReference() {
        val body = drills.items.first { it.code == "B-8" }
        assertEquals(listOf("H 82"), codes(drills.matching(body)))
        assertEquals(listOf("B-8"), codes(drills.matching(drills.search("H 82").first { it.code == "H 82" })))
        val insertBody = drills.search("DR-15").single()
        assertEquals(listOf("SOMX 050204-HD"), codes(drills.matching(insertBody)))
        assertEquals(listOf("DR-15"), codes(drills.matching(drills.search("SOMX0502").single())))
        assertEquals("09T306", Drills.insertSize("SOMT 09T306-DT"))
    }

    /** Tylko lokalnie: WIERTLA=plik.json. */
    @Test fun localDataAnswersTypicalQuestions() {
        val path = System.getenv("WIERTLA")
        assumeTrue(path != null)
        val all = DataFile.parse(File(path!!).readText()).drills
        val fi8 = all.find(DrillQuery(DrillKind.SOLID, 8.0, coolant = true))
        println("WIERTLA fi8 z chłodzeniem ${fi8.size}: ${fi8.take(4).map { it.code }}")
        assertTrue(fi8.isNotEmpty() && fi8.all { it.coolant == true && it.diameter == 8.0 })
        DrillKind.entries.forEach { kind ->
            val mine = all.items.filter { it.kind == kind }
            val matched = mine.count { all.matching(it).isNotEmpty() }
            println("WIERTLA $kind ${mine.size}, z dopasowaniem $matched")
        }
        val bodies = all.items.filter { it.kind == DrillKind.HEAD_BODY }
        assertTrue(bodies.count { all.matching(it).isNotEmpty() } > bodies.size * 0.8)
    }
}
