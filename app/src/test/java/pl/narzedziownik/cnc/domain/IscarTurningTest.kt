package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class IscarTurningTest {
    @Test fun privateIscarTurningAnswersHolderPlusAluminium() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "iscar_toczenie.json").isFile)
        val catalog = DataFile.parse(File(base, "iscar_toczenie.json").readText()).catalog
        val holder = catalog.searchHolders("S25S SVQCR-16").first()
        val inserts = catalog.insertsFor(holder)
        assertTrue(holder.referenceInsert, inserts.any { it.code == "VCGT 160404-AS" })
        assertTrue(inserts.all { it.code.startsWith("V") && it.code.substring(2, 3) != "N" })
        val aluminium = inserts.filter { insert -> insert.grades.any { it.iso == "N" } }
        assertTrue(aluminium.map { it.code }.containsAll(listOf("VCGT 160402-AS", "VCGT 160404-AS", "VCGT 160408-AS")))
        val reply = Assistant.answer(
            "Mam nóż s25s svqcr-16 iscar, potrzebuję pasujące płytki do aluminium",
            Knowledge(Drills.EMPTY, catalog, Materials.EMPTY),
        )
        println(reply.text)
        assertTrue(reply.text, "VCGT 160404-AS – IC1520, IC20" in reply.text)
        val without = catalog.holders.count { catalog.insertsFor(it).isEmpty() }
        println("BEZ: " + catalog.holders.filter { catalog.insertsFor(it).isEmpty() }.groupBy { it.referenceInsert.take(4) }
            .map { "${it.key}:${it.value.size}:${it.value.first().code}|${it.value.first().referenceInsert}" }.sortedByDescending { it.split(":")[1].toInt() }.take(40))
        println("Toczenie Iscar: płytki ${catalog.inserts.size}, oprawki ${catalog.holders.size}, bez płytki $without")
    }

    @Test fun findsInsertByDimensionsAcrossMakers() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "iscar_toczenie.json").isFile && File(base, "sandvik_toczenie.json").isFile)
        val catalog = listOf("iscar_toczenie.json", "sandvik_toczenie.json", "taegutec_toczenie.json")
            .map { DataFile.parse(File(base, it).readText()).catalog }.reduce { a, b -> a + b }
        val reply = Assistant.answer(
            "Długość ostrza 16mm, wysokość płytki 4mm, promień 0.1, typ v, znajdź mi pasującą płytkę",
            Knowledge(Drills.EMPTY, catalog, Materials.EMPTY),
        )
        println(reply.text)
        for (code in listOf("VCGT 160401-AS", "VBGT 16 04 01-UM", "VBGT 160401 SA")) assertTrue(code, code in reply.text)
        assertTrue("VCGT 110301" !in reply.text)
    }
}
