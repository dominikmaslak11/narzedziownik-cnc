package pl.narzedziownik.cnc.domain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class HornTest {
    // Dane wymyślone na potrzeby testu.
    private val horn = Horn.parse(
        JSONObject(
            """{"kind":"horn","maker":"Horn","source":"t.pdf","items":[
          {"type":"insert","code":"R999.0200.A","system":"999","operations":["rowek wewnętrzny"],"seats":["999001"],
           "w":"2","tmax":"1,5","Dmin":"8","page":1,"grades":["G1"],"suitability":{"G1":{"P":true,"M":false}}},
          {"type":"insert","code":"R999.0200.B","system":"999","operations":["rowek wewnętrzny"],"seats":["999001"],
           "w":"2","tmax":"3","Dmin":"11","page":1},
          {"type":"insert","code":"R999.0074.C","system":"999","operations":["rowek wewnętrzny"],"seats":["999002"],
           "w":"0,74","tmax":"1","Dmin":"8","page":1},
          {"type":"insert","code":"R999.GW.D","system":"999","operations":["gwint wewnętrzny"],"seats":["999001"],
           "P":"1,5","Dmin":"10","page":2},
          {"type":"holder","code":"B999.0012","system":"B999","operations":[],"seats":["999001","999003"],"d":"12","page":3}]}""",
        ),
    )
    private fun codes(list: List<HornTool>) = list.map { it.code }

    @Test fun findsGroovingInsertForBore() {
        val q = HornQuery(HornTask.GROOVE, bore = 12.0, width = 2.0)
        // Większe (sztywniejsze) narzędzie pierwsze.
        assertEquals(listOf("R999.0200.B", "R999.0200.A"), codes(horn.find(q)))
        assertEquals(listOf("R999.0200.A"), codes(horn.find(q.copy(bore = 10.0))))
        assertEquals(listOf("R999.0200.B"), codes(horn.find(q.copy(depth = 2.0))))
        assertTrue(horn.find(q.copy(bore = 7.0)).isEmpty())
        assertEquals(listOf("R999.0074.C"), codes(horn.find(q.copy(width = 0.7))))
        assertEquals(listOf(0.74, 2.0), horn.widths(q))
        assertEquals(listOf("R999.GW.D"), codes(horn.find(HornQuery(HornTask.THREAD, 12.0, width = 1.5))))
    }

    @Test fun matchesHolderBySeat() {
        val insert = horn.search("999.0200.a").single()
        assertEquals(listOf("B999.0012"), codes(horn.matching(insert)))
        assertEquals(
            listOf("R999.0200.A", "R999.0200.B", "R999.GW.D"),
            codes(horn.matching(horn.search("B999").single())),
        )
        assertEquals("G1 – zalecany: P; możliwy: M", insert.grades.single())
    }

    @Test fun assistantUnderstandsGrooveInBore() {
        val knowledge = Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, horn)
        val reply = Assistant.answer("potrzebuję rowek w otworze 12 szerokość 2 głębokość 2", knowledge)
        assertEquals(listOf("R999.0200.B"), reply.links.filterIsInstance<Link.ToHorn>().map { it.tool.code })
        assertTrue("Dostępne szerokości" in Assistant.answer("kanałek w otworze fi 12 szer. 5", knowledge).text)
        assertTrue("B999.0012" in Assistant.answer("horn R999.0200.A", knowledge).text)
    }

    /** Tylko lokalnie: HORN=plik.json. */
    @Test fun localDataAnswersTypicalTasks() {
        val path = System.getenv("HORN")
        assumeTrue(path != null)
        val all = DataFile.parse(File(path!!).readText()).horn
        val q = HornQuery(HornTask.GROOVE, 12.0, 2.0, 1.0)
        val found = all.find(q)
        println("HORN rowek 12/2/1: ${found.size} ${codes(found.take(5))} oprawki ${codes(all.matching(found.first()).take(4))}")
        assertTrue(found.all { it.minBore!! <= 12 && it.maxDepth!! >= 1 })
        HornTask.entries.forEach { println("HORN $it ${all.find(HornQuery(it, 20.0)).size}") }
        val inserts = all.tools.filter { !it.isHolder }
        assertTrue(inserts.count { all.matching(it).isNotEmpty() } > inserts.size * 0.99)
    }
}
