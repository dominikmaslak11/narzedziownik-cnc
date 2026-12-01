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

    @Test fun privateTopCapDrillsHaveInsertsAndParameters() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "tcap_parametry.json").isFile)
        fun read(name: String) = DataFile.parse(File(base, name).readText())
        val drills = read("tcap_taegutec.json").drills
        val cutting = read("tcap_parametry.json").drilling
        val body = drills.items.first { it.code == "TCAP 25R-2.25DN-GV" }
        val inserts = drills.matching(body).map { it.code }
        assertTrue(inserts.toString(), "XCMT 130404 TC" in inserts && inserts.all { " 13" in it })
        val row = cutting.adviceFor(body)!!.rows.first { it.first.number == 1 }
        assertEquals(Range(120.0, 260.0), row.first.vc)
        assertEquals(Range(0.05, 0.06), row.second.single().feed)
        assertEquals(32, drills.items.count { it.kind == DrillKind.INSERT_BODY && cutting.adviceFor(it) != null })
        // Dla ⌀22 katalog nie ma ani płytki, ani parametrów.
        val unknown = drills.items.first { it.code == "TCAP 22" }
        assertTrue(drills.matching(unknown).isEmpty() && cutting.adviceFor(unknown) == null)
    }

    @Test fun privateHeadAndInsertTables() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "wiercenie_narzedzia.json").isFile)
        fun read(name: String) = DataFile.parse(File(base, name).readText())
        val file = read("wiercenie_narzedzia.json")
        assertEquals("drilling-tools-Iscar.json", file.fileName)
        val cutting = file.drilling + read("wiercenie_iscar.json").drilling
        val drills = read("iscar_wiertla.json").drills.items
        val heads = drills.filter { it.kind == DrillKind.HEAD }
        val covered = heads.filter { cutting.adviceFor(it) != null }
        val bodies = drills.filter { it.kind == DrillKind.INSERT_BODY && it.code.startsWith("DR") }
        val dr = bodies.filter { cutting.adviceFor(it) != null }
        println("Parametry: głowice ${covered.size}/${heads.size}, DR ${dr.size}/${bodies.size}")
        // Tylko rodziny, dla których wiemy, która tabela obowiązuje.
        val families = setOf("ICP", "ICK", "ICM", "HCP", "ICN", "QCP", "ICG", "F3P", "F3B", "IHP", "IFHP", "HFP", "IFP", "IDI")
        assertEquals(families, covered.map { it.code.substringBefore(' ') }.toSet())
        assertTrue(covered.none { "MNC" in it.code })
        // IHP ma tabelę tylko w odmianie BD; FCP i ILP nie mają jednoznacznej tabeli.
        assertTrue(covered.filter { it.code.startsWith("IHP ") }.all { it.code.endsWith("-BD") })
        fun groups(prefix: String, suffix: String = "") = cutting.adviceFor(
            covered.first { it.code.startsWith(prefix) && it.code.endsWith(suffix) },
        )!!.rows.map { it.first.iso }.toSet()
        assertEquals(setOf("P"), groups("QCP "))
        assertEquals(setOf("K"), groups("IDI ", "-SK"))
        assertEquals(setOf("P", "M", "K", "N", "S", "H"), groups("IDI ", "-SG"))
        assertEquals(setOf("P", "K"), groups("HFP "))
        assertEquals(setOf("P", "M", "K", "S"), groups("IFP "))
        val f3p = cutting.adviceFor(covered.first { it.code.startsWith("F3P ") && it.diameter == 24.0 })
        // Posuw powyżej 1 mm/obr nie może zgubić się przy odczycie (żeliwo, F3P).
        if (f3p != null) assertEquals(0.96, f3p.rows.first { it.first.number == 15 }.second.single().start, 1e-9)
        val icp = cutting.adviceFor(covered.first { it.code.startsWith("ICP ") && it.diameter == 12.0 })!!
        assertTrue(icp.rows.all { it.first.iso == "P" })
        val first = icp.rows.first { it.first.number == 1 }
        assertEquals(110.0, first.first.vcStart!!, 0.0)
        assertEquals(0.24, first.second.single().start, 1e-9)
        val small = cutting.adviceFor(bodies.first { it.code.startsWith("DR120-024") })!!
        val choices = small.rows.first { it.first.number == 1 }.second
        assertEquals(listOf("DT", "HD"), choices.map { it.chipformer })
        assertEquals(Range(0.04, 0.08), choices.first().feed)
        // Tabela pełnego węglika nie może trafić na głowice ani odwrotnie.
        assertTrue(drills.filter { it.kind == DrillKind.SOLID }.mapNotNull { cutting.adviceFor(it) }.all { it.table.kind == DrillKind.SOLID })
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
        assertEquals(Range(0.15, 0.25), steel.second.single().feed)
        assertNotNull(steel.first.vc)
    }
}
