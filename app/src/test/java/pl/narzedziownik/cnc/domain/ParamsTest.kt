package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ParamsTest {
    private val threading = DataFile.parse(
        """{"kind":"threading","maker":"T","source":"t.pdf","infeed":[
        {"standard":"M","side":"ext","pitch":"1.50","total":0.9,"passes":[0.5,0.4],"page":1},
        {"standard":"M","side":"int","pitch":"1.50","total":0.8,"passes":[0.5,0.3],"page":1,"caution":"błąd"}],
        "speeds":[{"iso":"P","material":"Stal","grades":{"G1":[100,200]},"page":2}]}""",
    ).threading

    @Test fun picksInfeedByStandardSideAndPitch() {
        val m10 = Threads.coarse.first { it.major == 10.0 }
        assertEquals(listOf(0.5, 0.4), threading.infeedFor(m10, false)!!.passes)
        assertEquals("błąd", threading.infeedFor(m10, true)!!.caution)
        assertNull(threading.infeedFor(Threads.g.first(), false))
        assertEquals(1, threading.speedsFor(Material.P).size)
    }

    @Test fun assistantAddsPassesOnlyFromConsistentTable() {
        val knowledge = Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, threading = threading)
        assertTrue("Przejścia wg katalogu" in Assistant.answer("gwint M10", knowledge).text)
        assertTrue("Przejścia" !in Assistant.answer("gwint M10 wewnętrzny", knowledge).text)
    }

    @Test fun privateDataGivesParametersForTheRightDrills() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "gwinty.json").isFile)
        fun read(name: String) = DataFile.parse(File(base, name).readText())
        val threads = read("gwinty.json").threading
        val m20 = Threads.coarse.first { it.major == 20.0 }
        assertEquals(10, threads.infeedFor(m20, false)!!.passes.size)
        assertEquals(1.524, threads.infeedFor(m20, false)!!.total, 1e-9)
        // Każda tabela bez ostrzeżenia sumuje się do podanej głębokości.
        threads.infeed.filter { it.caution.isEmpty() }.forEach { assertEquals(it.toString(), it.total, it.passes.sum(), 0.0061) }
        val cutting = read("wiercenie_iscar.json").drilling
        val drills = read("iscar_wiertla.json").drills.items.filter { it.kind == DrillKind.SOLID }
        val covered = drills.filter { cutting.adviceFor(it) != null }
        println("Parametry: ${covered.size}/${drills.size} wierteł pełnych Iscara")
        assertTrue(covered.isNotEmpty())
        assertTrue(covered.all { it.family.startsWith("SCD-AP") || it.family.startsWith("SCD-ACP") })
        assertTrue(drills.filter { it.family.startsWith("SCD-ACP8") || it.family.startsWith("SCCD") }.all { cutting.adviceFor(it) == null })
        val eight = covered.first { it.diameter == 8.0 }
        val steel = cutting.adviceFor(eight)!!.rows.first { it.first.number == 1 }
        assertEquals(Range(0.15, 0.25), steel.second)
        assertNotNull(steel.first.vc)
    }
}
