package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class GroovingTest {
    private val json = """
        {"kind":"grooving","maker":"Test","source":"k.pdf",
         "inserts":[{"code":"TDC 2","family":"TDC","page":1,"seat":"2","width":2.0,"grades":["TT9080","K10"],
                     "operations":["parting","grooving"],"dims":{"CW":"2.0","CDX":"19"},"feed":[0.05,0.18]}],
         "holders":[{"code":"TGB 32-2","family":"TGB","page":2,"seat":"2","dims":[["CUTDIA","50"]],"inserts":["TDC"]},
                    {"code":"TGB 32-3","family":"TGB","page":2,"seat":"3","dims":[],"inserts":["TDC"]},
                    {"code":"TGFR/L 1616-4","family":"TGFR/L","page":3,"seat":"2,3","dims":[],"inserts":["TDJ"]}],
         "speeds":[{"operation":"parting","pages":[9],"materials":[
            {"no":2,"iso":"P","name":"Stal","vc":{"TT9080":[130,220],"TT7220":[100,190]}},
            {"no":14,"iso":"M","name":"Nierdzewna","vc":{"TT9080":[90,180]}}]}]}
    """.trimIndent()

    private val data = DataFile.parse(json).grooving
    private val knowledge = Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, grooving = data)

    @Test fun matchesBySeatAndFamily() {
        val insert = data.inserts.single()
        assertEquals(listOf("TGB 32-2"), data.holdersFor(insert).map { it.code })
        assertEquals(listOf("TT9080"), data.speedsFor(insert, GrooveOperation.PARTING)!!.materials.flatMap { it.speeds.keys }.distinct())
        assertEquals(null, data.speedsFor(insert, GrooveOperation.FACE))
        assertEquals("rowki-Test.json", DataFile.parse(json).fileName)
    }

    @Test fun assistantAnswersForInsert() {
        val reply = Assistant.answer("TDC 2 TT 9080 nierdzewna", knowledge)
        assertTrue(reply.text, "0,05–0,18" in reply.text && "90–180" in reply.text)
        assertTrue(reply.links.single() is Link.ToGroove)
        // Gatunku spoza listy nie zastępujemy innym.
        val other = Assistant.answer("tdc2 tt5100 stal", knowledge).text
        assertTrue(other, "nie wymienia" in other && "130–220" !in other)
        assertTrue("TGB 32-2" in Assistant.answer("listwa TGB 32-2", knowledge).links.map { it.label })
    }

    @Test fun privateTaegutecData() {
        val file = System.getenv("BAZA_KATALOG")?.let { File(it, "taegutec_rowki.json") }
        assumeTrue(file != null && file.isFile)
        val real = DataFile.parse(file!!.readText()).grooving
        val insert = real.inserts.single { it.code == "TDC 2" }
        assertEquals(Range(0.05, 0.18), insert.feed)
        assertTrue("TT9080" in insert.grades)
        val parting = real.speedsFor(insert, GrooveOperation.PARTING)!!
        assertEquals(Range(140.0, 250.0), parting.materials.first { it.number == 1 }.speeds.getValue("TT9080"))
        assertEquals(Range(90.0, 180.0), parting.materials.first { it.number == 14 }.speeds.getValue("TT9080"))
        val holders = real.holdersFor(insert)
        assertTrue(holders.isNotEmpty() && holders.all { "2" in it.seats })
        println("Rowki: płytki ${real.inserts.size}, z oprawką ${real.inserts.count { real.holdersFor(it).isNotEmpty() }}; TDC 2: ${holders.size}")
        val all = Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, grooving = real)
        val reply = Assistant.answer("płytka tdc 2 tt 9080", all).text
        println(reply)
        assertTrue(reply, "TDC 2 (TaeguTec)" in reply && "Odcinanie, TT9080" in reply && "130–220" in reply)
    }
}
