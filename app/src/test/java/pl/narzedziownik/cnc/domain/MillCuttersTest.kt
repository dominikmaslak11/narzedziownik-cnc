package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class MillCuttersTest {
    private val json = """
        {"kind":"mill-cutters","maker":"Sandvik","source":"Sandvik_frezowanie.pdf",
         "cutters":[
          {"code":"R390-040A32-11M","family":"CoroMill® 390, cutter for square shoulder milling","page":49,"DC":40.0,"APMX":10.0,"DCON":32.0,"LF":170.0,"teeth":4},
          {"code":"R390-040A40-45M","family":"CoroMill® 390, long edge cutter","page":70,"DC":40.0,"APMX":45.0,"teeth":3}],
         "inserts":[
          {"code":"R390-11 T3 08M-PM","SSC":"11","RE":"0.8","IC":"11.0","family":"CoroMill® 390, insert for milling","page":75,
           "grades":[{"iso":"P","grade":"4330","first":true},{"iso":"M","grade":"S30T","first":true},{"iso":"M","grade":"1130","first":false}]},
          {"code":"R390-17 04 08M-PM","SSC":"17","RE":"0.8","family":"CoroMill® 390, insert for milling","page":75,
           "grades":[{"iso":"P","grade":"4330","first":true}]}]}
    """

    private fun knowledge() = Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, millCutters = DataFile.parse(json).millCutters)

    @Test fun matchesInsertsBySeriesAndSize() {
        val data = DataFile.parse(json).millCutters
        assertEquals(listOf("R390-11 T3 08M-PM"), data.insertsFor(data.cutters[0]).map { it.code })
        assertTrue("długi korpus nie mówi o płytce", data.insertsFor(data.cutters[1]).isEmpty() || data.cutters[1].insertSize == "45")
    }

    @Test fun answersInsertsForStainlessCutter() {
        val reply = Assistant.answer("Do frezu R390-040A32-11M jakie płytki do nierdzewki?", knowledge())
        println(reply.text)
        assertTrue(reply.text, "R390-11 T3 08M-PM" in reply.text)
        assertTrue(reply.text, "S30T ●" in reply.text)
        assertTrue(reply.text, "4 zęby" in reply.text)
        assertTrue(reply.text, "R390-17" !in reply.text)
    }

    @Test fun privateSandvikCutters() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "sandvik_frezy_skladane.json").isFile)
        val data = DataFile.parse(File(base, "sandvik_frezy_skladane.json").readText()).millCutters
        val cutter = data.cutters.first { it.code == "R390-040A32-11M" }
        assertEquals(40.0, cutter.diameter, 0.01)
        assertEquals(4, cutter.teeth)
        val fitting = data.insertsFor(cutter)
        assertTrue(fitting.isNotEmpty())
        assertTrue(fitting.all { it.code.startsWith("R390-11") })
        val reply = Assistant.answer("R390-040A32-11M płytki do nierdzewki", Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, millCutters = data))
        println(reply.text)
        assertTrue(reply.text, "R390-11" in reply.text)
    }
}
